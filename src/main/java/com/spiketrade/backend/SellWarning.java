package com.spiketrade.backend;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

public class SellWarning {
    public Instant timestamp;
    public String symbol;
    public double price;
    public double warningProbability;
    public IndicatorsData indicators;
    public List<SpikeRecord> spikes;
    public String reason;
    
    public SellWarning() {
        this.timestamp = Instant.now();
        this.indicators = new IndicatorsData();
        this.spikes = new ArrayList<>();
        this.warningProbability = 0.0;
        this.price = 0.0;
    }
}
