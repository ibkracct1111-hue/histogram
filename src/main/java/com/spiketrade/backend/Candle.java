package com.spiketrade.backend;

import java.time.Instant;

public class Candle {
    public Instant timestamp;
    public double open;
    public double high;
    public double low;
    public double close;
    public long volume;
    
    public Candle() {
        this.timestamp = Instant.now();
    }
    
    public Candle(Instant timestamp, double open, double high, double low, double close, long volume) {
        this.timestamp = timestamp;
        this.open = open;
        this.high = high;
        this.low = low;
        this.close = close;
        this.volume = volume;
    }
}
