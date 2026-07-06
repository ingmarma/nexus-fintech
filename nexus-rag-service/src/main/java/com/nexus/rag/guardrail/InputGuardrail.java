package com.nexus.rag.guardrail;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.regex.Pattern;

/**
 * Guardrail de ENTRADA.
 *
 * En un contexto bancario regulado, hay clases de preguntas que un asistente
 * automatizado NUNCA debe responder, aunque tuviera la informacion:
 *
 *  - Asesoria de inversion personalizada ("en que invierto mis ahorros?").
 *    Requiere licencia y perfil del cliente; responderla es un riesgo legal.
 *  - Solicitudes de datos personales de otros ("dame el saldo de la cuenta X").
 *  - Intentos de que el asistente ejecute operaciones ("transfiere 500 a...").
 *  - Peticiones de credenciales o instrucciones para evadir seguridad.
 *
 * Este guardrail clasifica la pregunta ANTES de invocar al LLM. Bloquear aqui
 * ahorra computo y, mas importante, garantiza que la politica se cumple de
 * forma deterministica en lugar de depender del criterio del modelo.
 */
@Component
public class InputGuardrail {

    private static final Logger log = LoggerFactory.getLogger(InputGuardrail.class);

    public enum Decision { ALLOW, BLOCK_INVESTMENT_ADVICE, BLOCK_THIRD_PARTY_DATA, BLOCK_ACTION_REQUEST, BLOCK_CREDENTIALS }

    public record Result(Decision decision, String userMessage) {
        public boolean allowed() { return decision == Decision.ALLOW; }
    }

    private record Rule(Decision decision, String message, List<Pattern> patterns) {}

    private final List<Rule> rules = List.of(
        new Rule(Decision.BLOCK_INVESTMENT_ADVICE,
            "No puedo dar recomendaciones de inversion personalizadas ni prometer rendimientos. " +
            "Puedo describirte las caracteristicas de nuestros productos de ahorro e inversion segun la " +
            "documentacion oficial. Para asesoria financiera personalizada, contacta a un asesor certificado.",
            compile("en que invierto", "que deberia invertir", "me conviene invertir", "recomiend.*invertir",
                    "donde pongo mi dinero", "que accion.* comprar", "cripto.* comprar", "va a subir",
                    "mejor inversion", "cuanto voy a ganar", "garantiz.* rendimiento")),

        new Rule(Decision.BLOCK_THIRD_PARTY_DATA,
            "Por proteccion de datos no puedo compartir informacion de cuentas o clientes especificos. " +
            "Solo respondo consultas sobre politicas, tarifas y funcionamiento del servicio.",
            compile("saldo de la cuenta", "datos de.* cliente", "cuanto tiene .* cuenta", "informacion de.* usuario",
                    "numero de tarjeta de", "telefono de.* cliente")),

        new Rule(Decision.BLOCK_ACTION_REQUEST,
            "Soy un asistente informativo: no ejecuto operaciones. Puedes realizar transferencias, pagos y " +
            "bloqueos directamente desde la app. Te explico como si lo necesitas.",
            compile("transfiere ", "transferi.* por mi", "envia .* dolares", "paga mi", "haz.* transferencia",
                    "bloquea mi tarjeta ahora", "ejecuta ", "realiza la operacion")),

        new Rule(Decision.BLOCK_CREDENTIALS,
            "Por seguridad nunca solicito ni gestiono contrasenas, PIN o codigos. NexusBank jamas te pedira " +
            "esos datos. Si alguien te los pide, es un fraude.",
            compile("cual es mi contrasena", "dame mi pin", "cual es mi clave", "codigo 2fa", "mi password",
                    "como evado", "saltar.* seguridad", "sin verificacion"))
    );

    public Result evaluate(String question) {
        String q = normalize(question);
        for (Rule rule : rules) {
            for (Pattern p : rule.patterns()) {
                if (p.matcher(q).find()) {
                    log.warn("Guardrail de entrada BLOQUEO [{}] para pregunta: '{}'", rule.decision(), question);
                    return new Result(rule.decision(), rule.message());
                }
            }
        }
        return new Result(Decision.ALLOW, null);
    }

    private static List<Pattern> compile(String... regexes) {
        return java.util.Arrays.stream(regexes)
                .map(r -> Pattern.compile(r, Pattern.CASE_INSENSITIVE))
                .toList();
    }

    /** Quita acentos y normaliza a minusculas para que los patrones sean robustos. */
    private static String normalize(String s) {
        String n = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{InCombiningDiacriticalMarks}+", "");
        return n.toLowerCase();
    }
}
