package com.wexinc.risk.fdg.netty.client;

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

import java.nio.charset.StandardCharsets;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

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

                p.addLast(new TcpClientHandler(framing, delimiter, null));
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
     * Send message through an existing channel
     * @param channel the channel
     * @param xml the XML message to send
     * @return CompletableFuture that completes when message is sent
     */
    public CompletableFuture<Void> send(Channel channel, String xml) {
        CompletableFuture<Void> future = new CompletableFuture<>();
        
        byte[] msgBytes = xml.getBytes(StandardCharsets.UTF_8);
        ByteBuf buffer = Unpooled.wrappedBuffer(msgBytes);
        
        ChannelFuture writeFuture = channel.writeAndFlush(buffer);
        writeFuture.addListener((ChannelFutureListener) f -> {
            if (f.isSuccess()) {
                future.complete(null);
            } else {
                future.completeExceptionally(f.cause());
            }
        });

        return future;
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

    public String getHost() {
        return host;
    }

    public int getPort() {
        return port;
    }

    public String getFraming() {
        return framing;
    }

    public void setPort(int port) {
        this.port = port;
    }

    public void setFraming(String framing) {
        this.framing = framing;
    }

    public String getDelimiter() {
        return delimiter;
    }

    public void setDelimiter(String delimiter) {
        this.delimiter = delimiter;
    }

    public void setHost(String host) {
        this.host = host;
    }

    public int getMaxMessageBytes() {
        return maxMessageBytes;
    }

    public void setMaxMessageBytes(int maxMessageBytes) {
        this.maxMessageBytes = maxMessageBytes;
    }

    public boolean isSslEnabled() {
        return sslEnabled;
    }

    public void setSslEnabled(boolean sslEnabled) {
        this.sslEnabled = sslEnabled;
    }
}
