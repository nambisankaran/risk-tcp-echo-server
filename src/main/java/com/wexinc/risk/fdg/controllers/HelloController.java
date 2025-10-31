package com.wexinc.risk.fdg.controllers;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;

@RestController
public class HelloController {

    private static final Logger log = LoggerFactory.getLogger(HelloController.class);
    private static final Random random = new Random();
    
    // Cache hostname to avoid repeated network lookups
    private static final String HOSTNAME = getHostname();
    
    private static String getHostname() {
        try {
            return InetAddress.getLocalHost().getHostName();
        } catch (UnknownHostException e) {
            log.warn("Unable to determine hostname, using 'unknown'", e);
            return "unknown";
        }
    }

    @GetMapping("/hello")
    public Map<String, String> hello() throws InterruptedException {
        log.info("Request entered hello() method. Hostname: {}", HOSTNAME);
        
        // Random delay between 20ms and 60ms
        int delayMs = 20 + random.nextInt(41); // 20 + random(0-40) = 20-60ms
        Thread.sleep(delayMs);
        
        // Return JSON response with message, timestamp, and hostname
        Map<String, String> response = new HashMap<>();
        response.put("message", "hello world");
        response.put("timestamp", Instant.now().toString());
        response.put("hostname", HOSTNAME);
        
        log.info("Request exiting hello() method. Hostname: {}", HOSTNAME);
        return response;
    }
}

