# syntax=docker/dockerfile:1

FROM eclipse-temurin:21-jdk-alpine AS build

WORKDIR /workspace

# Copy Maven wrapper and build descriptor first for dependency layer caching
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./

RUN sed -i 's/\r$//' mvnw .mvn/wrapper/maven-wrapper.properties \
    && chmod +x mvnw \
    && ./mvnw -B dependency:resolve dependency:resolve-plugins

COPY src ./src

RUN ./mvnw -B -DskipTests package \
    && cp /workspace/target/bondx-backend-*.jar /workspace/app.jar

FROM eclipse-temurin:21-jre-alpine AS runtime

RUN addgroup -S bondx && adduser -S bondx -G bondx

WORKDIR /app

COPY --from=build /workspace/app.jar /app/app.jar
RUN chown -R bondx:bondx /app

USER bondx

EXPOSE 8080

ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75.0", "-jar", "/app/app.jar"]
