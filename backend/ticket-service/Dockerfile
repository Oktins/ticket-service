FROM eclipse-temurin:21-jdk AS build
WORKDIR /build
COPY . .
RUN --mount=type=cache,id=ticketflow-maven,target=/root/.m2,sharing=locked chmod +x mvnw && ./mvnw -B -pl ticket-service -am package -DskipTests

FROM eclipse-temurin:21-jre
RUN apt-get update \
    && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/* \
    && groupadd --system app \
    && useradd --system --gid app --create-home --uid 10001 app
WORKDIR /app
COPY --from=build /build/ticket-service/target/ticket-service.jar app.jar
USER app
EXPOSE 8081
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
