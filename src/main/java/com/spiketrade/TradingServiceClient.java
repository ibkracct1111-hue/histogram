package com.spiketrade;

import com.spiketrade.proto.*;
import io.grpc.ManagedChannel;
import io.grpc.ManagedChannelBuilder;
import io.grpc.StatusRuntimeException;
import io.grpc.stub.StreamObserver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

public class TradingServiceClient {
    private static final Logger logger = LoggerFactory.getLogger(TradingServiceClient.class);
    private static TradingServiceClient instance;
    
    private ManagedChannel channel;
    private TradingServiceGrpc.TradingServiceBlockingStub blockingStub;
    private TradingServiceGrpc.TradingServiceStub asyncStub;
    
    private boolean connected = false;
    private String serverHost = "localhost";
    private int serverPort = 50051;
    
    private Map<String, StreamObserver<?>> activeQuoteStreams = new ConcurrentHashMap<>();
    private Map<String, StreamObserver<?>> activeSignalStreams = new ConcurrentHashMap<>();
    
    private TradingServiceClient() {
        connect();
    }
    
    public static synchronized TradingServiceClient getInstance() {
        if (instance == null) {
            instance = new TradingServiceClient();
        }
        return instance;
    }
    
    private void connect() {
        try {
            if (channel != null && !channel.isShutdown()) {
                channel.shutdown();
            }
            
            channel = ManagedChannelBuilder
                .forAddress(serverHost, serverPort)
                .usePlaintext()
                .build();
            
            blockingStub = TradingServiceGrpc.newBlockingStub(channel);
            asyncStub = TradingServiceGrpc.newStub(channel);
            
            connected = true;
            logger.info("Connected to gRPC server at {}:{}", serverHost, serverPort);
            
        } catch (Exception e) {
            logger.error("Failed to connect to gRPC server", e);
            connected = false;
        }
    }
    
    public boolean isConnected() {
        return connected && channel != null && !channel.isShutdown();
    }
    
    public void reconnect() {
        logger.info("Reconnecting to server...");
        connect();
    }
    
    public void stopStreaming(List<String> symbols) {
        if (symbols == null || symbols.isEmpty()) {
            return;
        }
        
        int stoppedCount = 0;
        
        for (String symbol : symbols) {
            StreamObserver<?> quoteStream = activeQuoteStreams.remove(symbol);
            if (quoteStream != null) {
                try {
                    quoteStream.onCompleted();
                    stoppedCount++;
                    logger.info("Stopped quote stream for {}", symbol);
                } catch (Exception e) {
                    logger.warn("Error stopping quote stream for {}: {}", symbol, e.getMessage());
                }
            }
            
            StreamObserver<?> signalStream = activeSignalStreams.remove(symbol);
            if (signalStream != null) {
                try {
                    signalStream.onCompleted();
                    stoppedCount++;
                    logger.info("Stopped signal stream for {}", symbol);
                } catch (Exception e) {
                    logger.warn("Error stopping signal stream for {}: {}", symbol, e.getMessage());
                }
            }
        }
        
        if (stoppedCount > 0) {
            logger.info("Successfully stopped {} stream(s) for {} symbol(s)", stoppedCount, symbols.size());
        }
    }
    
    public void stopAllStreams() {
        List<String> allSymbols = new ArrayList<>();
        allSymbols.addAll(activeQuoteStreams.keySet());
        allSymbols.addAll(activeSignalStreams.keySet());
        
        if (!allSymbols.isEmpty()) {
            logger.info("Stopping all active streams for {} symbols", allSymbols.size());
            stopStreaming(allSymbols);
        }
    }
    
    public void shutdown() {
        stopAllStreams();
        
        try {
            if (channel != null) {
                channel.shutdown().awaitTermination(5, TimeUnit.SECONDS);
            }
        } catch (InterruptedException e) {
            logger.error("Error shutting down channel", e);
            Thread.currentThread().interrupt();
        }
    }
    
    public interface ConnectionCallback {
        void onSuccess(String message, MarketDataProto.ConnectionStatus status);
        void onError(String error);
    }
    
    public void connectQuestrade(String token, ConnectionCallback callback) {
        if (!isConnected()) {
            reconnect();
        }
        
        try {
            TradingServiceProto.ConnectRequest request = TradingServiceProto.ConnectRequest.newBuilder()
                .setQuestradeToken(token != null ? token : "")
                .build();
            
            TradingServiceProto.ConnectResponse response = blockingStub.connect(request);
            
            logger.info("Connect response: success={}, message={}", response.getSuccess(), response.getMessage());
            
            callback.onSuccess(response.getMessage(), response.getStatus());
            
        } catch (StatusRuntimeException e) {
            logger.error("Connect RPC failed", e);
            callback.onError("Failed to connect to backend: " + e.getStatus());
        }
    }
    
    public interface StatusCallback {
        void onStatus(boolean isTrading, MarketDataProto.ConnectionStatus connectionStatus, 
                     int totalSignals, int activePositions);
        void onError(String error);
    }
    
    public void getStatus(StatusCallback callback) {
        if (!isConnected()) {
            callback.onError("Not connected to backend");
            return;
        }
        
        try {
            TradingServiceProto.StatusRequest request = TradingServiceProto.StatusRequest.newBuilder().build();
            TradingServiceProto.StatusResponse response = blockingStub.getStatus(request);
            
            callback.onStatus(
                response.getIsTrading(),
                response.getConnectionStatus(),
                response.getTotalSignals(),
                response.getActivePositions()
            );
            
        } catch (StatusRuntimeException e) {
            logger.error("GetStatus RPC failed", e);
            callback.onError("Failed to get status: " + e.getStatus());
        }
    }
    
    public interface HistoricalDataCallback {
        void onData(List<MarketDataProto.Candle> candles);
        void onError(String error);
    }
    
    public void getHistoricalData(String symbol, int intervalMinutes, int numBars, 
                                  HistoricalDataCallback callback) {
        if (!isConnected()) {
            callback.onError("Not connected to backend");
            return;
        }
        
        try {
            MarketDataProto.HistoricalDataRequest request = MarketDataProto.HistoricalDataRequest.newBuilder()
                .setSymbol(symbol)
                .setIntervalMinutes(intervalMinutes)
                .setNumBars(numBars)
                .build();
            
            MarketDataProto.HistoricalDataResponse response = blockingStub.getHistoricalData(request);
            
            if (!response.getErrorMessage().isEmpty()) {
                callback.onError(response.getErrorMessage());
            } else {
                callback.onData(response.getCandlesList());
                logger.info("Received {} candles for {}", response.getCandlesCount(), symbol);
            }
            
        } catch (StatusRuntimeException e) {
            logger.error("GetHistoricalData RPC failed for {}", symbol, e);
            callback.onError("Failed to get historical data: " + e.getStatus());
        }
    }
    
    public interface QuoteCallback {
        void onQuote(MarketDataProto.Quote quote);
        void onError(String error);
        void onCompleted();
    }
    
    public StreamObserver<MarketDataProto.Quote> streamQuotes(List<String> symbols, QuoteCallback callback) {
        if (!isConnected()) {
            callback.onError("Not connected to backend");
            return null;
        }
        
        try {
            MarketDataProto.QuoteStreamRequest request = MarketDataProto.QuoteStreamRequest.newBuilder()
                .addAllSymbols(symbols)
                .build();
            
            StreamObserver<MarketDataProto.Quote> responseObserver = new StreamObserver<MarketDataProto.Quote>() {
                @Override
                public void onNext(MarketDataProto.Quote quote) {
                    callback.onQuote(quote);
                }
                
                @Override
                public void onError(Throwable t) {
                    logger.error("StreamQuotes error", t);
                    for (String symbol : symbols) {
                        activeQuoteStreams.remove(symbol);
                    }
                    callback.onError("Stream error: " + t.getMessage());
                }
                
                @Override
                public void onCompleted() {
                    logger.info("StreamQuotes completed");
                    for (String symbol : symbols) {
                        activeQuoteStreams.remove(symbol);
                    }
                    callback.onCompleted();
                }
            };
            
            asyncStub.streamQuotes(request, responseObserver);
            
            for (String symbol : symbols) {
                activeQuoteStreams.put(symbol, responseObserver);
            }
            
            logger.info("Started streaming quotes for {} symbols", symbols.size());
            
            return responseObserver;
            
        } catch (StatusRuntimeException e) {
            logger.error("StreamQuotes RPC failed", e);
            callback.onError("Failed to start quote stream: " + e.getStatus());
            return null;
        }
    }
    
    public interface SignalCallback {
        void onSignal(SpikeSignalsProto.BuySignal signal);
        void onError(String error);
        void onCompleted();
    }
    
    public StreamObserver<SpikeSignalsProto.BuySignal> streamSignals(
            List<String> symbols, double minProbability, SignalCallback callback) {
        if (!isConnected()) {
            callback.onError("Not connected to backend");
            return null;
        }
        
        try {
            SpikeSignalsProto.SignalStreamRequest request = SpikeSignalsProto.SignalStreamRequest.newBuilder()
                .addAllSymbols(symbols)
                .setMinProbability(minProbability)
                .build();
            
            StreamObserver<SpikeSignalsProto.BuySignal> responseObserver = new StreamObserver<SpikeSignalsProto.BuySignal>() {
                @Override
                public void onNext(SpikeSignalsProto.BuySignal signal) {
                    callback.onSignal(signal);
                }
                
                @Override
                public void onError(Throwable t) {
                    logger.error("StreamSignals error", t);
                    for (String symbol : symbols) {
                        activeSignalStreams.remove(symbol);
                    }
                    callback.onError("Signal stream error: " + t.getMessage());
                }
                
                @Override
                public void onCompleted() {
                    logger.info("StreamSignals completed");
                    for (String symbol : symbols) {
                        activeSignalStreams.remove(symbol);
                    }
                    callback.onCompleted();
                }
            };
            
            asyncStub.streamSignals(request, responseObserver);
            
            for (String symbol : symbols) {
                activeSignalStreams.put(symbol, responseObserver);
            }
            
            logger.info("Started streaming signals for {} symbols", symbols.size());
            
            return responseObserver;
            
        } catch (StatusRuntimeException e) {
            logger.error("StreamSignals RPC failed", e);
            callback.onError("Failed to start signal stream: " + e.getStatus());
            return null;
        }
    }
    
    public interface AnalysisStatusCallback {
        void onStatus(SpikeSignalsProto.AnalysisStatus status);
        void onError(String error);
    }
    
    public void getAnalysisStatus(String symbol, AnalysisStatusCallback callback) {
        if (!isConnected()) {
            callback.onError("Not connected to backend");
            return;
        }
        
        try {
            TradingServiceProto.AnalysisStatusRequest request = 
                TradingServiceProto.AnalysisStatusRequest.newBuilder()
                    .setSymbol(symbol)
                    .build();
            
            SpikeSignalsProto.AnalysisStatus response = blockingStub.getAnalysisStatus(request);
            callback.onStatus(response);
            
        } catch (StatusRuntimeException e) {
            logger.error("GetAnalysisStatus RPC failed for {}", symbol, e);
            callback.onError("Failed to get analysis status: " + e.getStatus());
        }
    }
    
    public interface TradingControlCallback {
        void onSuccess(String message);
        void onError(String error);
    }
    
    public void startTrading(List<String> symbols, TradingControlCallback callback) {
        if (!isConnected()) {
            callback.onError("Not connected to backend");
            return;
        }
        
        try {
            TradingServiceProto.StartTradingRequest request = 
                TradingServiceProto.StartTradingRequest.newBuilder()
                    .addAllSymbols(symbols)
                    .build();
            
            TradingServiceProto.TradingControlResponse response = blockingStub.startTrading(request);
            
            if (response.getSuccess()) {
                callback.onSuccess(response.getMessage());
                logger.info("Trading started: {}", response.getMessage());
            } else {
                callback.onError(response.getMessage());
            }
            
        } catch (StatusRuntimeException e) {
            logger.error("StartTrading RPC failed", e);
            callback.onError("Failed to start trading: " + e.getStatus());
        }
    }
    
    public void stopTrading(TradingControlCallback callback) {
        if (!isConnected()) {
            callback.onError("Not connected to backend");
            return;
        }
        
        try {
            TradingServiceProto.StopTradingRequest request = 
                TradingServiceProto.StopTradingRequest.newBuilder().build();
            
            TradingServiceProto.TradingControlResponse response = blockingStub.stopTrading(request);
            
            if (response.getSuccess()) {
                callback.onSuccess(response.getMessage());
                logger.info("Trading stopped: {}", response.getMessage());
            } else {
                callback.onError(response.getMessage());
            }
            
        } catch (StatusRuntimeException e) {
            logger.error("StopTrading RPC failed", e);
            callback.onError("Failed to stop trading: " + e.getStatus());
        }
    }
    
    public interface ConfigCallback {
        void onConfig(ConfigProto.TradingConfig config);
        void onError(String error);
    }
    
    public void getConfig(ConfigCallback callback) {
        if (!isConnected()) {
            callback.onError("Not connected to backend");
            return;
        }
        
        try {
            TradingServiceProto.ConfigRequest request = 
                TradingServiceProto.ConfigRequest.newBuilder().build();
            
            ConfigProto.ConfigResponse response = blockingStub.getConfig(request);
            
            if (response.getSuccess()) {
                callback.onConfig(response.getCurrentConfig());
            } else {
                callback.onError(response.getMessage());
            }
            
        } catch (StatusRuntimeException e) {
            logger.error("GetConfig RPC failed", e);
            callback.onError("Failed to get config: " + e.getStatus());
        }
    }
    
    public void updateConfig(ConfigProto.TradingConfig config, ConfigCallback callback) {
        if (!isConnected()) {
            callback.onError("Not connected to backend");
            return;
        }
        
        try {
            ConfigProto.ConfigUpdateRequest request = ConfigProto.ConfigUpdateRequest.newBuilder()
                .setConfig(config)
                .build();
            
            ConfigProto.ConfigResponse response = blockingStub.updateConfig(request);
            
            if (response.getSuccess()) {
                callback.onConfig(response.getCurrentConfig());
                logger.info("Config updated: {}", response.getMessage());
            } else {
                callback.onError(response.getMessage());
            }
            
        } catch (StatusRuntimeException e) {
            logger.error("UpdateConfig RPC failed", e);
            callback.onError("Failed to update config: " + e.getStatus());
        }
    }
    
    public interface SellWarningCallback {
        void onWarning(com.spiketrade.backend.SellWarning warning);
        void onNoWarning();
        void onError(String error);
    }
    
    public void getSellWarning(String symbol, SellWarningCallback callback) {
        if (!isConnected()) {
            callback.onError("Not connected to backend");
            return;
        }
        
        try {
            SpikeSignalsProto.SellWarningRequest request = 
                SpikeSignalsProto.SellWarningRequest.newBuilder()
                    .setSymbol(symbol)
                    .build();
            
            SpikeSignalsProto.SellWarning response = blockingStub.getSellWarning(request);
            
            // Check if warning probability is significant
            if (response.getWarningProbability() >= 0.5) {
                // Convert proto to SellWarning object
                com.spiketrade.backend.SellWarning warning = new com.spiketrade.backend.SellWarning();
                warning.timestamp = java.time.Instant.ofEpochMilli(response.getTimestampMs());
                warning.symbol = response.getSymbol();
                warning.price = response.getPrice();
                warning.warningProbability = response.getWarningProbability();
                warning.reason = response.getReason();
                
                // Add indicators if present
                if (response.hasIndicators()) {
                    com.spiketrade.backend.IndicatorsData indicators = 
                        new com.spiketrade.backend.IndicatorsData();
                    indicators.rsi = response.getIndicators().getRsi();
                    indicators.priceRoc = response.getIndicators().getPriceRoc();
                    indicators.volumeRoc = response.getIndicators().getVolumeRoc();
                    indicators.obv = response.getIndicators().getObv();
                    indicators.mfi = response.getIndicators().getMfi();
                    warning.indicators = indicators;
                }
                
                callback.onWarning(warning);
            } else {
                callback.onNoWarning();
            }
            
        } catch (StatusRuntimeException e) {
            logger.error("GetSellWarning RPC failed", e);
            callback.onError("Failed to get sell warning: " + e.getStatus());
        }
    }
    
    public interface OpenTradesCallback {
        void onTrades(List<TradingServiceProto.Trade> trades);
        void onError(String error);
    }
    
    public void getOpenTrades(OpenTradesCallback callback) {
        if (!isConnected()) {
            callback.onError("Not connected to backend");
            return;
        }
        
        try {
            TradingServiceProto.GetOpenTradesRequest request = 
                TradingServiceProto.GetOpenTradesRequest.newBuilder().build();
            
            TradingServiceProto.GetOpenTradesResponse response = blockingStub.getOpenTrades(request);
            callback.onTrades(response.getTradesList());
            logger.info("Retrieved {} open trades", response.getTradesCount());
            
        } catch (StatusRuntimeException e) {
            logger.error("GetOpenTrades RPC failed", e);
            callback.onError("Failed to get open trades: " + e.getStatus());
        }
    }
    
    public interface ClosedTradesCallback {
        void onTrades(List<TradingServiceProto.Trade> trades, double totalProfitLoss, 
                     int totalTrades, int winningTrades, double winRate);
        void onError(String error);
    }
    
    public void getClosedTrades(ClosedTradesCallback callback) {
        if (!isConnected()) {
            callback.onError("Not connected to backend");
            return;
        }
        
        try {
            TradingServiceProto.GetClosedTradesRequest request = 
                TradingServiceProto.GetClosedTradesRequest.newBuilder().build();
            
            TradingServiceProto.GetClosedTradesResponse response = blockingStub.getClosedTrades(request);
            callback.onTrades(
                response.getTradesList(),
                response.getTotalProfitLoss(),
                response.getTotalTrades(),
                response.getWinningTrades(),
                response.getWinRate()
            );
            logger.info("Retrieved {} closed trades", response.getTotalTrades());
            
        } catch (StatusRuntimeException e) {
            logger.error("GetClosedTrades RPC failed", e);
            callback.onError("Failed to get closed trades: " + e.getStatus());
        }
    }
}
