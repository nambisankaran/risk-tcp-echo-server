package com.wexinc.risk.fdg.netty;

import com.wexinc.risk.fdg.netty.client.NettyClient;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import static org.junit.jupiter.api.Assertions.*;

public class NettyClientTest {
    private static final Logger log = LoggerFactory.getLogger(NettyClientTest.class);

    @Test
    public void testClientConnection() throws Exception {
        // Create client
        NettyClient client = new NettyClient("localhost", 5000);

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
            assertTrue(response.contains("Response"));
        } catch (Exception e) {
            log.error("Failed to send/receive message", e);
            throw e;
        }
    }

    @Test
    public void testAsyncClient() throws Exception {
        NettyClient client = new NettyClient();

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
