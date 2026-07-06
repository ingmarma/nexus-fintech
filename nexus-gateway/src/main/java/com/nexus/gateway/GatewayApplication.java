package com.nexus.gateway;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * NEXUS API Gateway. Enruta el trafico externo hacia los microservicios
 * internos, ofreciendo un unico punto de entrada, CORS centralizado y
 * un lugar natural para rate limiting y autenticacion en el futuro.
 */
@SpringBootApplication
public class GatewayApplication {
    public static void main(String[] args) {
        SpringApplication.run(GatewayApplication.class, args);
    }
}
