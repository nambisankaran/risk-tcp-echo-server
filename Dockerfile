# Multi-stage build for Spring Boot application

# Build stage
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /app

# Copy pom.xml and download dependencies (cache layer)
COPY pom.xml .
RUN mvn dependency:go-offline -B

# Copy source code and build application
COPY src ./src
RUN mvn clean package -B -DskipTests

# Runtime stage
FROM amazoncorretto:21.0.8-alpine3.22
WORKDIR /app

# Install wget for health checks
RUN apk add --no-cache wget

# Create non-root user for security
RUN addgroup -S wexuser && adduser -S wex -G wexuser

# Copy the built JAR from build stage
COPY --from=build /app/target/netty-tcp-server.jar  app.jar

# Change ownership to wex user
RUN chown wex:wexuser app.jar

# Switch to non-root user
USER wex:wexuser

# Expose ports
# 8080 - Spring Boot HTTP server (admin/health endpoints)
# 5000 - Netty TCP server
EXPOSE 8080 5000

# Health check
HEALTHCHECK --interval=30s --timeout=3s --start-period=40s --retries=3 \
  CMD wget --quiet --tries=1 --spider http://localhost:8080/actuator/health || exit 1

# Run the application
ENTRYPOINT ["java", "-jar", "app.jar"]

