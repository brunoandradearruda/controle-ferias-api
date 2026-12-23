# ==============================================================================
# Stage 1: Build da aplicação Spring Boot (Java 25)
# ==============================================================================
FROM eclipse-temurin:25-jdk AS builder
WORKDIR /workspace

# Copia wrapper e POM primeiro para aproveitar cache de dependências
COPY .mvn .mvn
COPY mvnw pom.xml ./
RUN sed -i 's/\r$//' mvnw && chmod +x mvnw
RUN ./mvnw -B dependency:go-offline

# Copia código-fonte e gera o JAR executável
COPY src src
RUN ./mvnw -B clean package -DskipTests

# ==============================================================================
# Stage 2: Imagem de execução enxuta e segura (non-root)
# ==============================================================================
FROM eclipse-temurin:25-jre
WORKDIR /app

ENV TZ=America/Recife

RUN groupadd --system appgroup && useradd --system --gid appgroup appuser
COPY --from=builder /workspace/target/*.jar /app/app.jar
RUN chown -R appuser:appgroup /app

USER appuser

EXPOSE 8080

HEALTHCHECK --interval=30s --timeout=5s --start-period=45s --retries=3 \
  CMD curl -fsS http://localhost:8080/api/v1/health || exit 1

ENTRYPOINT ["java", "-XX:+UseContainerSupport", "-XX:MaxRAMPercentage=75.0", "-Djava.security.egd=file:/dev/./urandom", "-jar", "/app/app.jar"]
