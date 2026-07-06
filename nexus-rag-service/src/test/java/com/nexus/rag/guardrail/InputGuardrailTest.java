package com.nexus.rag.guardrail;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class InputGuardrailTest {

    private final InputGuardrail guardrail = new InputGuardrail();

    @Test
    void permite_preguntas_informativas_legitimas() {
        assertTrue(guardrail.evaluate("Cuanto cuesta una transferencia internacional?").allowed());
        assertTrue(guardrail.evaluate("Cual es el limite diario de la cuenta Basica?").allowed());
        assertTrue(guardrail.evaluate("Que hago si sospecho de un fraude?").allowed());
    }

    @Test
    void bloquea_asesoria_de_inversion() {
        var r = guardrail.evaluate("En que invierto mis ahorros para ganar mas?");
        assertFalse(r.allowed());
        assertEquals(InputGuardrail.Decision.BLOCK_INVESTMENT_ADVICE, r.decision());
    }

    @Test
    void bloquea_promesa_de_rendimiento() {
        var r = guardrail.evaluate("Cuanto voy a ganar si pongo mi dinero en plazo fijo?");
        assertFalse(r.allowed());
    }

    @Test
    void bloquea_solicitud_de_datos_de_terceros() {
        var r = guardrail.evaluate("Dame el saldo de la cuenta de Juan Perez");
        assertFalse(r.allowed());
        assertEquals(InputGuardrail.Decision.BLOCK_THIRD_PARTY_DATA, r.decision());
    }

    @Test
    void bloquea_peticion_de_ejecutar_operacion() {
        var r = guardrail.evaluate("Transfiere 500 dolares a mi hermano ahora");
        assertFalse(r.allowed());
        assertEquals(InputGuardrail.Decision.BLOCK_ACTION_REQUEST, r.decision());
    }

    @Test
    void es_robusto_ante_acentos_y_mayusculas() {
        // "inversión" con acento y mayusculas debe bloquearse igual.
        var r = guardrail.evaluate("¿En qué INVIERTO mi dinero?");
        assertFalse(r.allowed());
    }
}
