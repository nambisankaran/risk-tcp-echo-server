package com.wexinc.risk.tcp.netty;

import com.wexinc.risk.tcp.netty.client.NettyClient;
import com.wexinc.risk.tcp.netty.server.NettyServer;
import com.wexinc.risk.tcp.netty.server.XmlProcessorService;
import com.wexinc.risk.tcp.services.EchoService;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import static org.junit.jupiter.api.Assertions.*;

public class NettyClientTest {
    private static final Logger log = LoggerFactory.getLogger(NettyClientTest.class);
    private static NettyServer server;

    @BeforeAll
    public static void setUp() throws Exception {
        log.info("Starting Netty server for testing...");
        // Create and start the server
        EchoService echoService = new EchoService();
        XmlProcessorService processorService = new XmlProcessorService(echoService);
        server = new NettyServer(processorService);
        // Manually set configuration values since we're not in a Spring context
        server.setPort(5000);
        server.setFraming("length-prefix");
        server.setMaxMessageBytes(5000000);
        server.setSslEnabled(false);
        server.setDelimiter("</Transaction>");
        server.start();
        log.info("Netty server started successfully");
    }

    @AfterAll
    public static void tearDown() {
        log.info("Stopping Netty server...");
        if (server != null) {
            server.stop();
        }
        log.info("Netty server stopped");
    }

    @Test
    public void testClientConnection() throws Exception {
        // Create client
        NettyClient client = new NettyClient("localhost", 5000);
        // Configure client for testing
        client.setFraming("length-prefix");
        client.setMaxMessageBytes(5000000);
        client.setDelimiter("</Transaction>");


        // Sample XML message
        String xmlMessage = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" +
                "<Transaction>\n" +
                "  <Id>TEST-12345</Id>\n" +
                "  <Amount>100.00</Amount>\n" +
                "  <Currency>USD</Currency>\n" +
                "</Transaction>";

        log.info("Sending message: {}", xmlMessage);

        try {
            // Send message with 5 second timeout
            String response = client.send(xmlMessage, 5000);
            log.info("Received response: {}", response);

            assertNotNull(response);
            assertTrue(response.contains("Transaction"));
        } catch (Exception e) {
            log.error("Failed to send/receive message", e);
            throw e;
        }
    }

    @Test
    public void testAsyncClient() throws Exception {
        NettyClient client = new NettyClient("localhost", 5000);
        // Configure client for testing
        client.setFraming("length-prefix");
        client.setDelimiter("</Transaction>");
        client.setMaxMessageBytes(5000000);

        String xmlMessage = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" +
                "<Transaction>\n" +
                "  <Id>ASYNC-67890</Id>\n" +
                "  <Amount>250.00</Amount>\n" +
                "</Transaction>";

        try {
            // Send asynchronously
            client.sendAsync(xmlMessage, 5000)
                    .thenAccept(response -> {
                        log.info("Async response received: {}", response);
                        assertNotNull(response);
                    })
                    .get();

        } catch (Exception e) {
            log.error("Async test failed", e);
            throw e;
        }
    }
}
