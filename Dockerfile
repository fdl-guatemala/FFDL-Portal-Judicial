# ---- Build ----
FROM maven:3-eclipse-temurin-25 AS build
WORKDIR /build
COPY backend/pom.xml backend/pom.xml
RUN mvn -f backend/pom.xml -B dependency:go-offline
COPY backend/src backend/src
COPY database database
RUN mvn -f backend/pom.xml -B -DskipTests package

# ---- Runtime ----
FROM eclipse-temurin:25-jre
WORKDIR /app
RUN useradd --system --uid 10001 --no-create-home appuser \
 && mkdir -p /data/uploads/documentos \
 && chown -R appuser /data/uploads
COPY --from=build /build/backend/target/*.jar app.jar
USER appuser
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]