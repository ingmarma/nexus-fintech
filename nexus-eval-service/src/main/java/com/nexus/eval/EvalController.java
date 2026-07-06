package com.nexus.eval;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Locale;

/**
 * Expone la evaluacion:
 *   GET /eval/run       -> JSON con todas las metricas
 *   GET /eval/report    -> reporte HTML legible (para captura/README)
 */
@RestController
public class EvalController {

    private final EvaluationEngine engine;

    public EvalController(EvaluationEngine engine) {
        this.engine = engine;
    }

    @GetMapping("/eval/run")
    public EvaluationEngine.EvalReport run() throws Exception {
        return engine.run();
    }

    @GetMapping(value = "/eval/report", produces = MediaType.TEXT_HTML_VALUE)
    public String report() throws Exception {
        var r = engine.run();
        StringBuilder rows = new StringBuilder();
        for (var c : r.results()) {
            rows.append("""
                <tr>
                  <td>%s</td>
                  <td>%.2f</td><td>%.2f</td><td>%.2f</td>
                  <td class="%s">%.2f</td>
                </tr>
                """.formatted(esc(c.question()), c.keywordCoverage(), c.faithfulness(),
                    c.relevancy(), c.composite() >= 0.7 ? "ok" : "warn", c.composite()));
        }

        return """
            <!DOCTYPE html><html lang="es"><head><meta charset="UTF-8">
            <title>NEXUS · Reporte de Evaluacion</title>
            <style>
              body{font-family:system-ui,sans-serif;background:#0b1220;color:#e8eef7;margin:0;padding:32px}
              h1{font-size:20px}.sub{color:#8ea1c0;margin-bottom:24px}
              .cards{display:flex;gap:16px;margin-bottom:28px;flex-wrap:wrap}
              .card{background:#131c2e;border:1px solid #23304a;border-radius:14px;padding:18px 22px;min-width:150px}
              .card .n{font-size:28px;font-weight:700;color:#2ee6a6}.card .l{color:#8ea1c0;font-size:13px}
              table{width:100%%;border-collapse:collapse;background:#131c2e;border-radius:12px;overflow:hidden}
              th,td{padding:11px 14px;text-align:left;border-bottom:1px solid #23304a;font-size:13px}
              th{background:#182337;color:#8ea1c0}td:first-child{max-width:420px}
              .ok{color:#2ee6a6;font-weight:700}.warn{color:#f4b942;font-weight:700}
            </style></head><body>
            <h1>NEXUS · Reporte de Evaluacion del Agente</h1>
            <div class="sub">Golden dataset ejecutado contra el agente RAG · metricas estilo RAGAS</div>
            <div class="cards">
              <div class="card"><div class="n">%.0f%%</div><div class="l">Keyword coverage</div></div>
              <div class="card"><div class="n">%.0f%%</div><div class="l">Faithfulness</div></div>
              <div class="card"><div class="n">%.0f%%</div><div class="l">Answer relevancy</div></div>
              <div class="card"><div class="n">%.0f%%</div><div class="l">Score compuesto</div></div>
            </div>
            <table>
              <tr><th>Pregunta</th><th>KW cov.</th><th>Faithful.</th><th>Relevancy</th><th>Compuesto</th></tr>
              %s
            </table>
            </body></html>
            """.formatted(
                r.avgKeywordCoverage()*100, r.avgFaithfulness()*100,
                r.avgRelevancy()*100, r.avgComposite()*100, rows.toString());
    }

    private static String esc(String s){ return s.replace("<","&lt;").replace(">","&gt;"); }
}
