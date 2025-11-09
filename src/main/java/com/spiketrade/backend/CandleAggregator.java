package com.spiketrade.backend;

import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * CandleAggregator - Aggregates 1-minute candles into N-minute candles based on timeframe mode
 * 
 * This is the fix for the timeframe analysis bug where the app was always analyzing 1-minute candles
 * regardless of the selected timeframe (1 min, 10 min, 30 min, etc.)
 * 
 * Key Concept:
 * - When timeframe is "10 minutes", it batches ten 1-minute candles into one 10-minute candle
 * - When timeframe is "30 minutes", it batches thirty 1-minute candles into one 30-minute candle
 * - This allows the analysis to truly work at different timescales, not just with longer periods
 * 
 * Important: Uses timestamp-based bucketing to align to real timeframe boundaries
 * (e.g., 10-minute candles always start at :00, :10, :20, :30, :40, :50)
 */
public class CandleAggregator {
    // Symbol -> Bucket timestamp -> list of candles in that bucket
    private final Map<String, Map<Long, List<Candle>>> candleBuckets;
    private final Map<String, Integer> timeframeMultipliers;  // Symbol -> timeframe multiplier (1, 10, 30, 60, 180)
    private final Object lock = new Object();
    
    public CandleAggregator() {
        this.candleBuckets = new ConcurrentHashMap<>();
        this.timeframeMultipliers = new ConcurrentHashMap<>();
    }
    
    /**
     * Set the timeframe multiplier for a symbol
     * @param symbol Stock symbol
     * @param multiplier Timeframe multiplier (1=1min, 10=10min, 30=30min, 60=1hour, 180=3hours)
     */
    public void setTimeframeMultiplier(String symbol, int multiplier) {
        synchronized (lock) {
            timeframeMultipliers.put(symbol, multiplier);
            System.out.println("CandleAggregator: Set timeframe multiplier for " + symbol + " to " + multiplier + "x");
        }
    }
    
    /**
     * Add a 1-minute candle and get back an aggregated candle if the timeframe bucket is complete
     * 
     * Uses timestamp-based bucketing to ensure candles align to real timeframe boundaries.
     * For example, with 10-minute timeframe, buckets start at :00, :10, :20, :30, :40, :50
     * 
     * @param symbol Stock symbol
     * @param oneMinCandle The 1-minute candle to add
     * @return Aggregated candle if the bucket is complete, null otherwise
     */
    public Candle addCandleAndGetAggregated(String symbol, Candle oneMinCandle) {
        synchronized (lock) {
            // Get the timeframe multiplier for this symbol (default to 1 if not set)
            int multiplier = timeframeMultipliers.getOrDefault(symbol, 1);
            
            // If multiplier is 1, just return the candle as-is (no aggregation needed)
            if (multiplier == 1) {
                return oneMinCandle;
            }
            
            // Calculate the bucket this candle belongs to
            // Floor the timestamp to the nearest N-minute boundary
            long bucketTimestamp = getBucketTimestamp(oneMinCandle.timestamp, multiplier);
            
            // Get or create the bucket map for this symbol
            candleBuckets.putIfAbsent(symbol, new ConcurrentHashMap<>());
            Map<Long, List<Candle>> symbolBuckets = candleBuckets.get(symbol);
            
            // Get or create the list of candles for this bucket
            symbolBuckets.putIfAbsent(bucketTimestamp, new ArrayList<>());
            List<Candle> bucketCandles = symbolBuckets.get(bucketTimestamp);
            
            // Add the candle to the bucket
            bucketCandles.add(oneMinCandle);
            
            // Check if bucket is complete (has N candles where N = multiplier)
            if (bucketCandles.size() >= multiplier) {
                // Aggregate the candles in this bucket
                Candle aggregated = aggregateCandles(bucketCandles, bucketTimestamp);
                
                // Remove the completed bucket
                symbolBuckets.remove(bucketTimestamp);
                
                System.out.println("CandleAggregator: Completed " + multiplier + "-minute bucket for " + symbol + 
                                 " starting at " + Instant.ofEpochMilli(bucketTimestamp) + 
                                 " (" + bucketCandles.size() + " candles)");
                
                return aggregated;
            }
            
            // Bucket not complete yet, return null
            return null;
        }
    }
    
    /**
     * Calculate the bucket timestamp by flooring to the nearest N-minute boundary
     * 
     * For example, with 10-minute multiplier:
     * - 09:31 -> 09:30
     * - 09:39 -> 09:30
     * - 09:40 -> 09:40
     */
    private long getBucketTimestamp(Instant timestamp, int multiplierMinutes) {
        long epochMillis = timestamp.toEpochMilli();
        long minutesMillis = 60 * 1000L;
        long bucketSizeMillis = multiplierMinutes * minutesMillis;
        
        // Floor to nearest bucket boundary
        return (epochMillis / bucketSizeMillis) * bucketSizeMillis;
    }
    
    /**
     * Aggregate multiple 1-minute candles into a single N-minute candle
     * 
     * Rules for aggregation:
     * - Open: First candle's open price (chronologically)
     * - High: Highest high across all candles
     * - Low: Lowest low across all candles
     * - Close: Last candle's close price (chronologically)
     * - Volume: Sum of all volumes
     * - Timestamp: Bucket timestamp (aligned to timeframe boundary)
     */
    private Candle aggregateCandles(List<Candle> candles, long bucketTimestamp) {
        if (candles.isEmpty()) {
            throw new IllegalArgumentException("Cannot aggregate empty list of candles");
        }
        
        // Sort candles by timestamp to ensure correct chronological order
        candles.sort(Comparator.comparing(c -> c.timestamp));
        
        Candle first = candles.get(0);
        Candle last = candles.get(candles.size() - 1);
        
        // Create aggregated candle
        Candle aggregated = new Candle();
        aggregated.timestamp = Instant.ofEpochMilli(bucketTimestamp);  // Use bucket timestamp (aligned)
        aggregated.open = first.open;           // Open of first candle
        aggregated.close = last.close;          // Close of last candle
        
        // Find highest high and lowest low across all candles
        double highestHigh = Double.NEGATIVE_INFINITY;
        double lowestLow = Double.POSITIVE_INFINITY;
        long totalVolume = 0;
        
        for (Candle c : candles) {
            if (c.high > highestHigh) highestHigh = c.high;
            if (c.low < lowestLow) lowestLow = c.low;
            totalVolume += c.volume;
        }
        
        aggregated.high = highestHigh;
        aggregated.low = lowestLow;
        aggregated.volume = totalVolume;
        
        return aggregated;
    }
    
    /**
     * Clear all buckets for a symbol (useful when changing timeframes)
     */
    public void clearPendingCandles(String symbol) {
        synchronized (lock) {
            candleBuckets.remove(symbol);
            System.out.println("CandleAggregator: Cleared all buckets for " + symbol);
        }
    }
    
    /**
     * Get the total number of pending (not yet aggregated) candles across all buckets for a symbol
     */
    public int getPendingCount(String symbol) {
        synchronized (lock) {
            Map<Long, List<Candle>> symbolBuckets = candleBuckets.get(symbol);
            if (symbolBuckets == null) return 0;
            
            int total = 0;
            for (List<Candle> bucket : symbolBuckets.values()) {
                total += bucket.size();
            }
            return total;
        }
    }
}
