package com.nexus.rag.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class ChatViewController {

    @GetMapping("/")
    public String chat() {
        return "chat";
    }

    @GetMapping("/metrics")
    public String metrics() {
        return "metrics";
    }
}
