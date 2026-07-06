package com.nexus.rag;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * NEXUS RAG Service.
 *
 * El agente inteligente. Recibe preguntas de clientes sobre la fintech,
 * recupera contexto relevante de la base vectorial y genera respuestas
 * fundamentadas y citadas, sujetas a guardrails financieros.
 */
@SpringBootApplication
public class RagApplication {

    public static void main(String[] args) {
        SpringApplication.run(RagApplication.class, args);
    }
}
