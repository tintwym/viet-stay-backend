FROM eclipse-temurin:21-jdk AS build
WORKDIR /app
COPY . .
RUN chmod +x mvnw && ./mvnw clean package -DskipTests

FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /app/target/backend-0.0.1-SNAPSHOT.jar app.jar
EXPOSE 10000
# Free Render instances are memory-capped; keep the JVM inside the container limit.
CMD ["sh", "-c", "java -XX:MaxRAMPercentage=75.0 -XX:+UseContainerSupport -Dserver.port=${PORT:-10000} -jar app.jar"]
