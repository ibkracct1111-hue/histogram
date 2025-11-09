package com.spiketrade.backend;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

public class BuySignal {
    public Instant timestamp;
    public String symbol;
    public double price;
    public double signalProbability;
    public IndicatorsData indicators;
    public List<SpikeRecord> spikes;
    public String reason;
    
    public double predictedGainTarget;
    public int predictedTimeToTargetMinutes;
    public double predictionConfidence;
    public String predictionReasoning;
    
    // FIX #4: Bid-ask spread monitoring for small-cap stocks
    public double bid;
    public double ask;
    public double spreadPercent;  // (ask - bid) / midpoint * 100
    
    public BuySignal() {
        this.timestamp = Instant.now();
        this.indicators = new IndicatorsData();
        this.spikes = new ArrayList<>();
        this.signalProbability = 0.0;
        this.price = 0.0;
        this.predictedGainTarget = 0.0;
        this.predictedTimeToTargetMinutes = -1;
        this.predictionConfidence = 0.0;
        this.predictionReasoning = "";
        this.bid = 0.0;
        this.ask = 0.0;
        this.spreadPercent = 0.0;
    }
}
