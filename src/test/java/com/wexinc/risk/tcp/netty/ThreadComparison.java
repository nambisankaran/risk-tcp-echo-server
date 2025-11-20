package com.wexinc.risk.tcp.netty;
import java.util.concurrent.*;
import java.time.Duration;
import java.time.Instant;

public class ThreadComparison {

    public static void main(String[] args) throws Exception {
        int taskCount = 10_000; // Try increasing this number later

        System.out.println("=== Platform Threads ===");
        runTest(taskCount, Executors.newFixedThreadPool(100)); // Traditional threads

        System.out.println("\n=== Virtual Threads ===");
        runTest(taskCount, Executors.newVirtualThreadPerTaskExecutor()); // Java 21+
    }

    private static void runTest(int taskCount, ExecutorService executor) throws Exception {
        Instant start = Instant.now();

        try (executor) {
            for (int i = 0; i < taskCount; i++) {
                executor.submit(() -> {
                    // Simulate blocking I/O
                    try {
                        Thread.sleep(100); // each task "waits" 100ms
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                    return null;
                });
            }
        } // Automatically waits for all tasks to finish (try-with-resources)

        Instant end = Instant.now();
        System.out.println("Completed " + taskCount + " tasks in " +
                Duration.between(start, end).toMillis() + " ms");
    }
}