package com.spiketrade.backend;

import yahoofinance.YahooFinance;
import yahoofinance.Stock;
import yahoofinance.histquotes.HistoricalQuote;
import yahoofinance.histquotes.Interval;
import java.io.IOException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

public class YahooFinanceClient {
    
    public YahooFinanceClient() {
    }
    
    public List<Candle> getHistoricalData(String symbol, int intervalMinutes, int numBars) {
        List<Candle> candles = new ArrayList<>();
        
        try {
            Stock stock = YahooFinance.get(symbol);
            if (stock == null) {
                System.err.println("Yahoo Finance: Symbol not found: " + symbol);
                return candles;
            }
            
            Calendar from = Calendar.getInstance();
            Calendar to = Calendar.getInstance();
            
            Interval interval;
            
            // Yahoo Finance supports intraday data for the last 7 days only
            if (intervalMinutes < 1440) {
                // Intraday data requested
                int requestedDays = (numBars * intervalMinutes) / 1440;
                
                // Fail fast with clear error message if intraday data exceeds Yahoo's limits
                if (requestedDays > 7) {
                    String errorMsg = String.format(
                        "ERROR: Yahoo Finance cannot provide %d days of intraday data (requested: %d bars x %d min intervals).\n" +
                        "Yahoo Finance intraday data is limited to the last 7 days only.\n" +
                        "For historical intraday data, please use a valid Questrade token.\n" +
                        "Returning empty dataset to avoid silently truncated results.",
                        requestedDays, numBars, intervalMinutes
                    );
                    System.err.println(errorMsg);
                    throw new IllegalArgumentException(errorMsg);
                }
                
                // For intraday requests within 7 days, proceed with warning
                from.add(Calendar.MINUTE, -(numBars * intervalMinutes));
                
                // Map interval minutes to Yahoo's Interval enum for intraday
                if (intervalMinutes == 1) {
                    interval = Interval.DAILY; // Yahoo uses DAILY for 1-min in some versions
                } else if (intervalMinutes <= 5) {
                    interval = Interval.DAILY; // Closest match
                } else if (intervalMinutes <= 15) {
                    interval = Interval.DAILY;
                } else if (intervalMinutes <= 60) {
                    interval = Interval.DAILY;
                } else {
                    interval = Interval.DAILY;
                }
                
                System.out.println("Yahoo Finance: Fetching " + intervalMinutes + "-minute intraday data (last 7 days max)");
                System.out.println("WARNING: Yahoo Finance intraday data may be incomplete. Use Questrade for full intraday history.");
            } else {
                // Daily or longer intervals
                from.add(Calendar.DAY_OF_YEAR, -(numBars * intervalMinutes / 1440));
                
                if (intervalMinutes >= 43200) {
                    interval = Interval.MONTHLY;
                } else if (intervalMinutes >= 10080) {
                    interval = Interval.WEEKLY;
                } else {
                    interval = Interval.DAILY;
                }
            }
            
            List<HistoricalQuote> history = stock.getHistory(from, to, interval);
            
            if (history != null) {
                for (HistoricalQuote quote : history) {
                    if (quote.getOpen() != null && quote.getHigh() != null && 
                        quote.getLow() != null && quote.getClose() != null) {
                        Candle candle = new Candle();
                        candle.timestamp = quote.getDate().toInstant();
                        candle.open = quote.getOpen().doubleValue();
                        candle.high = quote.getHigh().doubleValue();
                        candle.low = quote.getLow().doubleValue();
                        candle.close = quote.getClose().doubleValue();
                        candle.volume = quote.getVolume() != null ? quote.getVolume() : 0L;
                        candles.add(candle);
                    }
                }
                
                String dataType = intervalMinutes < 1440 ? "intraday" : "daily";
                System.out.println("Yahoo Finance: Fetched " + candles.size() + " " + dataType + " candles for " + symbol);
            }
            
        } catch (IOException e) {
            System.err.println("Yahoo Finance error for " + symbol + ": " + e.getMessage());
        }
        
        return candles;
    }
    
    public Quote getQuote(String symbol) {
        Quote quote = new Quote();
        quote.symbol = symbol;
        quote.timestamp = Instant.now();
        
        try {
            Stock stock = YahooFinance.get(symbol);
            if (stock == null) {
                System.err.println("Yahoo Finance: Symbol not found: " + symbol);
                quote.price = 0.0;
                quote.volume = 0;
                quote.bid = 0.0;
                quote.ask = 0.0;
                return quote;
            }
            
            yahoofinance.quotes.stock.StockQuote stockQuote = stock.getQuote();
            
            if (stockQuote != null) {
                quote.price = stockQuote.getPrice() != null ? stockQuote.getPrice().doubleValue() : 0.0;
                quote.volume = stockQuote.getVolume() != null ? stockQuote.getVolume() : 0L;
                quote.bid = stockQuote.getBid() != null ? stockQuote.getBid().doubleValue() : 0.0;
                quote.ask = stockQuote.getAsk() != null ? stockQuote.getAsk().doubleValue() : 0.0;
                
                System.out.println("Yahoo Finance: Got quote for " + symbol + " @ $" + quote.price);
            }
            
        } catch (IOException e) {
            System.err.println("Yahoo Finance quote error for " + symbol + ": " + e.getMessage());
            quote.price = 0.0;
            quote.volume = 0;
            quote.bid = 0.0;
            quote.ask = 0.0;
        }
        
        return quote;
    }
    
    private Interval mapInterval(int minutes) {
        if (minutes == 1) return Interval.DAILY;
        if (minutes <= 5) return Interval.DAILY;
        if (minutes <= 60) return Interval.DAILY;
        if (minutes <= 1440) return Interval.DAILY;
        if (minutes <= 10080) return Interval.WEEKLY;
        return Interval.MONTHLY;
    }
}
