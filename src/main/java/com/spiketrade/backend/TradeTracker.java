package com.spiketrade.backend;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

public class TradeTracker {
    private final List<Trade> openTrades;
    private final List<Trade> closedTrades;
    private final Object lock = new Object();
    
    public TradeTracker() {
        this.openTrades = new ArrayList<>();
        this.closedTrades = new ArrayList<>();
    }
    
    public void openTrade(String symbol, double price, int shares) {
        synchronized (lock) {
            Trade trade = new Trade();
            trade.symbol = symbol;
            trade.entryPrice = price;
            trade.shares = shares;
            trade.entryTime = Instant.now();
            trade.isOpen = true;
            
            openTrades.add(trade);
        }
    }
    
    public void closeTrade(String symbol, double price) {
        synchronized (lock) {
            for (int i = 0; i < openTrades.size(); i++) {
                Trade trade = openTrades.get(i);
                if (trade.symbol.equals(symbol)) {
                    trade.exitPrice = price;
                    trade.exitTime = Instant.now();
                    trade.isOpen = false;
                    trade.profitLoss = (trade.exitPrice - trade.entryPrice) * trade.shares;
                    trade.profitLossPct = ((trade.exitPrice - trade.entryPrice) / trade.entryPrice) * 100.0;
                    
                    closedTrades.add(trade);
                    openTrades.remove(i);
                    break;
                }
            }
        }
    }
    
    public List<Trade> getOpenTrades() {
        synchronized (lock) {
            return new ArrayList<>(openTrades);
        }
    }
    
    public List<Trade> getClosedTrades() {
        synchronized (lock) {
            return new ArrayList<>(closedTrades);
        }
    }
    
    public double getTotalProfitLoss() {
        synchronized (lock) {
            double total = 0.0;
            for (Trade trade : closedTrades) {
                total += trade.profitLoss;
            }
            return total;
        }
    }
}
