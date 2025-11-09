package com.spiketrade.backend;

import java.time.Instant;

public class Quote {
    public String symbol;
    public double price;
    public long volume;
    public double bid;
    public double ask;
    public Instant timestamp;
    
    public Quote() {
        this.timestamp = Instant.now();
    }
}
