package com.wexinc.risk.tcp.netty.client;

import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.SimpleChannelInboundHandler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.charset.StandardCharsets;

public class TcpClientHandler extends SimpleChannelInboundHandler<ByteBuf> {
    private static final Logger log = LoggerFactory.getLogger(TcpClientHandler.class);

    private final String framing;
    private final String delimiter;
    private final ResponseCallback callback;
    
    private StringBuilder accumulator = new StringBuilder();

    public interface ResponseCallback {
        void onResponse(String xml);
        void onError(Throwable cause);
    }

    public TcpClientHandler(String framing, String delimiter, ResponseCallback callback) {
        this.framing = framing;
        this.delimiter = delimiter;
        this.callback = callback;
    }

    @Override
    protected void channelRead0(ChannelHandlerContext ctx, ByteBuf msg) {
        byte[] bytes = new byte[msg.readableBytes()];
        msg.readBytes(bytes);
        String chunk = new String(bytes, StandardCharsets.UTF_8);

        if ("delimiter".equalsIgnoreCase(framing)) {
            accumulator.append(chunk);
            String full = accumulator.toString();
            int idx;
            while ((idx = full.indexOf(delimiter)) >= 0) {
                String xmlMsg = full.substring(0, idx + delimiter.length());
                full = full.substring(idx + delimiter.length());
                handleResponse(xmlMsg);
            }
            accumulator = new StringBuilder(full);
        } else {
            // length-prefix mode: Netty's decoder already gave us a single frame
            handleResponse(chunk);
        }
    }

    private void handleResponse(String xml) {
        log.debug("Received response ({} bytes)", xml.length());
        if (callback != null) {
            callback.onResponse(xml);
        }
    }

    @Override
    public void channelReadComplete(ChannelHandlerContext ctx) {
        ctx.flush();
    }

    @Override
    public void exceptionCaught(ChannelHandlerContext ctx, Throwable cause) {
        log.error("Client exception", cause);
        if (callback != null) {
            callback.onError(cause);
        }
        ctx.close();
    }

    @Override
    public void channelActive(ChannelHandlerContext ctx) {
        log.info("Connected to server");
    }

    @Override
    public void channelInactive(ChannelHandlerContext ctx) {
        log.info("Disconnected from server");
    }
}
