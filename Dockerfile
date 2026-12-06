# ---------------------------------------------------------------------
#  MotorLab · Backend (Spring Boot 4 · Java 21)
#  Construir:  docker build -t motorlab-backend .
# ---------------------------------------------------------------------

# 1) Compilación: Maven descarga dependencias y genera el .jar
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /app

# Primero solo el pom: así Docker reutiliza la capa de dependencias
# mientras no cambie el pom.xml
COPY pom.xml .
RUN mvn -B -q dependency:go-offline

COPY src ./src
# Los tests necesitan una base de datos: se ejecutan fuera de la imagen
RUN mvn -B -q package -DskipTests

# 2) Ejecución: solo el JRE y el .jar
FROM eclipse-temurin:21-jre
WORKDIR /app

# Usuario sin privilegios
RUN useradd --system --uid 1001 motorlab
USER motorlab

COPY --from=build /app/target/motorlab-backend-*.jar app.jar

# Cloud Run envía la variable PORT (8080 por defecto)
ENV PORT=8080
EXPOSE 8080

# Ajusta la memoria de la JVM al límite del contenedor
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "/app/app.jar"]
