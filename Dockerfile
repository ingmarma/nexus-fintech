# Dockerfile multi-stage generico para los servicios NEXUS.
# Se construye pasando --build-arg SERVICE=<modulo>
# Ej: docker build --build-arg SERVICE=nexus-rag-service -t nexus/rag .

FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /workspace
COPY pom.xml .
COPY nexus-ingestion-service/pom.xml nexus-ingestion-service/
COPY nexus-rag-service/pom.xml nexus-rag-service/
COPY nexus-eval-service/pom.xml nexus-eval-service/
COPY nexus-gateway/pom.xml nexus-gateway/
# Descarga dependencias (capa cacheable)
RUN mvn -q -B dependency:go-offline || true
COPY . .
ARG SERVICE
RUN mvn -q -B -pl ${SERVICE} -am clean package -DskipTests

FROM eclipse-temurin:21-jre AS runtime
WORKDIR /app
ARG SERVICE
COPY --from=build /workspace/${SERVICE}/target/*.jar app.jar
EXPOSE 8080 8081 8082 8083
# Limites de memoria para instancias pequenas (free tier).
# MaxRAMPercentage=25 hace que la JVM use como maximo 1/4 de la RAM del contenedor.
# Con contenedores limitados via docker-compose (mem_limit), cada servicio
# queda acotado. SerialGC consume menos memoria que G1 en apps pequenas.
ENV JAVA_OPTS="-XX:MaxRAMPercentage=75.0 -XX:+UseSerialGC -Xss512k -XX:MaxMetaspaceSize=128m"
ENTRYPOINT ["sh", "-c", "java $JAVA_OPTS -jar app.jar"]
