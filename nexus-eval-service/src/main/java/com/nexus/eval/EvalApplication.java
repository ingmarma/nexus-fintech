package com.nexus.eval;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * NEXUS Eval Service.
 *
 * Ejecuta un golden dataset contra el agente RAG y calcula metricas de calidad
 * inspiradas en RAGAS: keyword coverage, faithfulness y answer relevancy
 * (estas dos ultimas evaluadas por un LLM local actuando como juez).
 * Produce un reporte HTML con los resultados como evidencia de calidad.
 */
@SpringBootApplication
public class EvalApplication {

    public static void main(String[] args) {
        SpringApplication.run(EvalApplication.class, args);
    }
}
