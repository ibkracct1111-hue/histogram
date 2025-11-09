package com.spiketrade.backend;

import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public class PredictionEngine {
    
    private static class HistoricalPattern {
        public Instant timestamp;
        public String symbol;
        public double priceAtEntry;
        public double priceRocZScore;
        public double volumeRocZScore;
        public double rsiRocZScore;
        public double obvRocZScore;
        public double mfiRocZScore;
        public double percentBRocZScore;
        public double vwapRocZScore;
        public double priceRoc;
        public double volumeRoc;
        public double rsiRoc;
        public double obvRoc;
        public double mfiRoc;
        public double percentBRoc;
        public double vwapRoc;
        public int priceRocPeriod;
        public int rsiRocPeriod;
        public int volumeRocPeriod;
        public Map<Double, Integer> gainToTimeMinutes;
        
        public HistoricalPattern() {
            gainToTimeMinutes = new HashMap<>();
            priceRocPeriod = 20;  // Default values
            rsiRocPeriod = 14;
            volumeRocPeriod = 20;
        }
    }
    
    private final Map<String, List<HistoricalPattern>> historicalPatterns;
    private final int maxPatternsPerSymbol = 500;
    private final Object lock = new Object();
    
    public PredictionEngine() {
        this.historicalPatterns = new ConcurrentHashMap<>();
    }
    
    public void recordPattern(String symbol, BuySignal signal, double entryPrice, 
                             List<Double> priceHistory, int candlesPerMinute, 
                             int priceRocPeriod, int rsiRocPeriod, int volumeRocPeriod) {
        synchronized (lock) {
            if (signal == null || signal.indicators == null || signal.spikes == null) {
                return;
            }
        
        HistoricalPattern pattern = new HistoricalPattern();
        pattern.timestamp = signal.timestamp;
        pattern.symbol = symbol;
        pattern.priceAtEntry = entryPrice;
        
        pattern.priceRoc = signal.indicators.priceRoc;
        pattern.volumeRoc = signal.indicators.volumeRoc;
        pattern.rsiRoc = signal.indicators.rsiRoc;
        pattern.obvRoc = signal.indicators.obvRoc;
        pattern.mfiRoc = signal.indicators.mfiRoc;
        pattern.percentBRoc = signal.indicators.percentBRoc;
        pattern.vwapRoc = signal.indicators.vwapRoc;
        
        // Store the ROC periods for accurate prediction
        pattern.priceRocPeriod = priceRocPeriod;
        pattern.rsiRocPeriod = rsiRocPeriod;
        pattern.volumeRocPeriod = volumeRocPeriod;
        
        for (SpikeRecord spike : signal.spikes) {
            if (spike.spikeType.equals("price_roc")) {
                pattern.priceRocZScore = spike.statisticalZScore != null ? spike.statisticalZScore : 0.0;
            } else if (spike.spikeType.equals("volume_roc")) {
                pattern.volumeRocZScore = spike.statisticalZScore != null ? spike.statisticalZScore : 0.0;
            } else if (spike.spikeType.equals("rsi_roc")) {
                pattern.rsiRocZScore = spike.statisticalZScore != null ? spike.statisticalZScore : 0.0;
            } else if (spike.spikeType.equals("obv_roc")) {
                pattern.obvRocZScore = spike.statisticalZScore != null ? spike.statisticalZScore : 0.0;
            } else if (spike.spikeType.equals("mfi_roc")) {
                pattern.mfiRocZScore = spike.statisticalZScore != null ? spike.statisticalZScore : 0.0;
            } else if (spike.spikeType.equals("percent_b_roc")) {
                pattern.percentBRocZScore = spike.statisticalZScore != null ? spike.statisticalZScore : 0.0;
            } else if (spike.spikeType.equals("vwap_roc")) {
                pattern.vwapRocZScore = spike.statisticalZScore != null ? spike.statisticalZScore : 0.0;
            }
        }
        
        if (priceHistory != null && !priceHistory.isEmpty()) {
            double[] gainTargets = {0.5, 1.0, 1.5, 2.0, 2.5, 3.0, 4.0, 5.0, 7.5, 10.0};
            for (double targetGain : gainTargets) {
                int minutesToTarget = calculateMinutesToTarget(priceHistory, entryPrice, targetGain, candlesPerMinute);
                if (minutesToTarget > 0) {
                    pattern.gainToTimeMinutes.put(targetGain, minutesToTarget);
                }
            }
        }
        
            historicalPatterns.putIfAbsent(symbol, new ArrayList<>());
            List<HistoricalPattern> patterns = historicalPatterns.get(symbol);
            patterns.add(pattern);
            
            if (patterns.size() > maxPatternsPerSymbol) {
                patterns.remove(0);
            }
        }
    }
    
    private int calculateMinutesToTarget(List<Double> priceHistory, double entryPrice, 
                                        double targetGainPct, int candlesPerMinute) {
        if (priceHistory == null || priceHistory.isEmpty() || entryPrice <= 0 || candlesPerMinute <= 0) {
            return -1;
        }
        
        double targetPrice = entryPrice * (1.0 + targetGainPct / 100.0);
        
        for (int i = 0; i < priceHistory.size(); i++) {
            if (priceHistory.get(i) >= targetPrice) {
                int minutes = i / candlesPerMinute;
                return Math.max(1, minutes);
            }
        }
        
        return -1;
    }
    
    public PredictionResult predictTimeToTarget(String symbol, BuySignal signal, double targetGainPct,
                                               int priceRocPeriod, int rsiRocPeriod, int volumeRocPeriod) {
        synchronized (lock) {
            if (signal == null || signal.indicators == null) {
                return new PredictionResult(targetGainPct, -1, 0.0, "Insufficient signal data");
            }
            
            List<HistoricalPattern> patterns = historicalPatterns.get(symbol);
            if (patterns == null || patterns.isEmpty()) {
                return new PredictionResult(targetGainPct, 
                    estimateTimeBasedOnROC(signal, targetGainPct, priceRocPeriod, rsiRocPeriod, volumeRocPeriod), 
                    0.3, "No historical data, using ROC-based estimate");
            }
            
            List<HistoricalPattern> patternsCopy = new ArrayList<>(patterns);
            
            List<PatternSimilarity> similarities = new ArrayList<>();
            for (HistoricalPattern pattern : patternsCopy) {
                double similarity = calculateSimilarity(signal, pattern);
                if (similarity > 0.3) {
                    similarities.add(new PatternSimilarity(pattern, similarity));
                }
            }
        
        if (similarities.isEmpty()) {
            return new PredictionResult(targetGainPct, 
                estimateTimeBasedOnROC(signal, targetGainPct, priceRocPeriod, rsiRocPeriod, volumeRocPeriod), 
                0.4, "No similar patterns, using ROC-based estimate");
        }
        
        similarities.sort((a, b) -> Double.compare(b.similarity, a.similarity));
        
        int topN = Math.min(10, similarities.size());
        double weightedTimeSum = 0.0;
        double weightSum = 0.0;
        int patternsWithData = 0;
        
        for (int i = 0; i < topN; i++) {
            PatternSimilarity ps = similarities.get(i);
            Integer timeToTarget = ps.pattern.gainToTimeMinutes.get(targetGainPct);
            
            if (timeToTarget == null) {
                timeToTarget = interpolateTime(ps.pattern.gainToTimeMinutes, targetGainPct);
            }
            
            if (timeToTarget != null && timeToTarget > 0) {
                double weight = ps.similarity;
                weightedTimeSum += timeToTarget * weight;
                weightSum += weight;
                patternsWithData++;
            }
        }
        
        if (patternsWithData == 0) {
            return new PredictionResult(targetGainPct, 
                estimateTimeBasedOnROC(signal, targetGainPct, priceRocPeriod, rsiRocPeriod, volumeRocPeriod), 
                0.5, "Patterns found but no timeframe data, using ROC estimate");
        }
        
        int predictedMinutes = (int) Math.round(weightedTimeSum / weightSum);
        double confidence = calculateConfidence(patternsWithData, similarities.size(), weightSum);
        
            String reason = String.format("Based on %d similar historical patterns (%.0f%% similarity)", 
                                         patternsWithData, (weightSum / patternsWithData) * 100);
            
            return new PredictionResult(targetGainPct, predictedMinutes, confidence, reason);
        }
    }
    
    private double calculateSimilarity(BuySignal signal, HistoricalPattern pattern) {
        double weights = 0.0;
        double totalWeight = 0.0;
        
        // Compare ROC values (raw momentum indicators) - always available
        double priceRocSim = 1.0 - Math.min(1.0, Math.abs(signal.indicators.priceRoc - pattern.priceRoc) / 10.0);
        weights += priceRocSim * 0.15;
        totalWeight += 0.15;
        
        double volumeRocSim = 1.0 - Math.min(1.0, Math.abs(signal.indicators.volumeRoc - pattern.volumeRoc) / 50.0);
        weights += volumeRocSim * 0.08;
        totalWeight += 0.08;
        
        double rsiRocSim = 1.0 - Math.min(1.0, Math.abs(signal.indicators.rsiRoc - pattern.rsiRoc) / 20.0);
        weights += rsiRocSim * 0.08;
        totalWeight += 0.08;
        
        double obvRocSim = 1.0 - Math.min(1.0, Math.abs(signal.indicators.obvRoc - pattern.obvRoc) / 50.0);
        weights += obvRocSim * 0.08;
        totalWeight += 0.08;
        
        double mfiRocSim = 1.0 - Math.min(1.0, Math.abs(signal.indicators.mfiRoc - pattern.mfiRoc) / 20.0);
        weights += mfiRocSim * 0.06;
        totalWeight += 0.06;
        
        double percentBRocSim = 1.0 - Math.min(1.0, Math.abs(signal.indicators.percentBRoc - pattern.percentBRoc) / 30.0);
        weights += percentBRocSim * 0.05;
        totalWeight += 0.05;
        
        double vwapRocSim = 1.0 - Math.min(1.0, Math.abs(signal.indicators.vwapRoc - pattern.vwapRoc) / 10.0);
        weights += vwapRocSim * 0.05;
        totalWeight += 0.05;
        
        // FIX: Only compare Z-scores when BOTH signal and pattern have actual spike data
        // Skip spike dimensions entirely when either side lacks data - let ROC values determine similarity
        boolean signalHasPriceSpike = hasSpikeType(signal, "price_roc");
        boolean signalHasVolumeSpike = hasSpikeType(signal, "volume_roc");
        boolean signalHasRsiSpike = hasSpikeType(signal, "rsi_roc");
        
        boolean patternHasPriceSpike = Math.abs(pattern.priceRocZScore) > 0.01;
        boolean patternHasVolumeSpike = Math.abs(pattern.volumeRocZScore) > 0.01;
        boolean patternHasRsiSpike = Math.abs(pattern.rsiRocZScore) > 0.01;
        
        // Price spike Z-score comparison (only if both have spike data)
        if (signalHasPriceSpike && patternHasPriceSpike) {
            double signalPriceZScore = getZScoreFromSignal(signal, "price_roc");
            double priceZScoreSim = 1.0 - Math.min(1.0, Math.abs(signalPriceZScore - pattern.priceRocZScore) / 5.0);
            weights += priceZScoreSim * 0.20;
            totalWeight += 0.20;
        }
        // Skip this dimension entirely if spike data is missing - no fixed bonus, no penalty
        
        // Volume spike Z-score comparison (only if both have spike data)
        if (signalHasVolumeSpike && patternHasVolumeSpike) {
            double signalVolumeZScore = getZScoreFromSignal(signal, "volume_roc");
            double volumeZScoreSim = 1.0 - Math.min(1.0, Math.abs(signalVolumeZScore - pattern.volumeRocZScore) / 5.0);
            weights += volumeZScoreSim * 0.15;
            totalWeight += 0.15;
        }
        
        // RSI spike Z-score comparison (only if both have spike data)
        if (signalHasRsiSpike && patternHasRsiSpike) {
            double signalRsiZScore = getZScoreFromSignal(signal, "rsi_roc");
            double rsiZScoreSim = 1.0 - Math.min(1.0, Math.abs(signalRsiZScore - pattern.rsiRocZScore) / 5.0);
            weights += rsiZScoreSim * 0.10;
            totalWeight += 0.10;
        }
        
        return weights / totalWeight;
    }
    
    private boolean hasSpikeType(BuySignal signal, String spikeType) {
        if (signal.spikes == null) return false;
        
        for (SpikeRecord spike : signal.spikes) {
            if (spike.spikeType.equals(spikeType)) {
                return true;
            }
        }
        return false;
    }
    
    private double getZScoreFromSignal(BuySignal signal, String spikeType) {
        if (signal.spikes == null) return 0.0;
        
        for (SpikeRecord spike : signal.spikes) {
            if (spike.spikeType.equals(spikeType)) {
                return spike.statisticalZScore != null ? spike.statisticalZScore : 0.0;
            }
        }
        return 0.0;
    }
    
    private Integer interpolateTime(Map<Double, Integer> gainToTimeMinutes, double targetGain) {
        if (gainToTimeMinutes.isEmpty()) {
            return null;
        }
        
        Double lowerGain = null;
        Double higherGain = null;
        
        for (Double gain : gainToTimeMinutes.keySet()) {
            if (gain < targetGain && (lowerGain == null || gain > lowerGain)) {
                lowerGain = gain;
            }
            if (gain > targetGain && (higherGain == null || gain < higherGain)) {
                higherGain = gain;
            }
        }
        
        if (lowerGain != null && higherGain != null) {
            int lowerTime = gainToTimeMinutes.get(lowerGain);
            int higherTime = gainToTimeMinutes.get(higherGain);
            double ratio = (targetGain - lowerGain) / (higherGain - lowerGain);
            return (int) Math.round(lowerTime + ratio * (higherTime - lowerTime));
        } else if (lowerGain != null) {
            double ratio = targetGain / lowerGain;
            return (int) Math.round(gainToTimeMinutes.get(lowerGain) * ratio);
        } else if (higherGain != null) {
            double ratio = targetGain / higherGain;
            return (int) Math.round(gainToTimeMinutes.get(higherGain) * ratio);
        }
        
        return null;
    }
    
    private int estimateTimeBasedOnROC(BuySignal signal, double targetGainPct, 
                                       int priceRocPeriod, int rsiRocPeriod, int volumeRocPeriod) {
        // FIX: Convert ROC values to per-minute rates by dividing by their periods
        // Before: assumed ROC was % per 60 minutes (WRONG)
        // After: properly normalize ROC to % per minute based on actual calculation period
        
        // Defensive check: prevent division by zero if periods are misconfigured
        if (priceRocPeriod <= 0 || rsiRocPeriod <= 0 || volumeRocPeriod <= 0) {
            System.err.println("WARNING: Invalid ROC period configuration detected. Using defaults.");
            priceRocPeriod = Math.max(1, priceRocPeriod);
            rsiRocPeriod = Math.max(1, rsiRocPeriod);
            volumeRocPeriod = Math.max(1, volumeRocPeriod);
        }
        
        double priceRocPerMinute = signal.indicators.priceRoc / priceRocPeriod;
        double volumeRocPerMinute = signal.indicators.volumeRoc / volumeRocPeriod;
        double rsiRocPerMinute = signal.indicators.rsiRoc / rsiRocPeriod;
        
        // Weighted average of per-minute ROC values (price weighted most heavily)
        double avgRocPerMinute = (priceRocPerMinute * 1.0 + 
                                 volumeRocPerMinute * 0.1 + 
                                 rsiRocPerMinute * 0.2) / 1.3;
        
        if (avgRocPerMinute <= 0) {
            return 480;  // Default to 8 hours if no positive momentum
        }
        
        // Calculate minutes needed to achieve target gain at current rate
        double minutesPerPercent = 1.0 / avgRocPerMinute;
        int estimatedMinutes = (int) Math.round(minutesPerPercent * targetGainPct);
        
        // Reasonable bounds: 5 minutes to 24 hours
        estimatedMinutes = Math.max(5, Math.min(estimatedMinutes, 1440));
        
        return estimatedMinutes;
    }
    
    private double calculateConfidence(int patternsUsed, int totalPatterns, double avgSimilarity) {
        double dataConfidence = Math.min(1.0, patternsUsed / 10.0);
        double similarityConfidence = avgSimilarity / patternsUsed;
        double volumeConfidence = Math.min(1.0, totalPatterns / 50.0);
        
        return (dataConfidence * 0.4 + similarityConfidence * 0.4 + volumeConfidence * 0.2);
    }
    
    public int getHistoricalPatternCount(String symbol) {
        synchronized (lock) {
            List<HistoricalPattern> patterns = historicalPatterns.get(symbol);
            return patterns != null ? patterns.size() : 0;
        }
    }
    
    public void clearHistory(String symbol) {
        synchronized (lock) {
            if (symbol == null) {
                historicalPatterns.clear();
            } else {
                historicalPatterns.remove(symbol);
            }
        }
    }
    
    private static class PatternSimilarity {
        HistoricalPattern pattern;
        double similarity;
        
        PatternSimilarity(HistoricalPattern pattern, double similarity) {
            this.pattern = pattern;
            this.similarity = similarity;
        }
    }
    
    public static class PredictionResult {
        public double targetGainPercent;
        public int predictedMinutes;
        public double confidence;
        public String reasoning;
        
        public PredictionResult(double targetGainPercent, int predictedMinutes, 
                               double confidence, String reasoning) {
            this.targetGainPercent = targetGainPercent;
            this.predictedMinutes = predictedMinutes;
            this.confidence = confidence;
            this.reasoning = reasoning;
        }
        
        public String getFormattedTimeframe() {
            if (predictedMinutes < 0) {
                return "Unknown";
            } else if (predictedMinutes < 60) {
                return predictedMinutes + " minutes";
            } else if (predictedMinutes < 1440) {
                int hours = predictedMinutes / 60;
                int mins = predictedMinutes % 60;
                return hours + "h " + mins + "m";
            } else {
                int days = predictedMinutes / 1440;
                int hours = (predictedMinutes % 1440) / 60;
                return days + "d " + hours + "h";
            }
        }
    }
}
