package com.nexus.rag.metrics;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.search.Search;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Expone las metricas agregadas del agente para el dashboard de administracion.
 * Lee los contadores de Micrometer (operativo) y la tabla de auditoria (cumplimiento).
 */
@RestController
@RequestMapping("/api/v1/metrics")
public class MetricsController {

    private final MeterRegistry registry;
    private final JdbcTemplate jdbcTemplate;

    public MetricsController(MeterRegistry registry, JdbcTemplate jdbcTemplate) {
        this.registry = registry;
        this.jdbcTemplate = jdbcTemplate;
    }

    public record AuditEvent(String createdAt, String blockReason, String question) {}

    @GetMapping
    public Map<String, Object> metrics() {
        Map<String, Object> out = new HashMap<>();

        double queries = counterValue("nexus.queries.total");
        double blocked = counterValue("nexus.guardrail.blocked.total");
        out.put("totalQueries", (long) queries);
        out.put("totalBlocked", (long) blocked);
        out.put("totalAnswered", (long) Math.max(0, queries - blocked));
        out.put("blockRate", queries > 0 ? Math.round((blocked / queries) * 1000.0) / 10.0 : 0.0);

        // Desglose de bloqueos por motivo (desde la tabla de auditoria).
        List<Map<String, Object>> byReason = jdbcTemplate.queryForList("""
            SELECT block_reason AS reason, count(*) AS count
            FROM guardrail_audit
            GROUP BY block_reason
            ORDER BY count DESC
            """);
        out.put("blocksByReason", byReason);

        // Ultimos eventos de auditoria.
        List<AuditEvent> recent = jdbcTemplate.query("""
            SELECT to_char(created_at, 'YYYY-MM-DD HH24:MI:SS') AS created_at,
                   block_reason, question
            FROM guardrail_audit
            ORDER BY created_at DESC
            LIMIT 10
            """, (rs, n) -> new AuditEvent(
                rs.getString("created_at"),
                rs.getString("block_reason"),
                rs.getString("question")));
        out.put("recentAudit", recent);

        return out;
    }

    private double counterValue(String name) {
        var counter = Search.in(registry).name(name).counter();
        return counter != null ? counter.count() : 0.0;
    }
}
