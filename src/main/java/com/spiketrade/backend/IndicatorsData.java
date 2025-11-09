package com.spiketrade.backend;

public class IndicatorsData {
    // Legacy indicators (keep for backward compatibility)
    public double rsi;
    public double obv;
    public double mfi;
    public double vwap;
    public double bollingerUpper;
    public double bollingerLower;
    public double bollingerPosition;
    public double percentB;
    public double priceRoc;
    public double rsiRoc;
    public double obvRoc;
    public double mfiRoc;
    public double bollingerPosRoc;
    public double percentBRoc;
    public double vwapRoc;
    public double volumeRoc;
    
    // NEW INDICATORS for high volatility, low-priced stocks
    // MACD (Moving Average Convergence Divergence)
    public double macdLine;
    public double macdSignal;
    public double macdHistogram;
    public double macdHistogramRoc;  // Histogram rate-of-change (normalized to price)
    
    // EMA (Exponential Moving Average) - multiple periods
    public double ema9;
    public double ema20;
    public double ema50;
    
    // Stochastic Oscillator
    public double stochK;  // %K line
    public double stochD;  // %D line (signal)
    
    // Relative Volume
    public double rvol;
    
    // Volume Spike Detection
    public boolean volumeSpike;
    public double volumeRatio;
    
    public IndicatorsData() {
        this.rsi = 50.0;
        this.obv = 0.0;
        this.mfi = 50.0;
        this.vwap = 0.0;
        this.bollingerUpper = 0.0;
        this.bollingerLower = 0.0;
        this.bollingerPosition = 0.0;
        this.percentB = 0.0;
        this.priceRoc = 0.0;
        this.rsiRoc = 0.0;
        this.obvRoc = 0.0;
        this.mfiRoc = 0.0;
        this.bollingerPosRoc = 0.0;
        this.percentBRoc = 0.0;
        this.vwapRoc = 0.0;
        this.volumeRoc = 0.0;
        
        // Initialize new indicators
        this.macdLine = 0.0;
        this.macdSignal = 0.0;
        this.macdHistogram = 0.0;
        this.macdHistogramRoc = 0.0;
        this.ema9 = 0.0;
        this.ema20 = 0.0;
        this.ema50 = 0.0;
        this.stochK = 50.0;
        this.stochD = 50.0;
        this.rvol = 1.0;
        this.volumeSpike = false;
        this.volumeRatio = 1.0;
    }
}
