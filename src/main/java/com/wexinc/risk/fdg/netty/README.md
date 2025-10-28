# Netty TCP Server & Client

This package contains a Netty-based TCP server and client for the Fraud Detection Gateway.

## Components

### Server Components

- **NettyServer** - Main server component that starts the TCP server on application startup
- **TcpServerHandler** - Handles incoming client connections and processes messages
- **XmlProcessorService** - Processes XML messages and generates responses

### Client Components

- **NettyClient** - Spring-managed client component for sending messages to the server
- **TcpClientHandler** - Handles responses from the server
- **SimpleClientExample** - Standalone command-line client for testing

## Features

- **Two Framing Modes:**
  - `length-prefix`: Messages prefixed with 4-byte length (default)
  - `delimiter`: Messages terminated by a delimiter string

- **SSL/TLS Support:**
  - Optional SSL/TLS encryption
  - Mutual TLS (mTLS) with client certificate authentication
  - Configurable trust stores

- **Async & Sync API:**
  - Synchronous blocking sends
  - Asynchronous CompletableFuture-based sends
  - Persistent connections for multiple messages

## Quick Start

### Running the Server

```bash
mvn spring-boot:run
```

The server starts on port 5000 by default (configurable in `application.yaml`).

### Using the Client

#### Option 1: Spring-managed Client

Inject `NettyClient` into your Spring components:

```java
@Autowired
private NettyClient client;

public void sendMessage() throws Exception {
    String xml = "<Transaction><Id>123</Id></Transaction>";
    String response = client.send(xml, 5000);
    System.out.println("Response: " + response);
}
```

#### Option 2: Standalone Client

```bash
mvn exec:java -Dexec.mainClass="com.wexinc.risk.fdg.netty.client.SimpleClientExample"
```

## Configuration

See `application.yaml` for configuration options:

```yaml
mci:
  tcp:
    port: 5000
    host: localhost
    framing: length-prefix
    delimiter: "</IRIS>"
    max-message-bytes: 5_000_000
    ssl:
      enabled: false
      cert-file: classpath:certs/server.crt
      key-file: classpath:certs/server.key
      trust-cert-file: classpath:certs/ca.crt
```

## Protocol

### Length-Prefix Mode (Default)

Each message is prefixed with a 4-byte big-endian integer indicating the message length:

```
[4 bytes: length][N bytes: XML message]
```

### Delimiter Mode

Messages are separated by a delimiter string (e.g., `</IRIS>`):

```
<Transaction>...</Transaction></IRIS><Transaction>...</Transaction></IRIS>
```

## Testing

Run tests with:

```bash
mvn test
```

Or test manually with the interactive client:

```bash
# Terminal 1: Start server
mvn spring-boot:run

# Terminal 2: Start client
mvn exec:java -Dexec.mainClass="com.wexinc.risk.fdg.netty.client.SimpleClientExample"
```

## Documentation

For detailed usage examples, see [CLIENT_USAGE.md](../../../../../../../../CLIENT_USAGE.md) in the project root.

