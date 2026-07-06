package com.nexus.rag.controller;

import com.nexus.rag.service.RagService;
import io.micrometer.core.annotation.Timed;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

/**
 * API publica del agente. Consumida por el frontend y por el eval-service.
 */
@RestController
@RequestMapping("/api/v1")
public class RagController {

    private final RagService ragService;

    public RagController(RagService ragService) {
        this.ragService = ragService;
    }

    public record AskRequest(String question, String conversationId) {}

    public record AskResponse(String answer,
                              List<RagService.Citation> citations,
                              boolean blocked,
                              String blockReason,
                              String conversationId) {}

    @PostMapping("/ask")
    @Timed(value = "nexus.rag.ask", description = "Latencia de respuesta del agente RAG")
    public AskResponse ask(@RequestBody AskRequest req) {
        String conversationId = (req.conversationId() == null || req.conversationId().isBlank())
                ? UUID.randomUUID().toString()
                : req.conversationId();

        RagService.RagResponse r = ragService.ask(req.question(), conversationId);
        return new AskResponse(r.answer(), r.citations(), r.blocked(), r.blockReason(), conversationId);
    }
}
