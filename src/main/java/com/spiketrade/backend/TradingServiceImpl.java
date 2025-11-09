package com.spiketrade.backend;



import com.spiketrade.proto.TradingServiceGrpc;
import com.spiketrade.proto.TradingServiceProto;
import static com.spiketrade.proto.TradingServiceProto.*;
import com.spiketrade.proto.MarketDataProto;
import com.spiketrade.proto.SpikeSignalsProto;
import com.spiketrade.proto.ConfigProto;
import io.grpc.stub.StreamObserver;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

public class TradingServiceImpl extends TradingServiceGrpc.TradingServiceImplBase {
    private final QuestradeClient questradeClient;
    private final SpikeAnalyzer analyzer;
    private final ConfigValidator configValidator;
    private final TradeTracker tradeTracker;
    private final CandleAggregator candleAggregator;  // NEW: Aggregates 1-min candles into N-min candles
    
    private final Object stateLock = new Object();
    private final AtomicBoolean isTrading = new AtomicBoolean(false);
    private final AtomicBoolean shutdown = new AtomicBoolean(false);
    private final AtomicInteger totalSignals = new AtomicInteger(0);
    private final AtomicInteger activePositions = new AtomicInteger(0);
    
    private final Set<String> activeSymbols = ConcurrentHashMap.newKeySet();
    private final Map<String, Instant> lastCandleTimestamps = new ConcurrentHashMap<>();  // FIX: Track last candle timestamp per symbol
    private volatile int currentTimeframeMultiplier = 1;  // FIX: Track current multiplier for newly added symbols
    private Thread sellSignalMonitor;
    
    public TradingServiceImpl(
            QuestradeClient questradeClient,
            SpikeAnalyzer analyzer,
            ConfigValidator configValidator) {
        this.questradeClient = questradeClient;
        this.analyzer = analyzer;
        this.configValidator = configValidator;
        this.tradeTracker = new TradeTracker();
        this.candleAggregator = new CandleAggregator();  // NEW: Initialize candle aggregator
        System.out.println("TradingServiceImpl initialized with TradeTracker and CandleAggregator");
    }
    
    @Override
    public void connect(ConnectRequest request, 
                       StreamObserver<ConnectResponse> responseObserver) {
        System.out.println("Connect request received with token: " + 
            (request.getQuestradeToken().isEmpty() ? "EMPTY" : "PROVIDED"));
        
        ConnectResponse.Builder response = ConnectResponse.newBuilder();
        
        if (request.getQuestradeToken().isEmpty()) {
            response.setSuccess(false);
            response.setMessage("No token provided, cannot connect to Questrade");
            
            ConnectionStatus status = questradeClient.getConnectionStatus();
            response.setStatus(convertConnectionStatus(status));
            
            responseObserver.onNext(response.build());
            responseObserver.onCompleted();
            return;
        }
        
        // Inject the token from GUI into QuestradeClient BEFORE authenticating
        questradeClient.setRefreshToken(request.getQuestradeToken());
        
        // Now authenticate with the updated token
        boolean success = questradeClient.authenticate();
        
        response.setSuccess(success);
        if (success) {
            response.setMessage("Connected to Questrade successfully");
        } else {
            response.setMessage("Questrade authentication failed - check your token");
        }
        
        ConnectionStatus status = questradeClient.getConnectionStatus();
        response.setStatus(convertConnectionStatus(status));
        
        System.out.println("Connect response: " + response.getMessage());
        
        responseObserver.onNext(response.build());
        responseObserver.onCompleted();
    }
    
    @Override
    public void getStatus(StatusRequest request, 
                         StreamObserver<StatusResponse> responseObserver) {
        synchronized (stateLock) {
            StatusResponse.Builder response = StatusResponse.newBuilder();
            response.setIsTrading(isTrading.get());
            response.setTotalSignals(totalSignals.get());
            response.setActivePositions(activePositions.get());
            
            ConnectionStatus status = questradeClient.getConnectionStatus();
            response.setConnectionStatus(convertConnectionStatus(status));
            
            responseObserver.onNext(response.build());
            responseObserver.onCompleted();
        }
    }
    
    @Override
    public void getHistoricalData(MarketDataProto.HistoricalDataRequest request,
                                 StreamObserver<MarketDataProto.HistoricalDataResponse> responseObserver) {
        System.out.println("GetHistoricalData request: " + request.getSymbol() +
                          " interval=" + request.getIntervalMinutes() +
                          " bars=" + request.getNumBars());
        
        MarketDataProto.HistoricalDataResponse.Builder response = MarketDataProto.HistoricalDataResponse.newBuilder();
        
        try {
            List<Candle> candles = questradeClient.getHistoricalData(
                request.getSymbol(),
                request.getIntervalMinutes(),
                request.getNumBars()
            );
            
            response.setSymbol(request.getSymbol());
            
            for (Candle candle : candles) {
                response.addCandles(convertCandle(candle));
            }
            
            System.out.println("Returned " + candles.size() + " candles");
            
        } catch (Exception e) {
            response.setErrorMessage(e.getMessage());
            System.err.println("GetHistoricalData error: " + e.getMessage());
        }
        
        responseObserver.onNext(response.build());
        responseObserver.onCompleted();
    }
    
    @Override
    public void streamQuotes(MarketDataProto.QuoteStreamRequest request,
                            StreamObserver<MarketDataProto.Quote> responseObserver) {
        System.out.println("StreamQuotes request for " + request.getSymbolsCount() + " symbols");
        
        // FIX: Apply current timeframe multiplier IMMEDIATELY when symbols are added
        for (String symbol : request.getSymbolsList()) {
            synchronized (stateLock) {
                boolean isNewSymbol = activeSymbols.add(symbol);
                if (isNewSymbol) {
                    candleAggregator.setTimeframeMultiplier(symbol, currentTimeframeMultiplier);
                    System.out.println("✅ Registered new symbol: " + symbol + " with " + currentTimeframeMultiplier + "x multiplier");
                }
            }
        }
        
        new Thread(() -> {
            while (!shutdown.get()) {
                for (String symbol : request.getSymbolsList()) {
                    try {
                        Quote quote = questradeClient.getQuote(symbol);
                        
                        MarketDataProto.Quote protoQuote = convertQuote(quote);
                        responseObserver.onNext(protoQuote);
                        
                        List<Candle> candles = questradeClient.getHistoricalData(symbol, 1, 1);
                        if (!candles.isEmpty()) {
                            Candle newCandle = candles.get(0);
                            
                            // FIX: Only process NEW candles (skip duplicates from polling same minute)
                            Instant lastTimestamp = lastCandleTimestamps.get(symbol);
                            if (lastTimestamp == null || newCandle.timestamp.isAfter(lastTimestamp)) {
                                // This is a NEW candle we haven't seen before
                                lastCandleTimestamps.put(symbol, newCandle.timestamp);
                                
                                // Use candle aggregator to potentially aggregate before analysis
                                Candle aggregatedCandle = candleAggregator.addCandleAndGetAggregated(symbol, newCandle);
                                
                                // Only add to analyzer if we got an aggregated candle back
                                // (null means we're still collecting candles for the current bucket)
                                if (aggregatedCandle != null) {
                                    analyzer.addCandle(symbol, aggregatedCandle);
                                    System.out.println("✅ Added aggregated candle for " + symbol + " at " + aggregatedCandle.timestamp);
                                }
                            } else {
                                // Duplicate candle from same minute, skip it
                                // System.out.println("Skipping duplicate candle for " + symbol + " at " + newCandle.timestamp);
                            }
                        }
                        
                    } catch (Exception e) {
                        System.err.println("StreamQuotes error for " + symbol + ": " + e.getMessage());
                    }
                }
                
                try {
                    Thread.sleep(5000);
                } catch (InterruptedException e) {
                    break;
                }
            }
            responseObserver.onCompleted();
        }).start();
    }
    
    @Override
    public void streamSignals(SpikeSignalsProto.SignalStreamRequest request,
                             StreamObserver<SpikeSignalsProto.BuySignal> responseObserver) {
        System.out.println("StreamSignals request for " + request.getSymbolsCount() + " symbols");
        
        double minProbability = request.getMinProbability();
        if (minProbability <= 0.0) {
            minProbability = 0.5;
        }
        
        final double finalMinProbability = minProbability;
        
        new Thread(() -> {
            while (!shutdown.get() && isTrading.get()) {
                for (String symbol : request.getSymbolsList()) {
                    try {
                        BuySignal signal = analyzer.analyzeBuySignal(symbol);
                        
                        if (signal != null && signal.signalProbability >= finalMinProbability) {
                            // FIX #4: Get current quote to calculate bid-ask spread
                            Quote quote = questradeClient.getQuote(symbol);
                            if (quote != null && quote.bid > 0 && quote.ask > 0) {
                                signal.bid = quote.bid;
                                signal.ask = quote.ask;
                                double midpoint = (quote.bid + quote.ask) / 2.0;
                                signal.spreadPercent = ((quote.ask - quote.bid) / midpoint) * 100.0;
                                
                                // FIX #4: Update signal price to ASK price to include spread cost
                                // This ensures all downstream calculations use the actual execution price
                                signal.price = quote.ask;
                                
                                System.out.println(String.format("Spread for %s: %.2f%% (bid=$%.2f ask=$%.2f, using ask for entry)", 
                                    symbol, signal.spreadPercent, quote.bid, quote.ask));
                            }
                            
                            SpikeSignalsProto.BuySignal protoSignal = convertBuySignal(signal);
                            responseObserver.onNext(protoSignal);
                            
                            totalSignals.incrementAndGet();
                            System.out.println("Generated buy signal for " + symbol +
                                              " with probability " + signal.signalProbability);
                            
                            // Automatically open trade if probability > 0.7
                            if (signal.signalProbability >= 0.7) {
                                // FIX #4: Reject trades with spread > 2%
                                if (signal.spreadPercent > 2.0) {
                                    System.out.println("REJECTED: Spread too wide for " + symbol + 
                                        " (" + String.format("%.2f", signal.spreadPercent) + "% > 2.0%)");
                                } else {
                                    TradingConfig config = configValidator.getConfig();
                                    // FIX #4: Calculate shares using ASK price (signal.price now equals ask)
                                    // This ensures position sizing accounts for spread cost
                                    int shares = (int) (config.equityPerTrade / signal.price);
                                    
                                    // FIX #4: Reduce position size for spreads > 1%
                                    if (signal.spreadPercent > 1.0) {
                                        shares = (int) (shares * 0.5); // Reduce position by 50%
                                        System.out.println("REDUCED POSITION: Spread > 1% for " + symbol + 
                                            " (" + String.format("%.2f", signal.spreadPercent) + "%), reducing shares by 50%");
                                    }
                                    
                                    // FIX #5: Check liquidity - reject if position exceeds 10% of avg volume
                                    double avgVolume = analyzer.getAverageVolume(symbol);
                                    if (avgVolume > 0) {
                                        double positionValue = shares * signal.price;  // Using ask price
                                        double volumeDollarValue = avgVolume * signal.price;
                                        double positionVsVolume = positionValue / volumeDollarValue;
                                        
                                        if (positionVsVolume > 0.10) {
                                            System.out.println("REJECTED: Insufficient liquidity for " + symbol + 
                                                " (position would be " + String.format("%.1f", positionVsVolume * 100) + 
                                                "% of avg volume, max 10%)");
                                            shares = 0; // Reject the trade
                                        } else {
                                            System.out.println("Liquidity check passed for " + symbol + 
                                                ": position is " + String.format("%.1f", positionVsVolume * 100) + 
                                                "% of avg volume (20-bar avg: " + String.format("%.0f", avgVolume) + " shares)");
                                        }
                                    }
                                    
                                    if (shares > 0) {
                                        // FIX #4: Entry price is already set to ask price in signal.price
                                        // TradeTracker will use the ask price for entry, properly accounting for spread
                                        tradeTracker.openTrade(symbol, signal.price, shares);
                                        activePositions.incrementAndGet();
                                        System.out.println("Opened trade for " + symbol + 
                                                          ": " + shares + " shares at $" + signal.price +
                                                          " (spread: " + String.format("%.2f", signal.spreadPercent) + "%)");
                                    }
                                }
                            }
                        }
                        
                    } catch (Exception e) {
                        System.err.println("StreamSignals error for " + symbol + ": " + e.getMessage());
                    }
                }
                
                try {
                    Thread.sleep(10000);
                } catch (InterruptedException e) {
                    break;
                }
            }
            responseObserver.onCompleted();
        }).start();
    }
    
    @Override
    public void getAnalysisStatus(AnalysisStatusRequest request,
                                  StreamObserver<SpikeSignalsProto.AnalysisStatus> responseObserver) {
        String symbol = request.getSymbol();
        
        SpikeSignalsProto.AnalysisStatus.Builder response = SpikeSignalsProto.AnalysisStatus.newBuilder();
        response.setSymbol(symbol);
        response.setDataPointsCollected(analyzer.getDataPointsCollected(symbol));
        response.setWarmupRequired(configValidator.getConfig().warmupDataPoints);
        response.setReadyForTrading(analyzer.isReadyForTrading(symbol));
        response.setTotalSpikesDetected(analyzer.getTotalSpikeCount(symbol));
        response.setBuySignalsGenerated(totalSignals.get());
        
        // Add latest indicators and buy probability
        try {
            IndicatorsData indicatorsData = analyzer.calculateIndicators(symbol);
            if (indicatorsData != null) {
                SpikeSignalsProto.Indicators.Builder indicators = 
                    SpikeSignalsProto.Indicators.newBuilder();
                indicators.setRsi(indicatorsData.rsi);
                indicators.setPriceRoc(indicatorsData.priceRoc);
                indicators.setVolumeRoc(indicatorsData.volumeRoc);
                indicators.setObv(indicatorsData.obv);
                indicators.setMfi(indicatorsData.mfi);
                indicators.setBollingerPosition(indicatorsData.bollingerPosition);
                indicators.setPercentB(indicatorsData.percentB);
                indicators.setVwap(indicatorsData.vwap);
                response.setLatestIndicators(indicators);
            }
            
            BuySignal signal = analyzer.analyzeBuySignal(symbol);
            if (signal != null) {
                response.setLatestBuyProbability(signal.signalProbability);
            } else {
                response.setLatestBuyProbability(0.0);
            }
        } catch (Exception e) {
            System.err.println("Error getting indicators for " + symbol + ": " + e.getMessage());
        }
        
        responseObserver.onNext(response.build());
        responseObserver.onCompleted();
    }
    
    @Override
    public void getSellWarning(SpikeSignalsProto.SellWarningRequest request,
                              StreamObserver<SpikeSignalsProto.SellWarning> responseObserver) {
        String symbol = request.getSymbol();
        
        try {
            SellWarning warning = analyzer.analyzeSellWarning(symbol);
            
            if (warning != null) {
                // Convert to proto
                SpikeSignalsProto.SellWarning.Builder protoWarning = 
                    SpikeSignalsProto.SellWarning.newBuilder();
                protoWarning.setTimestampMs(warning.timestamp.toEpochMilli());
                protoWarning.setSymbol(warning.symbol);
                protoWarning.setPrice(warning.price);
                protoWarning.setWarningProbability(warning.warningProbability);
                protoWarning.setReason(warning.reason);
                
                // Add indicators
                if (warning.indicators != null) {
                    SpikeSignalsProto.Indicators.Builder indicators = 
                        SpikeSignalsProto.Indicators.newBuilder();
                    indicators.setRsi(warning.indicators.rsi);
                    indicators.setPriceRoc(warning.indicators.priceRoc);
                    indicators.setVolumeRoc(warning.indicators.volumeRoc);
                    indicators.setObv(warning.indicators.obv);
                    indicators.setMfi(warning.indicators.mfi);
                    protoWarning.setIndicators(indicators);
                }
                
                responseObserver.onNext(protoWarning.build());
                System.out.println("Sent sell warning for " + symbol + 
                                 " with probability " + warning.warningProbability);
            } else {
                // No warning detected - send empty warning with 0 probability
                SpikeSignalsProto.SellWarning.Builder noWarning = 
                    SpikeSignalsProto.SellWarning.newBuilder();
                noWarning.setSymbol(symbol);
                noWarning.setWarningProbability(0.0);
                noWarning.setReason("No sell warning conditions detected");
                responseObserver.onNext(noWarning.build());
            }
            
            responseObserver.onCompleted();
            
        } catch (Exception e) {
            System.err.println("Error analyzing sell warning for " + symbol + ": " + e.getMessage());
            responseObserver.onError(e);
        }
    }
    
    @Override
    public void updateConfig(ConfigProto.ConfigUpdateRequest request,
                            StreamObserver<ConfigProto.ConfigResponse> responseObserver) {
        System.out.println("UpdateConfig request received");
        
        synchronized (stateLock) {
            ConfigProto.ConfigResponse.Builder response = ConfigProto.ConfigResponse.newBuilder();
            
            try {
                ConfigProto.TradingConfig newConfig = request.getConfig();
                TradingConfig config = configValidator.getConfig();
                
                System.out.println("Applying configuration updates:");
                
                if (newConfig.getDataPoints() > 0) {
                    config.dataPoints = newConfig.getDataPoints();
                    System.out.println("  - Data points: " + config.dataPoints);
                }
                if (newConfig.getWarmupDataPoints() > 0) {
                    config.warmupDataPoints = newConfig.getWarmupDataPoints();
                    System.out.println("  - Warmup points: " + config.warmupDataPoints);
                }
                if (newConfig.getBuyPeriodMinutes() > 0) {
                    config.buyPeriodMinutes = newConfig.getBuyPeriodMinutes();
                    System.out.println("  - Buy period: " + config.buyPeriodMinutes + " min");
                }
                if (newConfig.getBbLengthMinutes() > 0) {
                    config.bbLengthMinutes = newConfig.getBbLengthMinutes();
                    System.out.println("  - BB length: " + config.bbLengthMinutes + " min");
                }
                if (newConfig.getRsiLengthMinutes() > 0) {
                    config.rsiLengthMinutes = newConfig.getRsiLengthMinutes();
                    System.out.println("  - RSI length: " + config.rsiLengthMinutes + " min");
                }
                if (newConfig.getComboSignalThreshold() > 0) {
                    config.comboSignalThreshold = newConfig.getComboSignalThreshold();
                    System.out.println("  - Combo threshold: " + config.comboSignalThreshold);
                }
                if (newConfig.getSpikeCooldownStddevThreshold() > 0) {
                    config.spikeCooldownStddevThreshold = newConfig.getSpikeCooldownStddevThreshold();
                    System.out.println("  - Spike cooldown: " + config.spikeCooldownStddevThreshold);
                }
                
                config.enableCooldowns = newConfig.getEnableCooldowns();
                System.out.println("  - Cooldowns enabled: " + config.enableCooldowns);
                
                // CRITICAL FIX: Read timeframe multiplier directly from config
                // Frontend now sends base periods + multiplier explicitly
                int timeframeMultiplier = newConfig.getTimeframeMultiplier();
                if (timeframeMultiplier <= 0) {
                    timeframeMultiplier = 1;  // Default to 1-minute if not set
                }
                
                boolean multiplierChanged = (currentTimeframeMultiplier != timeframeMultiplier);
                config.timeframeMultiplier = timeframeMultiplier;
                currentTimeframeMultiplier = timeframeMultiplier;  // FIX: Store for newly added symbols
                System.out.println("  - Timeframe multiplier: " + timeframeMultiplier + "x (from config)");
                System.out.println("  - RSI period received: " + newConfig.getRsiLengthMinutes() + " (BASE value, will be applied to " + timeframeMultiplier + "-minute candles)");
                
                // CRITICAL FIX: When multiplier changes, clear stale buckets and update ALL symbols
                if (multiplierChanged) {
                    System.out.println("⚠️  Timeframe multiplier changed! Clearing stale aggregation buckets...");
                }
                
                for (String symbol : activeSymbols) {
                    if (multiplierChanged) {
                        candleAggregator.clearPendingCandles(symbol);  // Clear stale 1-min data
                    }
                    candleAggregator.setTimeframeMultiplier(symbol, timeframeMultiplier);
                    System.out.println("  - Set " + timeframeMultiplier + "x multiplier for symbol: " + symbol);
                }
                
                // Convert TradingConfig to SpikeAnalysisConfig and propagate to analyzer
                SpikeAnalysisConfig analyzerConfig = new SpikeAnalysisConfig();
                
                // Legacy parameters
                analyzerConfig.statisticalThreshold = config.spikeCooldownStddevThreshold;
                analyzerConfig.spikeCooldownStddevThreshold = config.spikeCooldownStddevThreshold;
                analyzerConfig.qualityScoreThreshold = config.highProbThreshold;
                analyzerConfig.rollingWindowHours = 24;
                analyzerConfig.minSpikeSamples = 10;
                analyzerConfig.evaluationPeriodMinutes = config.buyPeriodMinutes;
                analyzerConfig.retrainFrequency = 100;
                analyzerConfig.maxSpikeHistory = 1000;
                
                // CRITICAL FIX: Use BASE periods (not multiplied) since we're feeding aggregated candles
                // Example: 10-min mode with RSI 14 → aggregated 10-min candles + RSI(14) = 140 min window
                // NOT: aggregated 10-min candles + RSI(140) = 1400 min window (WRONG!)
                analyzerConfig.rsiLengthMinutes = newConfig.getRsiLengthMinutes();  // BASE VALUE
                analyzerConfig.buyPeriodMinutes = newConfig.getBuyPeriodMinutes();  // BASE VALUE
                analyzerConfig.mfiPeriodMinutes = newConfig.getMfiPeriodMinutes();  // BASE VALUE
                analyzerConfig.bbLengthMinutes = newConfig.getBbLengthMinutes();  // BASE VALUE
                analyzerConfig.vwapPeriodMinutes = newConfig.getVwapPeriodMinutes();  // BASE VALUE
                
                // Individual spike ROC Z-thresholds
                analyzerConfig.spikePriceRocZThreshold = newConfig.getSpikePriceRocZThreshold();
                analyzerConfig.spikeRsiRocZThreshold = newConfig.getSpikeRsiRocZThreshold();
                analyzerConfig.spikeObvRocZThreshold = newConfig.getSpikeObvRocZThreshold();
                analyzerConfig.spikeMfiRocZThreshold = newConfig.getSpikeMfiRocZThreshold();
                analyzerConfig.spikePercentBRocZThreshold = newConfig.getSpikePercentBRocZThreshold();
                analyzerConfig.spikeVwapRocZThreshold = newConfig.getSpikeVwapRocZThreshold();
                analyzerConfig.spikeVolumeRocZThreshold = newConfig.getSpikeVolumeRocZThreshold();
                
                // Regular ROC thresholds
                analyzerConfig.regularPriceRocThreshold = newConfig.getRegularPriceRocThreshold();
                analyzerConfig.regularRsiRocThreshold = newConfig.getRegularRsiRocThreshold();
                analyzerConfig.regularObvRocThreshold = newConfig.getRegularObvRocThreshold();
                analyzerConfig.regularMfiRocThreshold = newConfig.getRegularMfiRocThreshold();
                analyzerConfig.regularPercentBRocThreshold = newConfig.getRegularPercentBRocThreshold();
                analyzerConfig.regularVwapRocThreshold = newConfig.getRegularVwapRocThreshold();
                analyzerConfig.regularVolumeRocThreshold = newConfig.getRegularVolumeRocThreshold();
                
                // Regular ROC periods
                analyzerConfig.regularPriceRocPeriod = newConfig.getRegularPriceRocPeriod();
                analyzerConfig.regularRsiRocPeriod = newConfig.getRegularRsiRocPeriod();
                analyzerConfig.regularObvRocPeriod = newConfig.getRegularObvRocPeriod();
                analyzerConfig.regularMfiRocPeriod = newConfig.getRegularMfiRocPeriod();
                analyzerConfig.regularPercentBRocPeriod = newConfig.getRegularPercentBRocPeriod();
                analyzerConfig.regularVwapRocPeriod = newConfig.getRegularVwapRocPeriod();
                analyzerConfig.regularVolumeRocPeriod = newConfig.getRegularVolumeRocPeriod();
                
                // Signal Rules
                analyzerConfig.enablePriceRocSpike = newConfig.getEnablePriceRocSpike();
                analyzerConfig.enableRsiRocSpike = newConfig.getEnableRsiRocSpike();
                analyzerConfig.enableObvRocSpike = newConfig.getEnableObvRocSpike();
                analyzerConfig.enableMfiRocSpike = newConfig.getEnableMfiRocSpike();
                analyzerConfig.enablePercentBRocSpike = newConfig.getEnablePercentBRocSpike();
                analyzerConfig.enableVwapRocSpike = newConfig.getEnableVwapRocSpike();
                analyzerConfig.enableVolumeRocSpike = newConfig.getEnableVolumeRocSpike();
                analyzerConfig.enableAdxIndicator = newConfig.getEnableAdxIndicator();
                analyzerConfig.useMlSpikes = newConfig.getUseMlSpikes();
                
                // Trading parameters
                analyzerConfig.comboSignalThreshold = newConfig.getComboSignalThreshold();
                analyzerConfig.highProbThreshold = newConfig.getHighProbThreshold();
                analyzerConfig.stopLossPct = newConfig.getStopLossPct();
                analyzerConfig.enableCooldowns = newConfig.getEnableCooldowns();
                
                // Propagate config updates to analyzer
                analyzer.updateConfig(analyzerConfig);
                System.out.println("Analyzer config updated with ALL parameters from UI");
                
                configValidator.saveToJson("trading_settings.json");
                System.out.println("Configuration saved to trading_settings.json");
                
                response.setSuccess(true);
                response.setMessage("Configuration updated and applied successfully");
                response.setCurrentConfig(convertTradingConfig(config));
                
            } catch (Exception e) {
                response.setSuccess(false);
                response.setMessage("Failed to update configuration: " + e.getMessage());
                System.err.println("Config update error: " + e.getMessage());
                e.printStackTrace();
            }
            
            responseObserver.onNext(response.build());
            responseObserver.onCompleted();
        }
    }
    
    @Override
    public void getConfig(ConfigRequest request,
                         StreamObserver<ConfigProto.ConfigResponse> responseObserver) {
        synchronized (stateLock) {
            ConfigProto.ConfigResponse.Builder response = ConfigProto.ConfigResponse.newBuilder();
            response.setSuccess(true);
            response.setMessage("Current configuration");
            
            TradingConfig config = configValidator.getConfig();
            response.setCurrentConfig(convertTradingConfig(config));
            
            responseObserver.onNext(response.build());
            responseObserver.onCompleted();
        }
    }
    
    @Override
    public void startTrading(StartTradingRequest request,
                            StreamObserver<TradingControlResponse> responseObserver) {
        System.out.println("StartTrading request received with " + request.getSymbolsCount() + " symbols");
        
        synchronized (stateLock) {
            TradingControlResponse.Builder response = TradingControlResponse.newBuilder();
            
            if (isTrading.get()) {
                response.setSuccess(false);
                response.setMessage("Trading is already active");
                responseObserver.onNext(response.build());
                responseObserver.onCompleted();
                return;
            }
            
            for (String symbol : request.getSymbolsList()) {
                activeSymbols.add(symbol);
                
                // NEW: Set timeframe multiplier for this symbol when starting trading
                TradingConfig config = configValidator.getConfig();
                candleAggregator.setTimeframeMultiplier(symbol, config.timeframeMultiplier);
            }
            
            isTrading.set(true);
            
            // Start sell signal monitoring thread
            startSellSignalMonitoring();
            
            response.setSuccess(true);
            response.setMessage("Trading started successfully");
            
            System.out.println("Trading started for " + activeSymbols.size() + " symbols");
            
            responseObserver.onNext(response.build());
            responseObserver.onCompleted();
        }
    }
    
    @Override
    public void stopTrading(StopTradingRequest request,
                           StreamObserver<TradingControlResponse> responseObserver) {
        System.out.println("StopTrading request received");
        
        synchronized (stateLock) {
            TradingControlResponse.Builder response = TradingControlResponse.newBuilder();
            
            if (!isTrading.get()) {
                response.setSuccess(false);
                response.setMessage("Trading is not active");
                responseObserver.onNext(response.build());
                responseObserver.onCompleted();
                return;
            }
            
            isTrading.set(false);
            
            // Stop sell signal monitoring thread
            if (sellSignalMonitor != null && sellSignalMonitor.isAlive()) {
                sellSignalMonitor.interrupt();
            }
            
            response.setSuccess(true);
            response.setMessage("Trading stopped successfully");
            
            System.out.println("Trading stopped");
            
            responseObserver.onNext(response.build());
            responseObserver.onCompleted();
        }
    }
    
    private void startSellSignalMonitoring() {
        sellSignalMonitor = new Thread(() -> {
            System.out.println("Sell signal monitoring thread started");
            
            while (!shutdown.get() && isTrading.get()) {
                try {
                    List<Trade> openTrades = tradeTracker.getOpenTrades();
                    
                    for (Trade trade : openTrades) {
                        try {
                            // Get current quote for the symbol
                            Quote quote = questradeClient.getQuote(trade.symbol);
                            double currentPrice = quote.price;
                            
                            // Check sell conditions using SpikeAnalyzer
                            SellWarning sellWarning = analyzer.analyzeSellWarning(trade.symbol);
                            
                            // Close trade if sell warning probability > 0.7
                            if (sellWarning != null && sellWarning.warningProbability >= 0.7) {
                                tradeTracker.closeTrade(trade.symbol, currentPrice);
                                activePositions.decrementAndGet();
                                
                                System.out.println("Closed trade for " + trade.symbol + 
                                                  " at $" + currentPrice + 
                                                  " (Sell probability: " + sellWarning.warningProbability + 
                                                  ", Reason: " + sellWarning.reason + ")");
                            }
                            // Also check for stop loss
                            else {
                                TradingConfig config = configValidator.getConfig();
                                double lossPercent = ((currentPrice - trade.entryPrice) / trade.entryPrice) * 100.0;
                                
                                if (lossPercent <= -config.stopLossPct * 100.0) {
                                    tradeTracker.closeTrade(trade.symbol, currentPrice);
                                    activePositions.decrementAndGet();
                                    
                                    System.out.println("Closed trade for " + trade.symbol + 
                                                      " at $" + currentPrice + 
                                                      " (Stop loss triggered: " + lossPercent + "%)");
                                }
                            }
                            
                        } catch (Exception e) {
                            System.err.println("Error checking sell conditions for " + trade.symbol + ": " + e.getMessage());
                        }
                    }
                    
                    // Check every 15 seconds
                    Thread.sleep(15000);
                    
                } catch (InterruptedException e) {
                    System.out.println("Sell signal monitoring thread interrupted");
                    break;
                } catch (Exception e) {
                    System.err.println("Sell signal monitoring error: " + e.getMessage());
                }
            }
            
            System.out.println("Sell signal monitoring thread stopped");
        });
        
        sellSignalMonitor.start();
    }
    
    @Override
    public void getOpenTrades(GetOpenTradesRequest request,
                             StreamObserver<GetOpenTradesResponse> responseObserver) {
        GetOpenTradesResponse.Builder response = GetOpenTradesResponse.newBuilder();
        
        try {
            List<Trade> openTrades = tradeTracker.getOpenTrades();
            
            for (Trade trade : openTrades) {
                response.addTrades(convertTrade(trade));
            }
            
            System.out.println("Returned " + openTrades.size() + " open trades");
            
        } catch (Exception e) {
            System.err.println("Error getting open trades: " + e.getMessage());
        }
        
        responseObserver.onNext(response.build());
        responseObserver.onCompleted();
    }
    
    @Override
    public void getClosedTrades(GetClosedTradesRequest request,
                               StreamObserver<GetClosedTradesResponse> responseObserver) {
        GetClosedTradesResponse.Builder response = GetClosedTradesResponse.newBuilder();
        
        try {
            List<Trade> closedTrades = tradeTracker.getClosedTrades();
            double totalProfitLoss = tradeTracker.getTotalProfitLoss();
            
            int winningTrades = 0;
            for (Trade trade : closedTrades) {
                response.addTrades(convertTrade(trade));
                if (trade.profitLoss > 0) {
                    winningTrades++;
                }
            }
            
            response.setTotalProfitLoss(totalProfitLoss);
            response.setTotalTrades(closedTrades.size());
            response.setWinningTrades(winningTrades);
            
            if (closedTrades.size() > 0) {
                double winRate = (double) winningTrades / closedTrades.size() * 100.0;
                response.setWinRate(winRate);
            } else {
                response.setWinRate(0.0);
            }
            
            System.out.println("Returned " + closedTrades.size() + " closed trades");
            
        } catch (Exception e) {
            System.err.println("Error getting closed trades: " + e.getMessage());
        }
        
        responseObserver.onNext(response.build());
        responseObserver.onCompleted();
    }
    
    public void shutdown() {
        shutdown.set(true);
        isTrading.set(false);
        
        if (sellSignalMonitor != null && sellSignalMonitor.isAlive()) {
            sellSignalMonitor.interrupt();
        }
    }
    
    private MarketDataProto.ConnectionStatus convertConnectionStatus(ConnectionStatus src) {
        MarketDataProto.ConnectionStatus.Builder dst = 
            MarketDataProto.ConnectionStatus.newBuilder();
        
        switch (src.state) {
            case CONNECTED:
                dst.setState(MarketDataProto.ConnectionStatus.State.CONNECTED);
                break;
            case DISCONNECTED:
                dst.setState(MarketDataProto.ConnectionStatus.State.DISCONNECTED);
                break;
            case DEGRADED:
                dst.setState(MarketDataProto.ConnectionStatus.State.DEGRADED);
                break;
            case FAILED:
                dst.setState(MarketDataProto.ConnectionStatus.State.FAILED);
                break;
        }
        
        dst.setUsingFallback(src.usingFallback);
        if (src.fallbackReason != null) {
            dst.setFallbackReason(src.fallbackReason);
        }
        dst.setConsecutiveFailures(src.consecutiveFailures);
        
        return dst.build();
    }
    
    private SpikeSignalsProto.Indicators convertIndicators(IndicatorsData src) {
        return SpikeSignalsProto.Indicators.newBuilder()
            .setRsi(src.rsi)
            .setObv(src.obv)
            .setMfi(src.mfi)
            .setVwap(src.vwap)
            .setBollingerUpper(src.bollingerUpper)
            .setBollingerLower(src.bollingerLower)
            .setBollingerPosition(src.bollingerPosition)
            .setPercentB(src.percentB)
            .setPriceRoc(src.priceRoc)
            .setRsiRoc(src.rsiRoc)
            .setObvRoc(src.obvRoc)
            .setMfiRoc(src.mfiRoc)
            .setBollingerPosRoc(src.bollingerPosRoc)
            .setPercentBRoc(src.percentBRoc)
            .setVwapRoc(src.vwapRoc)
            .setVolumeRoc(src.volumeRoc)
            .build();
    }
    
    private SpikeSignalsProto.SpikeRecord convertSpikeRecord(SpikeRecord src) {
        SpikeSignalsProto.SpikeRecord.Builder dst = 
            SpikeSignalsProto.SpikeRecord.newBuilder();
        
        dst.setTimestampMs(src.timestamp.toEpochMilli());
        dst.setSymbol(src.symbol);
        dst.setSpikeType(src.spikeType);
        dst.setMagnitude(src.magnitude);
        dst.setDuration(src.duration);
        dst.setPriceAtSpike(src.priceAtSpike);
        dst.setVolumeAtSpike(src.volumeAtSpike);
        dst.setRsiAtSpike(src.rsiAtSpike);
        dst.setBollingerPosition(src.bollingerPosition);
        dst.setMarketVolatility(src.marketVolatility);
        dst.setTimeOfDay(src.timeOfDay);
        dst.setDayOfWeek(src.dayOfWeek);
        
        dst.setIndicators(convertIndicators(src.indicators));
        
        if (src.outcomeProfitable != null) {
            dst.setOutcomeProfitable(src.outcomeProfitable);
        }
        if (src.outcomeScore != null) {
            dst.setOutcomeScore(src.outcomeScore);
        }
        if (src.statisticalZScore != null) {
            dst.setStatisticalZScore(src.statisticalZScore);
        }
        if (src.trendContext != null) {
            dst.setTrendContext(src.trendContext);
        }
        if (src.spikeQualityScore != null) {
            dst.setSpikeQualityScore(src.spikeQualityScore);
        }
        
        dst.setIsRootSpike(src.isRootSpike);
        dst.setRootSpikeScore(src.rootSpikeScore);
        dst.setUsedForSignal(src.usedForSignal);
        
        return dst.build();
    }
    
    private SpikeSignalsProto.BuySignal convertBuySignal(BuySignal src) {
        SpikeSignalsProto.BuySignal.Builder dst = 
            SpikeSignalsProto.BuySignal.newBuilder();
        
        dst.setTimestampMs(src.timestamp.toEpochMilli());
        dst.setSymbol(src.symbol);
        dst.setPrice(src.price);
        dst.setSignalProbability(src.signalProbability);
        dst.setReason(src.reason);
        
        dst.setIndicators(convertIndicators(src.indicators));
        
        for (SpikeRecord spike : src.spikes) {
            dst.addSpikes(convertSpikeRecord(spike));
        }
        
        return dst.build();
    }
    
    private MarketDataProto.Quote convertQuote(Quote src) {
        return MarketDataProto.Quote.newBuilder()
            .setSymbol(src.symbol)
            .setPrice(src.price)
            .setVolume(src.volume)
            .setBid(src.bid)
            .setAsk(src.ask)
            .setTimestampMs(src.timestamp.toEpochMilli())
            .build();
    }
    
    private MarketDataProto.Candle convertCandle(Candle src) {
        return MarketDataProto.Candle.newBuilder()
            .setTimestampMs(src.timestamp.toEpochMilli())
            .setOpen(src.open)
            .setHigh(src.high)
            .setLow(src.low)
            .setClose(src.close)
            .setVolume(src.volume)
            .build();
    }
    
    private ConfigProto.TradingConfig convertTradingConfig(TradingConfig src) {
        return ConfigProto.TradingConfig.newBuilder()
            .setDataPoints(src.dataPoints)
            .setWarmupDataPoints(src.warmupDataPoints)
            .setBuyPeriodMinutes(src.buyPeriodMinutes)
            .setBbLengthMinutes(src.bbLengthMinutes)
            .setRsiLengthMinutes(src.rsiLengthMinutes)
            .setComboSignalThreshold(src.comboSignalThreshold)
            .setSpikeCooldownStddevThreshold(src.spikeCooldownStddevThreshold)
            .setEnableCooldowns(src.enableCooldowns)
            .build();
    }
    
    private TradingServiceProto.Trade convertTrade(Trade src) {
        TradingServiceProto.Trade.Builder dst = TradingServiceProto.Trade.newBuilder();
        
        dst.setSymbol(src.symbol);
        dst.setEntryPrice(src.entryPrice);
        dst.setShares(src.shares);
        dst.setIsOpen(src.isOpen);
        
        if (src.entryTime != null) {
            dst.setEntryTimeMs(src.entryTime.toEpochMilli());
        }
        
        if (!src.isOpen) {
            dst.setExitPrice(src.exitPrice);
            dst.setProfitLoss(src.profitLoss);
            dst.setProfitLossPct(src.profitLossPct);
            
            if (src.exitTime != null) {
                dst.setExitTimeMs(src.exitTime.toEpochMilli());
            }
        }
        
        return dst.build();
    }
}
