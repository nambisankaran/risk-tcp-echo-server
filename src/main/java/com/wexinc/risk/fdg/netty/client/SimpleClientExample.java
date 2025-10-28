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

import java.nio.charset.StandardCharsets;
import java.util.Scanner;

/**
 * Simple standalone Netty client example for testing.
 * Run this after starting the NettyServer.
 * 
 * Usage: java com.wexinc.risk.fdg.netty.client.SimpleClientExample [host] [port]
 */
public class SimpleClientExample {
    
    public static void main(String[] args) throws Exception {
        String host = args.length > 0 ? args[0] : "localhost";
        int port = args.length > 1 ? Integer.parseInt(args[1]) : 5000;
        
        System.out.println("Connecting to " + host + ":" + port);
        
        EventLoopGroup group = new NioEventLoopGroup();
        try {
            Bootstrap bootstrap = new Bootstrap();
            bootstrap.group(group)
                    .channel(NioSocketChannel.class)
                    .option(ChannelOption.SO_KEEPALIVE, true)
                    .handler(new ChannelInitializer<SocketChannel>() {
                        @Override
                        protected void initChannel(SocketChannel ch) {
                            ChannelPipeline p = ch.pipeline();
                            
                            // Length-prefix framing (matches server default)
                            p.addLast(new LengthFieldBasedFrameDecoder(5000000, 0, 4, 0, 4));
                            p.addLast(new LengthFieldPrepender(4));
                            
                            // Response handler
                            p.addLast(new SimpleChannelInboundHandler<ByteBuf>() {
                                @Override
                                protected void channelRead0(ChannelHandlerContext ctx, ByteBuf msg) {
                                    byte[] bytes = new byte[msg.readableBytes()];
                                    msg.readBytes(bytes);
                                    String response = new String(bytes, StandardCharsets.UTF_8);
                                    System.out.println("\n=== RESPONSE ===");
                                    System.out.println(response);
                                    System.out.println("================\n");
                                    System.out.print("Enter XML message (or 'quit' to exit): ");
                                }
                                
                                @Override
                                public void exceptionCaught(ChannelHandlerContext ctx, Throwable cause) {
                                    System.err.println("Error: " + cause.getMessage());
                                    ctx.close();
                                }
                            });
                        }
                    });
            
            // Connect to server
            ChannelFuture f = bootstrap.connect(host, port).sync();
            System.out.println("Connected!");
            System.out.println("Enter XML messages to send (or 'quit' to exit)");
            System.out.println();
            
            Channel channel = f.channel();
            Scanner scanner = new Scanner(System.in);
            
            while (true) {
                System.out.print("Enter XML message (or 'quit' to exit): ");
                String input = scanner.nextLine();
                
                if ("quit".equalsIgnoreCase(input.trim())) {
                    break;
                }
                
                if (input.trim().isEmpty()) {
                    // Send sample message
                    input = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" +
                            "<Transaction>\n" +
                            "  <Id>TEST-" + System.currentTimeMillis() + "</Id>\n" +
                            "  <Amount>100.00</Amount>\n" +
                            "  <Currency>USD</Currency>\n" +
                            "</Transaction>";
                    System.out.println("Sending sample message...");
                }
                
                // Send message
                byte[] msgBytes = input.getBytes(StandardCharsets.UTF_8);
                ByteBuf buffer = Unpooled.wrappedBuffer(msgBytes);
                channel.writeAndFlush(buffer).sync();
                
                // Give time for response
                Thread.sleep(100);
            }
            
            scanner.close();
            channel.close().sync();
            System.out.println("Disconnected.");
            
        } finally {
            group.shutdownGracefully();
        }
    }
}

