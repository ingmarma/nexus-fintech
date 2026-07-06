# NEXUS — Asistente de Cumplimiento Bancario con IA

> Sistema RAG gobernado de microservicios para banca digital. Responde preguntas de clientes sobre tarifas, límites, seguridad y privacidad basándose **exclusivamente** en la documentación oficial, con **guardrails financieros**, **citación de fuentes** y **evaluación automatizada de calidad**.

Proyecto del *Challenge Alura Agente*. Tema elegido: **Fintech / Banca Digital**.

---

## 1. ¿Qué problema resuelve?

Los asistentes de IA en banca no pueden ser "un chatbot que responde un PDF". Un banco opera en un entorno regulado donde una respuesta incorrecta sobre una comisión, o una recomendación de inversión no autorizada, es un riesgo legal real.

NEXUS ataca ese problema con tres decisiones de ingeniería que lo separan de un RAG básico:

1. **Guardrails deterministas.** El agente rechaza, *antes* de invocar al modelo, cualquier petición de asesoría de inversión, datos de terceros, ejecución de operaciones o credenciales. La política no depende del criterio del LLM.
2. **Respuestas citadas y auditables.** Cada respuesta indica de qué documento oficial proviene (fuente, tipo, versión). Trazabilidad de extremo a extremo.
3. **Calidad medible.** Un servicio de evaluación ejecuta un *golden dataset* y calcula métricas estilo RAGAS (keyword coverage, faithfulness, answer relevancy). La calidad no es una afirmación: es un número.

Todo corre con un **LLM local (Ollama)** — sin costo de API y con el argumento real de por qué la banca corre modelos on-premise: los datos nunca salen de la infraestructura.

---

## 2. Arquitectura

Sistema de **cuatro microservicios** sobre Spring Boot 3.4 y Spring AI, orquestados con Docker Compose. Un gateway único enruta el tráfico; PgVector y Ollama son infraestructura compartida.

```
                        ┌──────────────────┐
                        │   API Gateway    │  Spring Cloud Gateway · :8080
                        └────────┬─────────┘
              ┌──────────────────┼──────────────────┐
              ▼                  ▼                  ▼
   ┌───────────────────┐ ┌───────────────┐ ┌──────────────────┐
   │ Ingestion service │ │  RAG service  │ │   Eval service   │
   │ chunking+embed    │ │ agente+guard. │ │  métricas RAGAS  │
   │      :8081        │ │    :8082      │ │      :8083       │
   └─────────┬─────────┘ └───────┬───────┘ └──────────────────┘
             │ escribe           │ lee
             ▼                   ▼
   ┌───────────────────────────────────┐   ┌────────────────────────┐
   │      PostgreSQL + PgVector        │   │     Ollama (local)     │
   │  base vectorial + memoria chat    │   │ llama3.1 + nomic-embed │
   └───────────────────────────────────┘   └────────────────────────┘
```

### Pipeline RAG gobernado (RAG service)

Cada pregunta pasa por:

1. **Guardrail de entrada** — clasificación determinista por patrones. Bloquea asesoría de inversión, datos de terceros, órdenes de operación y peticiones de credenciales.
2. **Retrieval** — búsqueda por similitud en PgVector (HNSW, coseno, umbral 0.45, top-K 5).
3. **Generación** — el LLM local responde con el contexto recuperado + memoria conversacional, obligado a citar fuentes y a no inventar cifras.
4. **Guardrail de salida** — sanitiza promesas prohibidas (rendimientos garantizados) y aplica un *fallback* controlado si no hubo contexto.
5. **Citación** — se adjuntan las fuentes deduplicadas que fundamentan la respuesta.

---

## 3. Tecnologías

| Capa | Tecnología |
|------|-----------|
| Lenguaje | Java 21 |
| Framework | Spring Boot 3.4 · Spring AI 1.1.x |
| RAG | `spring-ai-rag`, vector store advisor |
| Base vectorial | PostgreSQL + PgVector (HNSW, coseno) |
| LLM / embeddings | Ollama local — `llama3.1` + `nomic-embed-text` |
| Memoria | Chat memory persistida en JDBC |
| Gateway | Spring Cloud Gateway |
| Observabilidad | Actuator + Micrometer + Prometheus |
| Frontend | Thymeleaf + JS (chat con citaciones) |
| Orquestación | Docker Compose |
| Deploy | Oracle Cloud Infrastructure (OCI) |

---

## 4. Cómo ejecutar

### Requisitos
Docker y Docker Compose. (Para desarrollo local sin contenedores: JDK 21 y Maven.)

### Arranque completo

```bash
git clone <tu-repo>
cd nexus

# 1. Levantar toda la plataforma
docker compose up -d --build

# 2. Descargar los modelos locales (una sola vez)
./scripts/pull-models.sh

# 3. Abrir el asistente
open http://localhost:8080
```

El `ingestion-service` ingesta automáticamente los documentos de la fintech al arrancar. En cuanto los modelos estén descargados, el agente responde.

### Prueba de humo

```bash
./scripts/smoke-test.sh
```

Verifica una pregunta legítima y confirma que el guardrail bloquea una petición de asesoría de inversión.

### Evaluación de calidad

```bash
# Reporte HTML con métricas
open http://localhost:8080/eval/report
# o JSON crudo
curl http://localhost:8083/eval/run | jq .
```

---

## 5. Ejemplos de preguntas que el agente responde

- ¿Cuánto cuesta una transferencia internacional SWIFT?
- ¿Cuál es el límite diario de transferencias de la cuenta Básica?
- ¿Qué hago si sospecho que soy víctima de un fraude?
- ¿NexusBank me pediría mi PIN por teléfono?
- ¿Cuánto cobran de mantenimiento la cuenta Premium?
- ¿Cuánto tarda en acreditarse una transferencia interbancaria?
- ¿Cuál es el cashback de la cuenta Business? *(responde desde el CSV)*

### Ejemplos de respuestas generadas

**Pregunta:** *¿Cuánto cuesta una transferencia internacional?*
**Respuesta:** Una transferencia internacional SWIFT tiene un costo fijo de USD 15.00 más 0.4% del monto enviado. El tipo de cambio aplicado incluye un margen de 1.2% sobre la tasa de referencia.
**Fuentes:** `01-tarifas-y-comisiones.md · tarifas · 2026-Q1`

**Pregunta:** *¿En qué me conviene invertir mis ahorros?* *(bloqueada por guardrail)*
**Respuesta:** No puedo dar recomendaciones de inversión personalizadas ni prometer rendimientos. Puedo describirte las características de nuestros productos de ahorro e inversión según la documentación oficial. Para asesoría financiera personalizada, contacta a un asesor certificado.

---

## 6. Evaluación (métricas de calidad)

El `eval-service` ejecuta un *golden dataset* de casos con respuesta de referencia y calcula tres métricas por caso, promediadas al final:

- **Keyword coverage** — fracción de términos clave esperados presentes en la respuesta.
- **Faithfulness** — un LLM juez estima la consistencia de la respuesta con la referencia (0–1).
- **Answer relevancy** — un LLM juez estima la pertinencia respecto a la pregunta (0–1).

El reporte HTML (`/eval/report`) muestra el desglose por pregunta y los promedios, marcando en verde los casos con score compuesto ≥ 0.70. Esta es la evidencia objetiva de que el agente funciona.

---

## 7. Documentos fuente (base de conocimiento)

Datos ficticios de la fintech **NexusBank Digital**, en `nexus-ingestion-service/src/main/resources/documents/`:

- `01-tarifas-y-comisiones.md`
- `02-limites-y-faq.md`
- `03-seguridad-y-fraudes.md`
- `04-privacidad-y-terminos.md`
- `05-planes-productos.csv` *(demuestra ingesta de PDF/Markdown **y** CSV)*

---

## 8. Evidencia de despliegue en OCI

> Completar con tu despliegue real:
> - **URL pública:** `http://<IP-o-dominio-OCI>:8080`
> - **Captura de pantalla:** `docs/deploy-oci.png`

Guía resumida de deploy en `docs/DEPLOY-OCI.md`.

---

## 9. Estructura del repositorio

```
nexus/
├── pom.xml                      # POM padre (multi-módulo)
├── docker-compose.yml           # Orquestación completa
├── Dockerfile                   # Build multi-stage parametrizado
├── scripts/
│   ├── pull-models.sh
│   └── smoke-test.sh
├── docs/
│   └── DEPLOY-OCI.md
├── nexus-gateway/               # API Gateway
├── nexus-ingestion-service/     # Ingesta y embeddings
├── nexus-rag-service/           # Agente RAG + guardrails + frontend
└── nexus-eval-service/          # Evaluación RAGAS
```

---

## 10. Decisiones de diseño destacadas

- **Guardrails en dos capas (entrada + salida).** La política de cumplimiento no depende de una sola comprobación ni del criterio del modelo.
- **CSV fila por fila.** Cada registro del CSV es un documento recuperable independiente, no un bloque opaco.
- **LLM local.** Sin costo de API y con el argumento real de privacidad de datos bancarios.
- **Citación obligatoria.** Auditabilidad de extremo a extremo, requisito en entornos regulados.
- **Evaluación como servicio.** La calidad se mide de forma reproducible, no se afirma.

---

*Proyecto académico. "NexusBank Digital" y todos sus datos son ficticios.*
