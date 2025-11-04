package com.wexinc.risk.tcp.netty.server;

import com.wexinc.risk.tcp.services.EchoService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.w3c.dom.Document;
import org.w3c.dom.NodeList;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;

@Service
public class XmlProcessorService {
    private static final Logger log = LoggerFactory.getLogger(XmlProcessorService.class);
    
    private final EchoService echoService;
    
    public XmlProcessorService(EchoService echoService) {
        this.echoService = echoService;
    }
    
    // Cache DocumentBuilderFactory (thread-safe, can be reused)
    private static final DocumentBuilderFactory documentBuilderFactory;
    
    // ThreadLocal for DocumentBuilder (not thread-safe)
    private static final ThreadLocal<DocumentBuilder> documentBuilderThreadLocal;
    
    static {
        documentBuilderFactory = DocumentBuilderFactory.newInstance();
        documentBuilderFactory.setNamespaceAware(true);
        documentBuilderThreadLocal = ThreadLocal.withInitial(() -> {
            try {
                return documentBuilderFactory.newDocumentBuilder();
            } catch (Exception e) {
                log.error("Failed to create DocumentBuilder", e);
                throw new RuntimeException("Failed to initialize DocumentBuilder", e);
            }
        });
    }

    /**
     * Process an incoming XML message (raw string). Return XML response string.
     * Replace with your Safer Payments emulation logic: fields, codes, delays, etc.
     */
    public String process(String xml) {
        try {
            // Parse XML using cached DocumentBuilder
            DocumentBuilder db = documentBuilderThreadLocal.get();
            Document doc = db.parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));

            // Example: extract <Transaction><Id>
            NodeList ids = doc.getElementsByTagName("Id");
            String id = ids.getLength() > 0 ? ids.item(0).getTextContent() : "UNKNOWN";

            log.info("Processing transaction id={}", id);

            // Call EchoService to process the document (adds hostname, sleeps, and converts to XML string)
            try {
                return echoService.echoXml(doc);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                log.error("Interrupted while processing XML", e);
                return "<Response><Result>ERROR</Result><Message>Processing interrupted</Message></Response>";
            } catch (IllegalArgumentException e) {
                log.error("Error processing document with EchoService", e);
                // Fallback to original response
                return "<Response>\n" +
                        "  <Result>OK</Result>\n" +
                        "  <TransactionId>" + id + "</TransactionId>\n" +
                        "</Response>";
            }
        } catch (Exception e) {
            log.warn("Malformed or unparsable XML", e);
            return "<Response><Result>ERROR</Result><Message>Malformed XML</Message></Response>";
        }
    }
}
