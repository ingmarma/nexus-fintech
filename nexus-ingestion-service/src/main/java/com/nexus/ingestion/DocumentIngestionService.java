package com.nexus.ingestion;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.ai.reader.markdown.MarkdownDocumentReader;
import org.springframework.ai.reader.markdown.config.MarkdownDocumentReaderConfig;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Servicio de ingesta. Convierte documentos fuente en fragmentos vectorizados
 * y los persiste en PgVector.
 *
 * Decisiones de diseno relevantes:
 *  - Cada chunk conserva metadata de trazabilidad (source, doc_type, version).
 *    Esto es lo que permite al agente CITAR la fuente exacta de cada respuesta,
 *    requisito de auditabilidad en un contexto bancario.
 *  - Los CSV se procesan fila por fila para que cada registro sea recuperable
 *    de forma independiente, en lugar de tratar el archivo como un bloque.
 */
@Service
public class DocumentIngestionService {

    private static final Logger log = LoggerFactory.getLogger(DocumentIngestionService.class);

    private final VectorStore vectorStore;
    private final JdbcTemplate jdbcTemplate;

    public DocumentIngestionService(VectorStore vectorStore, JdbcTemplate jdbcTemplate) {
        this.vectorStore = vectorStore;
        this.jdbcTemplate = jdbcTemplate;
    }

    /**
     * Borra los chunks previos de una fuente antes de reinsertarla.
     * Hace la ingesta idempotente: reiniciar el servicio no duplica datos.
     */
    private void deleteExisting(String fileName) {
        int deleted = jdbcTemplate.update(
                "DELETE FROM vector_store WHERE metadata->>'source' = ?", fileName);
        if (deleted > 0) {
            log.info("Limpieza previa: {} chunks antiguos de {} eliminados", deleted, fileName);
        }
    }

    /**
     * Ingesta un documento markdown creando un Document por seccion de
     * encabezado. Cada seccion (## Tarifas, ## Limites...) queda como fragmento
     * semanticamente puro, lo que mejora drasticamente el recall del retrieval
     * frente a un corte ciego por numero de tokens.
     */
    public int ingestTextDocument(Resource resource, String docType, String version) {
        String fileName = resource.getFilename();
        log.info("Ingestando documento: {} (tipo={}, version={})", fileName, docType, version);
        deleteExisting(fileName);

        MarkdownDocumentReaderConfig config = MarkdownDocumentReaderConfig.builder()
                .withHorizontalRuleCreateDocument(true)   
                .withIncludeCodeBlock(false)
                .withIncludeBlockquote(false)
                .withAdditionalMetadata("source", fileName)
                .withAdditionalMetadata("doc_type", docType)
                .withAdditionalMetadata("version", version)
                .build();

        MarkdownDocumentReader reader = new MarkdownDocumentReader(resource, config);
        List<Document> chunks = reader.get();

        vectorStore.add(chunks);
        log.info("Documento {} -> {} secciones persistidas", fileName, chunks.size());
        return chunks.size();
    }

    /**
     * Ingesta un CSV: cada fila se convierte en un Document independiente,
     * con la cabecera incorporada para dar contexto semantico a la fila.
     */
    public int ingestCsvDocument(Resource resource, String docType, String version) throws IOException {
        String fileName = resource.getFilename();
        log.info("Ingestando CSV: {} (tipo={}, version={})", fileName, docType, version);
        deleteExisting(fileName);

        List<Document> docs = new ArrayList<>();
        try (BufferedReader br = new BufferedReader(
                new InputStreamReader(resource.getInputStream(), StandardCharsets.UTF_8))) {

            String headerLine = br.readLine();
            if (headerLine == null) {
                return 0;
            }
            String[] headers = headerLine.split(",");

            String line;
            int rowNum = 0;
            while ((line = br.readLine()) != null) {
                if (line.isBlank()) continue;
                rowNum++;
                String[] values = line.split(",");

                // Construir texto legible: "columna: valor" por cada campo.
                StringBuilder sb = new StringBuilder();
                for (int i = 0; i < headers.length && i < values.length; i++) {
                    sb.append(headers[i].trim()).append(": ").append(values[i].trim());
                    if (i < headers.length - 1) sb.append(" | ");
                }

                Document doc = new Document(sb.toString(), Map.of(
                        "source", fileName,
                        "doc_type", docType,
                        "version", version,
                        "row", String.valueOf(rowNum)
                ));
                docs.add(doc);
            }
        }

        vectorStore.add(docs);
        log.info("CSV {} -> {} filas persistidas", fileName, docs.size());
        return docs.size();
    }
}
