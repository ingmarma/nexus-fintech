# Despliegue en Oracle Cloud Infrastructure (OCI)

Guía para desplegar NEXUS en una instancia de cómputo de OCI. El sistema completo (4 microservicios + PostgreSQL/PgVector + Ollama) corre con Docker Compose, por lo que basta una VM con Docker.

## 1. Crear la instancia de cómputo

1. En la consola de OCI: **Compute > Instances > Create instance**.
2. Imagen: **Canonical Ubuntu 24.04**.
3. Shape recomendado: **VM.Standard.E4.Flex** con al menos **4 OCPU y 24 GB de RAM**. Ollama con `llama3.1` necesita memoria; si usas un modelo más pequeño (ej. `llama3.2:3b`) puedes bajar los requisitos.
   - Alternativa gratis-tier: **VM.Standard.A1.Flex** (ARM Ampere, hasta 4 OCPU / 24 GB en Always Free). Usa modelos ligeros.
4. Añade tu clave SSH pública.

## 2. Abrir puertos

En la **Virtual Cloud Network > Security List**, agrega una regla de ingreso:
- Puerto **8080** (gateway / frontend), origen `0.0.0.0/0`.

En la instancia, abre el puerto también en el firewall del SO:

```bash
sudo iptables -I INPUT -p tcp --dport 8080 -j ACCEPT
sudo netfilter-persistent save
```

## 3. Instalar Docker

```bash
sudo apt update && sudo apt install -y docker.io docker-compose-plugin git
sudo usermod -aG docker $USER
newgrp docker
```

## 4. Clonar y levantar

```bash
git clone <tu-repo>
cd nexus
docker compose up -d --build
./scripts/pull-models.sh
```

La primera compilación y la descarga de modelos tardan varios minutos. Verifica el estado:

```bash
docker compose ps
docker compose logs -f rag
```

## 5. Verificar

Desde tu máquina local:

```bash
curl -X POST http://<IP-PUBLICA-OCI>:8080/api/v1/ask \
  -H 'Content-Type: application/json' \
  -d '{"question":"Cuanto cuesta una transferencia internacional?"}'
```

Abre en el navegador `http://<IP-PUBLICA-OCI>:8080` para el chat.

## 6. Evidencia para el Challenge

- Toma una captura de la app respondiendo en el navegador y guárdala como `docs/deploy-oci.png`.
- Anota la URL pública en el README (sección 8).

## Notas de producción (fuera del alcance del Challenge)

- Poner el gateway detrás de HTTPS con un reverse proxy (Caddy/Nginx) y dominio.
- Externalizar credenciales con OCI Vault en lugar de variables en claro.
- Healthchecks y reinicio automático ya están definidos para Postgres; se pueden extender al resto.
