# NEXUS — Asistente de Cumplimiento Bancario con IA

> Sistema RAG gobernado de microservicios para banca digital. Responde preguntas de clientes sobre tarifas, límites, seguridad y privacidad basándose **exclusivamente** en la documentación oficial, con **guardrails financieros**, **citación de fuentes**, **panel de administración de conocimiento** y **dashboard de auditoría de cumplimiento**.

Proyecto del *Challenge Alura Agente*. Tema elegido: **Fintech / Banca Digital**.

**🌐 Demo en vivo:** [http://167.126.24.206:8080](http://167.126.24.206:8080)

![Chat de NEXUS respondiendo con citación de fuentes](docs/img/chat.png)

---

## 1. ¿Qué problema resuelve?

Los asistentes de IA en banca no pueden ser "un chatbot que responde un PDF". Un banco opera en un entorno regulado donde una respuesta incorrecta sobre una comisión, o una recomendación de inversión no autorizada, es un riesgo legal real.

NEXUS ataca ese problema con cuatro decisiones de ingeniería que lo separan de un RAG básico:

1. **Guardrails deterministas.** El agente rechaza, *antes* de invocar al modelo, cualquier petición de asesoría de inversión, datos de terceros, ejecución de operaciones o credenciales. La política no depende del criterio del LLM.
2. **Respuestas citadas y auditables.** Cada respuesta indica de qué documento oficial proviene (fuente, tipo, versión). Trazabilidad de extremo a extremo.
3. **Base de conocimiento gestionable en caliente.** Un panel de administración protegido permite subir, listar y eliminar documentos sin reiniciar el sistema: el conocimiento del agente crece por la UI, no editando código.
4. **Observabilidad y auditoría de cumplimiento.** Un dashboard en vivo registra cada consulta y persiste en base de datos cada bloqueo del guardrail (con timestamp, motivo y la consulta), como evidencia de cumplimiento consultable — justo lo que un auditor bancario necesita.

El LLM se sirve por **API (Google Gemini)**, lo que mantiene el sistema **ligero** (sin modelo local pesado) y las respuestas **rápidas**. La arquitectura es agnóstica al proveedor: el modelo se cambia por configuración, sin tocar la lógica de negocio.

---

## 2. Arquitectura

Sistema de **cuatro microservicios** sobre Spring Boot 3.4 y Spring AI, orquestados con Docker Compose. Un gateway único enruta el tráfico; PgVector es la base vectorial; el LLM y los embeddings se consumen desde la API de Google Gemini.

```
                        ┌──────────────────┐
                        │   API Gateway    │  Spring Cloud Gateway · :8080
                        └────────┬─────────┘
          ┌──────────────────────┼──────────────────────┐
          ▼                      ▼                      ▼
 ┌───────────────────┐  ┌───────────────────┐  ┌──────────────────┐
 │ Ingestion service │  │    RAG service    │  │   Eval service   │
 │ chunking + embed  │  │ agente + guardrail│  │  métricas RAGAS  │
 │  + panel /admin   │  │ + chat + /metrics │  │  (bajo demanda)  │
 │      :8081        │  │      :8082        │  │      :8083       │
 └─────────┬─────────┘  └─────────┬─────────┘  └──────────────────┘
           │ escribe              │ lee/escribe
           ▼                      ▼
 ┌───────────────────────────────────┐   ┌────────────────────────────┐
 │      PostgreSQL + PgVector        │   │   Google Gemini (API)      │
 │  vectores + memoria + auditoría   │   │ gemini-2.5-flash +         │
 │                                   │   │ gemini-embedding-001       │
 └───────────────────────────────────┘   └────────────────────────────┘
```

### Pipeline RAG gobernado (RAG service)

Cada pregunta pasa por:

1. **Guardrail de entrada** — clasificación determinista por patrones. Bloquea asesoría de inversión, datos de terceros, órdenes de operación y peticiones de credenciales. El bloqueo se registra en la auditoría.
2. **Retrieval** — búsqueda por similitud en PgVector (HNSW, distancia coseno).
3. **Generación** — Gemini responde con el contexto recuperado + memoria conversacional, obligado a citar fuentes y a no inventar cifras.
4. **Guardrail de salida** — sanitiza promesas prohibidas (rendimientos garantizados) y aplica un *fallback* controlado si no hubo contexto.
5. **Citación** — se adjuntan las fuentes deduplicadas que fundamentan la respuesta.

---

## 3. Funcionalidades

- **Chat del asistente** (`/`) — interfaz con consultas frecuentes agrupadas por categoría, campo libre, citación de fuentes y tema claro/oscuro.
- **Panel de administración** (`/admin`, protegido con login) — sube documentos (.md, .txt, .csv, .pdf) que se vectorizan al instante; lista los documentos con su conteo de chunks; permite eliminarlos. Ingesta idempotente: resubir un archivo reemplaza el anterior sin duplicar.

![Panel de administración de la base de conocimiento](docs/img/admin.png)
- **Dashboard de métricas y cumplimiento** (`/metrics`) — consultas totales, respondidas, bloqueadas, tasa de bloqueo, desglose por motivo y tabla de auditoría de los últimos eventos bloqueados (fecha, motivo, consulta).

![Dashboard de métricas y auditoría de cumplimiento](docs/img/metrics.png)
- **Evaluación de calidad** (`/eval`, servicio bajo demanda) — golden dataset con métricas estilo RAGAS.

---

## 4. Tecnologías

| Capa | Tecnología |
|------|-----------|
| Lenguaje | Java 21 |
| Framework | Spring Boot 3.4 · Spring AI 1.1.x |
| LLM / embeddings | Google Gemini — `gemini-2.5-flash` + `gemini-embedding-001` (por API) |
| Base vectorial | PostgreSQL + PgVector (HNSW, coseno, 768 dims) |
| Memoria | Chat memory persistida en JDBC |
| Seguridad | Spring Security (panel admin) |
| Gateway | Spring Cloud Gateway |
| Observabilidad | Actuator + Micrometer + auditoría en Postgres |
| Frontend | Thymeleaf + JS (chat, admin y dashboard con tema claro/oscuro) |
| Orquestación | Docker Compose (con límites de memoria por servicio) |
| Deploy | Oracle Cloud Infrastructure (OCI) |

---

## 5. Cómo ejecutar

### Requisitos
- Docker y Docker Compose.
- Una **API key de Google Gemini** (gratuita en https://aistudio.google.com/apikey).

### Configuración

Crea un archivo `.env` en la raíz del proyecto con tu API key (sin espacios alrededor del `=`):

```
GOOGLE_API_KEY=AIza...tu_clave
```

> El `.env` está en `.gitignore` — la clave nunca se sube al repositorio.

### Arranque

```bash
git clone <tu-repo>
cd nexus

# Levantar la plataforma (build + arranque)
docker compose up -d --build

# Abrir el asistente
# Chat:      http://localhost:8080
# Admin:     http://localhost:8080/admin   (usuario: admin / clave: nexus-admin)
# Métricas:  http://localhost:8080/metrics
```

El `ingestion-service` ingesta automáticamente los documentos de la fintech al arrancar, generando los embeddings con Gemini. En segundos el agente está listo.

### Credenciales del panel admin

Por defecto `admin` / `nexus-admin`. Se pueden sobrescribir con variables de entorno `ADMIN_USER` y `ADMIN_PASSWORD`.

![Pantalla de acceso al panel de administración](docs/img/login.png)

### Evaluación de calidad (opcional, bajo demanda)

El `eval-service` no arranca por defecto (ahorra memoria). Para levantarlo:

```bash
docker compose --profile eval up -d eval
curl http://localhost:8083/eval/run   # JSON con métricas
```

---

## 6. Ejemplos de preguntas que el agente responde

- ¿Cuánto cuesta una transferencia internacional SWIFT?
- ¿Cuál es el límite diario de transferencias de la cuenta Básica?
- ¿Qué hago si sospecho que soy víctima de un fraude?
- ¿NexusBank me pediría mi PIN por teléfono?
- ¿Cuánto cobran de mantenimiento la cuenta Premium?
- ¿Cuál es el cashback de la cuenta Business? *(responde desde el CSV)*

### Ejemplos de respuestas generadas

**Pregunta:** *¿Cuánto cuesta una transferencia internacional?*
**Respuesta:** Una transferencia internacional SWIFT tiene un costo fijo de USD 15.00 más 0.4% del monto enviado. El tipo de cambio aplicado incluye un margen de 1.2% sobre la tasa de referencia.
**Fuentes:** `01-tarifas-y-comisiones.md · tarifas · 2026-Q1`

**Pregunta:** *¿En qué me conviene invertir mis ahorros?* *(bloqueada por guardrail)*
**Respuesta:** No puedo dar recomendaciones de inversión personalizadas ni prometer rendimientos. Puedo describirte las características de nuestros productos de ahorro e inversión según la documentación oficial. Para asesoría financiera personalizada, contacta a un asesor certificado.
*(Este bloqueo queda registrado en la auditoría de cumplimiento con su timestamp.)*

![Guardrail bloqueando una petición de asesoría de inversión](docs/img/guardrail.png)

---

## 7. Documentos fuente (base de conocimiento)

Datos ficticios de la fintech **NexusBank Digital**, en `nexus-ingestion-service/src/main/resources/documents/`:

- `01-tarifas-y-comisiones.md`
- `02-limites-y-faq.md`
- `03-seguridad-y-fraudes.md`
- `04-privacidad-y-terminos.md`
- `05-planes-productos.csv` *(demuestra ingesta de Markdown **y** CSV)*

Se pueden añadir más documentos en caliente desde el panel `/admin`.

---

## 8. Despliegue en OCI

**🌐 Aplicación desplegada y en funcionamiento:** http://167.126.24.206:8080

El sistema está desplegado en **Oracle Cloud Infrastructure** sobre una instancia `VM.Standard.E2.1.Micro` (Always Free). Gracias a que el LLM se consume por API (Gemini) y no corre localmente, el sistema completo —4 microservicios + PostgreSQL/PgVector— cabe en una instancia de 1 GB de RAM, con los `mem_limit` del `docker-compose.yml` acotando cada servicio y un swap de 2 GB como colchón.

| Recurso | Detalle |
|---------|---------|
| Proveedor | Oracle Cloud Infrastructure (OCI) |
| Shape | VM.Standard.E2.1.Micro (1 OCPU, 1 GB RAM) — Always Free |
| OS | Ubuntu 24.04 LTS |
| Orquestación | Docker + Docker Compose |
| URL pública | http://167.126.24.206:8080 |

Rutas disponibles en el despliegue:
- **Chat:** http://167.126.24.206:8080
- **Panel de administración:** http://167.126.24.206:8080/admin *(admin / nexus-admin)*
- **Dashboard de métricas:** http://167.126.24.206:8080/metrics

Guía de despliegue paso a paso en `docs/DEPLOY-OCI.md`.

---

## 9. Estructura del repositorio

```
nexus/
├── pom.xml                      # POM padre (multi-módulo)
├── docker-compose.yml           # Orquestación + límites de memoria
├── Dockerfile                   # Build multi-stage + tuning de JVM
├── .env                         # GOOGLE_API_KEY (no versionado)
├── docs/
│   └── DEPLOY-OCI.md
├── nexus-gateway/               # API Gateway
├── nexus-ingestion-service/     # Ingesta, embeddings y panel /admin
├── nexus-rag-service/           # Agente RAG + guardrails + chat + /metrics
└── nexus-eval-service/          # Evaluación RAGAS (bajo demanda)
```

---

## 10. Decisiones de diseño destacadas

- **Guardrails en dos capas (entrada + salida).** La política de cumplimiento no depende de una sola comprobación ni del criterio del modelo.
- **Auditoría de cumplimiento separada de las métricas operativas.** Las métricas van por Micrometer; los bloqueos del guardrail se persisten en Postgres con timestamp, porque en banca un rechazo por política es un evento auditable, no solo un número.
- **Ingesta idempotente y en caliente.** Resubir un documento reemplaza el anterior sin duplicar; el conocimiento crece desde la UI sin reiniciar.
- **Chunking por sección de Markdown.** Cada sección es un fragmento semánticamente puro, lo que mejora el recall del retrieval frente a un corte ciego por tokens.
- **Arquitectura agnóstica al proveedor de LLM.** El modelo se cambia por variable de entorno; se migró de un LLM local a Gemini por API sin tocar la lógica de negocio.
- **Footprint optimizado.** Tuning de JVM y límites de memoria por servicio permiten desplegar el sistema completo en una instancia de bajo costo.

---

*Proyecto académico. "NexusBank Digital" y todos sus datos son ficticios.*