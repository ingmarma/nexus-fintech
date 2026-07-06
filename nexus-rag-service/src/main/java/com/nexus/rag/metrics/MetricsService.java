package com.nexus.rag.metrics;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * Registro de metricas y auditoria del agente.
 *
 * Separa dos responsabilidades a proposito:
 *  - Metricas OPERATIVAS (contadores de consultas y bloqueos) via Micrometer,
 *    el estandar de observabilidad, expuestas por Actuator/Prometheus.
 *  - Eventos de AUDITORIA de cumplimiento (cada bloqueo del guardrail) se
 *    persisten en Postgres con timestamp, tipo y la consulta, porque en banca
 *    un rechazo por politica es un evento auditable, no solo una metrica.
 */
@Service
public class MetricsService {

    private static final Logger log = LoggerFactory.getLogger(MetricsService.class);

    private final MeterRegistry registry;
    private final JdbcTemplate jdbcTemplate;
    private final Counter totalQueries;
    private final Counter totalBlocked;

    public MetricsService(MeterRegistry registry, JdbcTemplate jdbcTemplate) {
        this.registry = registry;
        this.jdbcTemplate = jdbcTemplate;
        this.totalQueries = Counter.builder("nexus.queries.total")
                .description("Total de consultas recibidas por el agente")
                .register(registry);
        this.totalBlocked = Counter.builder("nexus.guardrail.blocked.total")
                .description("Total de consultas bloqueadas por el guardrail de entrada")
                .register(registry);
        initSchema();
    }

    private void initSchema() {
        try {
            jdbcTemplate.execute("""
                CREATE TABLE IF NOT EXISTS guardrail_audit (
                    id           BIGSERIAL PRIMARY KEY,
                    created_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
                    block_reason VARCHAR(64) NOT NULL,
                    question     TEXT        NOT NULL
                )
                """);
        } catch (Exception e) {
            log.warn("No se pudo inicializar la tabla guardrail_audit: {}", e.getMessage());
        }
    }

    /** Cuenta una consulta recibida (toda pregunta que entra al agente). */
    public void recordQuery() {
        totalQueries.increment();
    }

    /**
     * Registra un bloqueo del guardrail: incrementa el contador global, uno
     * etiquetado por tipo, y persiste el evento de auditoria en Postgres.
     */
    public void recordBlock(String reason, String question) {
        totalBlocked.increment();
        registry.counter("nexus.guardrail.blocked.byreason", "reason", reason).increment();
        try {
            jdbcTemplate.update(
                    "INSERT INTO guardrail_audit(block_reason, question) VALUES (?, ?)",
                    reason, question);
        } catch (Exception e) {
            log.warn("No se pudo persistir el evento de auditoria: {}", e.getMessage());
        }
    }
}
