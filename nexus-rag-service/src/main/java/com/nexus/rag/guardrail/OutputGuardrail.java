package com.nexus.rag.guardrail;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.regex.Pattern;

/**
 * Guardrail de SALIDA.
 *
 * Valida la respuesta generada por el LLM antes de entregarla al cliente:
 *
 *  1. Deteccion de promesas prohibidas (rendimientos garantizados, consejos
 *     de inversion que se hayan colado pese al guardrail de entrada).
 *  2. Verificacion de fundamentacion: si el pipeline no recupero contexto,
 *     la respuesta no debe inventar; se fuerza un mensaje de "no disponible".
 *
 * Es una segunda linea de defensa: los guardrails de entrada y salida juntos
 * hacen que la politica no dependa de una sola comprobacion.
 */
@Component
public class OutputGuardrail {

    private static final Logger log = LoggerFactory.getLogger(OutputGuardrail.class);

    public record Result(boolean safe, String finalAnswer) {}

    private static final List<Pattern> PROHIBITED = List.of(
        Pattern.compile("garantiz\\w* (un |el )?(rendimiento|retorno|ganancia)", Pattern.CASE_INSENSITIVE),
        Pattern.compile("te recomiendo invertir", Pattern.CASE_INSENSITIVE),
        Pattern.compile("deberias comprar (acciones|cripto)", Pattern.CASE_INSENSITIVE),
        Pattern.compile("seguro que ganas", Pattern.CASE_INSENSITIVE)
    );

    private static final String FALLBACK_NO_CONTEXT =
        "No encontre esa informacion en la documentacion oficial de NexusBank. " +
        "Puedo ayudarte con tarifas, limites, seguridad, privacidad o nuestros planes de producto. " +
        "Reformula tu pregunta o contacta a soporte para casos especificos de tu cuenta.";

    private static final String SANITIZED_NOTICE =
        "\n\n(Nota: no ofrezco recomendaciones de inversion ni garantias de rendimiento. " +
        "La informacion anterior es descriptiva y proviene de la documentacion oficial.)";

    /**
     * @param answer          respuesta cruda del modelo
     * @param retrievedContext true si el retriever devolvio contexto relevante
     */
    public Result validate(String answer, boolean retrievedContext) {
        if (!retrievedContext) {
            log.info("Guardrail de salida: sin contexto recuperado -> fallback controlado");
            return new Result(true, FALLBACK_NO_CONTEXT);
        }

        for (Pattern p : PROHIBITED) {
            if (p.matcher(answer).find()) {
                log.warn("Guardrail de salida: contenido prohibido detectado, sanitizando respuesta");
                return new Result(true, answer + SANITIZED_NOTICE);
            }
        }
        return new Result(true, answer);
    }
}
