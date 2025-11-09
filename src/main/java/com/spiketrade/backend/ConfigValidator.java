package com.spiketrade.backend;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class ConfigValidator {
    private TradingConfig config;
    private List<String> validationWarnings;
    private ObjectMapper objectMapper;
    
    public ConfigValidator() {
        this.config = new TradingConfig();
        this.validationWarnings = new ArrayList<>();
        this.objectMapper = new ObjectMapper();
    }
    
    public boolean validateIntegerParam(String name, int value, int min, int max) {
        if (value < min || value > max) {
            validationWarnings.add(
                String.format("Parameter %s value %d outside valid range [%d, %d]", 
                    name, value, min, max)
            );
            return false;
        }
        return true;
    }
    
    public boolean validateDoubleParam(String name, double value, double min, double max) {
        if (value < min || value > max) {
            validationWarnings.add(
                String.format("Parameter %s value %f outside valid range [%f, %f]", 
                    name, value, min, max)
            );
            return false;
        }
        return true;
    }
    
    public boolean validateConfig(Map<String, String> params) {
        validationWarnings.clear();
        boolean valid = true;
        
        if (params.containsKey("buy_period_minutes")) {
            int val = Integer.parseInt(params.get("buy_period_minutes"));
            valid &= validateIntegerParam("buy_period_minutes", val, 1, 500);
        }
        
        if (params.containsKey("data_points")) {
            int val = Integer.parseInt(params.get("data_points"));
            valid &= validateIntegerParam("data_points", val, 1, 1000);
        }
        
        if (params.containsKey("combo_signal_threshold")) {
            double val = Double.parseDouble(params.get("combo_signal_threshold"));
            valid &= validateDoubleParam("combo_signal_threshold", val, 0.0, 1.0);
        }
        
        return valid;
    }
    
    /**
     * Comprehensive validation for TradingConfig object
     * All parameters must be positive except RSI-related thresholds (which can be negative)
     * RSI periods must still be positive
     */
    public boolean validateTradingConfig(TradingConfig cfg) {
        validationWarnings.clear();
        boolean valid = true;
        
        // Window parameters - must be positive
        valid &= validateIntegerParam("buyPeriodMinutes", cfg.buyPeriodMinutes, 1, 500);
        valid &= validateIntegerParam("bbLengthMinutes", cfg.bbLengthMinutes, 1, 500);
        valid &= validateIntegerParam("rsiLengthMinutes", cfg.rsiLengthMinutes, 1, 500);
        valid &= validateIntegerParam("priceRocPeriodMinutes", cfg.priceRocPeriodMinutes, 1, 500);
        valid &= validateIntegerParam("obvRocPeriodMinutes", cfg.obvRocPeriodMinutes, 1, 500);
        valid &= validateIntegerParam("mfiPeriodMinutes", cfg.mfiPeriodMinutes, 1, 500);
        valid &= validateIntegerParam("mfiRocPeriodMinutes", cfg.mfiRocPeriodMinutes, 1, 500);
        valid &= validateIntegerParam("vwapPeriodMinutes", cfg.vwapPeriodMinutes, 1, 500);
        valid &= validateIntegerParam("dataPoints", cfg.dataPoints, 1, 5000);
        valid &= validateIntegerParam("warmupDataPoints", cfg.warmupDataPoints, 1, 1000);
        
        // Spike Z-score thresholds - must be strictly positive (> 0)
        valid &= validateDoubleParam("spikePriceRocZThreshold", cfg.spikePriceRocZThreshold, 0.0001, 10.0);
        valid &= validateDoubleParam("spikeRsiRocZThreshold", cfg.spikeRsiRocZThreshold, 0.0001, 10.0);
        valid &= validateDoubleParam("spikeObvRocZThreshold", cfg.spikeObvRocZThreshold, 0.0001, 10.0);
        valid &= validateDoubleParam("spikeMfiRocZThreshold", cfg.spikeMfiRocZThreshold, 0.0001, 10.0);
        valid &= validateDoubleParam("spikePercentBRocZThreshold", cfg.spikePercentBRocZThreshold, 0.0001, 10.0);
        valid &= validateDoubleParam("spikeVwapRocZThreshold", cfg.spikeVwapRocZThreshold, 0.0001, 10.0);
        valid &= validateDoubleParam("spikeVolumeRocZThreshold", cfg.spikeVolumeRocZThreshold, 0.0001, 10.0);
        
        // Regular ROC thresholds - must be strictly positive (EXCEPT RSI which can be negative)
        valid &= validateDoubleParam("regularPriceRocThreshold", cfg.regularPriceRocThreshold, 0.0001, 100.0);
        // RSI ROC threshold CAN be negative (mean reversion strategy)
        valid &= validateDoubleParam("regularRsiRocThreshold", cfg.regularRsiRocThreshold, -100.0, 100.0);
        valid &= validateDoubleParam("regularObvRocThreshold", cfg.regularObvRocThreshold, 0.0001, 1000.0);
        valid &= validateDoubleParam("regularMfiRocThreshold", cfg.regularMfiRocThreshold, 0.0001, 100.0);
        valid &= validateDoubleParam("regularPercentBRocThreshold", cfg.regularPercentBRocThreshold, 0.0001, 100.0);
        valid &= validateDoubleParam("regularVwapRocThreshold", cfg.regularVwapRocThreshold, 0.0001, 100.0);
        valid &= validateDoubleParam("regularVolumeRocThreshold", cfg.regularVolumeRocThreshold, 0.0001, 1000.0);
        
        // Regular ROC periods - must be positive
        valid &= validateIntegerParam("regularPriceRocPeriod", cfg.regularPriceRocPeriod, 1, 500);
        valid &= validateIntegerParam("regularRsiRocPeriod", cfg.regularRsiRocPeriod, 1, 500);
        valid &= validateIntegerParam("regularObvRocPeriod", cfg.regularObvRocPeriod, 1, 500);
        valid &= validateIntegerParam("regularMfiRocPeriod", cfg.regularMfiRocPeriod, 1, 500);
        valid &= validateIntegerParam("regularPercentBRocPeriod", cfg.regularPercentBRocPeriod, 1, 500);
        valid &= validateIntegerParam("regularVwapRocPeriod", cfg.regularVwapRocPeriod, 1, 500);
        valid &= validateIntegerParam("regularVolumeRocPeriod", cfg.regularVolumeRocPeriod, 1, 500);
        
        // Signal and risk parameters - must be strictly positive (> 0)
        valid &= validateDoubleParam("comboSignalThreshold", cfg.comboSignalThreshold, 0.0001, 1.0);
        valid &= validateDoubleParam("highProbThreshold", cfg.highProbThreshold, 0.0001, 1.0);
        valid &= validateDoubleParam("stopLossPct", cfg.stopLossPct, 0.0001, 1.0);
        valid &= validateDoubleParam("initialProfitFloorPct", cfg.initialProfitFloorPct, 0.0001, 1.0);
        valid &= validateDoubleParam("subsequentProfitFloorPct", cfg.subsequentProfitFloorPct, 0.0001, 1.0);
        valid &= validateDoubleParam("spikeCooldownStddevThreshold", cfg.spikeCooldownStddevThreshold, 0.0001, 10.0);
        
        // Trading capital parameters - must be positive
        valid &= validateDoubleParam("equityPerTrade", cfg.equityPerTrade, 1.0, 1000000.0);
        valid &= validateDoubleParam("maxOpenTrades", cfg.maxOpenTrades, 1.0, 100.0);
        valid &= validateDoubleParam("totalEquityAvailable", cfg.totalEquityAvailable, 1.0, 10000000.0);
        
        if (!valid) {
            System.err.println("Configuration validation failed:");
            for (String warning : validationWarnings) {
                System.err.println("  - " + warning);
            }
        }
        
        return valid;
    }
    
    public boolean loadFromJson(String filepath) {
        try {
            File file = new File(filepath);
            if (!file.exists()) {
                return false;
            }
            this.config = objectMapper.readValue(file, TradingConfig.class);
            return true;
        } catch (IOException e) {
            System.err.println("Error loading config from JSON: " + e.getMessage());
            return false;
        }
    }
    
    public boolean saveToJson(String filepath) {
        try {
            objectMapper.writerWithDefaultPrettyPrinter()
                .writeValue(new File(filepath), config);
            return true;
        } catch (IOException e) {
            System.err.println("Error saving config to JSON: " + e.getMessage());
            return false;
        }
    }
    
    public TradingConfig getConfig() {
        return config;
    }
    
    public List<String> getWarnings() {
        return validationWarnings;
    }
}
