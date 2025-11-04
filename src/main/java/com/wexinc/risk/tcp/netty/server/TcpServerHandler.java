package com.wexinc.risk.tcp.netty.server;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.channel.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.charset.StandardCharsets;

public class TcpServerHandler extends SimpleChannelInboundHandler<ByteBuf> {
    private static final Logger log = LoggerFactory.getLogger(TcpServerHandler.class);

    private final XmlProcessorService processor;
    private final String framing;
    private final String delimiter;
    private final int maxMessageBytes;

    private StringBuilder accumulator = new StringBuilder();

    public TcpServerHandler(XmlProcessorService processor, String framing, String delimiter, int maxMessageBytes) {
        this.processor = processor;
        this.framing = framing;
        this.delimiter = delimiter;
        this.maxMessageBytes = maxMessageBytes;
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
                processAndWrite(xmlMsg, ctx);
            }
            accumulator = new StringBuilder(full);
            if (accumulator.length() > maxMessageBytes) {
                log.warn("Accumulator exceeded max; clearing buffer to avoid OOM");
                accumulator.setLength(0);
            }
        } else {
            // length-prefix mode: Netty's LengthFieldBasedFrameDecoder already gave us a single frame
            String xml = chunk;
            processAndWrite(xml, ctx);
        }
    }

    private void processAndWrite(String xml, ChannelHandlerContext ctx) {
        try {
            log.debug("Received XML message ({} bytes)", xml.length());
            String responseXml = processor.process(xml);
            if (responseXml == null) responseXml = "<Response><Result>NO_RESPONSE</Result></Response>";
            byte[] out = responseXml.getBytes(StandardCharsets.UTF_8);
            ByteBuf buf = Unpooled.wrappedBuffer(out);
            ctx.writeAndFlush(buf).addListener((ChannelFutureListener) future -> {
                if (!future.isSuccess()) {
                    log.error("Failed to write response", future.cause());
                }
            });
        } catch (Exception ex) {
            log.error("Processing error", ex);
            String err = "<Response><Result>ERROR</Result></Response>";
            ctx.writeAndFlush(Unpooled.wrappedBuffer(err.getBytes(StandardCharsets.UTF_8)));
        }
    }

    @Override
    public void exceptionCaught(ChannelHandlerContext ctx, Throwable cause) {
        log.warn("Channel exception", cause);
        ctx.close();
    }
}
