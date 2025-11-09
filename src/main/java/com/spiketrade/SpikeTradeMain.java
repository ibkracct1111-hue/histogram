package com.spiketrade;

import com.spiketrade.backend.BackendServer;
import javafx.application.Application;

public class SpikeTradeMain {
    public static void main(String[] args) {
        // Configure JavaFX for software rendering to avoid GLIBC compatibility issues
        System.setProperty("prism.order", "sw");
        System.setProperty("prism.verbose", "true");
        System.setProperty("javafx.verbose", "true");
        
        System.out.println("=== SpikeTrade Professional ===");
        System.out.println("100% Java Application");
        System.out.println("Version: 2.0.0");
        System.out.println("JavaFX Rendering: Software (SW) mode");
        System.out.println();
        
        Thread backendThread = new Thread(() -> {
            try {
                System.out.println("Starting backend gRPC server...");
                BackendServer.main(new String[0]);
            } catch (Exception e) {
                System.err.println("Backend server error: " + e.getMessage());
                e.printStackTrace();
            }
        });
        backendThread.setDaemon(false);
        backendThread.setName("BackendServer");
        backendThread.start();
        
        try {
            Thread.sleep(2000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        
        System.out.println("Starting JavaFX GUI...");
        Application.launch(SpikeTradeApp.class, args);
    }
}
