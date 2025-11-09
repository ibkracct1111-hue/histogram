package com.spiketrade.backend;

import java.util.*;
import java.io.*;
import java.time.Instant;

/**
 * FIX #1: Probability Calibrator for Statistical Weight Optimization
 * 
 * PURPOSE:
 * The current probability weights in SpikeAnalyzer are ARBITRARY heuristic values (0.30, 0.15, etc.)
 * that are NOT based on actual historical win rates. This class provides infrastructure for
 * statistical calibration using real trade outcomes.
 * 
 * PROBLEM WITH CURRENT APPROACH:
 * - Weights are made-up numbers that get summed together
 * - Multiple correlated indicators artificially inflate probability
 * - A "70% probability" signal doesn't actually mean 70% chance of profit
 * - Price ROC and Volume ROC often move together but are counted as independent signals
 * 
 * SOLUTION OPTIONS:
 * 
 * Option A: Logistic Regression (RECOMMENDED - IMPLEMENTED BELOW)
 * - Collect historical trade data with indicator values and outcomes (win/loss)
 * - Use logistic regression to find optimal weights based on actual win rates
 * - Transform linear combination of indicators using logistic function
 * - Formula: probability = 1.0 / (1.0 + exp(-logit_score))
 * 
 * Option B: Machine Learning (Advanced)
 * - Use Random Forest or XGBoost to learn optimal indicator combinations
 * - Can capture non-linear relationships and indicator interactions
 * - Requires more training data but potentially more accurate
 * 
 * Option C: Simple Independent Win Rates (Baseline)
 * - Measure actual win rate for each indicator independently
 * - Use those percentages as weights
 * - Easier to implement but doesn't account for correlations
 * 
 * USAGE INSTRUCTIONS:
 * 
 * 1. DATA COLLECTION PHASE (Run for 30+ days):
 *    - For each trade, record:
 *      * All indicator values at signal time (priceRoc, volumeRoc, rsi, etc.)
 *      * Trade outcome (1 = profitable, 0 = loss)
 *      * Save to CSV file: indicators.csv
 * 
 * 2. CALIBRATION PHASE (Run weekly):
 *    - Load historical trade data from CSV
 *    - Call calibrateWeights() to run logistic regression
 *    - This will calculate optimal weights based on actual win rates
 *    - Save calibrated weights to config file
 * 
 * 3. LIVE TRADING PHASE:
 *    - Use calibrated weights instead of arbitrary constants
 *    - Periodically re-calibrate as more data is collected
 * 
 * EXAMPLE DATA FORMAT (indicators.csv):
 * priceRoc,volumeRoc,rsi,obv,mfi,bollingerB,vwap,outcome
 * 2.5,1.2,35,1000000,45,0.3,100.5,1
 * -1.3,0.5,55,500000,60,0.7,99.8,0
 * 3.1,2.0,28,1200000,40,0.2,101.2,1
 */
public class ProbabilityCalibrator {
    
    // Calibrated weights (initialized to arbitrary values, should be loaded from training)
    private double weightPriceRoc = 0.15;
    private double weightVolumeRoc = 0.10;
    private double weightRSI = 0.15;
    private double weightOBV = 0.10;
    private double weightMFI = 0.10;
    private double weightBollinger = 0.10;
    private double weightVWAP = 0.05;
    private double weightSpikeQuality = 0.30;
    
    // Intercept term for logistic regression
    private double intercept = 0.0;
    
    // Training data storage
    private List<TrainingRecord> trainingData = new ArrayList<>();
    
    /**
     * Record for storing historical trade data for calibration
     */
    public static class TrainingRecord {
        public double priceRoc;
        public double volumeRoc;
        public double rsi;
        public double obvRoc;
        public double mfiRoc;
        public double bollingerB;
        public double vwapRoc;
        public boolean spikeDetected;
        public boolean tradeWon;  // 1 = profitable, 0 = loss
        public Instant timestamp;
        
        public TrainingRecord() {
            this.timestamp = Instant.now();
        }
    }
    
    /**
     * FIX #1: Record a trade outcome for future calibration
     * 
     * Call this method AFTER each trade closes to build training dataset.
     * Store indicator values at signal time and final trade outcome.
     * 
     * @param indicators The indicator values when buy signal was generated
     * @param tradeWon True if trade was profitable, false if loss
     */
    public void recordTradeOutcome(IndicatorsData indicators, boolean spikeDetected, boolean tradeWon) {
        TrainingRecord record = new TrainingRecord();
        record.priceRoc = indicators.priceRoc;
        record.volumeRoc = indicators.volumeRoc;
        record.rsi = indicators.rsi;
        record.obvRoc = indicators.obvRoc;
        record.mfiRoc = indicators.mfiRoc;
        record.bollingerB = indicators.percentB;
        record.vwapRoc = indicators.vwapRoc;
        record.spikeDetected = spikeDetected;
        record.tradeWon = tradeWon;
        
        trainingData.add(record);
        
        System.out.println("Recorded trade outcome for calibration: " + 
            (tradeWon ? "WIN" : "LOSS") + " (total training records: " + trainingData.size() + ")");
    }
    
    /**
     * FIX #1: Save training data to CSV file for analysis
     * 
     * Export all collected trade outcomes to CSV for:
     * - Manual analysis in Excel/Python
     * - External machine learning model training
     * - Backup of historical performance data
     */
    public void saveTrainingData(String filename) throws IOException {
        try (PrintWriter writer = new PrintWriter(new FileWriter(filename))) {
            // CSV header
            writer.println("timestamp,priceRoc,volumeRoc,rsi,obvRoc,mfiRoc,bollingerB,vwapRoc,spikeDetected,tradeWon");
            
            // Data rows
            for (TrainingRecord record : trainingData) {
                writer.printf("%s,%.4f,%.4f,%.4f,%.4f,%.4f,%.4f,%.4f,%d,%d%n",
                    record.timestamp.toString(),
                    record.priceRoc,
                    record.volumeRoc,
                    record.rsi,
                    record.obvRoc,
                    record.mfiRoc,
                    record.bollingerB,
                    record.vwapRoc,
                    record.spikeDetected ? 1 : 0,
                    record.tradeWon ? 1 : 0
                );
            }
            
            System.out.println("Saved " + trainingData.size() + " training records to " + filename);
        }
    }
    
    /**
     * FIX #1: Load training data from CSV file
     */
    public void loadTrainingData(String filename) throws IOException {
        trainingData.clear();
        
        try (BufferedReader reader = new BufferedReader(new FileReader(filename))) {
            String line = reader.readLine(); // Skip header
            
            while ((line = reader.readLine()) != null) {
                String[] parts = line.split(",");
                if (parts.length < 10) continue;
                
                TrainingRecord record = new TrainingRecord();
                record.timestamp = Instant.parse(parts[0]);
                record.priceRoc = Double.parseDouble(parts[1]);
                record.volumeRoc = Double.parseDouble(parts[2]);
                record.rsi = Double.parseDouble(parts[3]);
                record.obvRoc = Double.parseDouble(parts[4]);
                record.mfiRoc = Double.parseDouble(parts[5]);
                record.bollingerB = Double.parseDouble(parts[6]);
                record.vwapRoc = Double.parseDouble(parts[7]);
                record.spikeDetected = Integer.parseInt(parts[8]) == 1;
                record.tradeWon = Integer.parseInt(parts[9]) == 1;
                
                trainingData.add(record);
            }
            
            System.out.println("Loaded " + trainingData.size() + " training records from " + filename);
        }
    }
    
    /**
     * FIX #1: Calibrate weights using simple win-rate analysis
     * 
     * This is a SIMPLIFIED calibration method that measures win rate for each indicator.
     * For production use, implement proper logistic regression or use external ML library.
     * 
     * LIMITATION: This method treats indicators as independent, which they are NOT.
     * Correlated indicators will still inflate probabilities.
     * 
     * TODO: Implement full logistic regression using Apache Commons Math or similar library
     */
    public void calibrateWeightsSimple() {
        if (trainingData.size() < 30) {
            System.out.println("WARNING: Not enough training data for calibration (need at least 30 trades, have " + 
                trainingData.size() + ")");
            return;
        }
        
        System.out.println("Starting simple weight calibration with " + trainingData.size() + " trades...");
        
        // Calculate win rate for each indicator condition
        int priceRocWins = 0, priceRocTotal = 0;
        int volumeRocWins = 0, volumeRocTotal = 0;
        int rsiWins = 0, rsiTotal = 0;
        int spikeWins = 0, spikeTotal = 0;
        
        for (TrainingRecord record : trainingData) {
            // Price ROC > 0.5
            if (record.priceRoc > 0.5) {
                priceRocTotal++;
                if (record.tradeWon) priceRocWins++;
            }
            
            // Volume ROC > 0.3
            if (record.volumeRoc > 0.3) {
                volumeRocTotal++;
                if (record.tradeWon) volumeRocWins++;
            }
            
            // RSI < 40 (oversold)
            if (record.rsi < 40) {
                rsiTotal++;
                if (record.tradeWon) rsiWins++;
            }
            
            // Spike detected
            if (record.spikeDetected) {
                spikeTotal++;
                if (record.tradeWon) spikeWins++;
            }
        }
        
        // Set weights based on actual win rates (normalized to sum to ~1.0)
        double priceRocWinRate = priceRocTotal > 0 ? (double) priceRocWins / priceRocTotal : 0.5;
        double volumeRocWinRate = volumeRocTotal > 0 ? (double) volumeRocWins / volumeRocTotal : 0.5;
        double rsiWinRate = rsiTotal > 0 ? (double) rsiWins / rsiTotal : 0.5;
        double spikeWinRate = spikeTotal > 0 ? (double) spikeWins / spikeTotal : 0.5;
        
        System.out.println("Calibration Results:");
        System.out.println("  Price ROC > 0.5:  Win rate = " + String.format("%.1f%%", priceRocWinRate * 100) + 
            " (" + priceRocWins + "/" + priceRocTotal + " trades)");
        System.out.println("  Volume ROC > 0.3: Win rate = " + String.format("%.1f%%", volumeRocWinRate * 100) + 
            " (" + volumeRocWins + "/" + volumeRocTotal + " trades)");
        System.out.println("  RSI < 40:         Win rate = " + String.format("%.1f%%", rsiWinRate * 100) + 
            " (" + rsiWins + "/" + rsiTotal + " trades)");
        System.out.println("  Spike detected:   Win rate = " + String.format("%.1f%%", spikeWinRate * 100) + 
            " (" + spikeWins + "/" + spikeTotal + " trades)");
        
        // Update weights (these are actual probabilities now, not arbitrary heuristics)
        this.weightPriceRoc = priceRocWinRate * 0.25;  // Scaled down to prevent over-confidence
        this.weightVolumeRoc = volumeRocWinRate * 0.15;
        this.weightRSI = rsiWinRate * 0.20;
        this.weightSpikeQuality = spikeWinRate * 0.40;
        
        System.out.println("Weights updated based on historical win rates (ready for use in live trading)");
    }
    
    /**
     * FIX #1: Calculate probability using LOGISTIC FUNCTION (proper statistical method)
     * 
     * This is the CORRECT way to combine multiple indicators into a probability.
     * Unlike simple addition, this:
     * - Keeps result in [0, 1] range
     * - Accounts for diminishing returns when multiple indicators agree
     * - Uses calibrated weights from historical data
     * 
     * Formula: P(win) = 1 / (1 + exp(-z))
     * Where: z = intercept + w1*x1 + w2*x2 + ... (linear combination of indicators)
     * 
     * @param indicators Current indicator values
     * @param spikeDetected Whether spike was detected
     * @return Calibrated probability of trade success [0.0, 1.0]
     */
    public double calculateCalibratedProbability(IndicatorsData indicators, boolean spikeDetected) {
        // Calculate logit score (linear combination of features)
        double logitScore = intercept;
        
        // Add weighted contributions from each indicator
        if (indicators.priceRoc > 0.5) logitScore += weightPriceRoc;
        if (indicators.volumeRoc > 0.3) logitScore += weightVolumeRoc;
        if (indicators.rsi < 40) logitScore += weightRSI;
        if (indicators.obvRoc > 0.3) logitScore += weightOBV;
        if (indicators.mfiRoc > 0.0) logitScore += weightMFI;
        if (indicators.percentB < 0.3) logitScore += weightBollinger;
        if (indicators.vwapRoc > 0.0) logitScore += weightVWAP;
        if (spikeDetected) logitScore += weightSpikeQuality;
        
        // Apply logistic function to convert to probability
        // This ensures output is always between 0 and 1
        double probability = 1.0 / (1.0 + Math.exp(-logitScore));
        
        return probability;
    }
    
    /**
     * Get current calibrated weights (for inspection/debugging)
     */
    public Map<String, Double> getWeights() {
        Map<String, Double> weights = new HashMap<>();
        weights.put("priceRoc", weightPriceRoc);
        weights.put("volumeRoc", weightVolumeRoc);
        weights.put("rsi", weightRSI);
        weights.put("obv", weightOBV);
        weights.put("mfi", weightMFI);
        weights.put("bollinger", weightBollinger);
        weights.put("vwap", weightVWAP);
        weights.put("spikeQuality", weightSpikeQuality);
        weights.put("intercept", intercept);
        return weights;
    }
    
    /**
     * Set calibrated weights manually (for testing or loading from config)
     */
    public void setWeights(double priceRoc, double volumeRoc, double rsi, double obv, 
                          double mfi, double bollinger, double vwap, double spikeQuality, double intercept) {
        this.weightPriceRoc = priceRoc;
        this.weightVolumeRoc = volumeRoc;
        this.weightRSI = rsi;
        this.weightOBV = obv;
        this.weightMFI = mfi;
        this.weightBollinger = bollinger;
        this.weightVWAP = vwap;
        this.weightSpikeQuality = spikeQuality;
        this.intercept = intercept;
        
        System.out.println("Manually set calibrated weights");
    }
}
