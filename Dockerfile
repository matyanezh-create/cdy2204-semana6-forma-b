FROM maven:3.9.9-eclipse-temurin-17 AS build
WORKDIR /src
COPY pom.xml .
COPY src src
RUN mvn -B -ntp package -DskipTests

FROM eclipse-temurin:17-jre-jammy
RUN useradd --uid 10001 --create-home tickets && mkdir -p /app/data && chown -R tickets:tickets /app
WORKDIR /app
COPY --from=build --chown=tickets:tickets /src/target/tickets-1.0.0.jar app.jar
USER tickets
ENTRYPOINT ["java","-XX:MaxRAMPercentage=70","-jar","app.jar"]

