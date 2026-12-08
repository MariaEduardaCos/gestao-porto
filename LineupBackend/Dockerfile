FROM maven:3-eclipse-temurin-25 AS build
WORKDIR /src
COPY pom.xml ./
COPY src ./src
RUN mvn -B -DskipTests package

FROM eclipse-temurin:25-jre
WORKDIR /app
COPY --from=build /src/target/LineupBackend-1.0-SNAPSHOT.jar /app/lineup.jar
RUN mkdir -p /app/logs
EXPOSE 8080
ENTRYPOINT ["java", "-Xms64m", "-Xmx384m", "-XX:+UseSerialGC", "-jar", "/app/lineup.jar"]
