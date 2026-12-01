FROM node:26-alpine AS client

WORKDIR /app/client

COPY client/package.json client/package-lock.json ./

RUN npm ci

COPY client ./

RUN npm run build

FROM eclipse-temurin:25-jdk AS build

WORKDIR /app

COPY gradlew settings.gradle build.gradle ./
COPY gradle ./gradle

RUN ./gradlew --no-daemon dependencies > /dev/null

COPY src ./src
COPY --from=client /app/client/dist ./client/dist

RUN ./gradlew --no-daemon bootJar \
	&& cp build/libs/*.jar app.jar \
	&& java -Djarmode=tools -jar app.jar extract --layers --destination extracted

FROM eclipse-temurin:25-jre

WORKDIR /app

RUN useradd --system --no-create-home app

COPY --from=build /app/extracted/dependencies/ ./
COPY --from=build /app/extracted/spring-boot-loader/ ./
COPY --from=build /app/extracted/snapshot-dependencies/ ./
COPY --from=build /app/extracted/application/ ./

USER app

EXPOSE 8080

ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "app.jar"]
