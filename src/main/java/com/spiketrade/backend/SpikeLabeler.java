package com.spiketrade.backend;

public class SpikeLabeler {
    
    public void labelSpike(SpikeRecord spike, double futurePrice) {
        double profitPct = ((futurePrice - spike.priceAtSpike) / spike.priceAtSpike) * 100.0;
        spike.outcomeProfitable = profitPct > 0.5;
        spike.outcomeScore = profitPct;
    }
    
    public boolean wasSpikeProfitable(SpikeRecord spike, double entryPrice, double exitPrice) {
        double profitPct = ((exitPrice - entryPrice) / entryPrice) * 100.0;
        return profitPct > 0.5;
    }
}
