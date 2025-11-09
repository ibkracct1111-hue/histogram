package com.spiketrade.backend;

import java.time.Instant;

public class Trade {
    public String symbol;
    public double entryPrice;
    public double exitPrice;
    public int shares;
    public Instant entryTime;
    public Instant exitTime;
    public double profitLoss;
    public double profitLossPct;
    public boolean isOpen;
    
    public double predictedGainTarget;
    public int predictedTimeToTargetMinutes;
    public double predictionConfidence;
    
    public Trade() {
        this.isOpen = true;
        this.entryTime = Instant.now();
        this.predictedGainTarget = 0.0;
        this.predictedTimeToTargetMinutes = -1;
        this.predictionConfidence = 0.0;
    }
}
