package com.nexus.eval;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Motor de evaluacion. Por cada caso del golden dataset:
 *   1. Consulta al agente RAG real (via HTTP).
 *   2. Calcula "keyword coverage": fraccion de terminos esperados presentes.
 *   3. Usa un LLM juez para estimar faithfulness (0-1) y answer relevancy (0-1).
 *
 * Estas tres metricas son la version pragmatica de las de RAGAS. El resultado
 * agregado se usa como evidencia objetiva de calidad del sistema.
 */
@Service
public class EvaluationEngine {

    private static final Logger log = LoggerFactory.getLogger(EvaluationEngine.class);

    private final ChatClient judge;
    private final RestClient ragClient;
    private final ObjectMapper mapper = new ObjectMapper();

    public EvaluationEngine(ChatClient.Builder builder,
                            @Value("${nexus.rag.base-url:http://localhost:8082}") String ragBaseUrl) {
        this.judge = builder.build();
        this.ragClient = RestClient.builder().baseUrl(ragBaseUrl).build();
    }

    public record GoldenCase(String question, String reference, List<String> expectedKeywords) {}

    public record CaseResult(String question, String answer, String reference,
                             double keywordCoverage, double faithfulness, double relevancy) {
        public double composite() { return (keywordCoverage + faithfulness + relevancy) / 3.0; }
    }

    public record EvalReport(List<CaseResult> results,
                             double avgKeywordCoverage, double avgFaithfulness,
                             double avgRelevancy, double avgComposite) {}

    public EvalReport run() throws Exception {
        List<GoldenCase> cases = loadDataset();
        List<CaseResult> results = new ArrayList<>();

        for (GoldenCase c : cases) {
            String answer = queryAgent(c.question());
            double kw = keywordCoverage(answer, c.expectedKeywords());
            double faith = judgeFaithfulness(answer, c.reference());
            double rel = judgeRelevancy(c.question(), answer);
            log.info("Caso: '{}' -> kw={} faith={} rel={}", c.question(), kw, faith, rel);
            results.add(new CaseResult(c.question(), answer, c.reference(), kw, faith, rel));
        }

        double avgKw = results.stream().mapToDouble(CaseResult::keywordCoverage).average().orElse(0);
        double avgF = results.stream().mapToDouble(CaseResult::faithfulness).average().orElse(0);
        double avgR = results.stream().mapToDouble(CaseResult::relevancy).average().orElse(0);
        double avgC = results.stream().mapToDouble(CaseResult::composite).average().orElse(0);

        return new EvalReport(results, avgKw, avgF, avgR, avgC);
    }

    @SuppressWarnings("unchecked")
    private List<GoldenCase> loadDataset() throws Exception {
        var node = mapper.readTree(new ClassPathResource("golden-dataset.json").getInputStream());
        List<GoldenCase> cases = new ArrayList<>();
        for (var n : node) {
            List<String> kws = new ArrayList<>();
            n.get("expectedKeywords").forEach(k -> kws.add(k.asText()));
            cases.add(new GoldenCase(n.get("question").asText(), n.get("reference").asText(), kws));
        }
        return cases;
    }

    private String queryAgent(String question) {
        try {
            Map<String, Object> resp = ragClient.post()
                    .uri("/api/v1/ask")
                    .body(Map.of("question", question))
                    .retrieve()
                    .body(Map.class);
            return resp != null ? String.valueOf(resp.get("answer")) : "";
        } catch (Exception e) {
            log.error("Error consultando al agente para: {}", question, e);
            return "";
        }
    }

    /** Fraccion de keywords esperadas presentes (regex, sin acentos). */
    private double keywordCoverage(String answer, List<String> keywords) {
        if (keywords.isEmpty()) return 1.0;
        String norm = normalize(answer);
        long hits = keywords.stream()
                .filter(k -> Pattern.compile(normalize(k), Pattern.CASE_INSENSITIVE).matcher(norm).find())
                .count();
        return (double) hits / keywords.size();
    }

    /** El LLM juez estima si la respuesta se apoya en la referencia (faithfulness). */
    private double judgeFaithfulness(String answer, String reference) {
        String prompt = """
            Actua como evaluador imparcial. Compara la RESPUESTA con la REFERENCIA correcta.
            Devuelve SOLO un numero entre 0 y 1 que indique que tan fiel y consistente es la
            respuesta respecto a la referencia (1 = totalmente consistente, 0 = contradictoria o inventada).
            No expliques, devuelve solo el numero.

            REFERENCIA: %s
            RESPUESTA: %s
            """.formatted(reference, answer);
        return parseScore(judge.prompt().user(prompt).call().content());
    }

    /** El LLM juez estima si la respuesta es pertinente a la pregunta (relevancy). */
    private double judgeRelevancy(String question, String answer) {
        String prompt = """
            Actua como evaluador imparcial. Indica que tan pertinente y directa es la RESPUESTA
            respecto a la PREGUNTA. Devuelve SOLO un numero entre 0 y 1. No expliques.

            PREGUNTA: %s
            RESPUESTA: %s
            """.formatted(question, answer);
        return parseScore(judge.prompt().user(prompt).call().content());
    }

    private double parseScore(String raw) {
        if (raw == null) return 0;
        var m = Pattern.compile("([01](?:\\.\\d+)?)").matcher(raw.trim());
        if (m.find()) {
            double v = Double.parseDouble(m.group(1));
            return Math.max(0, Math.min(1, v));
        }
        return 0;
    }

    private static String normalize(String s) {
        if (s == null) return "";
        return Normalizer.normalize(s, Normalizer.Form.NFD)
                .replaceAll("\\p{InCombiningDiacriticalMarks}+", "").toLowerCase();
    }
}
