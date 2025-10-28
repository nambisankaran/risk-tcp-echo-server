# Netty Client Usage Guide

This document describes how to use the Netty TCP client to communicate with the FDG Netty Server.

## Overview

The `NettyClient` class provides a Netty-based TCP client that can communicate with the fraud detection gateway server. It supports:

- Both framing modes: `length-prefix` and `delimiter`
- SSL/TLS with client certificate authentication
- Async and sync message sending
- Persistent connections for multiple message exchanges

## Configuration

Configure the client in `application.yaml`:

```yaml
mci:
  tcp:
    port: 5000              # Server port
    host: localhost          # Server hostname
    framing: length-prefix   # length-prefix | delimiter
    delimiter: </IRIS>       # For delimiter mode
    max-message-bytes: 5_000_000
    ssl:
      enabled: false
      cert-file: classpath:certs/client.crt
      key-file: classpath:certs/client.key
      trust-cert-file: classpath:certs/ca.crt
      client-auth: NEED
```

## Usage Examples

### 1. Synchronous Send (One-shot connection)

Send a message and wait for response:

```java
@Autowired
private NettyClient client;

public void sendMessage() throws Exception {
    String xmlMessage = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" +
            "<Transaction>\n" +
            "  <Id>TEST-12345</Id>\n" +
            "  <Amount>100.00</Amount>\n" +
            "  <Currency>USD</Currency>\n" +
            "</Transaction>";
    
    // Send with 5 second timeout
    String response = client.send(xmlMessage, 5000);
    System.out.println("Response: " + response);
}
```

### 2. Asynchronous Send

Send message asynchronously:

```java
@Autowired
private NettyClient client;

public void sendAsyncMessage() {
    String xmlMessage = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" +
            "<Transaction>\n" +
            "  <Id>ASYNC-67890</Id>\n" +
            "  <Amount>250.00</Amount>\n" +
            "</Transaction>";
    
    client.sendAsync(xmlMessage, 5000)
            .thenAccept(response -> {
                System.out.println("Received: " + response);
            })
            .exceptionally(error -> {
                System.err.println("Error: " + error.getMessage());
                return null;
            });
}
```

### 3. Persistent Connection

For multiple messages through the same connection:

```java
@Autowired
private NettyClient client;

public void persistentConnection() throws Exception {
    // Connect
    Channel channel = client.connect().get();
    
    try {
        // Send first message
        String msg1 = "<?xml version=\"1.0\"?><Transaction><Id>1</Id></Transaction>";
        client.send(channel, msg1);
        
        // Send second message
        String msg2 = "<?xml version=\"1.0\"?><Transaction><Id>2</Id></Transaction>";
        client.send(channel, msg2);
        
    } finally {
        channel.close();
    }
}
```

### 4. Using a Custom Response Handler

Create a custom response callback for persistent connections:

```java
public class CustomClientHandler extends TcpClientHandler {
    public CustomClientHandler(String framing, String delimiter) {
        super(framing, delimiter, new ResponseCallback() {
            @Override
            public void onResponse(String xml) {
                System.out.println("Got response: " + xml);
                // Process your response
            }
            
            @Override
            public void onError(Throwable cause) {
                System.err.println("Error: " + cause.getMessage());
            }
        });
    }
}
```

## Framing Modes

### Length-Prefix Mode (default)

In this mode, each message is prefixed with a 4-byte length field. This is handled automatically by Netty's codecs.

```yaml
mci:
  tcp:
    framing: length-prefix
```

### Delimiter Mode

Messages are terminated by a delimiter string (e.g., `</IRIS>` or `</Transaction>`).

```yaml
mci:
  tcp:
    framing: delimiter
    delimiter: "</Transaction>"
```

## SSL/TLS Configuration

### Client Certificate Authentication

To enable SSL with client certificates:

```yaml
mci:
  tcp:
    ssl:
      enabled: true
      cert-file: classpath:certs/client.crt
      key-file: classpath:certs/client.key
      trust-cert-file: classpath:certs/ca.crt
```

### Server Certificate Validation Only

To only validate the server certificate:

```yaml
mci:
  tcp:
    ssl:
      enabled: true
      trust-cert-file: classpath:certs/server-ca.crt
```

## Error Handling

The client can throw the following exceptions:

- `TimeoutException`: Response not received within timeout
- `ConnectException`: Unable to connect to server
- `IOException`: Network I/O error
- `RuntimeException`: Other errors during processing

```java
try {
    String response = client.send(xml, 5000);
} catch (TimeoutException e) {
    System.err.println("Request timed out");
} catch (ConnectException e) {
    System.err.println("Failed to connect to server");
} catch (Exception e) {
    System.err.println("Unexpected error: " + e.getMessage());
}
```

## Testing

### Unit Test

Run the included test to verify the client:

```bash
mvn test -Dtest=NettyClientTest
```

Make sure the NettyServer is running before executing the test.

### Command-Line Client Example

A simple interactive client is provided for manual testing:

```bash
# First, start the server
mvn spring-boot:run

# In another terminal, run the client
mvn exec:java -Dexec.mainClass="com.wexinc.risk.fdg.netty.client.SimpleClientExample" -Dexec.args="localhost 5000"
```

Or after building:

```bash
java -cp target/fdg-netty-0.0.1-SNAPSHOT.jar:target/lib/* \
  com.wexinc.risk.fdg.netty.client.SimpleClientExample localhost 5000
```

The client will prompt you to enter XML messages. Press Enter without typing to send a sample message, or type 'quit' to exit.

## Thread Safety

The `NettyClient` is thread-safe and can be used concurrently by multiple threads. Each `send()` call creates a new connection automatically.

For persistent connections, you should manage synchronization if accessing from multiple threads.
