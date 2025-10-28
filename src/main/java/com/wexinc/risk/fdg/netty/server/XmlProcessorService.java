package com.wexinc.risk.fdg.netty.server;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.w3c.dom.Document;
import org.w3c.dom.NodeList;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;

@Service
public class XmlProcessorService {
    private static final Logger log = LoggerFactory.getLogger(XmlProcessorService.class);

    /**
     * Process an incoming XML message (raw string). Return XML response string.
     * Replace with your Safer Payments emulation logic: fields, codes, delays, etc.
     */
    public String process(String xml) {
        try {
            // Basic safe parse (no schema validation)
            DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
            f.setNamespaceAware(true);
            DocumentBuilder db = f.newDocumentBuilder();
            Document doc = db.parse(new ByteArrayInputStream(xml.getBytes()));

            // Example: extract <Transaction><Id>
            NodeList ids = doc.getElementsByTagName("Id");
            String id = ids.getLength() > 0 ? ids.item(0).getTextContent() : "UNKNOWN";

            log.info("Processed transaction id={}", id);

            // Example response: tailor to the real MCI response structure you need
            return "<Response>\n" +
                    "  <Result>OK</Result>\n" +
                    "  <TransactionId>" + id + "</TransactionId>\n" +
                    "</Response>";
        } catch (Exception e) {
            log.warn("Malformed or unparsable XML", e);
            return "<Response><Result>ERROR</Result><Message>Malformed XML</Message></Response>";
        }
    }
}
