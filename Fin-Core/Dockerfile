FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build
COPY backend/pom.xml backend/pom.xml
WORKDIR /build/backend
RUN mvn -B -q dependency:go-offline
COPY backend/src backend/src
RUN mvn -B -q -DskipTests package

FROM eclipse-temurin:21-jre-alpine
RUN apk add --no-cache curl && addgroup -S fincore && adduser -S -G fincore fincore
WORKDIR /app
COPY --from=build /build/backend/target/fincore-backend-*.jar /app/fincore.jar
RUN chown -R fincore:fincore /app
USER fincore
EXPOSE 8080
HEALTHCHECK --interval=10s --timeout=5s --start-period=60s --retries=5 CMD curl -fsS http://localhost:8080/actuator/health || exit 1
ENTRYPOINT ["java", "-jar", "/app/fincore.jar"]
