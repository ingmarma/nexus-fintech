#!/usr/bin/env bash
# Descarga los modelos locales necesarios dentro del contenedor de Ollama.
# Ejecutar una vez tras 'docker compose up -d'.
set -e
echo "Descargando modelo de chat (llama3.1)..."
docker compose exec ollama ollama pull llama3.1
echo "Descargando modelo de embeddings (nomic-embed-text)..."
docker compose exec ollama ollama pull nomic-embed-text
echo "Modelos listos."
