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

### Testing with Raw TCP Tools

Since this is a TCP server, you can also test using command-line TCP tools. Note that the appropriate tool depends on the server's framing mode.

**Framing Mode Compatibility:**
- **Length-prefix mode**: Use `netcat` with the helper script (see below) or the Java client
- **Delimiter mode**: Can use `telnet`, `netcat`, or any tool that sends text with the delimiter

To change the server's framing mode, update `application.yaml`:
```yaml
mci:
  tcp:
    framing: length-prefix  # or delimiter
```

#### For Length-Prefix Framing Mode

First, create a helper script to send length-prefixed messages:

```bash
#!/bin/bash
# send_tcp_message.sh
# Usage: ./send_tcp_message.sh <host> <port> "<message>"

HOST=$1
PORT=$2
MESSAGE=$3

# Calculate message length (4 bytes, big-endian)
LEN=$(printf "%08x" ${#MESSAGE})
echo -n -e "\x${LEN:6:2}\x${LEN:4:2}\x${LEN:2:2}\x${LEN:0:2}$MESSAGE" | nc $HOST $PORT
```

Then use it:

```bash
chmod +x send_tcp_message.sh

# Send a test XML message
./send_tcp_message.sh localhost 5000 "<?xml version=\"1.0\"?><Transaction><Id>TEST-001</Id></Transaction>"
```

#### For Delimiter Framing Mode

With delimiter framing, simply append the delimiter to your message:

```bash
# Send message with delimiter
echo -n "<?xml version=\"1.0\"?><Transaction><Id>TEST-001</Id></Transaction></IRIS>" | nc localhost 5000
```

#### Using Telnet

**Important:** Telnet only works with **delimiter framing mode**, not with length-prefix mode. If your server is configured with `length-prefix` framing, you must either:

1. Change the server configuration to use delimiter mode, OR
2. Use one of the other tools (netcat with the script, or the Java client)

To use telnet with delimiter mode:

```yaml
# In application.yaml
mci:
  tcp:
    framing: delimiter  # Change from length-prefix to delimiter
    delimiter: "</IRIS>"
```

Then connect and send messages:

```bash
# Connect to the server
telnet localhost 5000

# Type your message manually (must include the delimiter at the end)
<IRIS><Transaction><Id>123</Id></Transaction></IRIS>

# Press Enter to send. The closing </IRIS> tells the server the message is complete.
```

Note: The message will only be processed once you include the delimiter (`</IRIS>` in this example). Without the delimiter, the server will wait for more data.

#### Using OpenSSL s_client for SSL/TLS

For SSL/TLS connections, you can use `openssl s_client`:

```bash
# Connect to SSL-enabled server
openssl s_client -connect localhost:5000 \
  -cert client.crt \
  -key client.key \
  -CAfile ca.crt
  
# Then type your message in the terminal
```

#### Creating a Reusable Test Script

Here's a complete bash script that works for both framing modes:

```bash
#!/bin/bash
# test_tcp_client.sh

HOST=${1:-localhost}
PORT=${2:-5000}
FRAMING=${3:-length-prefix}
DELIMITER=${4:-"</Transaction>"}

MESSAGE="<?xml version=\"1.0\"?><Transaction><Id>SCRIPT-TEST</Id><Amount>99.99</Amount></Transaction>"

if [ "$FRAMING" == "length-prefix" ]; then
    # Send with length-prefix framing
    LEN=$(printf "%08x" ${#MESSAGE})
    echo -n -e "\x${LEN:6:2}\x${LEN:4:2}\x${LEN:2:2}\x${LEN:0:2}$MESSAGE" | nc $HOST $PORT
elif [ "$FRAMING" == "delimiter" ]; then
    # Send with delimiter framing
    echo -n "$MESSAGE$DELIMITER" | nc $HOST $PORT
fi

# Example usage:
# ./test_tcp_client.sh localhost 5000 length-prefix
# ./test_tcp_client.sh localhost 5000 delimiter "</IRIS>"
```

## Thread Safety

The `NettyClient` is thread-safe and can be used concurrently by multiple threads. Each `send()` call creates a new connection automatically.

For persistent connections, you should manage synchronization if accessing from multiple threads.
