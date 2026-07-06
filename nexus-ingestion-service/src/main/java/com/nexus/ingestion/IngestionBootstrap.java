package com.nexus.ingestion;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.event.EventListener;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

/**
 * Al arrancar, ingesta automaticamente todos los documentos de la fintech
 * ubicados en el classpath (carpeta /documents). En un entorno real esto
 * seria un job idempotente; aqui lo ejecutamos al inicio para que el sistema
 * quede listo para demostrar.
 */
@Configuration
public class IngestionBootstrap {

    private static final Logger log = LoggerFactory.getLogger(IngestionBootstrap.class);

    private final DocumentIngestionService ingestionService;

    @Value("${nexus.ingestion.auto-run:true}")
    private boolean autoRun;

    public IngestionBootstrap(DocumentIngestionService ingestionService) {
        this.ingestionService = ingestionService;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void ingestOnStartup() {
        if (!autoRun) {
            log.info("Auto-ingesta deshabilitada (nexus.ingestion.auto-run=false)");
            return;
        }
        try {
            var resolver = new PathMatchingResourcePatternResolver();
            Resource[] docs = resolver.getResources("classpath:/documents/*");

            int total = 0;
            for (Resource r : docs) {
                String name = r.getFilename();
                if (name == null) continue;

                String docType = inferDocType(name);
                String version = "2026-Q1";

                if (name.toLowerCase().endsWith(".csv")) {
                    total += ingestionService.ingestCsvDocument(r, docType, version);
                } else {
                    total += ingestionService.ingestTextDocument(r, docType, version);
                }
            }
            log.info("=== Ingesta completada: {} chunks totales en la base vectorial ===", total);
        } catch (Exception e) {
            log.error("Fallo durante la ingesta inicial", e);
        }
    }

    private String inferDocType(String fileName) {
        String n = fileName.toLowerCase();
        if (n.contains("tarifa")) return "tarifas";
        if (n.contains("limite") || n.contains("faq")) return "limites_faq";
        if (n.contains("seguridad") || n.contains("fraude")) return "seguridad";
        if (n.contains("privacidad") || n.contains("termino")) return "privacidad";
        if (n.contains("plan") || n.contains("producto")) return "productos";
        return "general";
    }
}
