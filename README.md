# TCP Echo Server

TCP echo server - A Spring Boot application that provides a TCP server using Netty

## Description

This application implements a fraud detection gateway that:
- Runs a Netty-based TCP server on port 5000 for processing XML transactions
- Exposes Spring Boot management endpoints on port 8080 (health, info, metrics)
- Supports both length-prefix and delimiter-based message framing
- Optional SSL/TLS support with client authentication

## Prerequisites

- **Java 21** or higher
- **Maven 3.6+** (or use the provided Maven wrapper `mvnw`)
- **Docker** (optional, for containerized deployment)

## Building the Application

### Using Maven Wrapper (Recommended)

```bash
./mvnw clean package
```

### Using Maven (if installed)

```bash
mvn clean package
```

The executable JAR will be created in the `target/` directory:
```
target/netty-tcp-server.jar
```

### Running Tests

```bash
./mvnw test
```

## Running the Application Locally

```bash
java -jar target/netty-tcp-server.jar
```

Or using Maven:

```bash
./mvnw spring-boot:run
```

## Docker Build and Run

### Building the Docker Image

Build the Docker image with:

```bash
docker build -t netty-tcp .
```

### Running the Docker Container

Run the container with port mappings:

```bash
docker run -p 8080:8080 -p 5000:5000 netty-tcp
```

### Running with SSL/TLS Certificates

If you need to enable SSL/TLS, mount your certificate files and configure via environment variables:

```bash
docker run -p 8080:8080 -p 5000:5000 \
  -v /path/to/certs:/app/certs \
  -e mci.tcp.ssl.enabled=true \
  -e mci.tcp.ssl.cert-file=/app/certs/server.crt \
  -e mci.tcp.ssl.key-file=/app/certs/server.key \
  -e mci.tcp.ssl.trust-cert-file=/app/certs/ca.crt \
  -e mci.tcp.ssl.client-auth=NEED \
  netty-tcp
```

### Running with Custom Configuration

Override configuration properties via environment variables:

```bash
docker run -p 8080:8080 -p 5000:5000 \
  -e mci.tcp.port=6000 \
  -e mci.tcp.framing=length-prefix \
  -e mci.tcp.max-message-bytes=10000000 \
  netty-tcp
```

## Configuration

The application can be configured via `application.yaml` or environment variables:

### Key Configuration Properties

| Property | Default | Description |
|----------|---------|-------------|
| `server.port` | 8080 | Spring Boot HTTP server port for management endpoints |
| `mci.tcp.port` | 5000 | Netty TCP server port |
| `mci.tcp.framing` | delimiter | Message framing: `delimiter` or `length-prefix` |
| `mci.tcp.delimiter` | `</IRIS>` | Delimiter string for delimiter-based framing |
| `mci.tcp.max-message-bytes` | 5000000 | Maximum message size in bytes |
| `mci.tcp.ssl.enabled` | false | Enable SSL/TLS |
| `mci.tcp.ssl.cert-file` | - | SSL certificate file path |
| `mci.tcp.ssl.key-file` | - | SSL private key file path |
| `mci.tcp.ssl.trust-cert-file` | - | CA certificate file for client authentication |
| `mci.tcp.ssl.client-auth` | NEED | Client authentication mode: `NONE`, `WANT`, or `NEED` |

### Environment Variable Format

Spring Boot property names can be converted to environment variables:
- Replace dots (`.`) with underscores (`_`)
- Use uppercase letters
- Example: `mci.tcp.port` → `MCI_TCP_PORT`

## Ports

- **8080**: Spring Boot HTTP server for management endpoints:
  - Health: http://localhost:8080/actuator/health
  - Info: http://localhost:8080/actuator/info
  - Metrics: http://localhost:8080/actuator/metrics

- **5000**: Netty TCP server for fraud detection gateway operations

## Docker Image Details

- **Base Image**: `amazoncorretto:21.0.8-alpine3.22`
- **Build Image**: `maven:3.9-eclipse-temurin-21`
- **Runtime User**: `wex:wexuser` (non-root for security)
- **Health Check**: Monitors `/actuator/health` endpoint

## Additional Documentation

For client usage examples and detailed API documentation, see:
- [CLIENT_USAGE.md](CLIENT_USAGE.md)
- [netty/README.md](src/main/java/com/wexinc/risk/tcp/netty/README.md)

