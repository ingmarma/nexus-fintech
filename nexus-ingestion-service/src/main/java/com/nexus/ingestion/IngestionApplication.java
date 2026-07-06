package com.nexus.ingestion;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * NEXUS Ingestion Service.
 *
 * Responsable de leer los documentos fuente de la fintech (PDF, Markdown, CSV),
 * dividirlos en fragmentos (chunks), enriquecerlos con metadata de trazabilidad
 * (fuente, seccion, version) y persistirlos como embeddings en PgVector.
 *
 * Este servicio NO responde preguntas: solo construye y mantiene la base de
 * conocimiento vectorial que consume el nexus-rag-service.
 */
@SpringBootApplication
public class IngestionApplication {

    public static void main(String[] args) {
        SpringApplication.run(IngestionApplication.class, args);
    }
}
