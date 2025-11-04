package com.wexinc.risk.tcp.services;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

import java.io.StringWriter;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Random;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerException;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;

@Service
public class EchoService {
    private static final Logger log = LoggerFactory.getLogger(EchoService.class);
    private static final Random random = new Random();
    
    // Cache TransformerFactory (thread-safe, can be reused)
    private static final TransformerFactory transformerFactory = TransformerFactory.newInstance();
    
    // Cache hostname to avoid repeated network lookups
    private static final String HOSTNAME = getHostname();
    
    // ThreadLocal for Transformer (not thread-safe, but factory creation is expensive)
    private static final ThreadLocal<Transformer> transformerThreadLocal = ThreadLocal.withInitial(() -> {
        try {
            return transformerFactory.newTransformer();
        } catch (TransformerException e) {
            log.error("Failed to create Transformer", e);
            throw new RuntimeException("Failed to initialize Transformer", e);
        }
    });
    
    private static String getHostname() {
        try {
            return InetAddress.getLocalHost().getHostName();
        } catch (UnknownHostException e) {
            log.warn("Unable to determine hostname, using 'unknown'", e);
            return "unknown";
        }
    }

    /**
     * Echoes back the input message.
     *
     * @param message the message to echo
     * @return the same message that was provided as input
     */
    public String echo(String message) {
        return message;
    }

    /**
     * Echoes back the input XML document with a hostname element added as an XML string.
     *
     * @param document the XML document to echo
     * @return the XML document with a hostname element added as a string
     * @throws InterruptedException if the thread is interrupted during sleep
     * @throws IllegalArgumentException if the document cannot be converted to XML string
     */
    public String echoXml(Document document) throws InterruptedException {
        // Random delay between 20ms and 50ms
        int delayMs = 20 + random.nextInt(31); // 20 + random(0-30) = 20-50ms
        Thread.sleep(delayMs);
        
        // Add hostname element (using cached hostname)
        Element rootElement = document.getDocumentElement();
        Element hostnameElement = document.createElement("hostname");
        hostnameElement.setTextContent(HOSTNAME);
        rootElement.appendChild(hostnameElement);
        
        log.debug("Echoed XML document with root element: {} and hostname: {}", 
                 rootElement.getNodeName(), HOSTNAME);
        
        // Convert Document to XML string using cached Transformer
        try {
            Transformer transformer = transformerThreadLocal.get();
            DOMSource source = new DOMSource(document);
            StringWriter writer = new StringWriter();
            StreamResult result = new StreamResult(writer);
            transformer.transform(source, result);
            return writer.toString();
        } catch (TransformerException e) {
            log.error("Error converting Document to XML string", e);
            throw new IllegalArgumentException("Error converting Document to XML: " + e.getMessage(), e);
        }
    }
}

