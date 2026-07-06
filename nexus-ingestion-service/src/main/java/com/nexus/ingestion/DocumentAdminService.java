package com.nexus.ingestion;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.ai.reader.markdown.MarkdownDocumentReader;
import org.springframework.ai.reader.markdown.config.MarkdownDocumentReaderConfig;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Servicio de administracion de la base de conocimiento.
 *
 * Permite gestionar los documentos en caliente (sin reiniciar el servicio):
 * subir nuevos, listar los existentes con su conteo de chunks, y eliminarlos.
 * Es la pieza que convierte el sistema en un producto extensible: el
 * conocimiento del agente crece por la UI, no editando codigo.
 */
@Service
public class DocumentAdminService {

    private static final Logger log = LoggerFactory.getLogger(DocumentAdminService.class);

    private final VectorStore vectorStore;
    private final JdbcTemplate jdbcTemplate;
    private final DocumentIngestionService ingestionService;

    public DocumentAdminService(VectorStore vectorStore,
                                JdbcTemplate jdbcTemplate,
                                DocumentIngestionService ingestionService) {
        this.vectorStore = vectorStore;
        this.jdbcTemplate = jdbcTemplate;
        this.ingestionService = ingestionService;
    }

    public record DocumentInfo(String source, String docType, String version, long chunks) {}

    /** Lista los documentos ingeridos, agrupados por fuente, con su conteo de chunks. */
    public List<DocumentInfo> listDocuments() {
        return jdbcTemplate.query(
                """
                SELECT metadata->>'source'   AS source,
                       metadata->>'doc_type' AS doc_type,
                       metadata->>'version'  AS version,
                       count(*)              AS chunks
                FROM vector_store
                GROUP BY 1, 2, 3
                ORDER BY 1
                """,
                (rs, n) -> new DocumentInfo(
                        rs.getString("source"),
                        rs.getString("doc_type"),
                        rs.getString("version"),
                        rs.getLong("chunks")));
    }

    /** Metricas agregadas para el dashboard. */
    public Map<String, Object> stats() {
        Long totalChunks = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM vector_store", Long.class);
        Long totalDocs = jdbcTemplate.queryForObject(
                "SELECT count(DISTINCT metadata->>'source') FROM vector_store", Long.class);
        return Map.of(
                "totalDocuments", totalDocs == null ? 0 : totalDocs,
                "totalChunks", totalChunks == null ? 0 : totalChunks);
    }

    /**
     * Ingesta un archivo subido en caliente. Detecta el tipo por extension y
     * delega en el servicio de ingesta (que ya es idempotente).
     */
    public int uploadAndIngest(MultipartFile file, String docType, String version) throws IOException {
        String fileName = file.getOriginalFilename();
        if (fileName == null || fileName.isBlank()) {
            throw new IllegalArgumentException("El archivo no tiene nombre valido.");
        }
        String lower = fileName.toLowerCase();
        String type = (docType == null || docType.isBlank()) ? "general" : docType;
        String ver = (version == null || version.isBlank()) ? "manual" : version;

        // Resource en memoria que conserva el nombre original (clave para la metadata).
        Resource resource = new ByteArrayResource(file.getBytes()) {
            @Override
            public String getFilename() {
                return fileName;
            }
        };

        if (lower.endsWith(".csv")) {
            return ingestionService.ingestCsvDocument(resource, type, ver);
        } else if (lower.endsWith(".md") || lower.endsWith(".markdown") || lower.endsWith(".txt")) {
            return ingestionService.ingestTextDocument(resource, type, ver);
        } else if (lower.endsWith(".pdf")) {
            // Los PDF se procesan como texto plano via el mismo lector estructurado.
            return ingestionService.ingestTextDocument(resource, type, ver);
        } else {
            throw new IllegalArgumentException(
                    "Formato no soportado: " + fileName + ". Usa .md, .txt, .csv o .pdf");
        }
    }

    /** Elimina todos los chunks de una fuente. */
    public int deleteDocument(String source) {
        int deleted = jdbcTemplate.update(
                "DELETE FROM vector_store WHERE metadata->>'source' = ?", source);
        log.info("Documento '{}' eliminado: {} chunks", source, deleted);
        return deleted;
    }
}
