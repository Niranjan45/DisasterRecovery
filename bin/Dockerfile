# ── Build stage ────────────────────────────────────────────────
FROM maven:3.9.6-eclipse-temurin-17 AS builder
WORKDIR /build
COPY pom.xml .
RUN mvn dependency:go-offline -q
COPY src ./src
RUN mvn clean package -DskipTests -q

# ── Runtime stage ──────────────────────────────────────────────
FROM eclipse-temurin:17-jre-jammy
WORKDIR /app

# Install pg_dump for database backup
RUN apt-get update && apt-get install -y --no-install-recommends \
    postgresql-client \
    openssl \
    curl \
    && rm -rf /var/lib/apt/lists/*

# Create backup directory
RUN mkdir -p /tmp/backups /app/logs

COPY --from=builder /build/target/disaster-recovery-system-*.jar app.jar

EXPOSE 8080

HEALTHCHECK --interval=30s --timeout=10s --start-period=30s --retries=3 \
  CMD curl -f http://localhost:8080/health || exit 1

ENTRYPOINT ["java", \
  "-Xms256m", "-Xmx512m", \
  "-Djava.security.egd=file:/dev/./urandom", \
  "-jar", "app.jar"]
