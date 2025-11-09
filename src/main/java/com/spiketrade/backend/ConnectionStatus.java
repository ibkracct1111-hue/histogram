package com.spiketrade.backend;

import java.time.Instant;

public class ConnectionStatus {
    public ConnectionState state;
    public boolean usingFallback;
    public String fallbackReason;
    public int consecutiveFailures;
    public Instant lastSuccessfulRequest;
    public Stats stats;
    
    public static class Stats {
        public int questradeRequests = 0;
        public int questradeFailures = 0;
        public int yahooRequests = 0;
        public int yahooFailures = 0;
        public int failovers = 0;
        public int reconnections = 0;
    }
    
    public ConnectionStatus() {
        this.state = ConnectionState.DISCONNECTED;
        this.usingFallback = false;
        this.fallbackReason = "";
        this.consecutiveFailures = 0;
        this.lastSuccessfulRequest = Instant.now();
        this.stats = new Stats();
    }
}
