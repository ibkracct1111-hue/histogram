package com.spiketrade.backend;

public class SpikeAnalysisConfig {
    // Legacy parameters
    public int rollingWindowHours = 24;
    public int minSpikeSamples = 10;
    public int evaluationPeriodMinutes = 60;
    public double statisticalThreshold = 2.0;
    public double qualityScoreThreshold = 0.5;
    public int retrainFrequency = 100;
    public int maxSpikeHistory = 1000;
    public double spikeCooldownStddevThreshold = 2.0;
    
    // Indicator calculation periods
    public int rsiLengthMinutes = 14;
    public int buyPeriodMinutes = 20;
    public int mfiPeriodMinutes = 10;  // Reduced from 14 for better intraday responsiveness
    public int bbLengthMinutes = 12;   // Reduced from 20 for intraday small-cap volatility
    public int vwapPeriodMinutes = 20; // Note: Now using anchored VWAP from market open, period unused
    
    // Individual spike ROC Z-thresholds
    public double spikePriceRocZThreshold = 1.5;
    public double spikeRsiRocZThreshold = 1.5;
    public double spikeObvRocZThreshold = 1.5;
    public double spikeMfiRocZThreshold = 1.5;
    public double spikePercentBRocZThreshold = 1.5;
    public double spikeVwapRocZThreshold = 1.5;
    public double spikeVolumeRocZThreshold = 1.5;
    
    // Regular ROC thresholds (absolute %)
    public double regularPriceRocThreshold = 0.5;
    public double regularRsiRocThreshold = 0.5;
    public double regularObvRocThreshold = 0.3;
    public double regularMfiRocThreshold = 0.3;
    public double regularPercentBRocThreshold = 1.0;
    public double regularVwapRocThreshold = 0.5;
    public double regularVolumeRocThreshold = 10.0;
    
    // Regular ROC periods (minutes)
    public int regularPriceRocPeriod = 20;
    public int regularRsiRocPeriod = 14;
    public int regularObvRocPeriod = 20;
    public int regularMfiRocPeriod = 14;
    public int regularPercentBRocPeriod = 20;
    public int regularVwapRocPeriod = 20;
    public int regularVolumeRocPeriod = 20;
    
    // Signal Rules (which indicators/conditions to include)
    public boolean enablePriceRocSpike = true;
    public boolean enableRsiRocSpike = true;
    public boolean enableObvRocSpike = true;
    public boolean enableMfiRocSpike = true;
    public boolean enablePercentBRocSpike = true;
    public boolean enableVwapRocSpike = true;
    public boolean enableVolumeRocSpike = true;
    public boolean enableAdxIndicator = false;
    public boolean useMlSpikes = false;
    
    // ===== NEW PENNY STOCK INDICATORS =====
    // Enable/disable flags for penny stock indicators
    public boolean enableMacdHistogramRoc = true;  // Predictive MACD histogram rate-of-change
    public boolean enableStochasticIndicator = true;
    public boolean enableRvolIndicator = true;
    public boolean enableEmaIndicator = true;
    public boolean enableEmaTrendFilter = true;  // Filter out trades when price below all EMAs
    
    // MACD periods (optimized for volatile 1-minute candles)
    public int macdFastPeriod = 8;
    public int macdSlowPeriod = 17;
    public int macdSignalPeriod = 9;
    
    // MACD Histogram ROC threshold (as % of price) - predictive convergence detection
    public double macdHistogramRocThreshold = 0.5;  // 0.5% of price per bar = bullish acceleration
    
    // Stochastic periods and thresholds
    public int stochasticPeriod = 14;
    public int stochasticKSmooth = 3;
    public int stochasticDSmooth = 3;
    public double stochasticOversoldThreshold = 20.0;  // Below this = oversold (good for mean reversion)
    public double stochasticOverboughtThreshold = 80.0;  // Above this = overbought
    
    // Relative Volume (RVOL) settings
    public int rvolPeriod = 20;
    public double rvolThreshold = 2.0;  // RVOL > 2.0 indicates unusual volume activity
    
    // EMA periods
    public int ema9Period = 9;
    public int ema20Period = 20;
    public int ema50Period = 50;
    
    // Volume spike detection
    public double volumeSpikeThreshold = 2.0;  // Current volume / avg volume > 2.0
    
    // Trading parameters
    public double comboSignalThreshold = 0.7;
    public double highProbThreshold = 0.8;
    public double stopLossPct = 0.02;
    public boolean enableCooldowns = true;
}
