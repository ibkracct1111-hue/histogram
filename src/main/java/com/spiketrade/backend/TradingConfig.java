package com.spiketrade.backend;

public class TradingConfig {
    // Window parameters
    public int buyPeriodMinutes = 20;
    public int bbLengthMinutes = 25;
    public int rsiLengthMinutes = 36;
    public int priceRocPeriodMinutes = 20;
    public int obvRocPeriodMinutes = 20;
    public int mfiPeriodMinutes = 14;
    public int mfiRocPeriodMinutes = 14;
    public int vwapPeriodMinutes = 10;
    public int dataPoints = 200;
    public int warmupDataPoints = 100;
    
    // Timeframe multiplier for candle aggregation
    public int timeframeMultiplier = 1;  // 1=1min, 10=10min, 30=30min, 60=1hour, 180=3hours
    
    // Spike ROC Threshold parameters (Z-score based)
    public double spikePriceRocZThreshold = 1.0;
    public double spikeRsiRocZThreshold = 0.5;
    public double spikeObvRocZThreshold = 0.5;
    public double spikeMfiRocZThreshold = 0.6;
    public double spikePercentBRocZThreshold = 0.5;
    public double spikeVwapRocZThreshold = 0.5;
    public double spikeVolumeRocZThreshold = 0.5;
    
    // Regular ROC Threshold parameters (absolute %)
    public double regularPriceRocThreshold = 2.0;
    public double regularRsiRocThreshold = 5.0;
    public double regularObvRocThreshold = 10.0;
    public double regularMfiRocThreshold = 5.0;
    public double regularPercentBRocThreshold = 15.0;
    public double regularVwapRocThreshold = 1.5;
    public double regularVolumeRocThreshold = 20.0;
    
    // Regular ROC Period parameters (minutes)
    public int regularPriceRocPeriod = 20;
    public int regularRsiRocPeriod = 14;
    public int regularObvRocPeriod = 20;
    public int regularMfiRocPeriod = 14;
    public int regularPercentBRocPeriod = 20;
    public int regularVwapRocPeriod = 10;
    public int regularVolumeRocPeriod = 20;
    
    public double comboSignalThreshold = 0.7;
    public double highProbThreshold = 0.5;
    public double stopLossPct = 0.02;
    public double initialProfitFloorPct = 0.03;
    public double subsequentProfitFloorPct = 0.02;
    public double spikeCooldownStddevThreshold = 2.0;
    
    // Trading parameters
    public double equityPerTrade = 1000.0;
    public double maxOpenTrades = 5.0;
    public double totalEquityAvailable = 10000.0;
    
    // Prediction parameters
    public double targetGainPercent = 2.0;
    
    // Boolean flags
    public boolean enablePriceRocSpike = true;
    public boolean enableRsiRocSpike = true;
    public boolean enableObvRocSpike = true;
    public boolean enableMfiRocSpike = true;
    public boolean enablePercentBRocSpike = true;
    public boolean enableVwapRocSpike = true;
    public boolean useMlSpikes = true;
    public boolean enableCooldowns = true;
    public boolean enableAdxIndicator = true;
    public boolean enableVolumeRocSpike = true;
}