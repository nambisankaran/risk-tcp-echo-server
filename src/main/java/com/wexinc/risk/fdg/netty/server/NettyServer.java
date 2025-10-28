package com.wexinc.risk.fdg.netty.server;

import io.netty.bootstrap.ServerBootstrap;
import io.netty.channel.*;
import io.netty.channel.nio.NioEventLoopGroup;
import io.netty.channel.socket.SocketChannel;
import io.netty.channel.socket.nio.NioServerSocketChannel;
import io.netty.handler.codec.LengthFieldBasedFrameDecoder;
import io.netty.handler.codec.LengthFieldPrepender;
import io.netty.handler.ssl.ClientAuth;
import io.netty.handler.ssl.SslContext;
import io.netty.handler.ssl.SslContextBuilder;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

import jakarta.annotation.PostConstruct;

@Component
public class NettyServer {
    private static final Logger log = LoggerFactory.getLogger(NettyServer.class);


    @Value("${mci.tcp.port:5000}")
    public int port;

    @Value("${mci.tcp.framing:length-prefix}")
    public String framing;

    @Value("${mci.tcp.delimiter:</Transaction>}")
    public String delimiter;

    @Value("${mci.tcp.max-message-bytes:5000000}")
    public int maxMessageBytes;

    @Value("${mci.tcp.ssl.enabled:false}")
    public boolean sslEnabled;

    @Value("${mci.tcp.ssl.cert-file:}")
    Resource certFile;

    @Value("${mci.tcp.ssl.key-file:}")
    Resource keyFile;

    @Value("${mci.tcp.ssl.trust-cert-file:}")
    Resource trustCertFile;

    @Value("${mci.tcp.ssl.client-auth:NEED}")
    String clientAuthMode;

    private final XmlProcessorService processor;

    private EventLoopGroup bossGroup;
    private EventLoopGroup workerGroup;
    private Channel serverChannel;

    public NettyServer(XmlProcessorService processor) {
        this.processor = processor;
    }

    @PostConstruct
    public void start() throws Exception {
        bossGroup = new NioEventLoopGroup(1);
        workerGroup = new NioEventLoopGroup();

        ServerBootstrap b = new ServerBootstrap();
        b.group(bossGroup, workerGroup)
                .channel(NioServerSocketChannel.class)
                .childHandler(new ChannelInitializer<SocketChannel>() {
                    @Override
                    protected void initChannel(SocketChannel ch) throws Exception {
                        ChannelPipeline p = ch.pipeline();

                        // SSL/mTLS if enabled
                        if (sslEnabled) {
                            SslContext sslCtx = buildSslContext();
                            if (sslCtx != null) {
                                p.addLast(sslCtx.newHandler(ch.alloc()));
                            } else {
                                log.warn("SSL enabled but SslContext could not be built.");
                            }
                        }

                        if ("length-prefix".equalsIgnoreCase(framing)) {
                            p.addLast(new LengthFieldBasedFrameDecoder(maxMessageBytes, 0, 4, 0, 4));
                            p.addLast(new LengthFieldPrepender(4));
                        }
                        // For delimiter mode we let handler accumulate

                        p.addLast(new TcpServerHandler(processor, framing, delimiter, maxMessageBytes));
                    }
                })
                .childOption(ChannelOption.SO_KEEPALIVE, true)
                .option(ChannelOption.SO_BACKLOG, 128);

        ChannelFuture f = b.bind(port).sync();
        serverChannel = f.channel();
        log.info("Netty TCP server started on port {}, framing={}, ssl={}", port, framing, sslEnabled);
    }

    private SslContext buildSslContext() throws Exception {
        // Accept either classpath resources or filesystem files. Here we build a KeyStore-based SslContext
        if (certFile == null || keyFile == null || !certFile.exists() || !keyFile.exists()) {
            log.warn("SSL cert or key not provided/found.");
            return null;
        }

        // Build a KeyManagerFactory using PKCS12 or JKS if you have a keystore.
        // For simplicity we'll convert PEM cert+key into a temporary PKCS12 keystore (if necessary)
        // If you already have a keystore file, you can adapt this to load it directly.

        // --- Minimal approach: try using SslContextBuilder.forServer(certFile, keyFile) and trustManager(trust)
        SslContextBuilder builder = SslContextBuilder.forServer(certFile.getFile(), keyFile.getFile());

        if (trustCertFile != null && trustCertFile.exists()) {
            builder.trustManager(trustCertFile.getFile());
            if ("NEED".equalsIgnoreCase(clientAuthMode)) {
                builder.clientAuth(ClientAuth.REQUIRE);
            } else if ("WANT".equalsIgnoreCase(clientAuthMode)) {
                builder.clientAuth(ClientAuth.OPTIONAL);
            } else {
                builder.clientAuth(ClientAuth.NONE);
            }
        } else {
            builder.clientAuth(ClientAuth.NONE);
        }
        return builder.build();
    }

    @PreDestroy
    public void stop() {
        try {
            if (serverChannel != null) serverChannel.close().sync();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            if (bossGroup != null) bossGroup.shutdownGracefully();
            if (workerGroup != null) workerGroup.shutdownGracefully();
            log.info("Netty server stopped");
        }
    }

    public int getPort() {
        return port;
    }

    public void setPort(int port) {
        this.port = port;
    }

    public String getFraming() {
        return framing;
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
