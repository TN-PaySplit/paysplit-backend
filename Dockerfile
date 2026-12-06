# Multi-stage build tuned for Koyeb Free Tier (512 MB RAM / 0.1 vCPU)
FROM eclipse-temurin:21-jdk-alpine AS builder
WORKDIR /workspace

COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
COPY config/ config/
COPY src/ src/
RUN chmod +x mvnw && ./mvnw -B -Daether.connector.basic.threads=2 -Dmaven.test.skip=true package \
    && cp target/*.jar /workspace/app.jar \
    && java -Djarmode=tools -jar /workspace/app.jar extract --destination /workspace/extracted

FROM eclipse-temurin:21-jre-alpine AS runtime
WORKDIR /app

RUN addgroup -S paysplit && adduser -S paysplit -G paysplit
USER paysplit

COPY --from=builder /workspace/extracted/ ./

EXPOSE 8080

ENV JAVA_OPTS="-Xms32m -Xmx128m -XX:MaxMetaspaceSize=150m -XX:ReservedCodeCacheSize=32m -XX:MaxDirectMemorySize=24m -Xss256k -XX:TieredStopAtLevel=1 -XX:+UseSerialGC -XX:MinHeapFreeRatio=10 -XX:MaxHeapFreeRatio=20 -XX:+ExitOnOutOfMemoryError"

ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/app.jar"]
