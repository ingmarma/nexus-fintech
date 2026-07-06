package com.nexus.rag.service;

import com.nexus.rag.guardrail.InputGuardrail;
import com.nexus.rag.guardrail.OutputGuardrail;
import com.nexus.rag.metrics.MetricsService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.MessageChatMemoryAdvisor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.stereotype.Service;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Orquestador del pipeline RAG gobernado.
 *
 * Flujo por cada pregunta:
 *   1. Guardrail de entrada (deterministico) -> puede cortar aqui.
 *   2. Retrieval en PgVector con umbral de similitud.
 *   3. Construccion de prompt con contexto + instruccion de citar fuentes.
 *   4. Generacion con el LLM local (Ollama) + memoria conversacional.
 *   5. Guardrail de salida -> sanitiza o aplica fallback.
 *   6. Adjunta las fuentes citadas (trazabilidad/auditabilidad).
 *
 * Cada consulta y cada bloqueo del guardrail se registran en MetricsService
 * (metricas operativas via Micrometer + auditoria de cumplimiento en Postgres).
 */
@Service
public class RagService {

    private static final Logger log = LoggerFactory.getLogger(RagService.class);

    private static final double SIMILARITY_THRESHOLD = 0.3;
    private static final int TOP_K = 4;

    private static final String SYSTEM_PROMPT = """
        Eres NEXUS, el asistente oficial de NexusBank Digital.
        Respondes UNICAMENTE con base en el CONTEXTO proporcionado, que proviene de la
        documentacion oficial del banco. Reglas estrictas:
        - Si el contexto no contiene la respuesta, dilo con honestidad. No inventes cifras.
        - Nunca des recomendaciones de inversion ni prometas rendimientos.
        - Se claro, conciso y profesional. Usa el idioma del usuario.
        - Cuando menciones tarifas, limites o plazos, se preciso con los numeros del contexto.
        """;

    private final ChatClient chatClient;
    private final VectorStore vectorStore;
    private final InputGuardrail inputGuardrail;
    private final OutputGuardrail outputGuardrail;
    private final MetricsService metricsService;

    public RagService(ChatClient.Builder chatClientBuilder,
                      VectorStore vectorStore,
                      ChatMemory chatMemory,
                      InputGuardrail inputGuardrail,
                      OutputGuardrail outputGuardrail,
                      MetricsService metricsService) {
        this.chatClient = chatClientBuilder
                .defaultSystem(SYSTEM_PROMPT)
                .defaultAdvisors(MessageChatMemoryAdvisor.builder(chatMemory).build())
                .build();
        this.vectorStore = vectorStore;
        this.inputGuardrail = inputGuardrail;
        this.outputGuardrail = outputGuardrail;
        this.metricsService = metricsService;
    }

    public record Citation(String source, String docType, String version) {}

    public record RagResponse(String answer, List<Citation> citations, boolean blocked, String blockReason) {}

    public RagResponse ask(String question, String conversationId) {
        metricsService.recordQuery();

        // 1. Guardrail de entrada
        InputGuardrail.Result guard = inputGuardrail.evaluate(question);
        if (!guard.allowed()) {
            metricsService.recordBlock(guard.decision().name(), question);
            return new RagResponse(guard.userMessage(), List.of(), true, guard.decision().name());
        }

        // 2. Retrieval
        List<Document> docs = vectorStore.similaritySearch(
                SearchRequest.builder()
                        .query(question)
                        .topK(TOP_K)
                        .similarityThreshold(SIMILARITY_THRESHOLD)
                        .build());

        boolean hasContext = docs != null && !docs.isEmpty();

        if (!hasContext) {
            var out = outputGuardrail.validate("", false);
            return new RagResponse(out.finalAnswer(), List.of(), false, null);
        }

        // 3. Construir contexto citado
        String context = docs.stream()
                .map(d -> "[Fuente: " + d.getMetadata().getOrDefault("source", "desconocida") + "]\n" + d.getText())
                .collect(Collectors.joining("\n\n---\n\n"));

        String userPrompt = """
            CONTEXTO:
            %s

            PREGUNTA DEL CLIENTE:
            %s

            Responde en base al contexto. Si citas una tarifa o limite, usa el numero exacto.
            """.formatted(context, question);

        // 4. Generacion con memoria
        String rawAnswer = chatClient.prompt()
                .user(userPrompt)
                .advisors(a -> a.param(ChatMemory.CONVERSATION_ID, conversationId))
                .call()
                .content();

        // 5. Guardrail de salida
        var out = outputGuardrail.validate(rawAnswer, true);

        // 6. Citaciones deduplicadas
        Set<Citation> cites = new LinkedHashSet<>();
        for (Document d : docs) {
            cites.add(new Citation(
                    String.valueOf(d.getMetadata().getOrDefault("source", "desconocida")),
                    String.valueOf(d.getMetadata().getOrDefault("doc_type", "general")),
                    String.valueOf(d.getMetadata().getOrDefault("version", "n/a"))));
        }

        return new RagResponse(out.finalAnswer(), List.copyOf(cites), false, null);
    }
}