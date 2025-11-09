package com.spiketrade.backend;

import io.grpc.Server;
import io.grpc.ServerBuilder;
import java.io.IOException;

public class BackendServer {
    private Server server;
    private TradingServiceImpl tradingService;
    
    public static void main(String[] args) {
        BackendServer server = new BackendServer();
        server.start(args);
        server.blockUntilShutdown();
    }
    
    public void start(String[] args) {
        try {
            System.out.println("=== SpikeTrade Java Backend ===");
            System.out.println("Version: 1.0.0");
            System.out.println("Migrated from C++ to Java");
            System.out.println();
            
            ConfigValidator configValidator = new ConfigValidator();
            if (!configValidator.loadFromJson("trading_settings.json")) {
                System.out.println("Warning: Could not load trading_settings.json, using defaults");
            }
            
            TradingConfig config = configValidator.getConfig();
            
            // Validate configuration (all parameters must be positive except RSI thresholds)
            if (!configValidator.validateTradingConfig(config)) {
                System.err.println("WARNING: Configuration contains invalid values!");
                System.err.println("Please review and fix the trading_settings.json file.");
                System.err.println("Continuing with current values, but this may cause issues.");
            }
            
            System.out.println("Configuration loaded:");
            System.out.println("  - Data points: " + config.dataPoints);
            System.out.println("  - Warmup points: " + config.warmupDataPoints);
            System.out.println("  - Combo signal threshold: " + config.comboSignalThreshold);
            System.out.println();
            
            SpikeAnalysisConfig spikeConfig = new SpikeAnalysisConfig();
            spikeConfig.rollingWindowHours = 24;
            spikeConfig.statisticalThreshold = 2.0;
            spikeConfig.spikeCooldownStddevThreshold = config.spikeCooldownStddevThreshold;
            
            SpikeAnalyzer analyzer = new SpikeAnalyzer(spikeConfig);
            System.out.println("Spike analyzer initialized");
            
            String refreshToken = "";
            if (args.length > 0) {
                refreshToken = args[0];
            }
            
            QuestradeClient questradeClient = new QuestradeClient(refreshToken);
            System.out.println("Questrade client initialized");
            System.out.println();
            
            tradingService = new TradingServiceImpl(questradeClient, analyzer, configValidator);
            
            int port = 50051;
            server = ServerBuilder.forPort(port)
                .addService(tradingService)
                .build()
                .start();
            
            System.out.println("✓ gRPC server listening on localhost:" + port);
            System.out.println("Backend ready. Waiting for gRPC connections...");
            System.out.println("Press Ctrl+C to stop");
            System.out.println();
            
            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                System.err.println();
                System.err.println("Shutdown signal received, stopping server...");
                BackendServer.this.stop();
                System.err.println("Server stopped gracefully");
            }));
            
        } catch (IOException e) {
            throw new RuntimeException("Failed to start server", e);
        }
    }
    
    public void stop() {
        if (tradingService != null) {
            tradingService.shutdown();
        }
        if (server != null) {
            server.shutdown();
        }
    }
    
    public void blockUntilShutdown() {
        if (server != null) {
            try {
                server.awaitTermination();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }
}
