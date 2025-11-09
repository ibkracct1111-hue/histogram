package com.spiketrade.backend;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

public class SellSignal {
    public Instant timestamp;
    public String symbol;
    public double price;
    public double signalProbability;
    public IndicatorsData indicators;
    public List<SpikeRecord> spikes;
    public String reason;
    
    public SellSignal() {
        this.timestamp = Instant.now();
        this.indicators = new IndicatorsData();
        this.spikes = new ArrayList<>();
        this.signalProbability = 0.0;
        this.price = 0.0;
    }
}
