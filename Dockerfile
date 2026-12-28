# syntax=docker/dockerfile:1
FROM eclipse-temurin:21-jdk-alpine AS build
ARG MODULE
WORKDIR /workspace
COPY . .
# Tests need Docker and run in CI before the image is built.
RUN --mount=type=cache,target=/root/.m2 ./mvnw -B -q -pl ${MODULE} -am package -DskipTests
RUN java -Djarmode=tools -jar ${MODULE}/target/${MODULE}-*.jar extract --layers --destination extracted \
    && mv extracted/application/${MODULE}-*.jar extracted/application/app.jar

FROM eclipse-temurin:21-jre-alpine
RUN addgroup -S app && adduser -S -G app app
WORKDIR /app
# Ordered from the least to the most frequently changed layer.
COPY --from=build /workspace/extracted/dependencies/ ./
COPY --from=build /workspace/extracted/spring-boot-loader/ ./
COPY --from=build /workspace/extracted/snapshot-dependencies/ ./
COPY --from=build /workspace/extracted/application/ ./
USER app
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "app.jar"]
