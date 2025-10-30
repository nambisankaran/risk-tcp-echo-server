package com.wexinc.risk.fdg.controllers;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;

@RestController
public class HelloController {

    private static final Random random = new Random();

    @GetMapping("/hello")
    public Map<String, String> hello() throws InterruptedException {
        // Random delay between 20ms and 60ms
        int delayMs = 20 + random.nextInt(41); // 20 + random(0-40) = 20-60ms
        Thread.sleep(delayMs);
        
        // Return JSON response with message and timestamp
        Map<String, String> response = new HashMap<>();
        response.put("message", "hello world");
        response.put("timestamp", Instant.now().toString());
        return response;
    }
}

