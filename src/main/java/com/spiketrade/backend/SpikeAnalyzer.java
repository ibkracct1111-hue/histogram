package com.spiketrade.backend;

import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.ZoneId;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public class SpikeAnalyzer {
    private SpikeAnalysisConfig config;
    private final Map<String, Deque<Candle>> candleData;
    private final Map<String, List<SpikeRecord>> spikeHistory;
    private final Object lock = new Object();
    private final PredictionEngine predictionEngine;
    private double targetGainPercent = 2.0;
    
    public SpikeAnalyzer(SpikeAnalysisConfig config) {
        this.config = config;
        this.candleData = new ConcurrentHashMap<>();
        this.spikeHistory = new ConcurrentHashMap<>();
        this.predictionEngine = new PredictionEngine();
    }
    
    public void setTargetGainPercent(double targetGainPercent) {
        synchronized (lock) {
            this.targetGainPercent = targetGainPercent;
        }
    }
    
    public double getTargetGainPercent() {
        synchronized (lock) {
            return this.targetGainPercent;
        }
    }
    
    public void updateConfig(SpikeAnalysisConfig newConfig) {
        synchronized (lock) {
            this.config = newConfig;
            System.out.println("SpikeAnalyzer config updated:");
            System.out.println("  - Statistical threshold: " + config.statisticalThreshold);
            System.out.println("  - Quality score threshold: " + config.qualityScoreThreshold);
            System.out.println("  - Spike cooldown threshold: " + config.spikeCooldownStddevThreshold);
        }
    }
    
    public SpikeAnalysisConfig getConfig() {
        synchronized (lock) {
            return config;
        }
    }
    
    public void addCandle(String symbol, Candle candle) {
        synchronized (lock) {
            candleData.putIfAbsent(symbol, new ArrayDeque<>());
            Deque<Candle> candles = candleData.get(symbol);
            candles.addLast(candle);
            
            if (candles.size() > 500) {
                candles.removeFirst();
            }
        }
    }
    
    // FIX #5: Calculate 20-bar average volume for liquidity filtering
    public double getAverageVolume(String symbol) {
        synchronized (lock) {
            if (!candleData.containsKey(symbol)) return 0.0;
            
            Deque<Candle> candles = candleData.get(symbol);
            if (candles.size() < 20) return 0.0;
            
            // Get last 20 candles
            List<Candle> recentCandles = new ArrayList<>(candles);
            int startIdx = Math.max(0, recentCandles.size() - 20);
            List<Candle> last20 = recentCandles.subList(startIdx, recentCandles.size());
            
            long totalVolume = 0;
            for (Candle c : last20) {
                totalVolume += c.volume;
            }
            
            return totalVolume / 20.0;
        }
    }
    
    public List<SpikeRecord> detectSpikes(String symbol) {
        synchronized (lock) {
            List<SpikeRecord> spikes = new ArrayList<>();
            
            if (!candleData.containsKey(symbol)) return spikes;
            Deque<Candle> candles = candleData.get(symbol);
            if (candles.size() < 50) return spikes;
            
            List<Double> priceRocs = new ArrayList<>();
            List<Double> closes = new ArrayList<>();
            for (Candle c : candles) {
                closes.add(c.close);
            }
            
            for (int i = 20; i < closes.size(); i++) {
                double roc = ((closes.get(i) - closes.get(i - 20)) / closes.get(i - 20)) * 100.0;
                priceRocs.add(roc);
            }
            
            double zScore = calculateZScore(priceRocs);
            
            if (Math.abs(zScore) > config.statisticalThreshold) {
                Candle lastCandle = ((ArrayDeque<Candle>) candles).getLast();
                SpikeRecord spike = new SpikeRecord();
                spike.timestamp = lastCandle.timestamp;
                spike.symbol = symbol;
                spike.spikeType = "price_roc";
                spike.magnitude = zScore;
                spike.priceAtSpike = lastCandle.close;
                spike.volumeAtSpike = lastCandle.volume;
                spike.statisticalZScore = zScore;
                spike.isRootSpike = false;
                spike.usedForSignal = false;
                
                spikes.add(spike);
            }
            
            return spikes;
        }
    }
    
    public BuySignal analyzeBuySignal(String symbol) {
        synchronized (lock) {
            if (!candleData.containsKey(symbol)) return null;
            
            Deque<Candle> candles = candleData.get(symbol);
            if (candles.size() < 100) return null;  // Need enough data
            
            List<Double> closes = new ArrayList<>();
            List<Double> volumes = new ArrayList<>();
            List<Candle> candleList = new ArrayList<>(candles);
            
            for (Candle c : candleList) {
                closes.add(c.close);
                volumes.add((double) c.volume);
            }
            
            // Calculate all indicators using configured periods
            double rsi = calculateRSI(closes, config.rsiLengthMinutes);
            double mfi = calculateMFI(candleList, config.mfiPeriodMinutes);
            double priceRoc = calculateROC(closes, config.regularPriceRocPeriod);
            double rsiRoc = calculateROC(calculateRSIValues(closes, config.rsiLengthMinutes), config.regularRsiRocPeriod);
            double volumeRoc = calculateROC(volumes, config.regularVolumeRocPeriod);
            
            // Calculate OBV and its ROC
            List<Double> obvValues = new ArrayList<>();
            double obv = 0;
            for (int i = 1; i < candleList.size(); i++) {
                obv += (candleList.get(i).close > candleList.get(i - 1).close) 
                    ? candleList.get(i).volume 
                    : -candleList.get(i).volume;
                obvValues.add(obv);
            }
            double obvRoc = calculateROC(obvValues, config.regularObvRocPeriod);
            
            // Calculate MFI ROC
            List<Double> mfiValues = calculateMFIValues(candleList, config.mfiPeriodMinutes);
            double mfiRoc = calculateROC(mfiValues, config.regularMfiRocPeriod);
            
            // Calculate Bollinger Bands %B
            List<Double> percentBValues = calculateBollingerPercentB(closes, config.bbLengthMinutes);
            double percentBRoc = calculateROC(percentBValues, config.regularPercentBRocPeriod);
            
            // Calculate VWAP
            List<Double> vwapValues = calculateVWAP(candleList, config.vwapPeriodMinutes);
            double vwapRoc = calculateROC(vwapValues, config.regularVwapRocPeriod);
            
            // ===== CALCULATE NEW PENNY STOCK INDICATORS FOR SIGNAL LOGIC =====
            
            // MACD - use configured periods (optimized for volatile 1-min candles)
            double[] macd = calculateMACD(closes, config.macdFastPeriod, config.macdSlowPeriod, config.macdSignalPeriod);
            double macdLine = macd[0];
            double macdSignal = macd[1];
            double macdHistogram = macd[2];
            
            // Calculate MACD Histogram ROC (predictive convergence indicator)
            // Formula: r_t = (H_t - H_{t-1}) / P_t
            // This measures how quickly the histogram is converging (bullish acceleration)
            double macdHistogramRoc = 0.0;
            if (closes.size() >= 2) {
                // Get previous histogram by calculating MACD for the window excluding last candle
                List<Double> closesMinusOne = closes.subList(0, closes.size() - 1);
                if (closesMinusOne.size() >= Math.max(config.macdFastPeriod, config.macdSlowPeriod)) {
                    double[] macdPrev = calculateMACD(closesMinusOne, config.macdFastPeriod, config.macdSlowPeriod, config.macdSignalPeriod);
                    double macdHistogramPrev = macdPrev[2];
                    
                    // Calculate discrete rate of change
                    double deltaH = macdHistogram - macdHistogramPrev;
                    
                    // Normalize to current price (as % of price)
                    double currentPrice = closes.get(closes.size() - 1);
                    macdHistogramRoc = deltaH / currentPrice;
                }
            }
            
            // EMAs - use configured periods
            double ema9 = calculateEMA(closes, config.ema9Period);
            double ema20 = calculateEMA(closes, config.ema20Period);
            double ema50 = calculateEMA(closes, config.ema50Period);
            
            // Stochastic Oscillator - use configured periods
            double[] stoch = calculateStochastic(candleList, config.stochasticPeriod, config.stochasticKSmooth, config.stochasticDSmooth);
            double stochK = stoch[0];
            double stochD = stoch[1];
            
            // Relative Volume - use configured period
            double rvol = calculateRVOL(candleList, config.rvolPeriod);
            
            // Volume Spike Detection - use configured threshold
            double[] volSpike = detectVolumeSpike(candleList, config.rvolPeriod, config.volumeSpikeThreshold);
            boolean hasVolumeSpike = volSpike[0] > 0;
            double volumeRatio = volSpike[1];
            
            // Current price (for EMA position checks)
            double currentPrice = closes.get(closes.size() - 1);
            
            // Current Bollinger %B value
            double percentB = percentBValues.isEmpty() ? 0.5 : percentBValues.get(percentBValues.size() - 1);
            
            // Calculate spike Z-scores using configured thresholds and periods
            double priceRocZScore = calculateZScoreForList(closes, config.regularPriceRocPeriod);
            double rsiRocZScore = calculateZScoreForList(calculateRSIValues(closes, config.rsiLengthMinutes), config.regularRsiRocPeriod);
            double obvRocZScore = calculateZScoreForList(obvValues, config.regularObvRocPeriod);
            double mfiRocZScore = calculateZScoreForList(mfiValues, config.regularMfiRocPeriod);
            double percentBRocZScore = calculateZScoreForList(percentBValues, config.regularPercentBRocPeriod);
            double vwapRocZScore = calculateZScoreForList(vwapValues, config.regularVwapRocPeriod);
            double volumeRocZScore = calculateZScoreForList(volumes, config.regularVolumeRocPeriod);
            
            // Detect spikes using individual configured thresholds
            // ONLY POSITIVE z-scores (bullish momentum) count for buy signals
            boolean priceSpike = priceRocZScore > config.spikePriceRocZThreshold;
            boolean rsiSpike = rsiRocZScore > config.spikeRsiRocZThreshold;
            boolean obvSpike = obvRocZScore > config.spikeObvRocZThreshold;
            boolean mfiSpike = mfiRocZScore > config.spikeMfiRocZThreshold;
            boolean percentBSpike = percentBRocZScore > config.spikePercentBRocZThreshold;
            boolean vwapSpike = vwapRocZScore > config.spikeVwapRocZThreshold;
            boolean volumeSpike = volumeRocZScore > config.spikeVolumeRocZThreshold;
            
            // Check if at least one spike has been detected
            if (!priceSpike && !rsiSpike && !obvSpike && !mfiSpike && !percentBSpike && !vwapSpike && !volumeSpike) {
                System.out.println(String.format("No spikes detected for %s, blocking buy signal", symbol));
                return null;
            }
            
            // ========== BUILD SIGNAL PROBABILITY RESPECTING ALL SIGNAL RULES ==========
            // Count enabled conditions and check which ones are met
            int enabledConditions = 0;
            int metConditions = 0;
            
            // 1. Spike quality check (if enabled)
            if (config.useMlSpikes) {
                enabledConditions++;
                if (priceSpike || volumeSpike || rsiSpike || obvSpike || mfiSpike || percentBSpike || vwapSpike) {
                    metConditions++;
                }
            }
            
            // 2. Price condition (if enabled)
            if (config.enablePriceRocSpike) {
                enabledConditions++;
                if (priceRoc > config.regularPriceRocThreshold) {
                    metConditions++;
                }
            }
            
            // 3. RSI condition (if enabled) - NOW USES CONFIGURED THRESHOLD
            if (config.enableRsiRocSpike) {
                enabledConditions++;
                // Check if RSI ROC exceeds configured threshold (positive momentum)
                if (rsiRoc > config.regularRsiRocThreshold) {
                    metConditions++;
                }
            }
            
            // 4. OBV condition (if enabled)
            if (config.enableObvRocSpike) {
                enabledConditions++;
                // Check if OBV ROC exceeds configured threshold (positive momentum only)
                if (obvRoc > config.regularObvRocThreshold) {
                    metConditions++;
                }
            }
            
            // 5. MFI condition (if enabled) - REMOVED restrictive volumeRoc requirement
            if (config.enableMfiRocSpike) {
                enabledConditions++;
                // MFI already incorporates volume, don't need extra volume check
                if (mfiRoc > config.regularMfiRocThreshold) {
                    metConditions++;
                }
            }
            
            // 6. Bollinger %B condition (if enabled) - NOW USING ACTUAL PERCENT B
            if (config.enablePercentBRocSpike) {
                enabledConditions++;
                // %B ROC > threshold indicates strong momentum through bands
                if (percentBRoc > config.regularPercentBRocThreshold) {
                    metConditions++;
                }
            }
            
            // 7. VWAP condition (if enabled) - NOW USING ACTUAL VWAP ROC
            if (config.enableVwapRocSpike) {
                enabledConditions++;
                // VWAP ROC > threshold indicates price moving above volume-weighted average
                if (vwapRoc > config.regularVwapRocThreshold) {
                    metConditions++;
                }
            }
            
            // 8. Volume spike condition (if enabled)
            if (config.enableVolumeRocSpike) {
                enabledConditions++;
                if (volumeSpike) {
                    metConditions++;
                }
            }
            
            // ========== GLOBAL BULLISH VALIDATOR (RESPECTS ENABLE FLAGS) ==========
            // Only check enabled indicators for bullish condition
            // Disabled indicators should not block signal generation
            if (config.enablePriceRocSpike && priceRoc <= 0) {
                return null;  // Enabled Price ROC is bearish
            }
            if (config.enableVolumeRocSpike && volumeRoc <= 0) {
                return null;  // Enabled Volume ROC is bearish
            }
            if (config.enableObvRocSpike && obvRoc <= 0) {
                return null;  // Enabled OBV ROC is bearish
            }
            if (config.enableMfiRocSpike && mfiRoc <= 0) {
                return null;  // Enabled MFI ROC is bearish
            }
            if (config.enablePercentBRocSpike && percentBRoc <= 0) {
                return null;  // Enabled Bollinger %B ROC is bearish
            }
            if (config.enableVwapRocSpike && vwapRoc <= 0) {
                return null;  // Enabled VWAP ROC is bearish
            }
            
            // ===== PENNY STOCK INDICATOR FILTERS =====
            // These are HARD REQUIREMENTS for penny stock trading, not soft probability contributors
            
            // MACD Histogram ROC Filter: Predictive convergence detection (early warning before crossover)
            // Triggers when histogram is still negative BUT accelerating toward bullish crossover
            // Formula: histogram <= 0 AND (histogram_roc >= threshold)
            // This catches bullish momentum BEFORE the MACD line crosses the signal line
            if (config.enableMacdHistogramRoc) {
                // Convert threshold from % (e.g., 0.5) to decimal (0.005)
                double thresholdDecimal = config.macdHistogramRocThreshold / 100.0;
                
                // Check predictive trigger: histogram at/below zero AND rising fast enough
                if (!(macdHistogram <= 0 && macdHistogramRoc >= thresholdDecimal)) {
                    System.out.println(String.format("Blocking buy signal for %s: MACD Histogram ROC not triggering - Histogram=%.4f, ROC=%.6f (need <=0 and >=%6f)", 
                                                     symbol, macdHistogram, macdHistogramRoc, thresholdDecimal));
                    return null;  // Predictive convergence not detected
                }
            }
            
            // Stochastic Filter: Require oversold condition (for mean reversion) if enabled
            if (config.enableStochasticIndicator && stochK >= config.stochasticOversoldThreshold) {
                System.out.println(String.format("Blocking buy signal for %s: Stochastic K (%.2f) not oversold - need < %.2f for mean reversion", 
                                                 symbol, stochK, config.stochasticOversoldThreshold));
                return null;  // Stochastic not oversold
            }
            
            // RVOL Filter: Require unusual volume activity if enabled
            if (config.enableRvolIndicator && rvol <= config.rvolThreshold) {
                System.out.println(String.format("Blocking buy signal for %s: RVOL (%.2f) too low - need > %.2f for unusual volume", 
                                                 symbol, rvol, config.rvolThreshold));
                return null;  // RVOL not high enough
            }
            
            // ===== PENNY STOCK EMA TREND FILTER =====
            // Avoid trades when price is below ALL 3 EMAs (strong downtrend)
            if (config.enableEmaTrendFilter) {
                if (ema9 > 0 && ema20 > 0 && ema50 > 0) {  // Only check if EMAs are calculated
                    if (currentPrice < ema9 && currentPrice < ema20 && currentPrice < ema50) {
                        System.out.println(String.format("Blocking buy signal for %s: Price (%.2f) below all 3 EMAs (EMA9=%.2f, EMA20=%.2f, EMA50=%.2f) - strong downtrend", 
                                                         symbol, currentPrice, ema9, ema20, ema50));
                        return null;  // Price below all EMAs indicates strong downtrend
                    }
                }
            }
            
            // FIX #3: Use proper probabilistic model instead of simple averaging
            // Create temporary indicators object for probability calculation
            IndicatorsData tempIndicators = new IndicatorsData();
            tempIndicators.rsi = rsi;
            tempIndicators.priceRoc = priceRoc;
            tempIndicators.volumeRoc = volumeRoc;
            tempIndicators.obvRoc = obvRoc;
            tempIndicators.mfiRoc = mfiRoc;
            tempIndicators.percentB = percentBValues.isEmpty() ? 0.5 : percentBValues.get(percentBValues.size() - 1);
            tempIndicators.vwapRoc = vwapRoc;
            
            // Use logistic regression-based probability calculation
            ProbabilityCalibrator calibrator = new ProbabilityCalibrator();
            double signalProbability = calibrator.calculateCalibratedProbability(tempIndicators, true);
            
            // Only generate signal if probability meets configured threshold
            if (enabledConditions == 0 || signalProbability < config.comboSignalThreshold) {
                return null;  // No signal
            }
            
            // Create buy signal
            BuySignal signal = new BuySignal();
            signal.timestamp = Instant.now();
            signal.symbol = symbol;
            signal.signalProbability = signalProbability;
            signal.reason = String.format("Buy signal: %d/%d conditions met (%.1f%% probability)", 
                                         metConditions, enabledConditions, signalProbability * 100);
            
            // Populate ALL calculated indicators
            IndicatorsData indicators = new IndicatorsData();
            indicators.rsi = rsi;
            indicators.mfi = mfi;
            indicators.priceRoc = priceRoc;
            indicators.volumeRoc = volumeRoc;
            indicators.obv = obvValues.isEmpty() ? 0 : obvValues.get(obvValues.size() - 1);
            
            // Add ROC values for all indicators
            indicators.rsiRoc = rsiRoc;
            indicators.obvRoc = obvRoc;
            indicators.mfiRoc = mfiRoc;
            
            // Add Bollinger Bands and %B values
            if (!percentBValues.isEmpty()) {
                indicators.percentB = percentBValues.get(percentBValues.size() - 1);
                indicators.percentBRoc = percentBRoc;
                indicators.bollingerPosition = indicators.percentB;  // Same as %B
                indicators.bollingerPosRoc = percentBRoc;
                
                // Calculate Bollinger upper and lower bands for current price
                int period = config.bbLengthMinutes;
                if (closes.size() >= period) {
                    double sum = 0;
                    for (int i = closes.size() - period; i < closes.size(); i++) {
                        sum += closes.get(i);
                    }
                    double sma = sum / period;
                    
                    double sqSum = 0;
                    for (int i = closes.size() - period; i < closes.size(); i++) {
                        double diff = closes.get(i) - sma;
                        sqSum += diff * diff;
                    }
                    double stdev = Math.sqrt(sqSum / period);
                    
                    indicators.bollingerUpper = sma + 2 * stdev;
                    indicators.bollingerLower = sma - 2 * stdev;
                }
            }
            
            // Add VWAP values
            if (!vwapValues.isEmpty()) {
                indicators.vwap = vwapValues.get(vwapValues.size() - 1);
                indicators.vwapRoc = vwapRoc;
            }
            
            // ===== ADD NEW PENNY STOCK INDICATORS (already calculated earlier) =====
            
            // Add MACD values (calculated earlier)
            indicators.macdLine = macdLine;
            indicators.macdSignal = macdSignal;
            indicators.macdHistogram = macdHistogram;
            indicators.macdHistogramRoc = macdHistogramRoc;
            
            // Add EMA values (calculated earlier)
            indicators.ema9 = ema9;
            indicators.ema20 = ema20;
            indicators.ema50 = ema50;
            
            // Add Stochastic values (calculated earlier)
            indicators.stochK = stochK;
            indicators.stochD = stochD;
            
            // Add Relative Volume (calculated earlier)
            indicators.rvol = rvol;
            
            // Add Volume Spike (calculated earlier)
            indicators.volumeSpike = hasVolumeSpike;
            indicators.volumeRatio = volumeRatio;
            
            signal.indicators = indicators;
            
            // Create spike records for detected spikes
            List<SpikeRecord> spikes = new ArrayList<>();
            Candle lastCandle = candleList.get(candleList.size() - 1);
            
            if (priceSpike && config.enablePriceRocSpike) {
                SpikeRecord spike = new SpikeRecord();
                spike.timestamp = lastCandle.timestamp;
                spike.symbol = symbol;
                spike.spikeType = "price_roc";
                spike.magnitude = priceRocZScore;
                spike.priceAtSpike = lastCandle.close;
                spike.volumeAtSpike = lastCandle.volume;
                spike.statisticalZScore = priceRocZScore;
                spikes.add(spike);
            }
            
            if (volumeSpike && config.enableVolumeRocSpike) {
                SpikeRecord spike = new SpikeRecord();
                spike.timestamp = lastCandle.timestamp;
                spike.symbol = symbol;
                spike.spikeType = "volume_roc";
                spike.magnitude = volumeRocZScore;
                spike.priceAtSpike = lastCandle.close;
                spike.volumeAtSpike = lastCandle.volume;
                spike.statisticalZScore = volumeRocZScore;
                spikes.add(spike);
            }
            
            signal.spikes = spikes;
            
            // Store spikes in spike history for tracking
            if (!spikes.isEmpty()) {
                spikeHistory.putIfAbsent(symbol, new ArrayList<>());
                List<SpikeRecord> history = spikeHistory.get(symbol);
                history.addAll(spikes);
                
                // Keep history limited to prevent memory issues
                if (history.size() > config.maxSpikeHistory) {
                    history.subList(0, history.size() - config.maxSpikeHistory).clear();
                }
                
                System.out.println(String.format("Recorded %d spike(s) for %s. Total spikes for symbol: %d", 
                                                spikes.size(), symbol, history.size()));
            }
            
            System.out.println(String.format("Generated buy signal for %s: probability=%.2f, conditions=%d/%d", 
                                            symbol, signalProbability, metConditions, enabledConditions));
            
            // FIX: Pass ROC periods to prediction engine for accurate timeframe calculations
            PredictionEngine.PredictionResult prediction = predictionEngine.predictTimeToTarget(
                symbol, signal, targetGainPercent,
                config.regularPriceRocPeriod,
                config.regularRsiRocPeriod,
                config.regularVolumeRocPeriod);
            
            if (prediction != null) {
                signal.predictedGainTarget = prediction.targetGainPercent;
                signal.predictedTimeToTargetMinutes = prediction.predictedMinutes;
                signal.predictionConfidence = prediction.confidence;
                signal.predictionReasoning = prediction.reasoning;
                
                System.out.println(String.format("Prediction for %s: Target %.1f%% gain in %s (confidence: %.1f%%)",
                    symbol, prediction.targetGainPercent, prediction.getFormattedTimeframe(), 
                    prediction.confidence * 100));
            }
            
            return signal;
        }
    }
    
    // Helper method to calculate RSI values series for ROC calculation
    private List<Double> calculateRSIValues(List<Double> prices, int period) {
        List<Double> rsiValues = new ArrayList<>();
        if (prices.size() < period + 1) return rsiValues;
        
        // Calculate RSI for each point where we have enough historical data
        // Using a minimal window of period+1 prices (generates period price changes)
        for (int i = period; i < prices.size(); i++) {
            // Use a sliding window of the last period+1 prices
            int windowStart = Math.max(0, i - period);
            List<Double> window = prices.subList(windowStart, i + 1);
            // Ensure we have enough data for RSI calculation
            if (window.size() >= period + 1) {
                rsiValues.add(calculateRSI(window, period));
            }
        }
        return rsiValues;
    }
    
    // Helper method to calculate MFI values series for ROC calculation
    private List<Double> calculateMFIValues(List<Candle> candles, int period) {
        List<Double> mfiValues = new ArrayList<>();
        if (candles.size() < period + 1) return mfiValues;
        
        for (int i = period; i < candles.size(); i++) {
            List<Candle> window = candles.subList(Math.max(0, i - period * 2), i + 1);
            mfiValues.add(calculateMFI(window, period));
        }
        return mfiValues;
    }
    
    public SellWarning analyzeSellWarning(String symbol) {
        synchronized (lock) {
            if (!candleData.containsKey(symbol)) return null;
            
            Deque<Candle> candles = candleData.get(symbol);
            if (candles.size() < 100) return null;
            
            // Calculate comprehensive indicators (mirroring buy signal logic)
            List<Double> closes = new ArrayList<>();
            List<Double> volumes = new ArrayList<>();
            List<Candle> candleList = new ArrayList<>(candles);
            
            for (Candle c : candleList) {
                closes.add(c.close);
                volumes.add((double) c.volume);
            }
            
            // Calculate RSI
            double rsi = calculateRSI(closes, 14);
            
            // Calculate Price ROC
            double priceRoc = calculateROC(closes, 20);
            
            // Calculate Volume ROC
            double volumeRoc = calculateROC(volumes, 20);
            
            // Calculate Z-scores for spike detection
            double priceRocZScore = calculateZScoreForList(closes, 20);
            double volumeRocZScore = calculateZScoreForList(volumes, 20);
            
            // Spike detection (negative spikes indicate sharp drops)
            boolean priceDownSpike = priceRocZScore < -1.5;
            boolean volumeSpike = Math.abs(volumeRocZScore) > 1.5;
            
            // Overbought condition (opposite of oversold for buy signals)
            boolean rsiOverbought = rsi > 60;
            
            // Composite sell warning probability (mirrors buy signal logic with inverted conditions)
            double warningProbability = 0.0;
            int conditions = 0;
            
            // 1. Spike quality (negative price spike or volume spike)
            if (priceDownSpike || volumeSpike) {
                warningProbability += 0.30;
                conditions++;
            }
            
            // 2. Price condition (negative price ROC indicates downtrend)
            if (priceRoc < -0.5) {
                warningProbability += 0.15;
                conditions++;
            }
            
            // 3. RSI overbought condition
            if (rsiOverbought) {
                warningProbability += 0.15;
                conditions++;
            }
            
            // 4. Volume condition (declining volume with falling price)
            if (volumeRoc < -0.3) {
                warningProbability += 0.10;
                conditions++;
            }
            
            // 5. Money flow (negative volume and price momentum)
            if (volumeRoc < 0 && priceRoc < 0) {
                warningProbability += 0.10;
                conditions++;
            }
            
            // 6. Momentum condition (strong negative price movement)
            if (priceRoc < -1.0) {
                warningProbability += 0.10;
                conditions++;
            }
            
            // 7. Combined negative momentum
            if (priceRoc < 0 && volumeRoc < 0) {
                warningProbability += 0.05;
                conditions++;
            }
            
            // 8. Trend strength (large absolute price movement)
            if (Math.abs(priceRoc) > 1.0) {
                warningProbability += 0.05;
                conditions++;
            }
            
            // 9. Volume spike with negative price movement
            if (volumeSpike && priceRoc < 0) {
                warningProbability += 0.10;
                conditions++;
            }
            
            // Threshold for sell warning (using similar threshold to buy signals ~0.7)
            if (warningProbability >= 0.5) {
                SellWarning warning = new SellWarning();
                warning.timestamp = Instant.now();
                warning.symbol = symbol;
                
                // Create full indicators data
                IndicatorsData indicators = new IndicatorsData();
                indicators.rsi = rsi;
                indicators.priceRoc = priceRoc;
                indicators.volumeRoc = volumeRoc;
                indicators.mfi = calculateMFI(candleList, 14);
                
                // Calculate OBV
                double obv = 0;
                for (int i = 1; i < candleList.size(); i++) {
                    obv += (candleList.get(i).close > candleList.get(i - 1).close) 
                        ? candleList.get(i).volume 
                        : -candleList.get(i).volume;
                }
                indicators.obv = obv;
                
                warning.indicators = indicators;
                
                Candle lastCandle = candleList.get(candleList.size() - 1);
                warning.price = lastCandle.close;
                warning.warningProbability = Math.min(warningProbability, 1.0);
                warning.reason = String.format("Sell warning: %d bearish conditions detected (%.1f%% probability)", 
                                              conditions, warningProbability * 100);
                
                return warning;
            }
            
            return null;
        }
    }
    
    private double calculateZScoreForList(List<Double> values, int period) {
        if (values.size() < period + 1) return 0.0;
        
        List<Double> rocs = new ArrayList<>();
        for (int i = period; i < values.size(); i++) {
            double roc = ((values.get(i) - values.get(i - period)) / values.get(i - period)) * 100.0;
            rocs.add(roc);
        }
        
        if (rocs.isEmpty()) return 0.0;
        
        double sum = 0;
        for (double v : rocs) {
            sum += v;
        }
        double mean = sum / rocs.size();
        
        double sqSum = 0;
        for (double v : rocs) {
            sqSum += (v - mean) * (v - mean);
        }
        double stdev = Math.sqrt(sqSum / rocs.size());
        
        if (stdev == 0) return 0.0;
        return (rocs.get(rocs.size() - 1) - mean) / stdev;
    }
    
    public IndicatorsData calculateIndicators(String symbol) {
        synchronized (lock) {
            IndicatorsData ind = new IndicatorsData();
            if (!candleData.containsKey(symbol)) return ind;
            
            Deque<Candle> candles = candleData.get(symbol);
            if (candles.isEmpty()) return ind;
            
            List<Double> closes = new ArrayList<>();
            List<Double> volumes = new ArrayList<>();
            List<Candle> candleList = new ArrayList<>(candles);
            
            for (Candle c : candleList) {
                closes.add(c.close);
                volumes.add((double) c.volume);
            }
            
            // Calculate basic indicators
            ind.rsi = calculateRSI(closes, config.rsiLengthMinutes);
            ind.mfi = calculateMFI(candleList, config.mfiPeriodMinutes);
            ind.priceRoc = calculateROC(closes, config.regularPriceRocPeriod);
            ind.volumeRoc = calculateROC(volumes, config.regularVolumeRocPeriod);
            
            // Calculate OBV and its ROC
            List<Double> obvValues = new ArrayList<>();
            double obv = 0;
            for (int i = 1; i < candleList.size(); i++) {
                obv += (candleList.get(i).close > candleList.get(i - 1).close) 
                    ? candleList.get(i).volume 
                    : -candleList.get(i).volume;
                obvValues.add(obv);
            }
            ind.obv = obv;
            ind.obvRoc = calculateROC(obvValues, config.regularObvRocPeriod);
            
            // Calculate RSI ROC
            List<Double> rsiValues = calculateRSIValues(closes, config.rsiLengthMinutes);
            ind.rsiRoc = calculateROC(rsiValues, config.regularRsiRocPeriod);
            
            // Calculate MFI ROC
            List<Double> mfiValues = calculateMFIValues(candleList, config.mfiPeriodMinutes);
            ind.mfiRoc = calculateROC(mfiValues, config.regularMfiRocPeriod);
            
            // Calculate Bollinger Bands and %B
            List<Double> percentBValues = calculateBollingerPercentB(closes, config.bbLengthMinutes);
            if (!percentBValues.isEmpty()) {
                ind.percentB = percentBValues.get(percentBValues.size() - 1);
                ind.percentBRoc = calculateROC(percentBValues, config.regularPercentBRocPeriod);
                
                // Calculate Bollinger position (0 = at lower band, 0.5 = at SMA, 1 = at upper band)
                ind.bollingerPosition = ind.percentB;
                ind.bollingerPosRoc = ind.percentBRoc;
            }
            
            // Calculate VWAP and its ROC
            List<Double> vwapValues = calculateVWAP(candleList, config.vwapPeriodMinutes);
            if (!vwapValues.isEmpty()) {
                ind.vwap = vwapValues.get(vwapValues.size() - 1);
                ind.vwapRoc = calculateROC(vwapValues, config.regularVwapRocPeriod);
            }
            
            // ===== NEW INDICATORS FOR HIGH VOLATILITY, LOW-PRICED STOCKS =====
            
            // Calculate MACD - use configured periods (optimized for volatile 1-min candles)
            double[] macd = calculateMACD(closes, config.macdFastPeriod, config.macdSlowPeriod, config.macdSignalPeriod);
            ind.macdLine = macd[0];
            ind.macdSignal = macd[1];
            ind.macdHistogram = macd[2];
            
            // Calculate MACD Histogram ROC (predictive convergence indicator)
            ind.macdHistogramRoc = 0.0;
            if (closes.size() >= 2) {
                List<Double> closesMinusOne = closes.subList(0, closes.size() - 1);
                if (closesMinusOne.size() >= Math.max(config.macdFastPeriod, config.macdSlowPeriod)) {
                    double[] macdPrev = calculateMACD(closesMinusOne, config.macdFastPeriod, config.macdSlowPeriod, config.macdSignalPeriod);
                    double deltaH = ind.macdHistogram - macdPrev[2];
                    double currentPrice = closes.get(closes.size() - 1);
                    ind.macdHistogramRoc = deltaH / currentPrice;
                }
            }
            
            // Calculate EMAs - use configured periods
            ind.ema9 = calculateEMA(closes, config.ema9Period);
            ind.ema20 = calculateEMA(closes, config.ema20Period);
            ind.ema50 = calculateEMA(closes, config.ema50Period);
            
            // Calculate Stochastic Oscillator - use configured periods
            double[] stoch = calculateStochastic(candleList, config.stochasticPeriod, config.stochasticKSmooth, config.stochasticDSmooth);
            ind.stochK = stoch[0];
            ind.stochD = stoch[1];
            
            // Calculate Relative Volume - use configured period
            ind.rvol = calculateRVOL(candleList, config.rvolPeriod);
            
            // Detect Volume Spike - use configured threshold
            double[] volSpike = detectVolumeSpike(candleList, config.rvolPeriod, config.volumeSpikeThreshold);
            ind.volumeSpike = volSpike[0] > 0;
            ind.volumeRatio = volSpike[1];
            
            return ind;
        }
    }
    
    private double calculateRSI(List<Double> prices, int period) {
        if (prices.size() < period + 1) return 50.0;
        
        List<Double> gains = new ArrayList<>();
        List<Double> losses = new ArrayList<>();
        
        for (int i = 1; i < prices.size(); i++) {
            double change = prices.get(i) - prices.get(i - 1);
            gains.add(change > 0 ? change : 0);
            losses.add(change < 0 ? -change : 0);
        }
        
        double avgGain = 0;
        double avgLoss = 0;
        for (int i = gains.size() - period; i < gains.size(); i++) {
            avgGain += gains.get(i);
            avgLoss += losses.get(i);
        }
        avgGain /= period;
        avgLoss /= period;
        
        if (avgLoss == 0) return 100.0;
        double rs = avgGain / avgLoss;
        return 100.0 - (100.0 / (1.0 + rs));
    }
    
    private double calculateMFI(List<Candle> candles, int period) {
        if (candles.size() < period + 1) return 50.0;
        
        List<Double> positiveFlow = new ArrayList<>();
        List<Double> negativeFlow = new ArrayList<>();
        
        for (int i = 1; i < candles.size(); i++) {
            double typicalPrice = (candles.get(i).high + candles.get(i).low + candles.get(i).close) / 3.0;
            double prevTypicalPrice = (candles.get(i - 1).high + candles.get(i - 1).low + candles.get(i - 1).close) / 3.0;
            double moneyFlow = typicalPrice * candles.get(i).volume;
            
            if (typicalPrice > prevTypicalPrice) {
                positiveFlow.add(moneyFlow);
                negativeFlow.add(0.0);
            } else {
                positiveFlow.add(0.0);
                negativeFlow.add(moneyFlow);
            }
        }
        
        double posSum = 0;
        double negSum = 0;
        for (int i = positiveFlow.size() - period; i < positiveFlow.size(); i++) {
            posSum += positiveFlow.get(i);
            negSum += negativeFlow.get(i);
        }
        
        if (negSum == 0) return 100.0;
        double moneyFlowRatio = posSum / negSum;
        return 100.0 - (100.0 / (1.0 + moneyFlowRatio));
    }
    
    // FIX #3: Calculate ATR (Average True Range) for volatility measurement
    // ATR measures market volatility and is essential for:
    // - Normalizing price movements (a 2% move means different things for different stocks)
    // - Setting dynamic stop losses (e.g., 2-3 ATRs below entry)
    // - Sizing positions properly (more volatile = smaller position)
    private double calculateATR(List<Candle> candles, int period) {
        if (candles.size() < period + 1) return 0.0;
        
        // Step 1: Calculate True Range for each candle
        // TR = max(High - Low, |High - Previous Close|, |Low - Previous Close|)
        List<Double> trueRanges = new ArrayList<>();
        
        for (int i = 1; i < candles.size(); i++) {
            Candle current = candles.get(i);
            Candle previous = candles.get(i - 1);
            
            double highLow = current.high - current.low;
            double highPrevClose = Math.abs(current.high - previous.close);
            double lowPrevClose = Math.abs(current.low - previous.close);
            
            double tr = Math.max(highLow, Math.max(highPrevClose, lowPrevClose));
            trueRanges.add(tr);
        }
        
        if (trueRanges.size() < period) return 0.0;
        
        // Step 2: Calculate ATR using Wilder's smoothing method (same as RSI)
        // First ATR = SMA of first N true ranges
        double firstATR = 0.0;
        for (int i = 0; i < period; i++) {
            firstATR += trueRanges.get(i);
        }
        firstATR /= period;
        
        // Subsequent ATR = (Previous ATR * (period - 1) + Current TR) / period
        double atr = firstATR;
        for (int i = period; i < trueRanges.size(); i++) {
            atr = ((atr * (period - 1)) + trueRanges.get(i)) / period;
        }
        
        return atr;
    }
    
    // FIX #3: Public method to get current ATR for a symbol
    public double getATR(String symbol, int period) {
        synchronized (lock) {
            if (!candleData.containsKey(symbol)) return 0.0;
            
            Deque<Candle> candles = candleData.get(symbol);
            if (candles.size() < period + 1) return 0.0;
            
            List<Candle> candleList = new ArrayList<>(candles);
            return calculateATR(candleList, period);
        }
    }
    
    private double calculateROC(List<Double> values, int period) {
        if (values.size() < 2) return 0.0;  // Need at least 2 values for ROC
        
        int idx = values.size() - 1;
        // Use the requested period, or all available data if we don't have enough
        int actualPeriod = Math.min(period, idx);
        int prevIdx = idx - actualPeriod;
        
        // Avoid division by zero
        if (Math.abs(values.get(prevIdx)) < 0.0001) return 0.0;
        
        return ((values.get(idx) - values.get(prevIdx)) / values.get(prevIdx)) * 100.0;
    }
    
    private double calculateZScore(List<Double> values) {
        if (values.size() < 2) return 0.0;
        
        double sum = 0;
        for (double v : values) {
            sum += v;
        }
        double mean = sum / values.size();
        
        double sqSum = 0;
        for (double v : values) {
            sqSum += v * v;
        }
        double stdev = Math.sqrt(sqSum / values.size() - mean * mean);
        
        if (stdev == 0) return 0.0;
        return (values.get(values.size() - 1) - mean) / stdev;
    }
    
    public int getDataPointsCollected(String symbol) {
        synchronized (lock) {
            if (!candleData.containsKey(symbol)) return 0;
            return candleData.get(symbol).size();
        }
    }
    
    public boolean isReadyForTrading(String symbol) {
        return getDataPointsCollected(symbol) >= 100;
    }
    
    public int getTotalSpikeCount(String symbol) {
        synchronized (lock) {
            if (!spikeHistory.containsKey(symbol)) return 0;
            return spikeHistory.get(symbol).size();
        }
    }
    
    // Calculate Bollinger Bands %B values over time
    private List<Double> calculateBollingerPercentB(List<Double> closes, int period) {
        List<Double> percentBValues = new ArrayList<>();
        if (closes.size() < period) return percentBValues;
        
        for (int i = period - 1; i < closes.size(); i++) {
            // Calculate SMA for this window
            double sum = 0;
            for (int j = i - period + 1; j <= i; j++) {
                sum += closes.get(j);
            }
            double sma = sum / period;
            
            // Calculate standard deviation
            double sqSum = 0;
            for (int j = i - period + 1; j <= i; j++) {
                double diff = closes.get(j) - sma;
                sqSum += diff * diff;
            }
            double stdev = Math.sqrt(sqSum / period);
            
            // Calculate %B: (price - lower band) / (upper band - lower band)
            // Lower band = SMA - 2*stdev, Upper band = SMA + 2*stdev
            // %B = (price - (SMA - 2*stdev)) / (4*stdev) = (price - SMA + 2*stdev) / (4*stdev)
            double percentB = 0.5; // default to middle
            if (stdev > 0) {
                double lowerBand = sma - 2 * stdev;
                double upperBand = sma + 2 * stdev;
                double bandWidth = upperBand - lowerBand;
                if (bandWidth > 0) {
                    percentB = (closes.get(i) - lowerBand) / bandWidth;
                }
            }
            
            percentBValues.add(percentB);
        }
        
        return percentBValues;
    }
    
    // Calculate Anchored VWAP (Volume Weighted Average Price) from market open (9:30 AM ET)
    // This provides a true "average price" reference point for intraday mean reversion
    private List<Double> calculateVWAP(List<Candle> candles, int period) {
        List<Double> vwapValues = new ArrayList<>();
        if (candles.isEmpty()) return vwapValues;
        
        // Track session start (market open at 9:30 AM ET)
        double sessionCumulativePV = 0;  // price * volume from session start
        double sessionCumulativeVolume = 0;
        LocalDate currentSessionDate = null;  // Track trading day
        boolean sessionStarted = false;       // Track if we've crossed 9:30 AM for current day
        
        // Market opens at 9:30 AM ET
        final int MARKET_OPEN_HOUR = 9;
        final int MARKET_OPEN_MINUTE = 30;
        final ZoneId ET_ZONE = ZoneId.of("America/New_York");
        
        for (int i = 0; i < candles.size(); i++) {
            Candle candle = candles.get(i);
            
            // Convert timestamp to Eastern Time
            ZonedDateTime candleTimeET = candle.timestamp.atZone(ET_ZONE);
            LocalDate candleDate = candleTimeET.toLocalDate();
            int hour = candleTimeET.getHour();
            int minute = candleTimeET.getMinute();
            
            // Calculate time in minutes since midnight for easier comparison
            int candleMinutes = hour * 60 + minute;
            int openMinutes = MARKET_OPEN_HOUR * 60 + MARKET_OPEN_MINUTE;
            boolean isPastMarketOpen = candleMinutes >= openMinutes;
            
            // Detect new trading session
            boolean isNewSession = false;
            if (currentSessionDate == null || !candleDate.equals(currentSessionDate)) {
                // New calendar day
                currentSessionDate = candleDate;
                sessionStarted = false;  // Reset session flag for new day
            }
            
            // Reset VWAP when we first cross 9:30 AM ET
            if (!sessionStarted && isPastMarketOpen) {
                // First candle at or after 9:30 AM ET for this day
                isNewSession = true;
                sessionStarted = true;
                sessionCumulativePV = 0;
                sessionCumulativeVolume = 0;
            }
            
            // Only accumulate candles at or after 9:30 AM ET
            if (sessionStarted) {
                double typicalPrice = (candle.high + candle.low + candle.close) / 3.0;
                sessionCumulativePV += typicalPrice * candle.volume;
                sessionCumulativeVolume += candle.volume;
            }
            
            // Calculate session VWAP
            double vwap = 0;
            if (sessionCumulativeVolume > 0) {
                vwap = sessionCumulativePV / sessionCumulativeVolume;
            }
            
            vwapValues.add(vwap);
        }
        
        return vwapValues;
    }
    
    // ===== NEW INDICATORS FOR HIGH VOLATILITY, LOW-PRICED STOCKS =====
    
    /**
     * Calculate EMA (Exponential Moving Average)
     * Better for volatile stocks than SMA as it weights recent prices more heavily
     */
    private double calculateEMA(List<Double> prices, int period) {
        if (prices.size() < period) return 0.0;
        
        // Calculate initial SMA for first EMA value
        double sum = 0;
        for (int i = 0; i < period; i++) {
            sum += prices.get(i);
        }
        double ema = sum / period;
        
        // Calculate multiplier: (2 / (period + 1))
        double multiplier = 2.0 / (period + 1);
        
        // Calculate EMA for remaining values
        for (int i = period; i < prices.size(); i++) {
            ema = (prices.get(i) - ema) * multiplier + ema;
        }
        
        return ema;
    }
    
    /**
     * Calculate MACD (Moving Average Convergence Divergence)
     * Excellent momentum indicator for volatile stocks
     * Returns array: [macdLine, signalLine, histogram]
     */
    private double[] calculateMACD(List<Double> prices, int fastPeriod, int slowPeriod, int signalPeriod) {
        if (prices.size() < slowPeriod) {
            return new double[]{0.0, 0.0, 0.0};
        }
        
        // Calculate fast EMA (typically 12)
        double fastEMA = calculateEMA(prices, fastPeriod);
        
        // Calculate slow EMA (typically 26)
        double slowEMA = calculateEMA(prices, slowPeriod);
        
        // MACD Line = Fast EMA - Slow EMA
        double macdLine = fastEMA - slowEMA;
        
        // Calculate Signal Line (EMA of MACD Line, typically 9 periods)
        // For simplicity, we'll use a list of recent MACD values
        List<Double> macdValues = new ArrayList<>();
        
        // We need to calculate MACD for each point to get signal line
        for (int i = slowPeriod; i <= prices.size(); i++) {
            List<Double> window = prices.subList(0, i);
            double tempFast = calculateEMA(window, fastPeriod);
            double tempSlow = calculateEMA(window, slowPeriod);
            macdValues.add(tempFast - tempSlow);
        }
        
        double signalLine = 0.0;
        if (macdValues.size() >= signalPeriod) {
            signalLine = calculateEMA(macdValues, signalPeriod);
        }
        
        // MACD Histogram = MACD Line - Signal Line
        double histogram = macdLine - signalLine;
        
        return new double[]{macdLine, signalLine, histogram};
    }
    
    /**
     * Calculate Stochastic Oscillator
     * Excellent for identifying overbought/oversold conditions in volatile stocks
     * Returns array: [%K, %D]
     */
    private double[] calculateStochastic(List<Candle> candles, int period, int kSmooth, int dSmooth) {
        if (candles.size() < period) {
            return new double[]{50.0, 50.0};
        }
        
        List<Double> kValues = new ArrayList<>();
        
        // Calculate %K for each period
        for (int i = period - 1; i < candles.size(); i++) {
            // Find highest high and lowest low in period
            double highestHigh = Double.MIN_VALUE;
            double lowestLow = Double.MAX_VALUE;
            
            for (int j = i - period + 1; j <= i; j++) {
                if (candles.get(j).high > highestHigh) highestHigh = candles.get(j).high;
                if (candles.get(j).low < lowestLow) lowestLow = candles.get(j).low;
            }
            
            // %K = 100 * (Current Close - Lowest Low) / (Highest High - Lowest Low)
            double range = highestHigh - lowestLow;
            double stochK = 50.0; // default to middle
            if (range > 0) {
                stochK = 100.0 * (candles.get(i).close - lowestLow) / range;
            }
            
            kValues.add(stochK);
        }
        
        // Smooth %K if kSmooth > 1
        double smoothedK = kValues.get(kValues.size() - 1);
        if (kSmooth > 1 && kValues.size() >= kSmooth) {
            double sum = 0;
            for (int i = kValues.size() - kSmooth; i < kValues.size(); i++) {
                sum += kValues.get(i);
            }
            smoothedK = sum / kSmooth;
        }
        
        // %D = SMA of %K over dSmooth periods
        double stochD = smoothedK;
        if (dSmooth > 1 && kValues.size() >= dSmooth) {
            double sum = 0;
            int count = 0;
            for (int i = Math.max(0, kValues.size() - dSmooth); i < kValues.size(); i++) {
                sum += kValues.get(i);
                count++;
            }
            if (count > 0) stochD = sum / count;
        }
        
        return new double[]{smoothedK, stochD};
    }
    
    /**
     * Calculate Relative Volume (RVOL)
     * More reliable than raw volume for penny stocks
     * RVOL = Current Volume / Average Volume
     */
    private double calculateRVOL(List<Candle> candles, int avgPeriod) {
        if (candles.size() < avgPeriod + 1) return 1.0;
        
        // Calculate average volume over the period (excluding current)
        double sumVolume = 0;
        for (int i = candles.size() - avgPeriod - 1; i < candles.size() - 1; i++) {
            sumVolume += candles.get(i).volume;
        }
        double avgVolume = sumVolume / avgPeriod;
        
        // Current volume
        double currentVolume = candles.get(candles.size() - 1).volume;
        
        // RVOL = current / average
        if (avgVolume > 0) {
            return currentVolume / avgVolume;
        }
        
        return 1.0;
    }
    
    /**
     * Detect Volume Spike
     * Returns [volumeSpike (1.0 or 0.0), volumeRatio]
     * Simpler and more reliable than OBV for penny stocks
     */
    private double[] detectVolumeSpike(List<Candle> candles, int avgPeriod, double threshold) {
        if (candles.size() < avgPeriod + 1) {
            return new double[]{0.0, 1.0};
        }
        
        double rvol = calculateRVOL(candles, avgPeriod);
        boolean isSpike = rvol > threshold;
        
        return new double[]{isSpike ? 1.0 : 0.0, rvol};
    }
}
