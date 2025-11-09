package com.spiketrade.backend;

import java.time.Instant;

public class SpikeRecord {
    public Instant timestamp;
    public String symbol;
    public String spikeType;
    public double magnitude;
    public int duration;
    public double priceAtSpike;
    public long volumeAtSpike;
    public double rsiAtSpike;
    public double bollingerPosition;
    public double marketVolatility;
    public int timeOfDay;
    public int dayOfWeek;
    
    public IndicatorsData indicators;
    
    public Boolean outcomeProfitable;
    public Double outcomeScore;
    public Double statisticalZScore;
    public String trendContext;
    public Double spikeQualityScore;
    
    public boolean isRootSpike;
    public double rootSpikeScore;
    public boolean usedForSignal;
    
    public SpikeRecord() {
        this.timestamp = Instant.now();
        this.indicators = new IndicatorsData();
        this.isRootSpike = false;
        this.usedForSignal = false;
        this.rootSpikeScore = 0.0;
        this.duration = 0;
    }
}
