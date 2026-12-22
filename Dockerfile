FROM node:22-alpine AS frontend-build
WORKDIR /workspace/frontend
COPY frontend/package*.json ./
RUN npm ci
COPY frontend/ ./
RUN npm run build

FROM maven:3.9-eclipse-temurin-21 AS backend-build
WORKDIR /workspace
COPY commerce-api/ ./commerce-api/
COPY --from=frontend-build /workspace/frontend/dist/frontend/browser/ ./commerce-api/src/main/resources/static/
WORKDIR /workspace/commerce-api
RUN chmod +x ./mvnw && ./mvnw -DskipTests package

FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=backend-build /workspace/commerce-api/target/commerce-api-0.0.1-SNAPSHOT.jar ./app.jar
COPY docker-entrypoint.sh ./docker-entrypoint.sh
EXPOSE 8080
ENTRYPOINT ["sh", "/app/docker-entrypoint.sh"]
CMD ["sh", "-c", "exec java -Dserver.port=${PORT:-8080} -jar /app/app.jar"]
