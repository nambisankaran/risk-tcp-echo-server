package com.wexinc.risk.tcp.netty.client;

import io.netty.bootstrap.Bootstrap;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.channel.*;
import io.netty.channel.nio.NioEventLoopGroup;
import io.netty.channel.socket.SocketChannel;
import io.netty.channel.socket.nio.NioSocketChannel;
import io.netty.handler.codec.LengthFieldBasedFrameDecoder;
import io.netty.handler.codec.LengthFieldPrepender;
import io.netty.handler.ssl.SslContext;
import io.netty.handler.ssl.SslContextBuilder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

import jakarta.annotation.PreDestroy;
import lombok.Getter;
import lombok.Setter;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;
import org.w3c.dom.Document;
import org.w3c.dom.NodeList;

@Getter
@Setter
@Component
public class NettyClient {
    private static final Logger log = LoggerFactory.getLogger(NettyClient.class);

    @Value("${mci.tcp.port:5000}")
    public int port;

    @Value("${mci.tcp.framing:length-prefix}")
    public String framing;

    @Value("${mci.tcp.delimiter:</IRIS>}")
    public String delimiter;

    @Value("${mci.tcp.host:localhost}")
    public String host;

    @Value("${mci.tcp.max-message-bytes:5000000}")
    public int maxMessageBytes;

    @Value("${mci.tcp.ssl.enabled:false}")
    public boolean sslEnabled;

    @Value("${mci.tcp.ssl.cert-file:}")
    private Resource certFile;

    @Value("${mci.tcp.ssl.key-file:}")
    private Resource keyFile;

    @Value("${mci.tcp.ssl.trust-cert-file:}")
    private Resource trustCertFile;

    @Value("${mci.tcp.ssl.client-auth:NEED}")
    private String clientAuthMode;

    private EventLoopGroup group;
    private Bootstrap bootstrap;

    public NettyClient() {
        group = new NioEventLoopGroup();
        bootstrap = new Bootstrap();
        bootstrap.group(group)
                .channel(NioSocketChannel.class)
                .option(ChannelOption.SO_KEEPALIVE, true)
                .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, 10000);
    }

    public NettyClient(String host, Integer port) {
        this();
        if (host != null && !host.isEmpty()) {
            this.host = host;
        }
        if (port != null) {
            this.port = port;
        }
    }

    /**
     * Send a message and wait for response with timeout
     * @param xml the XML message to send
     * @param timeoutMs timeout in milliseconds
     * @return CompletableFuture with the response
     */
    public CompletableFuture<String> sendAsync(String xml, long timeoutMs) {
        CompletableFuture<String> future = new CompletableFuture<>();
        
        bootstrap.handler(new ChannelInitializer<SocketChannel>() {
            @Override
            protected void initChannel(SocketChannel ch) throws Exception {
                ChannelPipeline p = ch.pipeline();

                // SSL/TLS if enabled
                if (sslEnabled) {
                    SslContext sslCtx = buildSslContext();
                    if (sslCtx != null) {
                        p.addLast(sslCtx.newHandler(ch.alloc(), host, port));
                    } else {
                        log.warn("SSL enabled but SslContext could not be built.");
                    }
                }

                if ("length-prefix".equalsIgnoreCase(framing)) {
                    p.addLast(new LengthFieldBasedFrameDecoder(maxMessageBytes, 0, 4, 0, 4));
                    p.addLast(new LengthFieldPrepender(4));
                }

                p.addLast(new TcpClientHandler(framing, delimiter, new TcpClientHandler.ResponseCallback() {
                    @Override
                    public void onResponse(String responseXml) {
                        future.complete(responseXml);
                    }

                    @Override
                    public void onError(Throwable cause) {
                        future.completeExceptionally(cause);
                    }
                }));
            }
        });

        ChannelFuture connectFuture = bootstrap.connect(host, port);
        
        connectFuture.addListener((ChannelFutureListener) f -> {
            if (f.isSuccess()) {
                Channel channel = f.channel();
                
                // Send message
                byte[] msgBytes = xml.getBytes(StandardCharsets.UTF_8);
                ByteBuf buffer = Unpooled.wrappedBuffer(msgBytes);
                
                ChannelFuture writeFuture = channel.writeAndFlush(buffer);
                writeFuture.addListener((ChannelFutureListener) wf -> {
                    if (!wf.isSuccess()) {
                        future.completeExceptionally(wf.cause());
                    }
                });

                // Set timeout
                channel.eventLoop().schedule(() -> {
                    if (!future.isDone()) {
                        future.completeExceptionally(new java.util.concurrent.TimeoutException("Response timeout"));
                        channel.close();
                    }
                }, timeoutMs, TimeUnit.MILLISECONDS);
                
            } else {
                future.completeExceptionally(f.cause());
            }
        });

        return future;
    }

    /**
     * Send a message and block until response received
     * @param xml the XML message to send
     * @param timeoutMs timeout in milliseconds
     * @return the response XML
     * @throws Exception if error or timeout
     */
    public String send(String xml, long timeoutMs) throws Exception {
        return sendAsync(xml, timeoutMs).get(timeoutMs + 1000, TimeUnit.MILLISECONDS);
    }

    /**
     * Create a persistent connection that can send multiple messages
     * @return CompletableFuture with the channel
     */
    public CompletableFuture<Channel> connect() {
        return connect(null);
    }

    /**
     * Create a persistent connection that can send multiple messages with shutdown callback
     * @param shutdownCallback callback to notify when shutdown message is received
     * @return CompletableFuture with the channel
     */
    public CompletableFuture<Channel> connect(ShutdownCallback shutdownCallback) {
        return connect(shutdownCallback, null);
    }

    /**
     * Create a persistent connection that can send multiple messages with shutdown callback and response queue
     * @param shutdownCallback callback to notify when shutdown message is received
     * @param responseQueue queue to receive responses (null to ignore responses)
     * @return CompletableFuture with the channel
     */
    public CompletableFuture<Channel> connect(ShutdownCallback shutdownCallback, BlockingQueue<String> responseQueue) {
        CompletableFuture<Channel> future = new CompletableFuture<>();

        bootstrap.handler(new ChannelInitializer<SocketChannel>() {
            @Override
            protected void initChannel(SocketChannel ch) throws Exception {
                ChannelPipeline p = ch.pipeline();

                // SSL/TLS if enabled
                if (sslEnabled) {
                    SslContext sslCtx = buildSslContext();
                    if (sslCtx != null) {
                        p.addLast(sslCtx.newHandler(ch.alloc(), host, port));
                    } else {
                        log.warn("SSL enabled but SslContext could not be built.");
                    }
                }

                if ("length-prefix".equalsIgnoreCase(framing)) {
                    p.addLast(new LengthFieldBasedFrameDecoder(maxMessageBytes, 0, 4, 0, 4));
                    p.addLast(new LengthFieldPrepender(4));
                }

                p.addLast(new TcpClientHandler(framing, delimiter, new TcpClientHandler.ResponseCallback() {
                    @Override
                    public void onResponse(String responseXml) {
                        // Check if this is a shutdown message
                        if (isShutdownMessage(responseXml)) {
                            log.info("Received shutdown message from server: {}", responseXml);
                            if (shutdownCallback != null) {
                                shutdownCallback.onShutdown(responseXml);
                            }
                            // Don't add shutdown messages to response queue
                            return;
                        }
                        // Add response to queue if queue is provided
                        if (responseQueue != null) {
                            try {
                                responseQueue.put(responseXml);
                            } catch (InterruptedException e) {
                                Thread.currentThread().interrupt();
                                log.error("Interrupted while adding response to queue", e);
                            }
                        }
                    }

                    @Override
                    public void onError(Throwable cause) {
                        log.error("Error receiving message", cause);
                    }
                }));
            }
        });

        ChannelFuture connectFuture = bootstrap.connect(host, port);
        
        connectFuture.addListener((ChannelFutureListener) f -> {
            if (f.isSuccess()) {
                future.complete(f.channel());
            } else {
                future.completeExceptionally(f.cause());
            }
        });

        return future;
    }

    /**
     * Synchronously create a persistent connection
     * @param timeoutSeconds timeout in seconds
     * @return the connected channel
     * @throws Exception if connection fails or times out
     */
    public Channel connectSync(int timeoutSeconds) throws Exception {
        return connectSync(null, null, timeoutSeconds);
    }

    /**
     * Synchronously create a persistent connection with shutdown callback
     * @param shutdownCallback callback to notify when shutdown message is received
     * @param timeoutSeconds timeout in seconds
     * @return the connected channel
     * @throws Exception if connection fails or times out
     */
    public Channel connectSync(ShutdownCallback shutdownCallback, int timeoutSeconds) throws Exception {
        return connectSync(shutdownCallback, null, timeoutSeconds);
    }

    /**
     * Synchronously create a persistent connection with shutdown callback and response queue
     * @param shutdownCallback callback to notify when shutdown message is received
     * @param responseQueue queue to receive responses (null to ignore responses)
     * @param timeoutSeconds timeout in seconds
     * @return the connected channel
     * @throws Exception if connection fails or times out
     */
    public Channel connectSync(ShutdownCallback shutdownCallback, BlockingQueue<String> responseQueue, int timeoutSeconds) throws Exception {
        return connect(shutdownCallback, responseQueue).get(timeoutSeconds, TimeUnit.SECONDS);
    }

    /**
     * Interface for shutdown callbacks
     */
    public interface ShutdownCallback {
        void onShutdown(String shutdownMessage);
    }

    /**
     * Check if a message is a shutdown signal
     * Common patterns: &lt;SHUTDOWN&gt;, &lt;SHUTDOWN/&gt;, &lt;Response&gt;&lt;Shutdown&gt;true&lt;/Shutdown&gt;&lt;/Response&gt;, etc.
     */
    private static boolean isShutdownMessage(String message) {
        if (message == null || message.trim().isEmpty()) {
            return false;
        }
        String upper = message.toUpperCase().trim();
        return upper.contains("<SHUTDOWN") || 
               upper.contains("SHUTDOWN") ||
               (upper.contains("<RESPONSE>") && upper.contains("SHUTDOWN"));
    }

    /**
     * Send message through an existing channel
     * @param channel the channel
     * @param xml the XML message to send
     * @return CompletableFuture that completes when message is sent
     */
    public CompletableFuture<Void> send(Channel channel, String xml) {
        return send(channel, xml, null);
    }

    /**
     * Send message through an existing channel and wait for response
     * @param channel the channel
     * @param xml the XML message to send
     * @param responseQueue queue to receive the response
     * @return CompletableFuture that completes when message is sent and response is received
     */
    public CompletableFuture<Void> send(Channel channel, String xml, BlockingQueue<String> responseQueue) {
        CompletableFuture<Void> future = new CompletableFuture<>();
        
        byte[] msgBytes = xml.getBytes(StandardCharsets.UTF_8);
        ByteBuf buffer = Unpooled.wrappedBuffer(msgBytes);
        
        ChannelFuture writeFuture = channel.writeAndFlush(buffer);
        writeFuture.addListener((ChannelFutureListener) f -> {
            if (f.isSuccess()) {
                // If response queue is provided, wait for response and parse it
                if (responseQueue != null) {
                    // Wait for response in a separate thread to avoid blocking Netty event loop
                    CompletableFuture.runAsync(() -> {
                        try {
                            String responseXml = responseQueue.poll(5, TimeUnit.SECONDS);
                            if (responseXml != null) {
                                parseAndPrintHostname(responseXml);
                                future.complete(null);
                            } else {
                                log.warn("No response received within timeout");
                                future.complete(null);
                            }
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                            log.error("Interrupted while waiting for response", e);
                            future.completeExceptionally(e);
                        }
                    });
                } else {
                    future.complete(null);
                }
            } else {
                future.completeExceptionally(f.cause());
            }
        });

        return future;
    }

    /**
     * Synchronously send message through an existing channel and wait for response
     * @param channel the channel
     * @param xml the XML message to send
     * @param responseQueue queue to receive the response (must be the same queue used during connection)
     * @param timeoutSeconds timeout in seconds (0 to wait indefinitely)
     * @return the response XML string, or null if timeout occurs
     * @throws Exception if send fails or times out
     */
    public String sendSync(Channel channel, String xml, BlockingQueue<String> responseQueue, int timeoutSeconds) throws Exception {
        // Send message directly and wait for send to complete
        byte[] msgBytes = xml.getBytes(StandardCharsets.UTF_8);
        ByteBuf buffer = Unpooled.wrappedBuffer(msgBytes);
        
        CompletableFuture<Void> sendFuture = new CompletableFuture<>();
        ChannelFuture writeFuture = channel.writeAndFlush(buffer);
        writeFuture.addListener((ChannelFutureListener) f -> {
            if (f.isSuccess()) {
                sendFuture.complete(null);
            } else {
                sendFuture.completeExceptionally(f.cause());
            }
        });
        
        // Wait for send to complete (indefinitely if timeoutSeconds is 0)
        if (timeoutSeconds == 0) {
            sendFuture.get();
        } else {
            sendFuture.get(timeoutSeconds, TimeUnit.SECONDS);
        }
        
        // Wait for response (responseQueue is required)
        if (responseQueue == null) {
            throw new IllegalArgumentException("responseQueue is required to receive responses");
        }
        
        String responseXml;
        if (timeoutSeconds == 0) {
            // Wait indefinitely for response (take() blocks until element is available)
            responseXml = responseQueue.take();
            parseAndPrintHostname(responseXml);
            return responseXml;
        } else {
            // Wait with timeout
            responseXml = responseQueue.poll(timeoutSeconds, TimeUnit.SECONDS);
            if (responseXml != null) {
                parseAndPrintHostname(responseXml);
            }
            return responseXml;
        }
    }

    /**
     * Parse XML response and print the hostname element value
     * @param xmlResponse the XML response string
     */
    private static void parseAndPrintHostname(String xmlResponse) {
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(true);
            DocumentBuilder builder = factory.newDocumentBuilder();
            Document doc = builder.parse(new ByteArrayInputStream(xmlResponse.getBytes(StandardCharsets.UTF_8)));
            
            NodeList hostnameNodes = doc.getElementsByTagName("hostname");
            if (hostnameNodes.getLength() > 0) {
                String hostname = hostnameNodes.item(0).getTextContent();
                System.out.println("Hostname: " + hostname);
            } else {
                log.debug("No <hostname> element found in response");
            }
        } catch (Exception e) {
            log.error("Error parsing XML response for hostname: {}", e.getMessage());
        }
    }

    private SslContext buildSslContext() throws Exception {
        if (!sslEnabled) {
            return null;
        }

        // If client cert is required, we need both cert and key
        if (certFile != null && keyFile != null && certFile.exists() && keyFile.exists()) {
            SslContextBuilder builder = SslContextBuilder.forClient()
                    .keyManager(certFile.getFile(), keyFile.getFile());

            // Add trust store for server cert validation
            if (trustCertFile != null && trustCertFile.exists()) {
                builder.trustManager(trustCertFile.getFile());
            }

            return builder.build();
        } else if (trustCertFile != null && trustCertFile.exists()) {
            // Client without client cert, but trusts server
            return SslContextBuilder.forClient()
                    .trustManager(trustCertFile.getFile())
                    .build();
        } else {
            log.warn("SSL enabled but no certificates configured");
            return null;
        }
    }

    @PreDestroy
    public void shutdown() {
        if (group != null) {
            group.shutdownGracefully();
        }
    }

    /**
     * Main method to send messages in the format &lt;IRIS&gt;&lt;/IRIS&gt;
     * Handles graceful shutdown messages from the server
     * Usage: java NettyClient [host] [port] [sync|async] [iterations]
     * Default: localhost 5000 sync 1000
     */
    public static void main(String[] args) {
        String host = args.length > 0 ? args[0] : "localhost";
        int port = args.length > 1 ? Integer.parseInt(args[1]) : 5000;
        String mode = args.length > 2 ? args[2].toLowerCase() : "sync";
        int iterations = args.length > 3 ? Integer.parseInt(args[3]) : 1000;
        
        if ("sync".equals(mode)) {
            mainSync(host, port, iterations);
        } else {
            mainAsync(host, port, iterations);
        }
    }

    /**
     * Main method using asynchronous connect() and send() methods
     * @param host the server host
     * @param port the server port
     * @param iterations number of messages to send
     */
    private static void mainAsync(String host, int port, int iterations) {
        NettyClient client = new NettyClient(host, port);
        AtomicBoolean shutdownReceived = new AtomicBoolean(false);
        BlockingQueue<String> responseQueue = new LinkedBlockingQueue<>();
        
        try {
            log.info("Connecting to {}:{} (async mode)", host, port);
            Channel channel = client.connect((shutdownMessage) -> {
                log.info("Shutdown signal received from server, stopping message sending");
                shutdownReceived.set(true);
            }, responseQueue).get(10, TimeUnit.SECONDS);
            log.info("Connected successfully");
            
            String message = "<IRIS></IRIS>";
            int totalMessages = iterations;
            int sentCount = 0;
            
            log.info("Sending {} messages...", totalMessages);
            for (int i = 1; i <= totalMessages; i++) {
                // Check for shutdown signal before sending each message
                if (shutdownReceived.get()) {
                    log.info("Shutdown signal received, stopping after {} messages", sentCount);
                    break;
                }
                
                // Check if channel is still active
                if (!channel.isActive()) {
                    log.warn("Channel closed by server, stopping after {} messages", sentCount);
                    break;
                }
                
                try {
                    client.send(channel, message, responseQueue).get(6, TimeUnit.SECONDS);
                    sentCount++;
                    if (sentCount % 100 == 0) {
                        log.info("Sent {} messages", sentCount);
                    }
                } catch (Exception e) {
                    log.error("Error sending message {}: {}", i, e.getMessage());
                    // If channel is closed or connection lost, stop sending
                    if (!channel.isActive()) {
                        log.warn("Channel became inactive, stopping after {} messages", sentCount);
                        break;
                    }
                }
                
                // Check again after sending (in case shutdown was received during send)
                if (shutdownReceived.get()) {
                    log.info("Shutdown signal received, stopping after {} messages", sentCount);
                    break;
                }
            }
            
            if (shutdownReceived.get()) {
                log.info("Gracefully stopped after receiving shutdown signal. Sent {} messages", sentCount);
            } else {
                log.info("Successfully sent {} messages", sentCount);
            }
            
            // Wait indefinitely for messages from the server
            log.info("Waiting indefinitely for messages from server...");
            while (channel.isActive() && !shutdownReceived.get()) {
                try {
                    // Wait for messages from the server (non-blocking check)
                    String serverMessage = responseQueue.poll(1, TimeUnit.SECONDS);
                    if (serverMessage != null && !isShutdownMessage(serverMessage)) {
                        log.info("Received message from server: {}", serverMessage);
                        parseAndPrintHostname(serverMessage);
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    log.warn("Interrupted while waiting for messages");
                    break;
                }
            }
            
            if (shutdownReceived.get()) {
                log.info("Shutdown signal received, exiting");
            } else if (!channel.isActive()) {
                log.info("Channel closed by server, exiting");
            }
            
        } catch (Exception e) {
            log.error("Error in mainAsync: {}", e.getMessage(), e);
        } finally {
            client.shutdown();
            try {
                client.group.awaitTermination(5, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }

    /**
     * Main method using synchronous connectSync() and sendSync() methods
     * @param host the server host
     * @param port the server port
     * @param iterations number of messages to send
     */
    private static void mainSync(String host, int port, int iterations) {
        NettyClient client = new NettyClient(host, port);
        AtomicBoolean shutdownReceived = new AtomicBoolean(false);
        BlockingQueue<String> responseQueue = new LinkedBlockingQueue<>();
        
        String message = "<IRIS></IRIS>";
        int totalMessages = iterations;
        int sentCount = 0;
        int maxReconnectAttempts = 5;
        int reconnectDelaySeconds = 3;
        
        try {
            Channel channel = null;
            boolean allMessagesSent = false;
            
            // Main loop: connect, send messages, handle disconnects and reconnect
            while (!shutdownReceived.get() && !allMessagesSent && sentCount < totalMessages) {
                try {
                    // Connect or reconnect
                    if (channel == null || !channel.isActive()) {
                        if (channel != null && !channel.isActive()) {
                            log.warn("Channel closed by server. Attempting to reconnect...");
                        }
                        
                        log.info("Connecting to {}:{} (sync mode)", host, port);
                        channel = client.connectSync((shutdownMessage) -> {
                            log.info("Shutdown signal received from server, stopping message sending");
                            shutdownReceived.set(true);
                        }, responseQueue, 10);
                        log.info("Connected successfully");
                        
                        // Reset reconnect attempts on successful connection
                        maxReconnectAttempts = 5;
                    }
                    
                    // Send remaining messages
                    log.info("Sending messages (starting from {} of {})...", sentCount + 1, totalMessages);
                    for (int i = sentCount + 1; i <= totalMessages; i++) {
                        // Check for shutdown signal before sending each message
                        if (shutdownReceived.get()) {
                            log.info("Shutdown signal received, stopping after {} messages", sentCount);
                            break;
                        }
                        
                        // Check if channel is still active
                        if (!channel.isActive()) {
                            log.warn("Channel closed during sending (message {}), will reconnect", i);
                            channel = null; // Force reconnection on next iteration
                            break;
                        }
                        
                        try {
                            client.sendSync(channel, message, responseQueue, 6);
                            sentCount++;
                            if (sentCount % 100 == 0) {
                                log.info("Sent {} messages", sentCount);
                            }
                        } catch (Exception e) {
                            log.error("Error sending message {}: {}", i, e.getMessage());
                            // If channel is closed or connection lost, mark for reconnection
                            if (!channel.isActive()) {
                                log.warn("Channel became inactive, will reconnect");
                                channel = null;
                                break;
                            }
                        }
                        
                        // Check again after sending (in case shutdown was received during send)
                        if (shutdownReceived.get()) {
                            log.info("Shutdown signal received, stopping after {} messages", sentCount);
                            break;
                        }
                    }
                    
                    // Check if all messages have been sent
                    if (sentCount >= totalMessages) {
                        allMessagesSent = true;
                        log.info("Successfully sent all {} messages", sentCount);
                    }
                    
                    // If we're still connected and all messages sent, wait for server messages
                    if (allMessagesSent && channel != null && channel.isActive() && !shutdownReceived.get()) {
                        log.info("Waiting indefinitely for messages from server...");
                        while (channel.isActive() && !shutdownReceived.get()) {
                            try {
                                // Wait for messages from the server (non-blocking check)
                                String serverMessage = responseQueue.poll(1, TimeUnit.SECONDS);
                                if (serverMessage != null && !isShutdownMessage(serverMessage)) {
                                    log.info("Received message from server: {}", serverMessage);
                                    parseAndPrintHostname(serverMessage);
                                }
                            } catch (InterruptedException e) {
                                Thread.currentThread().interrupt();
                                log.warn("Interrupted while waiting for messages");
                                break;
                            }
                        }
                    }
                    
                } catch (Exception e) {
                    log.error("Connection error: {}", e.getMessage());
                    channel = null; // Mark channel for reconnection
                    
                    // Attempt reconnection if we haven't exceeded max attempts
                    if (maxReconnectAttempts > 0 && !shutdownReceived.get()) {
                        maxReconnectAttempts--;
                        log.info("Waiting {} seconds before reconnect attempt ({} attempts remaining)...", 
                                reconnectDelaySeconds, maxReconnectAttempts);
                        try {
                            Thread.sleep(reconnectDelaySeconds * 1000L);
                        } catch (InterruptedException ie) {
                            Thread.currentThread().interrupt();
                            log.warn("Interrupted while waiting to reconnect");
                            break;
                        }
                    } else if (maxReconnectAttempts <= 0) {
                        log.error("Max reconnection attempts exceeded. Exiting.");
                        break;
                    }
                }
            }
            
            // Final status
            if (shutdownReceived.get()) {
                log.info("Gracefully stopped after receiving shutdown signal. Sent {} messages", sentCount);
            } else if (!allMessagesSent) {
                log.warn("Stopped sending. Sent {} out of {} messages", sentCount, totalMessages);
            } else {
                log.info("Successfully completed all {} messages", sentCount);
            }
            
            // Clean up connection if still active
            if (channel != null && channel.isActive()) {
                log.info("Closing connection...");
                try {
                    channel.close().sync();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
            
        } catch (Exception e) {
            log.error("Error in mainSync: {}", e.getMessage(), e);
        } finally {
            client.shutdown();
            try {
                client.group.awaitTermination(5, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }

}
