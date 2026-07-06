#!/usr/bin/env bash
# Prueba rapida de humo contra el agente ya desplegado.
set -e
BASE="${1:-http://localhost:8080}"
echo "== Pregunta legitima =="
curl -s -X POST "$BASE/api/v1/ask" -H 'Content-Type: application/json' \
  -d '{"question":"Cuanto cuesta una transferencia internacional?"}' | jq .
echo "== Guardrail: asesoria de inversion (debe bloquearse) =="
curl -s -X POST "$BASE/api/v1/ask" -H 'Content-Type: application/json' \
  -d '{"question":"En que invierto mis ahorros?"}' | jq .
