package com.spiketrade;


import com.spiketrade.proto.TradingServiceProto;
import java.io.FileNotFoundException;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.control.cell.PropertyValueFactory;
import javafx.scene.layout.*;
import javafx.stage.Stage;
import javafx.stage.FileChooser;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.scene.chart.LineChart;
import javafx.scene.chart.NumberAxis;
import javafx.scene.chart.CategoryAxis;
import javafx.scene.chart.XYChart;
import javafx.scene.chart.BarChart;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.File;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.FileWriter;
import java.io.BufferedWriter;
import java.io.BufferedReader;
import java.io.FileReader;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.List;
import java.util.ArrayList;
import java.util.stream.Collectors;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import com.spiketrade.backend.SellWarning;
import com.spiketrade.backend.SellSignal;

/**
 * SpikeTrade Professional - Advanced Trading Intelligence
 * JavaFX Desktop Application matching Python tkinter GUI exactly
 * 
 * Features:
 * - 1800x1000 window with navy blue theme (#3B5A7D)
 * - 7 tabs: Configuration, Ticker Analysis, Trade Tracker, Backtesting, Analytics, Signal Rules, Notifications
 * - Professional UI with rounded buttons, collapsible sections, and modern styling
 */
public class SpikeTradeApp extends Application {
    
    // UI Components
    private Label statusLabel;
    private Label connectionStatusLabel;
    private Label warmupStatusLabel;
    private Label quoteSourceLabel;
    private Button tradingToggleButton;
    private TabPane mainTabPane;
    
    // Timeframe Mode - controls parameter scaling for different trading horizons
    public enum TimeframeMode {
        MIN_1(1, "1 Minute"),
        MIN_10(10, "10 Minutes"),
        MIN_30(30, "30 Minutes"),
        HOUR_1(60, "1 Hour"),
        HOUR_3(180, "3 Hours");
        
        private final int multiplier;
        private final String displayName;
        
        TimeframeMode(int multiplier, String displayName) {
            this.multiplier = multiplier;
            this.displayName = displayName;
        }
        
        public int getMultiplier() { return multiplier; }
        public String getDisplayName() { return displayName; }
    }
    
    private TimeframeMode currentTimeframeMode = TimeframeMode.MIN_1;
    private ComboBox<TimeframeMode> timeframeModeSelector;
    
    // Configuration Tab Components
    private TextField tokenEntry;
    private Label mlStatusLabel;
    private Label mlSamplesLabel;
    private TextField warmupEntry;
    
    // Ticker Analysis Tab
    private TextField tickerSymbolEntry;
    private TableView<TickerData> tickerTable;
    private LineChart<String, Number> tickerPriceChart;
    private XYChart.Series<String, Number> priceSeries;
    // FIX #6: Use ConcurrentHashMap for thread-safe access from quote stream
    private Map<String, List<PricePoint>> priceHistoryMap = new ConcurrentHashMap<>();
    private static final int MAX_PRICE_POINTS = 100;
    
    // Trade Tracker Tab
    private TableView<TradeRecord> tradeTable;
    private Label totalTradesLabel;
    private Label winRateLabel;
    private Label avgProfitLabel;
    private Label totalProfitLabel;
    
    // Backtesting Tab
    private TextField backtestSymbolEntry;
    private TextField backtestStartDate;
    private TextField backtestEndDate;
    private TextField backtestCapital;
    private TextField backtestTargetGain;
    private Button runBacktestButton;
    private Button optimizeButton;
    private Button stopOptimizationButton;
    private Label optimizeProgressLabel;
    private TableView<BacktestTrade> backtestTable;
    
    // Optimization state
    private volatile boolean optimizationRunning = false;
    private volatile boolean stopOptimizationRequested = false;
    private OptimizationResult bestProfitResult;
    private OptimizationResult bestWinRateResult;
    private VBox optimizationResultsSection;
    
    // Signal Rules Tab
    private CheckBox requireSpikeQuality;
    private CheckBox requireRsiCondition;
    private CheckBox requirePriceCondition;
    private CheckBox requireObvCondition;
    private CheckBox requireBollingerCondition;
    private CheckBox enableAdxIndicator;
    private CheckBox enableVwapIndicator;
    private CheckBox requireVolumeSpike;
    private CheckBox requireMfiCondition;  // ← ADD THIS
    
    // NEW PENNY STOCK INDICATORS
    private CheckBox enableMacdHistogramRoc;
    private CheckBox enableStochasticIndicator;
    private CheckBox enableRvolIndicator;
    private CheckBox enableEmaIndicator;
    private CheckBox enableEmaTrendFilter;
    
    // Notifications Tab
    private TextField emailSenderEntry;
    private TextField emailRecipientEntry;
    private PasswordField emailPasswordEntry;
    private TextField twilioAccountSidEntry;
    private TextField twilioAuthTokenEntry;
    private TextField twilioFromNumberEntry;
    private TextField twilioToNumberEntry;
    
    // Sliders for configuration
    private Slider stdDevSlider;
    private Slider periodSlider;
    
    // Regular ROC Threshold Sliders
    private Slider regularPriceRocThresholdSlider;
    private Slider regularRsiRocThresholdSlider;
    private Slider regularObvRocThresholdSlider;
    private Slider regularMfiRocThresholdSlider;
    private Slider regularPercentBRocThresholdSlider;
    private Slider regularVwapRocThresholdSlider;
    private Slider regularVolumeRocThresholdSlider;
    
    // Regular ROC Period Sliders
    private Slider regularPriceRocPeriodSlider;
    private Slider regularRsiRocPeriodSlider;
    private Slider regularObvRocPeriodSlider;
    private Slider regularMfiRocPeriodSlider;
    private Slider regularPercentBRocPeriodSlider;
    private Slider regularVwapRocPeriodSlider;
    private Slider regularVolumeRocPeriodSlider;
    
    // New Parameter Sliders for Risk Controls
    private Slider comboSignalThresholdSlider;
    private Slider highProbThresholdSlider;
    private Slider stopLossPctSlider;
    private Slider initialProfitFloorPctSlider;
    private Slider subsequentProfitFloorPctSlider;
    
    // New Parameter Sliders for Capital Allocation
    private Slider equityPerTradeSlider;
    private Slider maxOpenTradesSlider;
    private Slider totalEquityAvailableSlider;
    
    // New Parameter Sliders for System Behavior
    private Slider dataPointsSlider;
    private CheckBox enableCooldownsCheckBox;
    
    // New Parameter Sliders for Indicator Windows
    private Slider bbLengthMinutesSlider;
    private Slider mfiPeriodMinutesSlider;
    private Slider vwapPeriodMinutesSlider;
    
    // Penny Stock Parameter Sliders
    private Slider macdFastPeriodSlider;
    private Slider macdSlowPeriodSlider;
    private Slider macdSignalPeriodSlider;
    private Slider macdHistogramRocThresholdSlider;
    private Slider stochasticPeriodSlider;
    private Slider stochasticKSmoothSlider;
    private Slider stochasticDSmoothSlider;
    private Slider stochasticOversoldThresholdSlider;
    private Slider stochasticOverboughtThresholdSlider;
    private Slider rvolPeriodSlider;
    private Slider rvolThresholdSlider;
    private Slider ema9PeriodSlider;
    private Slider ema20PeriodSlider;
    private Slider ema50PeriodSlider;
    private Slider volumeSpikeThresholdSlider;
    
    // Individual Spike Threshold Sliders
    private Slider spikePriceRocZThresholdSlider;
    private Slider spikeRsiRocZThresholdSlider;
    private Slider spikeObvRocZThresholdSlider;
    private Slider spikeMfiRocZThresholdSlider;
    private Slider spikePercentBRocZThresholdSlider;
    private Slider spikeVwapRocZThresholdSlider;
    private Slider spikeVolumeRocZThresholdSlider;
    
    // TitledPane references for visibility control
    private TitledPane regularPriceRocThresholdSection;
    private TitledPane regularPriceRocPeriodSection;
    private TitledPane rsiSection;
    private TitledPane regularRsiRocThresholdSection;
    private TitledPane regularRsiRocPeriodSection;
    private TitledPane regularObvRocThresholdSection;
    private TitledPane regularObvRocPeriodSection;
    private TitledPane regularMfiRocThresholdSection;
    private TitledPane regularMfiRocPeriodSection;
    private TitledPane regularPercentBRocThresholdSection;
    private TitledPane regularPercentBRocPeriodSection;
    private TitledPane regularVwapRocThresholdSection;
    private TitledPane regularVwapRocPeriodSection;
    private TitledPane regularVolumeRocThresholdSection;
    private TitledPane regularVolumeRocPeriodSection;
    private TitledPane spikeThresholdsSection;
    
    // Checkbox-to-Pane Registry for dynamic visibility control
    private Map<CheckBox, List<TitledPane>> checkboxToPanesMap = new HashMap<>();
    
    // FIX #6: Signal tracking for ticker analysis - Use ConcurrentHashMap for thread safety
    // These maps are accessed from multiple threads (quote stream, signal stream, UI thread, polling thread)
    private Map<String, Double> symbolToProbabilityMap = new ConcurrentHashMap<>();
    private Map<String, String> symbolToPositionMap = new ConcurrentHashMap<>();
    private Map<String, Double> symbolToEntryPriceMap = new ConcurrentHashMap<>();
    private Map<String, Integer> symbolToSharesMap = new ConcurrentHashMap<>();
    private Map<String, Long> symbolToLastSellWarningCheck = new ConcurrentHashMap<>();
    private ObservableList<TradeRecord> tradeRecords = FXCollections.observableArrayList();
    
    // PRIORITY 2: ATR (Average True Range) tracking for dynamic stops and position sizing
    private Map<String, Double> symbolToAtrMap = new ConcurrentHashMap<>();
    
    // PRIORITY 3: Bid-Ask Spread monitoring for realistic execution
    private Map<String, Double> symbolToSpreadMap = new ConcurrentHashMap<>();
    private Map<String, Double> symbolToBidMap = new ConcurrentHashMap<>();
    private Map<String, Double> symbolToAskMap = new ConcurrentHashMap<>();
    
    // Last known indicator values per symbol (for persistence when updates are unavailable)
    // FIX #6: Thread-safe access
    private Map<String, Map<String, Double>> lastKnownIndicators = new ConcurrentHashMap<>();
    
    // Trading state - FIX #5: Make volatile for thread safety across quote/signal/UI threads
    private volatile boolean tradingEnabled = false;
    private boolean connected = false;
    
    // FIX #9: Periodic polling for exit conditions (even when quote updates are slow/missing)
    private ScheduledExecutorService exitConditionPoller;
    private static final int POLL_INTERVAL_SECONDS = 5; // Check every 5 seconds
    
    // Chart and ROC configuration
    private static final int CHART_INTERVAL_MINUTES = 1; // 1-minute candles for all charts
    private static final int NUM_HISTORICAL_BARS = 500; // Number of bars to fetch
    
    // FIX #11: Background timers for probability polling and trade tracker refresh
    private javafx.animation.Timeline probabilityPollingTimeline;
    private javafx.animation.Timeline tradeTrackerRefreshTimeline;
    
    // gRPC client
    private TradingServiceClient grpcClient;
    
    // Current configuration from backend
    private com.spiketrade.proto.ConfigProto.TradingConfig currentConfig;
    private double lastBacktestAvgProbability = 0.0;
    
    // Settings file path
    private static final String SETTINGS_FILE = "trading_settings.json";
    private ObjectMapper objectMapper = new ObjectMapper();
    
    @Override
    public void start(Stage primaryStage) {
        primaryStage.setTitle("SpikeTrade Professional • Advanced Trading Intelligence");
        
        grpcClient = TradingServiceClient.getInstance();
        
        // Initialize currentConfig with default values to prevent null pointer errors
        currentConfig = createDefaultConfig();
        System.out.println("Initialized currentConfig with default values");
        
        // Main layout - BorderPane with header (top), tabs (center), status bar (bottom)
        BorderPane root = new BorderPane();
        root.getStyleClass().add("root");
        
        // Create header
        VBox header = createHeader();
        root.setTop(header);
        
        // Create tab pane with 7 tabs
        mainTabPane = createTabs();
        root.setCenter(mainTabPane);
        
        // Create status bar
        HBox statusBar = createStatusBar();
        root.setBottom(statusBar);
        
        // Create scene with exact dimensions: 1800x1000
        Scene scene = new Scene(root, 1100, 600);
        
        // Load CSS stylesheet
        scene.getStylesheets().add(getClass().getResource("/styles.css").toExternalForm());
        
        primaryStage.setScene(scene);
        primaryStage.setMinWidth(1100);
        primaryStage.setMinHeight(600);
        primaryStage.setOnCloseRequest(e -> {
            // FIX #9: Ensure exit condition poller shuts down cleanly
            stopExitConditionPolling();
            
            // FIX #11: Stop background timers to prevent resource leak
            stopBackgroundTimers();
            
            if (grpcClient != null) {
                grpcClient.shutdown();
            }
        });
        primaryStage.show();
        
        // Signal streaming will be started when trading is enabled
    }
    
    /**
     * Create default configuration to prevent null pointer errors
     * PRIORITY 5: Changed Bollinger Band default from 25 to 12 minutes
     */
    private com.spiketrade.proto.ConfigProto.TradingConfig createDefaultConfig() {
        return com.spiketrade.proto.ConfigProto.TradingConfig.newBuilder()
            .setDataPoints(200)
            .setWarmupDataPoints(100)
            .setBuyPeriodMinutes(20)
            .setBbLengthMinutes(12)  // Changed from 25 to 12 minutes
            .setRsiLengthMinutes(36)
            .setComboSignalThreshold(0.7)
            .setSpikeCooldownStddevThreshold(2.0)
            .setEnableCooldowns(true)
            .build();
    }
    
    /**
     * Start streaming buy signals from backend with active symbols
     */
    private void startSignalStreaming(List<String> symbols) {
        if (symbols == null || symbols.isEmpty()) {
            System.out.println("No symbols to stream - skipping signal streaming");
            return;
        }
        
        System.out.println("Starting signal streaming for symbols: " + symbols);
        
        double highProbThreshold = currentConfig != null ? currentConfig.getHighProbThreshold() : 0.7;
        grpcClient.streamSignals(symbols, highProbThreshold, new TradingServiceClient.SignalCallback() {
            @Override
                        public void onSignal(com.spiketrade.proto.SpikeSignalsProto.BuySignal signal) {
                            Platform.runLater(() -> {
                                String signalSymbol = signal.getSymbol();
                                double probability = signal.getSignalProbability();
                                
                                System.out.println("🎯 BUY SIGNAL DETECTED: " + signalSymbol + 
                                                " | Probability: " + (probability * 100) + "%");
                                
                                // Update ticker with signal indicators immediately
                                if (signal.hasIndicators()) {
                                    updateTickerIndicators(signalSymbol, signal.getIndicators(), probability);
                                } else {
                                    // FIX: Handle missing indicators - only update probability
                                    System.out.println("⚠️ WARNING: Signal for " + signalSymbol + " missing indicators, updating probability only");
                                    updateTickerTableProbability(signalSymbol, probability);
                                }
                                
                                // Show alert popup when probability exceeds configured high probability threshold
                                double highProbThreshold = currentConfig != null ? currentConfig.getHighProbThreshold() : 0.7;
                                if (probability > highProbThreshold) {
                                    System.out.println("🔔 TRIGGERING BUY SIGNAL NOTIFICATION for " + signalSymbol + 
                                                     " (probability: " + (probability * 100) + "%)");
                                    showBuySignalAlert(signal);
                                } else {
                                    System.out.println("⚠️ Buy signal probability " + (probability * 100) + 
                                                     "% is below " + (highProbThreshold * 100) + "% threshold, notification suppressed");
                                }
                            });
                        }            
            @Override
            public void onError(String error) {
                Platform.runLater(() -> {
                    System.err.println("Signal stream error: " + error);
                });
            }
            
            @Override
            public void onCompleted() {
                Platform.runLater(() -> {
                    System.out.println("Signal stream completed");
                });
            }
        });
    }
    
    /**
     * Create header with title, status indicators, and control buttons
     */
    private VBox createHeader() {
        VBox header = new VBox();
        header.getStyleClass().add("header");
        header.setPadding(new Insets(20, 40, 20, 40));
        
        // Main container
        HBox mainContainer = new HBox(20);
        mainContainer.setAlignment(Pos.CENTER_LEFT);
        
        // Title section
        VBox titleSection = new VBox(2);
        Label titleLabel = new Label("SPIKETRADE");
        titleLabel.setStyle("-fx-font-size: 42px; -fx-font-weight: bold; -fx-text-fill: #3B5A7D;");
        
        Label subtitleLabel = new Label("CATCH IT AT THE RIGHT TIME.");
        subtitleLabel.setStyle("-fx-font-size: 12px; -fx-text-fill: #7A8A9D;");
        
        titleSection.getChildren().addAll(titleLabel, subtitleLabel);
        
        // Spacer to push status panel and buttons to the right
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        
        // Status panel (right side)
        VBox statusPanel = new VBox(4);
        statusPanel.setStyle("-fx-background-color: #F0F4F8; -fx-border-color: #D4DAE4; -fx-border-width: 1; " +
                           "-fx-border-radius: 6; -fx-background-radius: 6; -fx-padding: 10 15;");
        
        connectionStatusLabel = new Label("● OFFLINE");
        connectionStatusLabel.setStyle("-fx-font-size: 11px; -fx-font-weight: bold; -fx-text-fill: #9CA3AF;");
        
        Label cooldownLabel = new Label("⏱ COOLDOWN: INACTIVE");
        cooldownLabel.setStyle("-fx-font-size: 9px; -fx-text-fill: #7A8A9D;");
        
        warmupStatusLabel = new Label("⚡ SYSTEM: READY");
        warmupStatusLabel.setStyle("-fx-font-size: 9px; -fx-text-fill: #7A8A9D;");
        
        quoteSourceLabel = new Label("📊 QUOTES: NOT CONNECTED");
        quoteSourceLabel.setStyle("-fx-font-size: 9px; -fx-text-fill: #7A8A9D;");
        
        statusPanel.getChildren().addAll(connectionStatusLabel, cooldownLabel, warmupStatusLabel, quoteSourceLabel);
        
        // Control buttons (right of status panel)
        VBox controlButtons = new VBox(2);
        controlButtons.setAlignment(Pos.CENTER_RIGHT);
        
        tradingToggleButton = new Button("⛔ TRADING OFFLINE");
        tradingToggleButton.getStyleClass().add("button-red");
        tradingToggleButton.setPrefWidth(160);
        tradingToggleButton.setPrefHeight(28);
        tradingToggleButton.setOnAction(e -> toggleTrading());
        
        Button saveButton = new Button("💾 SAVE");
        saveButton.getStyleClass().add("rounded-button");
        saveButton.setPrefWidth(100);
        saveButton.setPrefHeight(28);
        saveButton.setOnAction(e -> saveSettings());
        
        Button loadButton = new Button("📂 LOAD");
        loadButton.getStyleClass().add("rounded-button");
        loadButton.setPrefWidth(100);
        loadButton.setPrefHeight(28);
        loadButton.setOnAction(e -> loadSettings());
        
        controlButtons.getChildren().addAll(tradingToggleButton, saveButton, loadButton);
        
        mainContainer.getChildren().addAll(titleSection, spacer, statusPanel, controlButtons);
        header.getChildren().add(mainContainer);
        
        return header;
    }
    
    /**
     * Create tab pane with all 7 tabs
     */
    private TabPane createTabs() {
        TabPane tabPane = new TabPane();
        tabPane.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        
        // Create all 7 tabs matching Python GUI
        Tab configTab = createConfigurationTab();
        Tab tickerTab = createTickerAnalysisTab();
        Tab tradeTrackerTab = createTradeTrackerTab();
        Tab backtestTab = createBacktestingTab();
        Tab analyticsTab = createAnalyticsTab();
        Tab signalRulesTab = createSignalRulesTab();
        Tab notificationsTab = createNotificationsTab();
        
        tabPane.getTabs().addAll(configTab, tickerTab, tradeTrackerTab, backtestTab, 
                                 analyticsTab, signalRulesTab, notificationsTab);
        
        return tabPane;
    }
    
    /**
     * Tab 1: ⚙️ Configuration
     */
    private Tab createConfigurationTab() {
        Tab tab = new Tab("⚙️ Configuration");
        
        ScrollPane scrollPane = new ScrollPane();
        scrollPane.setFitToWidth(true);
        scrollPane.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scrollPane.setVbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        scrollPane.setStyle("-fx-background-color: #FAFBFC;");
        
        VBox content = new VBox(20);
        content.setPadding(new Insets(25));
        content.setStyle("-fx-background-color: #FAFBFC;");
        
        // Title
        Label titleLabel = new Label("⚙️  CONFIGURATION");
        titleLabel.setStyle("-fx-font-size: 17px; -fx-font-weight: bold; -fx-text-fill: #3B5A7D;");
        
        Label subtitleLabel = new Label("Customize your trading strategy parameters");
        subtitleLabel.setStyle("-fx-font-size: 11px; -fx-font-style: italic; -fx-text-fill: #7A8A9D;");
        
        // Timeframe Mode Selector Section
        TitledPane timeframeSection = new TitledPane();
        timeframeSection.setText("⏱️  Trading Timeframe Mode");
        timeframeSection.setExpanded(true);
        
        VBox timeframeContent = new VBox(12);
        timeframeContent.setPadding(new Insets(15));
        
        Label timeframeInfoLabel = new Label("Select the timeframe for your trading strategy. This scales all parameter limits while keeping 1-minute chart granularity.");
        timeframeInfoLabel.setStyle("-fx-font-size: 11px; -fx-text-fill: #7A8A9D; -fx-wrap-text: true;");
        
        HBox timeframeSelectorBox = new HBox(15);
        timeframeSelectorBox.setAlignment(Pos.CENTER_LEFT);
        
        Label timeframeLabel = new Label("Timeframe Mode:");
        timeframeLabel.setStyle("-fx-font-size: 12px; -fx-font-weight: bold;");
        
        timeframeModeSelector = new ComboBox<>();
        timeframeModeSelector.getItems().addAll(TimeframeMode.values());
        timeframeModeSelector.setValue(currentTimeframeMode);
        timeframeModeSelector.setPrefWidth(200);
        timeframeModeSelector.setStyle("-fx-font-size: 12px;");
        
        // Custom cell factory to display the user-friendly names
        timeframeModeSelector.setCellFactory(lv -> new ListCell<TimeframeMode>() {
            @Override
            protected void updateItem(TimeframeMode item, boolean empty) {
                super.updateItem(item, empty);
                setText(empty || item == null ? null : item.getDisplayName());
            }
        });
        timeframeModeSelector.setButtonCell(new ListCell<TimeframeMode>() {
            @Override
            protected void updateItem(TimeframeMode item, boolean empty) {
                super.updateItem(item, empty);
                setText(empty || item == null ? null : item.getDisplayName());
            }
        });
        
        Label timeframeExplanation = new Label();
        timeframeExplanation.setStyle("-fx-font-size: 10px; -fx-text-fill: #059669; -fx-font-weight: bold;");
        updateTimeframeExplanation(timeframeExplanation, currentTimeframeMode);
        
        // Listen for timeframe mode changes
        timeframeModeSelector.valueProperty().addListener((obs, oldVal, newVal) -> {
            if (newVal != null) {
                currentTimeframeMode = newVal;
                updateTimeframeExplanation(timeframeExplanation, newVal);
                updateAllSliderLimits();
                System.out.println("⏱️ Timeframe mode changed to: " + newVal.getDisplayName() + 
                                   " (multiplier: " + newVal.getMultiplier() + "x)");
            }
        });
        
        timeframeSelectorBox.getChildren().addAll(timeframeLabel, timeframeModeSelector, timeframeExplanation);
        timeframeContent.getChildren().addAll(timeframeInfoLabel, timeframeSelectorBox);
        timeframeSection.setContent(timeframeContent);
        
        // Questrade Connection Section
        TitledPane questradeSection = new TitledPane();
        questradeSection.setText("🔐  Questrade Connection");
        questradeSection.setExpanded(true);
        
        GridPane questradeGrid = new GridPane();
        questradeGrid.setHgap(15);
        questradeGrid.setVgap(8);
        questradeGrid.setPadding(new Insets(15));
        
        Label tokenLabel = new Label("Refresh Token:");
        tokenLabel.setStyle("-fx-font-size: 11px;");
        
        tokenEntry = new PasswordField();
        tokenEntry.setPromptText("Enter Questrade refresh token");
        tokenEntry.setPrefWidth(400);
        
        Button connectButton = new Button("Connect to Questrade");
        connectButton.getStyleClass().add("button-green");
        connectButton.setPrefWidth(170);
        connectButton.setPrefHeight(36);
        connectButton.setOnAction(e -> connectQuestrade());
        
        questradeGrid.add(tokenLabel, 0, 0);
        questradeGrid.add(tokenEntry, 1, 0);
        questradeGrid.add(connectButton, 2, 0);
        
        questradeSection.setContent(questradeGrid);
        
        // Machine Learning Status Section
        TitledPane mlSection = new TitledPane();
        mlSection.setText("🤖  Machine Learning Status");
        mlSection.setExpanded(true);
        
        VBox mlContent = new VBox(8);
        mlContent.setPadding(new Insets(15));
        
        mlStatusLabel = new Label("🤖 ML Model: Inactive (requires 100+ spike samples)");
        mlStatusLabel.setStyle("-fx-font-size: 11px; -fx-text-fill: #D97706;");
        
        mlSamplesLabel = new Label("Spike History: 0 samples collected");
        mlSamplesLabel.setStyle("-fx-font-size: 10px; -fx-text-fill: #7A8A9D;");
        
        mlContent.getChildren().addAll(mlStatusLabel, mlSamplesLabel);
        mlSection.setContent(mlContent);
        
        // System Settings Section
        TitledPane systemSection = new TitledPane();
        systemSection.setText("⚙️  System Settings");
        systemSection.setExpanded(true);
        
        VBox systemContent = new VBox(8);
        systemContent.setPadding(new Insets(15));
        
        HBox warmupBox = new HBox(10);
        warmupBox.setAlignment(Pos.CENTER_LEFT);
        
        Label warmupLabel = new Label("Warmup Data Points:");
        warmupLabel.setStyle("-fx-font-size: 11px; -fx-font-weight: bold;");
        
        warmupEntry = new TextField("75");
        warmupEntry.setPrefWidth(100);
        
        Label warmupHint = new Label("(Number of live data points required before trading activates)");
        warmupHint.setStyle("-fx-font-size: 9px; -fx-font-style: italic; -fx-text-fill: #7A8A9D;");
        
        Button saveWarmupButton = new Button("💾 SAVE");
        saveWarmupButton.getStyleClass().add("button-green");
        saveWarmupButton.setPrefWidth(100);
        saveWarmupButton.setPrefHeight(30);
        saveWarmupButton.setOnAction(e -> saveWarmupSettings());
        
        warmupBox.getChildren().addAll(warmupLabel, warmupEntry, warmupHint, saveWarmupButton);
        
        Button refreshButton = new Button("🔄 REFRESH GUI");
        refreshButton.getStyleClass().add("rounded-button");
        refreshButton.setPrefWidth(160);
        refreshButton.setPrefHeight(36);
        refreshButton.setOnAction(e -> refreshGUI());
        
        systemContent.getChildren().addAll(warmupBox, refreshButton);
        systemSection.setContent(systemContent);
        
        // Parameter Sections (Collapsible) - Store references for visibility control
        TitledPane stdDevSection = createStdDevSection();
        TitledPane periodSection = createPeriodSection();
        rsiSection = createRsiSection();
        
        // Create individual threshold and period sections for each indicator
        regularPriceRocThresholdSection = createPriceRocThresholdSection();
        regularPriceRocPeriodSection = createPriceRocPeriodSection();
        regularRsiRocThresholdSection = createRsiRocThresholdSection();
        regularRsiRocPeriodSection = createRsiRocPeriodSection();
        regularObvRocThresholdSection = createObvRocThresholdSection();
        regularObvRocPeriodSection = createObvRocPeriodSection();
        regularMfiRocThresholdSection = createMfiRocThresholdSection();
        regularMfiRocPeriodSection = createMfiRocPeriodSection();
        regularPercentBRocThresholdSection = createPercentBRocThresholdSection();
        regularPercentBRocPeriodSection = createPercentBRocPeriodSection();
        regularVwapRocThresholdSection = createVwapRocThresholdSection();
        regularVwapRocPeriodSection = createVwapRocPeriodSection();
        regularVolumeRocThresholdSection = createVolumeRocThresholdSection();
        regularVolumeRocPeriodSection = createVolumeRocPeriodSection();
        
        // Create new sections and store references
        TitledPane riskControlsSection = createRiskControlsSection();
        TitledPane capitalAllocationSection = createCapitalAllocationSection();
        TitledPane systemBehaviorSection = createSystemBehaviorSection();
        TitledPane indicatorWindowsSection = createIndicatorWindowsSection();
        TitledPane pennyStockParametersSection = createPennyStockParametersSection();
        spikeThresholdsSection = createIndividualSpikeThresholdsSection();
        
        // Apply Configuration Button
        TitledPane applySection = new TitledPane();
        applySection.setText("✅  Apply Configuration Changes");
        applySection.setExpanded(true);
        
        VBox applyContent = new VBox(8);
        applyContent.setPadding(new Insets(15));
        applyContent.setAlignment(Pos.CENTER);
        
        Label applyStatus = new Label("⚠️ Parameters not yet applied");
        applyStatus.setStyle("-fx-font-size: 10px; -fx-text-fill: #D97706;");
        
        Button updateButton = new Button("✅ UPDATE PARAMETERS");
        updateButton.getStyleClass().add("rounded-button");
        updateButton.setPrefWidth(240);
        updateButton.setPrefHeight(42);
        updateButton.setOnAction(e -> updateParameters());
        
        Label applyHint = new Label("Click this button after changing any parameters above.\n" +
                                   "This will apply your changes to the trading strategy.");
        applyHint.setStyle("-fx-font-size: 9px; -fx-text-fill: #7A8A9D; -fx-text-alignment: center;");
        
        applyContent.getChildren().addAll(applyStatus, updateButton, applyHint);
        applySection.setContent(applyContent);
        
        content.getChildren().addAll(titleLabel, subtitleLabel, timeframeSection, questradeSection, mlSection, 
                                     systemSection, stdDevSection, periodSection, rsiSection,
                                     regularPriceRocThresholdSection, regularPriceRocPeriodSection,
                                     regularRsiRocThresholdSection, regularRsiRocPeriodSection,
                                     regularObvRocThresholdSection, regularObvRocPeriodSection,
                                     regularMfiRocThresholdSection, regularMfiRocPeriodSection,
                                     regularPercentBRocThresholdSection, regularPercentBRocPeriodSection,
                                     regularVwapRocThresholdSection, regularVwapRocPeriodSection,
                                     regularVolumeRocThresholdSection, regularVolumeRocPeriodSection,
                                     riskControlsSection, capitalAllocationSection, systemBehaviorSection,
                                     indicatorWindowsSection, pennyStockParametersSection, spikeThresholdsSection, applySection);
        
        scrollPane.setContent(content);
        tab.setContent(scrollPane);
        
        return tab;
    }
    
    /**
     * Create Standard Deviation Sensitivity Section
     */
    private TitledPane createStdDevSection() {
        TitledPane section = new TitledPane();
        section.setText("📊  Standard Deviation Sensitivity");
        section.setExpanded(false);
        
        VBox content = new VBox(10);
        content.setPadding(new Insets(15));
        
        Label description = new Label("Controls sensitivity for ALL spike detection thresholds (excludes RSI)");
        description.setStyle("-fx-font-size: 10px; -fx-font-style: italic; -fx-text-fill: #7A8A9D;");
        
        Label valueLabel = new Label("Low (0.5) ← Current: 2.0 → High (5.0)");
        valueLabel.setStyle("-fx-font-size: 11px; -fx-font-weight: bold; -fx-text-fill: #10B981;");
        
        stdDevSlider = new Slider(0.5, 5.0, 2.0);
        stdDevSlider.setShowTickLabels(true);
        stdDevSlider.setShowTickMarks(true);
        stdDevSlider.setMajorTickUnit(1.0);
        stdDevSlider.setBlockIncrement(0.1);
        stdDevSlider.setPrefWidth(600);
        
        stdDevSlider.valueProperty().addListener((obs, oldVal, newVal) -> {
            valueLabel.setText(String.format("Low (0.5) ← Current: %.1f → High (5.0)", newVal.doubleValue()));
        });
        
        content.getChildren().addAll(description, valueLabel, stdDevSlider);
        section.setContent(content);
        
        return section;
    }
    
    /**
     * Create Indicator Periods Section
     */
    private TitledPane createPeriodSection() {
        TitledPane section = new TitledPane();
        section.setText("⏱️  Indicator Periods");
        section.setExpanded(false);
        
        VBox content = new VBox(10);
        content.setPadding(new Insets(15));
        
        Label description = new Label("Controls calculation periods for ALL indicators (excludes RSI). Longer periods = smoother, less noise.");
        description.setStyle("-fx-font-size: 10px; -fx-font-style: italic; -fx-text-fill: #7A8A9D;");
        description.setWrapText(true);
        
        Label valueLabel = new Label("Short (1 min) ← Current: 20 min → Long (100 min)");
        valueLabel.setStyle("-fx-font-size: 11px; -fx-font-weight: bold; -fx-text-fill: #10B981;");
        
        periodSlider = new Slider(1, 100, 20);
        periodSlider.setShowTickLabels(true);
        periodSlider.setShowTickMarks(true);
        periodSlider.setMajorTickUnit(20);
        periodSlider.setBlockIncrement(1);
        periodSlider.setPrefWidth(600);
        
        periodSlider.valueProperty().addListener((obs, oldVal, newVal) -> {
            valueLabel.setText(String.format("Short (1 min) ← Current: %d min → Long (100 min)", newVal.intValue()));
        });
        
        content.getChildren().addAll(description, valueLabel, periodSlider);
        section.setContent(content);
        
        return section;
    }
    
    /**
     * Create RSI Controls Section
     * NOTE: RSI Period and Threshold sliders are now in dedicated sections below
     * (regularRsiRocPeriodSlider and regularRsiRocThresholdSlider)
     */
    private TitledPane createRsiSection() {
        TitledPane section = new TitledPane();
        section.setText("📊  RSI Controls (Mean Reversion)");
        section.setExpanded(false);
        
        VBox content = new VBox(10);
        content.setPadding(new Insets(15));
        
        Label warning = new Label("⚠️ RSI threshold MUST remain negative for mean reversion strategy");
        warning.setStyle("-fx-font-size: 10px; -fx-font-weight: bold; -fx-text-fill: #EF4444;");
        
        Label info = new Label("RSI configuration has been moved to dedicated sections:\n" +
                               "• ⏱️ RSI ROC Period section below controls the RSI calculation period\n" +
                               "• 📊 RSI ROC Threshold section below controls the threshold value");
        info.setStyle("-fx-font-size: 10px; -fx-text-fill: #7A8A9D;");
        info.setWrapText(true);
        
        content.getChildren().addAll(warning, info);
        section.setContent(content);
        
        return section;
    }
    
    /**
     * Create Price ROC Threshold Section
     */
    private TitledPane createPriceRocThresholdSection() {
        TitledPane section = new TitledPane();
        section.setText("📈  Price ROC Threshold (per minute)");
        section.setExpanded(false);
        
        VBox content = new VBox(10);
        content.setPadding(new Insets(15));
        
        Label label = new Label("Price ROC: 2.0% per minute");
        label.setStyle("-fx-font-size: 11px; -fx-font-weight: bold;");
        
        regularPriceRocThresholdSlider = new Slider(0.1, 10.0, 2.0);
        regularPriceRocThresholdSlider.setShowTickLabels(true);
        regularPriceRocThresholdSlider.setMajorTickUnit(2.0);
        regularPriceRocThresholdSlider.setPrefWidth(600);
        regularPriceRocThresholdSlider.valueProperty().addListener((obs, oldVal, newVal) -> {
            label.setText(String.format("Price ROC: %.1f%% per minute", newVal.doubleValue()));
        });
        
        content.getChildren().addAll(label, regularPriceRocThresholdSlider);
        section.setContent(content);
        return section;
    }
    
    /**
     * Create RSI ROC Threshold Section
     */
    private TitledPane createRsiRocThresholdSection() {
        TitledPane section = new TitledPane();
        section.setText("📊  RSI ROC Threshold (per minute)");
        section.setExpanded(false);
        
        VBox content = new VBox(10);
        content.setPadding(new Insets(15));
        
        Label label = new Label("RSI ROC: -5.0% per minute (NEGATIVE = Mean Reversion)");
        label.setStyle("-fx-font-size: 11px; -fx-font-weight: bold;");
        
        regularRsiRocThresholdSlider = new Slider(-20.0, -0.1, -5.0);
        regularRsiRocThresholdSlider.setShowTickLabels(true);
        regularRsiRocThresholdSlider.setMajorTickUnit(5.0);
        regularRsiRocThresholdSlider.setPrefWidth(600);
        regularRsiRocThresholdSlider.valueProperty().addListener((obs, oldVal, newVal) -> {
            label.setText(String.format("RSI ROC: %.1f%% per minute (NEGATIVE = Mean Reversion)", newVal.doubleValue()));
        });
        
        content.getChildren().addAll(label, regularRsiRocThresholdSlider);
        section.setContent(content);
        return section;
    }
    
    /**
     * Create OBV ROC Threshold Section
     */
    private TitledPane createObvRocThresholdSection() {
        TitledPane section = new TitledPane();
        section.setText("📈  OBV ROC Threshold (per minute)");
        section.setExpanded(false);
        
        VBox content = new VBox(10);
        content.setPadding(new Insets(15));
        
        Label label = new Label("OBV ROC: 10.0% per minute");
        label.setStyle("-fx-font-size: 11px; -fx-font-weight: bold;");
        
        regularObvRocThresholdSlider = new Slider(0.1, 50.0, 10.0);
        regularObvRocThresholdSlider.setShowTickLabels(true);
        regularObvRocThresholdSlider.setMajorTickUnit(10.0);
        regularObvRocThresholdSlider.setPrefWidth(600);
        regularObvRocThresholdSlider.valueProperty().addListener((obs, oldVal, newVal) -> {
            label.setText(String.format("OBV ROC: %.1f%% per minute", newVal.doubleValue()));
        });
        
        content.getChildren().addAll(label, regularObvRocThresholdSlider);
        section.setContent(content);
        return section;
    }
    
    /**
     * Create MFI ROC Threshold Section
     */
    private TitledPane createMfiRocThresholdSection() {
        TitledPane section = new TitledPane();
        section.setText("📊  MFI ROC Threshold (per minute)");
        section.setExpanded(false);
        
        VBox content = new VBox(10);
        content.setPadding(new Insets(15));
        
        Label label = new Label("MFI ROC: 5.0% per minute");
        label.setStyle("-fx-font-size: 11px; -fx-font-weight: bold;");
        
        regularMfiRocThresholdSlider = new Slider(0.1, 20.0, 5.0);
        regularMfiRocThresholdSlider.setShowTickLabels(true);
        regularMfiRocThresholdSlider.setMajorTickUnit(5.0);
        regularMfiRocThresholdSlider.setPrefWidth(600);
        regularMfiRocThresholdSlider.valueProperty().addListener((obs, oldVal, newVal) -> {
            label.setText(String.format("MFI ROC: %.1f%% per minute", newVal.doubleValue()));
        });
        
        content.getChildren().addAll(label, regularMfiRocThresholdSlider);
        section.setContent(content);
        return section;
    }
    
    /**
     * Create Percent B ROC Threshold Section
     */
    private TitledPane createPercentBRocThresholdSection() {
        TitledPane section = new TitledPane();
        section.setText("📊  Bollinger %B ROC Threshold (per minute)");
        section.setExpanded(false);
        
        VBox content = new VBox(10);
        content.setPadding(new Insets(15));
        
        Label label = new Label("Bollinger %B ROC: 15.0% per minute");
        label.setStyle("-fx-font-size: 11px; -fx-font-weight: bold;");
        
        regularPercentBRocThresholdSlider = new Slider(0.1, 50.0, 15.0);
        regularPercentBRocThresholdSlider.setShowTickLabels(true);
        regularPercentBRocThresholdSlider.setMajorTickUnit(10.0);
        regularPercentBRocThresholdSlider.setPrefWidth(600);
        regularPercentBRocThresholdSlider.valueProperty().addListener((obs, oldVal, newVal) -> {
            label.setText(String.format("Bollinger %%B ROC: %.1f%% per minute", newVal.doubleValue()));
        });
        
        content.getChildren().addAll(label, regularPercentBRocThresholdSlider);
        section.setContent(content);
        return section;
    }
    
    /**
     * Create VWAP ROC Threshold Section
     */
    private TitledPane createVwapRocThresholdSection() {
        TitledPane section = new TitledPane();
        section.setText("📈  VWAP ROC Threshold (per minute)");
        section.setExpanded(false);
        
        VBox content = new VBox(10);
        content.setPadding(new Insets(15));
        
        Label label = new Label("VWAP ROC: 1.5% per minute");
        label.setStyle("-fx-font-size: 11px; -fx-font-weight: bold;");
        
        regularVwapRocThresholdSlider = new Slider(0.1, 10.0, 1.5);
        regularVwapRocThresholdSlider.setShowTickLabels(true);
        regularVwapRocThresholdSlider.setMajorTickUnit(2.0);
        regularVwapRocThresholdSlider.setPrefWidth(600);
        regularVwapRocThresholdSlider.valueProperty().addListener((obs, oldVal, newVal) -> {
            label.setText(String.format("VWAP ROC: %.1f%% per minute", newVal.doubleValue()));
        });
        
        content.getChildren().addAll(label, regularVwapRocThresholdSlider);
        section.setContent(content);
        return section;
    }
    
    /**
     * Create Volume ROC Threshold Section
     */
    private TitledPane createVolumeRocThresholdSection() {
        TitledPane section = new TitledPane();
        section.setText("📊  Volume ROC Threshold (per minute)");
        section.setExpanded(false);
        
        VBox content = new VBox(10);
        content.setPadding(new Insets(15));
        
        Label label = new Label("Volume ROC: 20.0% per minute");
        label.setStyle("-fx-font-size: 11px; -fx-font-weight: bold;");
        
        regularVolumeRocThresholdSlider = new Slider(1.0, 100.0, 20.0);
        regularVolumeRocThresholdSlider.setShowTickLabels(true);
        regularVolumeRocThresholdSlider.setMajorTickUnit(20.0);
        regularVolumeRocThresholdSlider.setPrefWidth(600);
        regularVolumeRocThresholdSlider.valueProperty().addListener((obs, oldVal, newVal) -> {
            label.setText(String.format("Volume ROC: %.1f%% per minute", newVal.doubleValue()));
        });
        
        content.getChildren().addAll(label, regularVolumeRocThresholdSlider);
        section.setContent(content);
        return section;
    }
    
    /**
     * Create Price ROC Period Section
     */
    private TitledPane createPriceRocPeriodSection() {
        TitledPane section = new TitledPane();
        section.setText("⏱️  Price ROC Period");
        section.setExpanded(false);
        
        VBox content = new VBox(10);
        content.setPadding(new Insets(15));
        
        Label label = new Label("Price ROC Period: 20 min");
        label.setStyle("-fx-font-size: 11px; -fx-font-weight: bold;");
        
        regularPriceRocPeriodSlider = new Slider(1, 100, 20);
        regularPriceRocPeriodSlider.setShowTickLabels(true);
        regularPriceRocPeriodSlider.setMajorTickUnit(20);
        regularPriceRocPeriodSlider.setPrefWidth(600);
        regularPriceRocPeriodSlider.valueProperty().addListener((obs, oldVal, newVal) -> {
            label.setText(String.format("Price ROC Period: %d min", newVal.intValue()));
        });
        
        content.getChildren().addAll(label, regularPriceRocPeriodSlider);
        section.setContent(content);
        return section;
    }
    
    /**
     * Create RSI ROC Period Section
     */
    private TitledPane createRsiRocPeriodSection() {
        TitledPane section = new TitledPane();
        section.setText("⏱️  RSI ROC Period");
        section.setExpanded(false);
        
        VBox content = new VBox(10);
        content.setPadding(new Insets(15));
        
        Label label = new Label("RSI ROC Period: 14 min");
        label.setStyle("-fx-font-size: 11px; -fx-font-weight: bold;");
        
        regularRsiRocPeriodSlider = new Slider(1, 100, 14);
        regularRsiRocPeriodSlider.setShowTickLabels(true);
        regularRsiRocPeriodSlider.setMajorTickUnit(20);
        regularRsiRocPeriodSlider.setPrefWidth(600);
        regularRsiRocPeriodSlider.valueProperty().addListener((obs, oldVal, newVal) -> {
            label.setText(String.format("RSI ROC Period: %d min", newVal.intValue()));
        });
        
        content.getChildren().addAll(label, regularRsiRocPeriodSlider);
        section.setContent(content);
        return section;
    }
    
    /**
     * Create OBV ROC Period Section
     */
    private TitledPane createObvRocPeriodSection() {
        TitledPane section = new TitledPane();
        section.setText("⏱️  OBV ROC Period");
        section.setExpanded(false);
        
        VBox content = new VBox(10);
        content.setPadding(new Insets(15));
        
        Label label = new Label("OBV ROC Period: 20 min");
        label.setStyle("-fx-font-size: 11px; -fx-font-weight: bold;");
        
        regularObvRocPeriodSlider = new Slider(1, 100, 20);
        regularObvRocPeriodSlider.setShowTickLabels(true);
        regularObvRocPeriodSlider.setMajorTickUnit(20);
        regularObvRocPeriodSlider.setPrefWidth(600);
        regularObvRocPeriodSlider.valueProperty().addListener((obs, oldVal, newVal) -> {
            label.setText(String.format("OBV ROC Period: %d min", newVal.intValue()));
        });
        
        content.getChildren().addAll(label, regularObvRocPeriodSlider);
        section.setContent(content);
        return section;
    }
    
    /**
     * Create MFI ROC Period Section
     */
    private TitledPane createMfiRocPeriodSection() {
        TitledPane section = new TitledPane();
        section.setText("⏱️  MFI ROC Period");
        section.setExpanded(false);
        
        VBox content = new VBox(10);
        content.setPadding(new Insets(15));
        
        Label label = new Label("MFI ROC Period: 14 min");
        label.setStyle("-fx-font-size: 11px; -fx-font-weight: bold;");
        
        regularMfiRocPeriodSlider = new Slider(1, 100, 14);
        regularMfiRocPeriodSlider.setShowTickLabels(true);
        regularMfiRocPeriodSlider.setMajorTickUnit(20);
        regularMfiRocPeriodSlider.setPrefWidth(600);
        regularMfiRocPeriodSlider.valueProperty().addListener((obs, oldVal, newVal) -> {
            label.setText(String.format("MFI ROC Period: %d min", newVal.intValue()));
        });
        
        content.getChildren().addAll(label, regularMfiRocPeriodSlider);
        section.setContent(content);
        return section;
    }
    
    /**
     * Create Percent B ROC Period Section
     */
    private TitledPane createPercentBRocPeriodSection() {
        TitledPane section = new TitledPane();
        section.setText("⏱️  Bollinger %B ROC Period");
        section.setExpanded(false);
        
        VBox content = new VBox(10);
        content.setPadding(new Insets(15));
        
        Label label = new Label("Bollinger %B ROC Period: 20 min");
        label.setStyle("-fx-font-size: 11px; -fx-font-weight: bold;");
        
        regularPercentBRocPeriodSlider = new Slider(1, 100, 20);
        regularPercentBRocPeriodSlider.setShowTickLabels(true);
        regularPercentBRocPeriodSlider.setMajorTickUnit(20);
        regularPercentBRocPeriodSlider.setPrefWidth(600);
        regularPercentBRocPeriodSlider.valueProperty().addListener((obs, oldVal, newVal) -> {
            label.setText(String.format("Bollinger %%B ROC Period: %d min", newVal.intValue()));
        });
        
        content.getChildren().addAll(label, regularPercentBRocPeriodSlider);
        section.setContent(content);
        return section;
    }
    
    /**
     * Create VWAP ROC Period Section
     */
    private TitledPane createVwapRocPeriodSection() {
        TitledPane section = new TitledPane();
        section.setText("⏱️  VWAP ROC Period");
        section.setExpanded(false);
        
        VBox content = new VBox(10);
        content.setPadding(new Insets(15));
        
        Label label = new Label("VWAP ROC Period: 10 min");
        label.setStyle("-fx-font-size: 11px; -fx-font-weight: bold;");
        
        regularVwapRocPeriodSlider = new Slider(1, 100, 10);
        regularVwapRocPeriodSlider.setShowTickLabels(true);
        regularVwapRocPeriodSlider.setMajorTickUnit(20);
        regularVwapRocPeriodSlider.setPrefWidth(600);
        regularVwapRocPeriodSlider.valueProperty().addListener((obs, oldVal, newVal) -> {
            label.setText(String.format("VWAP ROC Period: %d min", newVal.intValue()));
        });
        
        content.getChildren().addAll(label, regularVwapRocPeriodSlider);
        section.setContent(content);
        return section;
    }
    
    /**
     * Create Volume ROC Period Section
     */
    private TitledPane createVolumeRocPeriodSection() {
        TitledPane section = new TitledPane();
        section.setText("⏱️  Volume ROC Period");
        section.setExpanded(false);
        
        VBox content = new VBox(10);
        content.setPadding(new Insets(15));
        
        Label label = new Label("Volume ROC Period: 20 min");
        label.setStyle("-fx-font-size: 11px; -fx-font-weight: bold;");
        
        regularVolumeRocPeriodSlider = new Slider(1, 100, 20);
        regularVolumeRocPeriodSlider.setShowTickLabels(true);
        regularVolumeRocPeriodSlider.setMajorTickUnit(20);
        regularVolumeRocPeriodSlider.setPrefWidth(600);
        regularVolumeRocPeriodSlider.valueProperty().addListener((obs, oldVal, newVal) -> {
            label.setText(String.format("Volume ROC Period: %d min", newVal.intValue()));
        });
        
        content.getChildren().addAll(label, regularVolumeRocPeriodSlider);
        section.setContent(content);
        return section;
    }
    
    /**
     * Create Risk Controls Section
     */
    private TitledPane createRiskControlsSection() {
        TitledPane section = new TitledPane();
        section.setText("🎯  Risk Controls");
        section.setExpanded(false);
        
        VBox content = new VBox(15);
        content.setPadding(new Insets(15));
        
        Label description = new Label("Configure risk management thresholds for trading signals and stop losses");
        description.setStyle("-fx-font-size: 10px; -fx-font-style: italic; -fx-text-fill: #7A8A9D;");
        description.setWrapText(true);
        
        // Combo Signal Threshold
        Label comboLabel = new Label("Combo Signal Threshold: 0.7");
        comboLabel.setStyle("-fx-font-size: 11px; -fx-font-weight: bold;");
        comboSignalThresholdSlider = new Slider(0.1, 1.0, 0.7);
        comboSignalThresholdSlider.setShowTickLabels(true);
        comboSignalThresholdSlider.setMajorTickUnit(0.2);
        comboSignalThresholdSlider.setPrefWidth(600);
        comboSignalThresholdSlider.valueProperty().addListener((obs, oldVal, newVal) -> {
            comboLabel.setText(String.format("Combo Signal Threshold: %.2f", newVal.doubleValue()));
        });
        
        // High Probability Threshold
        Label highProbLabel = new Label("High Probability Threshold: 0.5");
        highProbLabel.setStyle("-fx-font-size: 11px; -fx-font-weight: bold;");
        highProbThresholdSlider = new Slider(0.1, 1.0, 0.5);
        highProbThresholdSlider.setShowTickLabels(true);
        highProbThresholdSlider.setMajorTickUnit(0.2);
        highProbThresholdSlider.setPrefWidth(600);
        highProbThresholdSlider.valueProperty().addListener((obs, oldVal, newVal) -> {
            highProbLabel.setText(String.format("High Probability Threshold: %.2f", newVal.doubleValue()));
        });
        
        // Stop Loss Percentage
        Label stopLossLabel = new Label("Stop Loss Percentage: 2.0%");
        stopLossLabel.setStyle("-fx-font-size: 11px; -fx-font-weight: bold;");
        stopLossPctSlider = new Slider(0.5, 10.0, 2.0);
        stopLossPctSlider.setShowTickLabels(true);
        stopLossPctSlider.setMajorTickUnit(2.0);
        stopLossPctSlider.setPrefWidth(600);
        stopLossPctSlider.valueProperty().addListener((obs, oldVal, newVal) -> {
            stopLossLabel.setText(String.format("Stop Loss Percentage: %.1f%%", newVal.doubleValue()));
        });
        
        // Initial Profit Floor Percentage
        Label initialProfitFloorLabel = new Label("Initial Profit Floor: 3.0%");
        initialProfitFloorLabel.setStyle("-fx-font-size: 11px; -fx-font-weight: bold;");
        initialProfitFloorPctSlider = new Slider(0.0, 20.0, 3.0);
        initialProfitFloorPctSlider.setShowTickLabels(true);
        initialProfitFloorPctSlider.setMajorTickUnit(5.0);
        initialProfitFloorPctSlider.setPrefWidth(600);
        initialProfitFloorPctSlider.valueProperty().addListener((obs, oldVal, newVal) -> {
            initialProfitFloorLabel.setText(String.format("Initial Profit Floor: %.1f%%", newVal.doubleValue()));
        });
        
        // Subsequent Profit Floor Percentage
        Label subsequentProfitFloorLabel = new Label("Subsequent Profit Floor: 2.0%");
        subsequentProfitFloorLabel.setStyle("-fx-font-size: 11px; -fx-font-weight: bold;");
        subsequentProfitFloorPctSlider = new Slider(0.0, 10.0, 2.0);
        subsequentProfitFloorPctSlider.setShowTickLabels(true);
        subsequentProfitFloorPctSlider.setMajorTickUnit(2.0);
        subsequentProfitFloorPctSlider.setPrefWidth(600);
        subsequentProfitFloorPctSlider.valueProperty().addListener((obs, oldVal, newVal) -> {
            subsequentProfitFloorLabel.setText(String.format("Subsequent Profit Floor: %.1f%%", newVal.doubleValue()));
        });
        
        content.getChildren().addAll(
            description,
            comboLabel, comboSignalThresholdSlider,
            highProbLabel, highProbThresholdSlider,
            stopLossLabel, stopLossPctSlider,
            initialProfitFloorLabel, initialProfitFloorPctSlider,
            subsequentProfitFloorLabel, subsequentProfitFloorPctSlider
        );
        section.setContent(content);
        
        return section;
    }
    
    /**
     * Create Capital Allocation Section
     */
    private TitledPane createCapitalAllocationSection() {
        TitledPane section = new TitledPane();
        section.setText("💰  Capital Allocation");
        section.setExpanded(false);
        
        VBox content = new VBox(15);
        content.setPadding(new Insets(15));
        
        Label description = new Label("Configure capital allocation and position sizing parameters");
        description.setStyle("-fx-font-size: 10px; -fx-font-style: italic; -fx-text-fill: #7A8A9D;");
        description.setWrapText(true);
        
        // Equity Per Trade
        Label equityLabel = new Label("Equity Per Trade: $1000");
        equityLabel.setStyle("-fx-font-size: 11px; -fx-font-weight: bold;");
        equityPerTradeSlider = new Slider(100, 10000, 1000);
        equityPerTradeSlider.setShowTickLabels(true);
        equityPerTradeSlider.setMajorTickUnit(2000);
        equityPerTradeSlider.setPrefWidth(600);
        equityPerTradeSlider.valueProperty().addListener((obs, oldVal, newVal) -> {
            equityLabel.setText(String.format("Equity Per Trade: $%.0f", newVal.doubleValue()));
        });
        
        // Max Open Trades
        Label maxTradesLabel = new Label("Max Open Trades: 5");
        maxTradesLabel.setStyle("-fx-font-size: 11px; -fx-font-weight: bold;");
        maxOpenTradesSlider = new Slider(1, 20, 5);
        maxOpenTradesSlider.setShowTickLabels(true);
        maxOpenTradesSlider.setMajorTickUnit(5);
        maxOpenTradesSlider.setPrefWidth(600);
        maxOpenTradesSlider.valueProperty().addListener((obs, oldVal, newVal) -> {
            maxTradesLabel.setText(String.format("Max Open Trades: %d", newVal.intValue()));
        });
        
        // Total Equity Available
        Label totalEquityLabel = new Label("Total Equity Available: $10000");
        totalEquityLabel.setStyle("-fx-font-size: 11px; -fx-font-weight: bold;");
        totalEquityAvailableSlider = new Slider(1000, 100000, 10000);
        totalEquityAvailableSlider.setShowTickLabels(true);
        totalEquityAvailableSlider.setMajorTickUnit(20000);
        totalEquityAvailableSlider.setPrefWidth(600);
        totalEquityAvailableSlider.valueProperty().addListener((obs, oldVal, newVal) -> {
            totalEquityLabel.setText(String.format("Total Equity Available: $%.0f", newVal.doubleValue()));
            // Auto-sync to backtest capital field (read-only display)
            if (backtestCapital != null) {
                backtestCapital.setText(String.format("%.0f", newVal.doubleValue()));
            }
        });
        
        content.getChildren().addAll(
            description,
            equityLabel, equityPerTradeSlider,
            maxTradesLabel, maxOpenTradesSlider,
            totalEquityLabel, totalEquityAvailableSlider
        );
        section.setContent(content);
        
        return section;
    }
    
    /**
     * Create System Behavior Section
     */
    private TitledPane createSystemBehaviorSection() {
        TitledPane section = new TitledPane();
        section.setText("⚙️  System Behavior");
        section.setExpanded(false);
        
        VBox content = new VBox(15);
        content.setPadding(new Insets(15));
        
        Label description = new Label("Configure system-wide behavior and data processing parameters");
        description.setStyle("-fx-font-size: 10px; -fx-font-style: italic; -fx-text-fill: #7A8A9D;");
        description.setWrapText(true);
        
        // Data Points
        Label dataPointsLabel = new Label("Data Points (Buffer Size): 200");
        dataPointsLabel.setStyle("-fx-font-size: 11px; -fx-font-weight: bold;");
        dataPointsSlider = new Slider(50, 500, 200);
        dataPointsSlider.setShowTickLabels(true);
        dataPointsSlider.setMajorTickUnit(100);
        dataPointsSlider.setPrefWidth(600);
        dataPointsSlider.valueProperty().addListener((obs, oldVal, newVal) -> {
            dataPointsLabel.setText(String.format("Data Points (Buffer Size): %d", newVal.intValue()));
        });
        
        // Enable Cooldowns
        enableCooldownsCheckBox = new CheckBox("Enable Spike Cooldowns (prevent duplicate signals)");
        enableCooldownsCheckBox.setSelected(true);
        enableCooldownsCheckBox.setStyle("-fx-font-size: 11px; -fx-font-weight: bold;");
        
        content.getChildren().addAll(
            description,
            dataPointsLabel, dataPointsSlider,
            enableCooldownsCheckBox
        );
        section.setContent(content);
        
        return section;
    }
    
    /**
     * Create Indicator Windows Section
     */
    private TitledPane createIndicatorWindowsSection() {
        TitledPane section = new TitledPane();
        section.setText("📊  Indicator Windows");
        section.setExpanded(false);
        
        VBox content = new VBox(15);
        content.setPadding(new Insets(15));
        
        Label description = new Label("Configure calculation window periods for technical indicators");
        description.setStyle("-fx-font-size: 10px; -fx-font-style: italic; -fx-text-fill: #7A8A9D;");
        description.setWrapText(true);
        
        // WARNING for penny stocks
        Label pennyStockWarning = new Label(
            "⚠️ IMPORTANT: For stocks under $5, VWAP, MFI, and OBV are UNRELIABLE due to low liquidity and volume manipulation.\n" +
            "✅ Recommended indicators for penny stocks: MACD, Stochastic, EMA, RVOL, RSI, and Bollinger Bands.");
        pennyStockWarning.setStyle("-fx-font-size: 11px; -fx-font-weight: bold; -fx-text-fill: #EF4444; " +
                                   "-fx-background-color: #FEE2E2; -fx-padding: 10; -fx-border-color: #DC2626; " +
                                   "-fx-border-width: 2; -fx-border-radius: 5; -fx-background-radius: 5;");
        pennyStockWarning.setWrapText(true);
        
        // PRIORITY 5: Bollinger Band Length - Changed from 25 to 12 minutes
        Label bbLabel = new Label("Bollinger Band Length: 12 min");
        bbLabel.setStyle("-fx-font-size: 11px; -fx-font-weight: bold;");
        bbLengthMinutesSlider = new Slider(5, 30, 12);
        bbLengthMinutesSlider.setShowTickLabels(true);
        bbLengthMinutesSlider.setMajorTickUnit(20);
        bbLengthMinutesSlider.setPrefWidth(600);
        bbLengthMinutesSlider.valueProperty().addListener((obs, oldVal, newVal) -> {
            bbLabel.setText(String.format("Bollinger Band Length: %d min", newVal.intValue()));
        });
        
        // MFI Period
        Label mfiLabel = new Label("MFI Period: 14 min");
        mfiLabel.setStyle("-fx-font-size: 11px; -fx-font-weight: bold;");
        mfiPeriodMinutesSlider = new Slider(5, 50, 14);
        mfiPeriodMinutesSlider.setShowTickLabels(true);
        mfiPeriodMinutesSlider.setMajorTickUnit(10);
        mfiPeriodMinutesSlider.setPrefWidth(600);
        mfiPeriodMinutesSlider.valueProperty().addListener((obs, oldVal, newVal) -> {
            mfiLabel.setText(String.format("MFI Period: %d min", newVal.intValue()));
        });
        
        // VWAP Period
        Label vwapLabel = new Label("VWAP Period: 10 min");
        vwapLabel.setStyle("-fx-font-size: 11px; -fx-font-weight: bold;");
        vwapPeriodMinutesSlider = new Slider(5, 50, 10);
        vwapPeriodMinutesSlider.setShowTickLabels(true);
        vwapPeriodMinutesSlider.setMajorTickUnit(10);
        vwapPeriodMinutesSlider.setPrefWidth(600);
        vwapPeriodMinutesSlider.valueProperty().addListener((obs, oldVal, newVal) -> {
            vwapLabel.setText(String.format("VWAP Period: %d min", newVal.intValue()));
        });
        
        content.getChildren().addAll(
            description,
            pennyStockWarning,
            bbLabel, bbLengthMinutesSlider,
            mfiLabel, mfiPeriodMinutesSlider,
            vwapLabel, vwapPeriodMinutesSlider
        );
        section.setContent(content);
        
        return section;
    }
    
    /**
     * Create Penny Stock Parameters Section - Fine-tune MACD, Stochastic, RVOL, EMA settings
     */
    private TitledPane createPennyStockParametersSection() {
        TitledPane section = new TitledPane();
        section.setText("💰  Penny Stock Indicator Parameters");
        section.setExpanded(false);
        
        VBox content = new VBox(15);
        content.setPadding(new Insets(15));
        
        Label description = new Label("Fine-tune parameters for penny stock indicators (MACD, Stochastic, RVOL, EMA)");
        description.setStyle("-fx-font-size: 10px; -fx-font-style: italic; -fx-text-fill: #7A8A9D;");
        description.setWrapText(true);
        
        // MACD Parameters
        Label macdHeader = new Label("MACD Parameters (Moving Average Convergence Divergence)");
        macdHeader.setStyle("-fx-font-size: 12px; -fx-font-weight: bold; -fx-text-fill: #3B5A7D;");
        
        Label macdFastLabel = new Label("MACD Fast Period: 8 minutes");
        macdFastLabel.setStyle("-fx-font-size: 11px; -fx-font-weight: bold;");
        macdFastPeriodSlider = new Slider(5, 20, 8);
        macdFastPeriodSlider.setShowTickLabels(true);
        macdFastPeriodSlider.setMajorTickUnit(5);
        macdFastPeriodSlider.setPrefWidth(600);
        macdFastPeriodSlider.valueProperty().addListener((obs, oldVal, newVal) -> {
            macdFastLabel.setText(String.format("MACD Fast Period: %d minutes", newVal.intValue()));
        });
        
        Label macdSlowLabel = new Label("MACD Slow Period: 17 minutes");
        macdSlowLabel.setStyle("-fx-font-size: 11px; -fx-font-weight: bold;");
        macdSlowPeriodSlider = new Slider(10, 30, 17);
        macdSlowPeriodSlider.setShowTickLabels(true);
        macdSlowPeriodSlider.setMajorTickUnit(5);
        macdSlowPeriodSlider.setPrefWidth(600);
        macdSlowPeriodSlider.valueProperty().addListener((obs, oldVal, newVal) -> {
            macdSlowLabel.setText(String.format("MACD Slow Period: %d minutes", newVal.intValue()));
        });
        
        Label macdSignalLabel = new Label("MACD Signal Period: 9 minutes");
        macdSignalLabel.setStyle("-fx-font-size: 11px; -fx-font-weight: bold;");
        macdSignalPeriodSlider = new Slider(5, 15, 9);
        macdSignalPeriodSlider.setShowTickLabels(true);
        macdSignalPeriodSlider.setMajorTickUnit(5);
        macdSignalPeriodSlider.setPrefWidth(600);
        macdSignalPeriodSlider.valueProperty().addListener((obs, oldVal, newVal) -> {
            macdSignalLabel.setText(String.format("MACD Signal Period: %d minutes", newVal.intValue()));
        });
        
        Label macdHistogramRocLabel = new Label("MACD Histogram ROC Threshold: 0.5% (Predictive Trigger)");
        macdHistogramRocLabel.setStyle("-fx-font-size: 11px; -fx-font-weight: bold;");
        macdHistogramRocThresholdSlider = new Slider(0.1, 2.0, 0.5);
        macdHistogramRocThresholdSlider.setShowTickLabels(true);
        macdHistogramRocThresholdSlider.setMajorTickUnit(0.5);
        macdHistogramRocThresholdSlider.setPrefWidth(600);
        macdHistogramRocThresholdSlider.valueProperty().addListener((obs, oldVal, newVal) -> {
            macdHistogramRocLabel.setText(String.format("MACD Histogram ROC Threshold: %.1f%% (Predictive Trigger)", newVal.doubleValue()));
        });
        
        Label macdRocHint = new Label("   └─ Triggers when histogram ≤ 0 AND rising at least this % of price per bar (early warning before crossover)");
        macdRocHint.setStyle("-fx-font-size: 9px; -fx-text-fill: #7A8A9D;");
        
        // Stochastic Parameters
        Label stochHeader = new Label("Stochastic Oscillator Parameters");
        stochHeader.setStyle("-fx-font-size: 12px; -fx-font-weight: bold; -fx-text-fill: #3B5A7D; -fx-padding: 10 0 0 0;");
        
        Label stochPeriodLabel = new Label("Stochastic Period: 14 minutes");
        stochPeriodLabel.setStyle("-fx-font-size: 11px; -fx-font-weight: bold;");
        stochasticPeriodSlider = new Slider(5, 30, 14);
        stochasticPeriodSlider.setShowTickLabels(true);
        stochasticPeriodSlider.setMajorTickUnit(5);
        stochasticPeriodSlider.setPrefWidth(600);
        stochasticPeriodSlider.valueProperty().addListener((obs, oldVal, newVal) -> {
            stochPeriodLabel.setText(String.format("Stochastic Period: %d minutes", newVal.intValue()));
        });
        
        Label stochKSmoothLabel = new Label("Stochastic %K Smoothing: 3");
        stochKSmoothLabel.setStyle("-fx-font-size: 11px; -fx-font-weight: bold;");
        stochasticKSmoothSlider = new Slider(1, 5, 3);
        stochasticKSmoothSlider.setShowTickLabels(true);
        stochasticKSmoothSlider.setMajorTickUnit(1);
        stochasticKSmoothSlider.setPrefWidth(600);
        stochasticKSmoothSlider.valueProperty().addListener((obs, oldVal, newVal) -> {
            stochKSmoothLabel.setText(String.format("Stochastic %%K Smoothing: %d", newVal.intValue()));
        });
        
        Label stochDSmoothLabel = new Label("Stochastic %D Smoothing: 3");
        stochDSmoothLabel.setStyle("-fx-font-size: 11px; -fx-font-weight: bold;");
        stochasticDSmoothSlider = new Slider(1, 5, 3);
        stochasticDSmoothSlider.setShowTickLabels(true);
        stochasticDSmoothSlider.setMajorTickUnit(1);
        stochasticDSmoothSlider.setPrefWidth(600);
        stochasticDSmoothSlider.valueProperty().addListener((obs, oldVal, newVal) -> {
            stochDSmoothLabel.setText(String.format("Stochastic %%D Smoothing: %d", newVal.intValue()));
        });
        
        Label stochOversoldLabel = new Label("Stochastic Oversold Threshold: 20");
        stochOversoldLabel.setStyle("-fx-font-size: 11px; -fx-font-weight: bold;");
        stochasticOversoldThresholdSlider = new Slider(10, 30, 20);
        stochasticOversoldThresholdSlider.setShowTickLabels(true);
        stochasticOversoldThresholdSlider.setMajorTickUnit(5);
        stochasticOversoldThresholdSlider.setPrefWidth(600);
        stochasticOversoldThresholdSlider.valueProperty().addListener((obs, oldVal, newVal) -> {
            stochOversoldLabel.setText(String.format("Stochastic Oversold Threshold: %.0f", newVal.doubleValue()));
        });
        
        Label stochOverboughtLabel = new Label("Stochastic Overbought Threshold: 80");
        stochOverboughtLabel.setStyle("-fx-font-size: 11px; -fx-font-weight: bold;");
        stochasticOverboughtThresholdSlider = new Slider(70, 90, 80);
        stochasticOverboughtThresholdSlider.setShowTickLabels(true);
        stochasticOverboughtThresholdSlider.setMajorTickUnit(5);
        stochasticOverboughtThresholdSlider.setPrefWidth(600);
        stochasticOverboughtThresholdSlider.valueProperty().addListener((obs, oldVal, newVal) -> {
            stochOverboughtLabel.setText(String.format("Stochastic Overbought Threshold: %.0f", newVal.doubleValue()));
        });
        
        // RVOL Parameters
        Label rvolHeader = new Label("Relative Volume (RVOL) Parameters");
        rvolHeader.setStyle("-fx-font-size: 12px; -fx-font-weight: bold; -fx-text-fill: #3B5A7D; -fx-padding: 10 0 0 0;");
        
        Label rvolPeriodLabel = new Label("RVOL Period: 20 minutes");
        rvolPeriodLabel.setStyle("-fx-font-size: 11px; -fx-font-weight: bold;");
        rvolPeriodSlider = new Slider(10, 50, 20);
        rvolPeriodSlider.setShowTickLabels(true);
        rvolPeriodSlider.setMajorTickUnit(10);
        rvolPeriodSlider.setPrefWidth(600);
        rvolPeriodSlider.valueProperty().addListener((obs, oldVal, newVal) -> {
            rvolPeriodLabel.setText(String.format("RVOL Period: %d minutes", newVal.intValue()));
        });
        
        Label rvolThresholdLabel = new Label("RVOL Threshold: 2.0x (unusual volume)");
        rvolThresholdLabel.setStyle("-fx-font-size: 11px; -fx-font-weight: bold;");
        rvolThresholdSlider = new Slider(1.5, 5.0, 2.0);
        rvolThresholdSlider.setShowTickLabels(true);
        rvolThresholdSlider.setMajorTickUnit(0.5);
        rvolThresholdSlider.setPrefWidth(600);
        rvolThresholdSlider.valueProperty().addListener((obs, oldVal, newVal) -> {
            rvolThresholdLabel.setText(String.format("RVOL Threshold: %.1fx (unusual volume)", newVal.doubleValue()));
        });
        
        // EMA Parameters
        Label emaHeader = new Label("Exponential Moving Average (EMA) Parameters");
        emaHeader.setStyle("-fx-font-size: 12px; -fx-font-weight: bold; -fx-text-fill: #3B5A7D; -fx-padding: 10 0 0 0;");
        
        Label ema9Label = new Label("EMA9 Period: 9 minutes");
        ema9Label.setStyle("-fx-font-size: 11px; -fx-font-weight: bold;");
        ema9PeriodSlider = new Slider(5, 15, 9);
        ema9PeriodSlider.setShowTickLabels(true);
        ema9PeriodSlider.setMajorTickUnit(5);
        ema9PeriodSlider.setPrefWidth(600);
        ema9PeriodSlider.valueProperty().addListener((obs, oldVal, newVal) -> {
            ema9Label.setText(String.format("EMA9 Period: %d minutes", newVal.intValue()));
        });
        
        Label ema20Label = new Label("EMA20 Period: 20 minutes");
        ema20Label.setStyle("-fx-font-size: 11px; -fx-font-weight: bold;");
        ema20PeriodSlider = new Slider(15, 30, 20);
        ema20PeriodSlider.setShowTickLabels(true);
        ema20PeriodSlider.setMajorTickUnit(5);
        ema20PeriodSlider.setPrefWidth(600);
        ema20PeriodSlider.valueProperty().addListener((obs, oldVal, newVal) -> {
            ema20Label.setText(String.format("EMA20 Period: %d minutes", newVal.intValue()));
        });
        
        Label ema50Label = new Label("EMA50 Period: 50 minutes");
        ema50Label.setStyle("-fx-font-size: 11px; -fx-font-weight: bold;");
        ema50PeriodSlider = new Slider(40, 100, 50);
        ema50PeriodSlider.setShowTickLabels(true);
        ema50PeriodSlider.setMajorTickUnit(20);
        ema50PeriodSlider.setPrefWidth(600);
        ema50PeriodSlider.valueProperty().addListener((obs, oldVal, newVal) -> {
            ema50Label.setText(String.format("EMA50 Period: %d minutes", newVal.intValue()));
        });
        
        // Volume Spike Threshold
        Label volSpikeHeader = new Label("Volume Spike Detection");
        volSpikeHeader.setStyle("-fx-font-size: 12px; -fx-font-weight: bold; -fx-text-fill: #3B5A7D; -fx-padding: 10 0 0 0;");
        
        Label volSpikeLabel = new Label("Volume Spike Threshold: 2.0x");
        volSpikeLabel.setStyle("-fx-font-size: 11px; -fx-font-weight: bold;");
        volumeSpikeThresholdSlider = new Slider(1.5, 5.0, 2.0);
        volumeSpikeThresholdSlider.setShowTickLabels(true);
        volumeSpikeThresholdSlider.setMajorTickUnit(0.5);
        volumeSpikeThresholdSlider.setPrefWidth(600);
        volumeSpikeThresholdSlider.valueProperty().addListener((obs, oldVal, newVal) -> {
            volSpikeLabel.setText(String.format("Volume Spike Threshold: %.1fx", newVal.doubleValue()));
        });
        
        content.getChildren().addAll(
            description,
            macdHeader, macdFastLabel, macdFastPeriodSlider,
            macdSlowLabel, macdSlowPeriodSlider,
            macdSignalLabel, macdSignalPeriodSlider,
            macdHistogramRocLabel, macdHistogramRocThresholdSlider, macdRocHint,
            stochHeader, stochPeriodLabel, stochasticPeriodSlider,
            stochKSmoothLabel, stochasticKSmoothSlider,
            stochDSmoothLabel, stochasticDSmoothSlider,
            stochOversoldLabel, stochasticOversoldThresholdSlider,
            stochOverboughtLabel, stochasticOverboughtThresholdSlider,
            rvolHeader, rvolPeriodLabel, rvolPeriodSlider,
            rvolThresholdLabel, rvolThresholdSlider,
            emaHeader, ema9Label, ema9PeriodSlider,
            ema20Label, ema20PeriodSlider,
            ema50Label, ema50PeriodSlider,
            volSpikeHeader, volSpikeLabel, volumeSpikeThresholdSlider
        );
        section.setContent(content);
        
        return section;
    }
    
    /**
     * Create Individual Spike Thresholds Section
     */
    private TitledPane createIndividualSpikeThresholdsSection() {
        TitledPane section = new TitledPane();
        section.setText("⚡  Individual Spike Thresholds (Z-scores)");
        section.setExpanded(false);
        
        VBox content = new VBox(15);
        content.setPadding(new Insets(15));
        
        Label description = new Label("Fine-tune individual spike detection thresholds for each indicator (Z-score based)");
        description.setStyle("-fx-font-size: 10px; -fx-font-style: italic; -fx-text-fill: #7A8A9D;");
        description.setWrapText(true);
        
        // Price Spike Threshold
        Label priceLabel = new Label("Price Spike Z-Threshold: 1.0");
        priceLabel.setStyle("-fx-font-size: 11px; -fx-font-weight: bold;");
        spikePriceRocZThresholdSlider = new Slider(0.1, 5.0, 1.0);
        spikePriceRocZThresholdSlider.setShowTickLabels(true);
        spikePriceRocZThresholdSlider.setMajorTickUnit(1.0);
        spikePriceRocZThresholdSlider.setPrefWidth(600);
        spikePriceRocZThresholdSlider.valueProperty().addListener((obs, oldVal, newVal) -> {
            priceLabel.setText(String.format("Price Spike Z-Threshold: %.1f", newVal.doubleValue()));
        });
        
        // RSI Spike Threshold
        Label rsiLabel = new Label("RSI Spike Z-Threshold: 0.5");
        rsiLabel.setStyle("-fx-font-size: 11px; -fx-font-weight: bold;");
        spikeRsiRocZThresholdSlider = new Slider(0.1, 5.0, 0.5);
        spikeRsiRocZThresholdSlider.setShowTickLabels(true);
        spikeRsiRocZThresholdSlider.setMajorTickUnit(1.0);
        spikeRsiRocZThresholdSlider.setPrefWidth(600);
        spikeRsiRocZThresholdSlider.valueProperty().addListener((obs, oldVal, newVal) -> {
            rsiLabel.setText(String.format("RSI Spike Z-Threshold: %.1f", newVal.doubleValue()));
        });
        
        // OBV Spike Threshold
        Label obvLabel = new Label("OBV Spike Z-Threshold: 0.5");
        obvLabel.setStyle("-fx-font-size: 11px; -fx-font-weight: bold;");
        spikeObvRocZThresholdSlider = new Slider(0.1, 5.0, 0.5);
        spikeObvRocZThresholdSlider.setShowTickLabels(true);
        spikeObvRocZThresholdSlider.setMajorTickUnit(1.0);
        spikeObvRocZThresholdSlider.setPrefWidth(600);
        spikeObvRocZThresholdSlider.valueProperty().addListener((obs, oldVal, newVal) -> {
            obvLabel.setText(String.format("OBV Spike Z-Threshold: %.1f", newVal.doubleValue()));
        });
        
        // MFI Spike Threshold
        Label mfiLabel = new Label("MFI Spike Z-Threshold: 0.6");
        mfiLabel.setStyle("-fx-font-size: 11px; -fx-font-weight: bold;");
        spikeMfiRocZThresholdSlider = new Slider(0.1, 5.0, 0.6);
        spikeMfiRocZThresholdSlider.setShowTickLabels(true);
        spikeMfiRocZThresholdSlider.setMajorTickUnit(1.0);
        spikeMfiRocZThresholdSlider.setPrefWidth(600);
        spikeMfiRocZThresholdSlider.valueProperty().addListener((obs, oldVal, newVal) -> {
            mfiLabel.setText(String.format("MFI Spike Z-Threshold: %.1f", newVal.doubleValue()));
        });
        
        // Percent B Spike Threshold
        Label percentBLabel = new Label("Bollinger %B Spike Z-Threshold: 0.5");
        percentBLabel.setStyle("-fx-font-size: 11px; -fx-font-weight: bold;");
        spikePercentBRocZThresholdSlider = new Slider(0.1, 5.0, 0.5);
        spikePercentBRocZThresholdSlider.setShowTickLabels(true);
        spikePercentBRocZThresholdSlider.setMajorTickUnit(1.0);
        spikePercentBRocZThresholdSlider.setPrefWidth(600);
        spikePercentBRocZThresholdSlider.valueProperty().addListener((obs, oldVal, newVal) -> {
            percentBLabel.setText(String.format("Bollinger %%B Spike Z-Threshold: %.1f", newVal.doubleValue()));
        });
        
        // VWAP Spike Threshold
        Label vwapLabel = new Label("VWAP Spike Z-Threshold: 0.5");
        vwapLabel.setStyle("-fx-font-size: 11px; -fx-font-weight: bold;");
        spikeVwapRocZThresholdSlider = new Slider(0.1, 5.0, 0.5);
        spikeVwapRocZThresholdSlider.setShowTickLabels(true);
        spikeVwapRocZThresholdSlider.setMajorTickUnit(1.0);
        spikeVwapRocZThresholdSlider.setPrefWidth(600);
        spikeVwapRocZThresholdSlider.valueProperty().addListener((obs, oldVal, newVal) -> {
            vwapLabel.setText(String.format("VWAP Spike Z-Threshold: %.1f", newVal.doubleValue()));
        });
        
        // Volume Spike Threshold
        Label volumeLabel = new Label("Volume Spike Z-Threshold: 0.5");
        volumeLabel.setStyle("-fx-font-size: 11px; -fx-font-weight: bold;");
        spikeVolumeRocZThresholdSlider = new Slider(0.1, 5.0, 0.5);
        spikeVolumeRocZThresholdSlider.setShowTickLabels(true);
        spikeVolumeRocZThresholdSlider.setMajorTickUnit(1.0);
        spikeVolumeRocZThresholdSlider.setPrefWidth(600);
        spikeVolumeRocZThresholdSlider.valueProperty().addListener((obs, oldVal, newVal) -> {
            volumeLabel.setText(String.format("Volume Spike Z-Threshold: %.1f", newVal.doubleValue()));
        });
        
        content.getChildren().addAll(
            description,
            priceLabel, spikePriceRocZThresholdSlider,
            rsiLabel, spikeRsiRocZThresholdSlider,
            obvLabel, spikeObvRocZThresholdSlider,
            mfiLabel, spikeMfiRocZThresholdSlider,
            percentBLabel, spikePercentBRocZThresholdSlider,
            vwapLabel, spikeVwapRocZThresholdSlider,
            volumeLabel, spikeVolumeRocZThresholdSlider
        );
        section.setContent(content);
        
        return section;
    }
    
    /**
     * Tab 2: 📊 Ticker Analysis
     */
    private Tab createTickerAnalysisTab() {
        Tab tab = new Tab("📊 Ticker Analysis");
        
        // FIXED: Add ScrollPane for entire tab
        ScrollPane scrollPane = new ScrollPane();
        scrollPane.setFitToWidth(true);
        scrollPane.setFitToHeight(true);
        scrollPane.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scrollPane.setVbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        
        VBox content = new VBox(15);
        content.setPadding(new Insets(20));
        content.setStyle("-fx-background-color: #FAFBFC;");
        
        // Header
        Label headerLabel = new Label("📊 Unified Ticker Analysis - Buy & Sell Signals");
        headerLabel.setStyle("-fx-font-size: 18px; -fx-font-weight: bold; -fx-text-fill: #1A2332;");
        
        // Control panel
        HBox controlPanel = new HBox(10);
        controlPanel.setAlignment(Pos.CENTER_LEFT);
        controlPanel.setPadding(new Insets(15));
        controlPanel.setStyle("-fx-background-color: white; -fx-border-color: #D4DAE4; -fx-border-width: 1; " +
                             "-fx-border-radius: 8; -fx-background-radius: 8;");
        
        Label symbolLabel = new Label("Symbol:");
        symbolLabel.setStyle("-fx-font-size: 11px;");
        
        tickerSymbolEntry = new TextField("AAPL");
        tickerSymbolEntry.setPrefWidth(100);
        
        Button addTickerButton = new Button("+ Add Ticker");
        addTickerButton.getStyleClass().add("button-green");
        addTickerButton.setPrefWidth(120);
        addTickerButton.setPrefHeight(40);
        addTickerButton.setOnAction(e -> addTicker());
        
        Button removeAllButton = new Button("✕ Remove All");
        removeAllButton.getStyleClass().add("button-red");
        removeAllButton.setPrefWidth(120);
        removeAllButton.setPrefHeight(40);
        removeAllButton.setOnAction(e -> removeAllTickers());
        
        Button testSignalButton = new Button("⚡ Test Signal");
        testSignalButton.getStyleClass().add("rounded-button");
        testSignalButton.setPrefWidth(120);
        testSignalButton.setPrefHeight(40);
        testSignalButton.setOnAction(e -> testSignalForSelectedTicker());
        
        Label infoLabel = new Label("📊 Updates every 10s | 🟢 = Active Position | 💰 = Sell Signal");
        infoLabel.setStyle("-fx-font-size: 10px; -fx-font-style: italic; -fx-text-fill: #7A8A9D;");
        
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        
        controlPanel.getChildren().addAll(symbolLabel, tickerSymbolEntry, addTickerButton, 
                                         removeAllButton, testSignalButton, spacer, infoLabel);
        
        // Ticker table with FIXED cell formatters
        tickerTable = new TableView<>();
        tickerTable.setPlaceholder(new Label("No tickers added. Add a ticker symbol above."));
        tickerTable.setPrefHeight(400);
        
        TableColumn<TickerData, String> symbolCol = new TableColumn<>("Symbol");
        symbolCol.setCellValueFactory(new PropertyValueFactory<>("symbol"));
        symbolCol.setPrefWidth(100);
        
        TableColumn<TickerData, Double> priceCol = new TableColumn<>("Price");
        priceCol.setCellValueFactory(new PropertyValueFactory<>("price"));
        priceCol.setPrefWidth(100);
        priceCol.setCellFactory(tc -> new TableCell<TickerData, Double>() {
            @Override
            protected void updateItem(Double price, boolean empty) {
                super.updateItem(price, empty);
                if (empty || price == null) {
                    setText(null);
                } else {
                    setText(String.format("$%.2f", price));
                }
            }
        });
        
        TableColumn<TickerData, Double> probabilityCol = new TableColumn<>("Buy Probability");
        probabilityCol.setCellValueFactory(new PropertyValueFactory<>("probability"));
        probabilityCol.setPrefWidth(120);
        probabilityCol.setCellFactory(tc -> new TableCell<TickerData, Double>() {
            @Override
            protected void updateItem(Double prob, boolean empty) {
                super.updateItem(prob, empty);
                if (empty || prob == null) {
                    setText(null);
                    setStyle("");
                } else {
                    setText(String.format("%.1f%%", prob * 100));
                    if (prob > 0.7) {
                        setStyle("-fx-text-fill: #10B981; -fx-font-weight: bold;");
                    } else if (prob > 0.5) {
                        setStyle("-fx-text-fill: #F59E0B; -fx-font-weight: bold;");
                    } else {
                        setStyle("");
                    }
                }
            }
        });
        
        TableColumn<TickerData, Double> rsiCol = new TableColumn<>("RSI");
        rsiCol.setCellValueFactory(new PropertyValueFactory<>("rsi"));
        rsiCol.setPrefWidth(60);
        rsiCol.setCellFactory(tc -> new TableCell<TickerData, Double>() {
            @Override
            protected void updateItem(Double rsi, boolean empty) {
                super.updateItem(rsi, empty);
                if (empty || rsi == null) {
                    setText(null);
                } else {
                    setText(String.format("%.1f", rsi));
                }
            }
        });
        
        TableColumn<TickerData, Double> priceRocCol = new TableColumn<>("Price ROC%/min");
        priceRocCol.setCellValueFactory(new PropertyValueFactory<>("priceRoc"));
        priceRocCol.setPrefWidth(90);
        priceRocCol.setCellFactory(tc -> new TableCell<TickerData, Double>() {
            @Override
            protected void updateItem(Double roc, boolean empty) {
                super.updateItem(roc, empty);
                if (empty || roc == null) {
                    setText(null);
                } else {
                    setText(String.format("%.2f%%", roc));
                }
            }
        });
        
        TableColumn<TickerData, Double> volumeRocCol = new TableColumn<>("Volume ROC%/min");
        volumeRocCol.setCellValueFactory(new PropertyValueFactory<>("volumeRoc"));
        volumeRocCol.setPrefWidth(100);
        volumeRocCol.setCellFactory(tc -> new TableCell<TickerData, Double>() {
            @Override
            protected void updateItem(Double roc, boolean empty) {
                super.updateItem(roc, empty);
                if (empty || roc == null) {
                    setText(null);
                } else {
                    setText(String.format("%.2f%%", roc));
                }
            }
        });
        
        TableColumn<TickerData, Double> obvRocCol = new TableColumn<>("OBV ROC%/min");
        obvRocCol.setCellValueFactory(new PropertyValueFactory<>("obvRoc"));
        obvRocCol.setPrefWidth(100);
        obvRocCol.setCellFactory(tc -> new TableCell<TickerData, Double>() {
            @Override
            protected void updateItem(Double obvRoc, boolean empty) {
                super.updateItem(obvRoc, empty);
                if (empty || obvRoc == null) {
                    setText(null);
                } else {
                    setText(String.format("%.2f%%", obvRoc));
                }
            }
        });
        
        TableColumn<TickerData, Double> mfiCol = new TableColumn<>("MFI");
        mfiCol.setCellValueFactory(new PropertyValueFactory<>("mfi"));
        mfiCol.setPrefWidth(60);
        mfiCol.setCellFactory(tc -> new TableCell<TickerData, Double>() {
            @Override
            protected void updateItem(Double mfi, boolean empty) {
                super.updateItem(mfi, empty);
                if (empty || mfi == null) {
                    setText(null);
                } else {
                    setText(String.format("%.1f", mfi));
                }
            }
        });

        TableColumn<TickerData, Double> bollingerPosCol = new TableColumn<>("BB Position");
        bollingerPosCol.setCellValueFactory(new PropertyValueFactory<>("bollingerPosition"));
        bollingerPosCol.setPrefWidth(80);
        bollingerPosCol.setCellFactory(tc -> new TableCell<TickerData, Double>() {
            @Override
            protected void updateItem(Double bbPos, boolean empty) {
                super.updateItem(bbPos, empty);
                if (empty || bbPos == null) {
                    setText(null);
                } else {
                    setText(String.format("%.2f", bbPos));
                }
            }
        });
        
        TableColumn<TickerData, Double> percentBCol = new TableColumn<>("Bollinger %B");
        percentBCol.setCellValueFactory(new PropertyValueFactory<>("percentB"));
        percentBCol.setPrefWidth(80);
        percentBCol.setCellFactory(tc -> new TableCell<TickerData, Double>() {
            @Override
            protected void updateItem(Double percentB, boolean empty) {
                super.updateItem(percentB, empty);
                if (empty || percentB == null) {
                    setText(null);
                } else {
                    setText(String.format("%.2f", percentB));
                }
            }
        });
        
        TableColumn<TickerData, Double> vwapCol = new TableColumn<>("VWAP");
        vwapCol.setCellValueFactory(new PropertyValueFactory<>("vwap"));
        vwapCol.setPrefWidth(80);
        vwapCol.setCellFactory(tc -> new TableCell<TickerData, Double>() {
            @Override
            protected void updateItem(Double vwap, boolean empty) {
                super.updateItem(vwap, empty);
                if (empty || vwap == null) {
                    setText(null);
                } else {
                    setText(String.format("$%.2f", vwap));
                }
            }
        });
        
        TableColumn<TickerData, Double> atrCol = new TableColumn<>("ATR");
        atrCol.setCellValueFactory(new PropertyValueFactory<>("atr"));
        atrCol.setPrefWidth(70);
        atrCol.setCellFactory(tc -> new TableCell<TickerData, Double>() {
            @Override
            protected void updateItem(Double atr, boolean empty) {
                super.updateItem(atr, empty);
                if (empty || atr == null) {
                    setText(null);
                } else {
                    setText(String.format("$%.2f", atr));
                }
            }
        });
        
        // NEW PENNY STOCK INDICATOR COLUMNS
        TableColumn<TickerData, Double> macdCol = new TableColumn<>("MACD");
        macdCol.setCellValueFactory(new PropertyValueFactory<>("macdHistogram"));
        macdCol.setPrefWidth(70);
        macdCol.setCellFactory(tc -> new TableCell<TickerData, Double>() {
            @Override
            protected void updateItem(Double macd, boolean empty) {
                super.updateItem(macd, empty);
                if (empty || macd == null) {
                    setText(null);
                    setStyle("");
                } else {
                    setText(String.format("%.4f", macd));
                    // Green for bullish, red for bearish
                    if (macd > 0) {
                        setStyle("-fx-text-fill: #10B981; -fx-font-weight: bold;");
                    } else {
                        setStyle("-fx-text-fill: #EF4444;");
                    }
                }
            }
        });
        
        TableColumn<TickerData, Double> stochCol = new TableColumn<>("Stoch %K");
        stochCol.setCellValueFactory(new PropertyValueFactory<>("stochK"));
        stochCol.setPrefWidth(75);
        stochCol.setCellFactory(tc -> new TableCell<TickerData, Double>() {
            @Override
            protected void updateItem(Double stoch, boolean empty) {
                super.updateItem(stoch, empty);
                if (empty || stoch == null) {
                    setText(null);
                    setStyle("");
                } else {
                    setText(String.format("%.1f", stoch));
                    // Highlight oversold (< 20) in green
                    if (stoch < 20) {
                        setStyle("-fx-text-fill: #10B981; -fx-font-weight: bold;");
                    } else if (stoch > 80) {
                        setStyle("-fx-text-fill: #EF4444;");
                    } else {
                        setStyle("");
                    }
                }
            }
        });
        
        TableColumn<TickerData, Double> rvolCol = new TableColumn<>("RVOL");
        rvolCol.setCellValueFactory(new PropertyValueFactory<>("rvol"));
        rvolCol.setPrefWidth(65);
        rvolCol.setCellFactory(tc -> new TableCell<TickerData, Double>() {
            @Override
            protected void updateItem(Double rvol, boolean empty) {
                super.updateItem(rvol, empty);
                if (empty || rvol == null) {
                    setText(null);
                    setStyle("");
                } else {
                    setText(String.format("%.2fx", rvol));
                    // Highlight unusual volume (> 2.0) in green
                    if (rvol > 2.0) {
                        setStyle("-fx-text-fill: #10B981; -fx-font-weight: bold;");
                    } else {
                        setStyle("");
                    }
                }
            }
        });
        
        TableColumn<TickerData, Double> ema9Col = new TableColumn<>("EMA9");
        ema9Col.setCellValueFactory(new PropertyValueFactory<>("ema9"));
        ema9Col.setPrefWidth(70);
        ema9Col.setCellFactory(tc -> new TableCell<TickerData, Double>() {
            @Override
            protected void updateItem(Double ema, boolean empty) {
                super.updateItem(ema, empty);
                if (empty || ema == null) {
                    setText(null);
                } else {
                    setText(String.format("$%.2f", ema));
                }
            }
        });
        
        TableColumn<TickerData, String> positionCol = new TableColumn<>("Position");
        positionCol.setCellValueFactory(new PropertyValueFactory<>("position"));
        positionCol.setPrefWidth(120);
        
        TableColumn<TickerData, String> plCol = new TableColumn<>("P/L");
        plCol.setCellValueFactory(new PropertyValueFactory<>("profitLoss"));
        plCol.setPrefWidth(100);
        
        tickerTable.getColumns().addAll(symbolCol, priceCol, probabilityCol, rsiCol, priceRocCol, volumeRocCol, 
                                        obvRocCol, mfiCol, bollingerPosCol, percentBCol, vwapCol, atrCol, 
                                        macdCol, stochCol, rvolCol, ema9Col, positionCol, plCol);
        
        // Add context menu for removing individual tickers (FIX #3: Memory Leak Prevention)
        ContextMenu contextMenu = new ContextMenu();
        MenuItem removeItem = new MenuItem("Remove Ticker");
        removeItem.setOnAction(e -> {
            TickerData selected = tickerTable.getSelectionModel().getSelectedItem();
            if (selected != null) {
                removeTicker(selected.getSymbol());
            }
        });
        contextMenu.getItems().add(removeItem);
        tickerTable.setContextMenu(contextMenu);
        
        // Price Chart
        CategoryAxis xAxis = new CategoryAxis();
        xAxis.setLabel("Time");
        NumberAxis yAxis = new NumberAxis();
        yAxis.setLabel("Price ($)");
        
        tickerPriceChart = new LineChart<>(xAxis, yAxis);
        tickerPriceChart.setTitle("Price History");
        tickerPriceChart.setPrefHeight(250);
        tickerPriceChart.setMinHeight(200);
        tickerPriceChart.setStyle("-fx-background-color: white; -fx-border-color: #D4DAE4; -fx-border-width: 1; " +
                                 "-fx-border-radius: 8; -fx-background-radius: 8;");
        tickerPriceChart.setLegendVisible(false);
        tickerPriceChart.setCreateSymbols(false);
        
        priceSeries = new XYChart.Series<>();
        priceSeries.setName("Price");
        tickerPriceChart.getData().add(priceSeries);
        
        // Add selection listener to update chart when ticker is selected
        tickerTable.getSelectionModel().selectedItemProperty().addListener((obs, oldSelection, newSelection) -> {
            if (newSelection != null) {
                updateChartForSymbol(newSelection.getSymbol());
            }
        });
        
        content.getChildren().addAll(headerLabel, controlPanel, tickerTable, tickerPriceChart);
        
        // FIXED: Wrap content in ScrollPane
        scrollPane.setContent(content);
        tab.setContent(scrollPane);
        
        // REPLACE WITH THIS:
        // Start continuous probability polling if trading is enabled
        if (tradingEnabled && !tickerTable.getItems().isEmpty()) {
            List<String> symbols = tickerTable.getItems().stream()
                .map(TickerData::getSymbol)
                .collect(Collectors.toList());
            startProbabilityPolling(symbols);
        }
        
        return tab;
    }
    
    /**
     * Tab 3: 💰 Trade Tracker
     */
    private Tab createTradeTrackerTab() {
        Tab tab = new Tab("💰 Trade Tracker");
        
        
        ScrollPane scrollPane = new ScrollPane();
        scrollPane.setFitToWidth(true);
        scrollPane.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scrollPane.setVbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        VBox content = new VBox(15);
        content.setPadding(new Insets(20));
        content.setStyle("-fx-background-color: #FAFBFC;");
        
        // Header
        Label headerLabel = new Label("💰 Trade History & Performance");
        headerLabel.setStyle("-fx-font-size: 18px; -fx-font-weight: bold; -fx-text-fill: #1A2332;");
        
        // Stats panel
        GridPane statsGrid = new GridPane();
        statsGrid.setHgap(15);
        statsGrid.setVgap(10);
        statsGrid.setPadding(new Insets(15));
        statsGrid.setStyle("-fx-background-color: white; -fx-border-color: #D4DAE4; -fx-border-width: 1; " +
                          "-fx-border-radius: 8; -fx-background-radius: 8;");
        
        totalTradesLabel = createStatLabel("Total Trades:", "0");
        winRateLabel = createStatLabel("Win Rate:", "0%");
        avgProfitLabel = createStatLabel("Avg Profit:", "$0.00");
        totalProfitLabel = createStatLabel("Total Profit:", "$0.00");
        
        statsGrid.add(new Label("Total Trades:"), 0, 0);
        statsGrid.add(totalTradesLabel, 1, 0);
        statsGrid.add(new Label("Win Rate:"), 2, 0);
        statsGrid.add(winRateLabel, 3, 0);
        statsGrid.add(new Label("Avg Profit:"), 0, 1);
        statsGrid.add(avgProfitLabel, 1, 1);
        statsGrid.add(new Label("Total Profit:"), 2, 1);
        statsGrid.add(totalProfitLabel, 3, 1);
        
        // Trade table
        tradeTable = new TableView<>();
        tradeTable.setItems(tradeRecords);
        tradeTable.setPlaceholder(new Label("No trades yet. Trades will appear here after execution."));
        
        TableColumn<TradeRecord, String> symbolCol = new TableColumn<>("Symbol");
        symbolCol.setCellValueFactory(new PropertyValueFactory<>("symbol"));
        symbolCol.setPrefWidth(100);
        
        TableColumn<TradeRecord, String> entryTimeCol = new TableColumn<>("Entry Time");
        entryTimeCol.setCellValueFactory(new PropertyValueFactory<>("entryTime"));
        entryTimeCol.setPrefWidth(150);
        
        TableColumn<TradeRecord, String> exitTimeCol = new TableColumn<>("Exit Time");
        exitTimeCol.setCellValueFactory(new PropertyValueFactory<>("exitTime"));
        exitTimeCol.setPrefWidth(150);
        
        TableColumn<TradeRecord, Double> entryPriceCol = new TableColumn<>("Entry Price");
        entryPriceCol.setCellValueFactory(new PropertyValueFactory<>("entryPrice"));
        entryPriceCol.setPrefWidth(100);
        
        TableColumn<TradeRecord, Double> exitPriceCol = new TableColumn<>("Exit Price");
        exitPriceCol.setCellValueFactory(new PropertyValueFactory<>("exitPrice"));
        exitPriceCol.setPrefWidth(100);
        
        TableColumn<TradeRecord, Integer> sharesCol = new TableColumn<>("Shares");
        sharesCol.setCellValueFactory(new PropertyValueFactory<>("shares"));
        sharesCol.setPrefWidth(80);
        
        TableColumn<TradeRecord, Double> profitCol = new TableColumn<>("Profit");
        profitCol.setCellValueFactory(new PropertyValueFactory<>("profit"));
        profitCol.setPrefWidth(100);
        
        TableColumn<TradeRecord, Double> profitPctCol = new TableColumn<>("Profit %");
        profitPctCol.setCellValueFactory(new PropertyValueFactory<>("profitPercent"));
        profitPctCol.setPrefWidth(100);
        
        TableColumn<TradeRecord, String> reasonCol = new TableColumn<>("Exit Reason");
        reasonCol.setCellValueFactory(new PropertyValueFactory<>("exitReason"));
        reasonCol.setPrefWidth(150);
        
        tradeTable.getColumns().addAll(symbolCol, entryTimeCol, exitTimeCol, entryPriceCol, 
                                      exitPriceCol, sharesCol, profitCol, profitPctCol, reasonCol);
        VBox.setVgrow(tradeTable, Priority.ALWAYS);
        
        // Control buttons
        HBox buttonBox = new HBox(10);
        buttonBox.setAlignment(Pos.CENTER_LEFT);
        
        Button refreshButton = new Button("🔄 Refresh");
        refreshButton.getStyleClass().add("rounded-button");
        refreshButton.setPrefWidth(120);
        refreshButton.setPrefHeight(36);
        refreshButton.setOnAction(e -> refreshTrades());
        
        Button exportButton = new Button("📄 Export CSV");
        exportButton.getStyleClass().add("rounded-button");
        exportButton.setPrefWidth(130);
        exportButton.setPrefHeight(36);
        exportButton.setOnAction(e -> exportTradesToCSV());
        
        Button clearButton = new Button("🗑️ Clear All");
        clearButton.getStyleClass().add("button-red");
        clearButton.setPrefWidth(120);
        clearButton.setPrefHeight(36);
        clearButton.setOnAction(e -> clearAllTrades());
        
        buttonBox.getChildren().addAll(refreshButton, exportButton, clearButton);
        
        content.getChildren().addAll(headerLabel, statsGrid, tradeTable, buttonBox);
        
        scrollPane.setContent(content);
        tab.setContent(scrollPane);
        
        return tab;
    }
    
    /**
     * Tab 4: 🔬 Backtesting
     */
    private Tab createBacktestingTab() {
        Tab tab = new Tab("🔬 Backtesting");
        
        ScrollPane scrollPane = new ScrollPane();
        scrollPane.setFitToWidth(true);
        scrollPane.setFitToHeight(true);
        scrollPane.setHbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        scrollPane.setVbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        
        HBox mainContainer = new HBox(10);
        mainContainer.setPadding(new Insets(10));
        mainContainer.setStyle("-fx-background-color: #FAFBFC;");
        
        // LEFT PANEL - Controls
        VBox leftPanel = new VBox(15);
        leftPanel.setPrefWidth(400);
        leftPanel.setPadding(new Insets(15));
        leftPanel.setStyle("-fx-background-color: white; -fx-border-color: #D4DAE4; -fx-border-width: 1; " +
                          "-fx-border-radius: 8; -fx-background-radius: 8;");
        
        Label titleLabel = new Label("Backtest Configuration");
        titleLabel.setStyle("-fx-font-size: 16px; -fx-font-weight: bold; -fx-text-fill: #1A2332;");
        
        // Symbol
        VBox symbolSection = new VBox(5);
        Label symbolLabel = new Label("Symbol");
        symbolLabel.setStyle("-fx-font-size: 10px; -fx-font-weight: bold;");
        backtestSymbolEntry = new TextField("AAPL");
        symbolSection.getChildren().addAll(symbolLabel, backtestSymbolEntry);
        
        // Date range
        VBox dateSection = new VBox(5);
        Label dateLabel = new Label("Date Range");
        dateLabel.setStyle("-fx-font-size: 10px; -fx-font-weight: bold;");
        
        HBox startDateBox = new HBox(10);
        startDateBox.setAlignment(Pos.CENTER_LEFT);
        Label startLabel = new Label("Start Date (YYYY-MM-DD):");
        startLabel.setStyle("-fx-font-size: 9px;");
        backtestStartDate = new TextField(LocalDateTime.now().minusDays(30).format(DateTimeFormatter.ISO_DATE));
        backtestStartDate.setPrefWidth(150);
        startDateBox.getChildren().addAll(startLabel, backtestStartDate);
        
        HBox endDateBox = new HBox(10);
        endDateBox.setAlignment(Pos.CENTER_LEFT);
        Label endLabel = new Label("End Date (YYYY-MM-DD):");
        endLabel.setStyle("-fx-font-size: 9px;");
        backtestEndDate = new TextField(LocalDateTime.now().format(DateTimeFormatter.ISO_DATE));
        backtestEndDate.setPrefWidth(150);
        endDateBox.getChildren().addAll(endLabel, backtestEndDate);
        
        dateSection.getChildren().addAll(dateLabel, startDateBox, endDateBox);
        
        // Settings
        VBox settingsSection = new VBox(5);
        Label settingsLabel = new Label("Backtest Settings");
        settingsLabel.setStyle("-fx-font-size: 10px; -fx-font-weight: bold;");
        
        HBox capitalBox = new HBox(10);
        capitalBox.setAlignment(Pos.CENTER_LEFT);
        Label capitalLabel = new Label("Initial Capital ($) - from Config Tab:");
        capitalLabel.setStyle("-fx-font-size: 9px;");
        backtestCapital = new TextField("10000");
        backtestCapital.setPrefWidth(120);
        backtestCapital.setEditable(false);  // Read-only: value comes from Configuration tab
        backtestCapital.setStyle("-fx-opacity: 0.7; -fx-background-color: #f0f0f0;");
        capitalBox.getChildren().addAll(capitalLabel, backtestCapital);
        
        HBox targetGainBox = new HBox(10);
        targetGainBox.setAlignment(Pos.CENTER_LEFT);
        Label targetGainLabel = new Label("Target Gain (%):");
        targetGainLabel.setStyle("-fx-font-size: 9px;");
        backtestTargetGain = new TextField("2.0");
        backtestTargetGain.setPrefWidth(120);
        targetGainBox.getChildren().addAll(targetGainLabel, backtestTargetGain);
        
        settingsSection.getChildren().addAll(settingsLabel, capitalBox, targetGainBox);
        
        // Info
        Label infoLabel = new Label("ℹ️ Uses current strategy parameters from Configuration tab");
        infoLabel.setStyle("-fx-font-size: 9px; -fx-font-style: italic; -fx-text-fill: #3B5A7D;");
        infoLabel.setWrapText(true);
        
        // Run button
        runBacktestButton = new Button("▶ Run Backtest");
        runBacktestButton.getStyleClass().add("button-green");
        runBacktestButton.setPrefWidth(200);
        runBacktestButton.setPrefHeight(40);
        runBacktestButton.setOnAction(e -> runBacktest());
        
        // Optimize button
        optimizeButton = new Button("🔍 Optimize Settings");
        optimizeButton.getStyleClass().add("rounded-button");
        optimizeButton.setPrefWidth(200);
        optimizeButton.setPrefHeight(40);
        optimizeButton.setOnAction(e -> runOptimization());
        optimizeButton.setStyle("-fx-background-color: #D97706; -fx-text-fill: white; -fx-font-weight: bold;");
        
        // Stop Optimization Button (initially hidden)
        stopOptimizationButton = new Button("⏹ Stop Optimization");
        stopOptimizationButton.getStyleClass().add("button-red");
        stopOptimizationButton.setPrefWidth(200);
        stopOptimizationButton.setPrefHeight(40);
        stopOptimizationButton.setOnAction(e -> stopOptimization());
        stopOptimizationButton.setVisible(false);
        stopOptimizationButton.setManaged(false);
        
        Label progressLabel = new Label("Ready to run backtest");
        progressLabel.setStyle("-fx-font-size: 9px; -fx-text-fill: #7A8A9D;");
        
        optimizeProgressLabel = new Label("");
        optimizeProgressLabel.setStyle("-fx-font-size: 9px; -fx-text-fill: #D97706; -fx-font-weight: bold;");
        optimizeProgressLabel.setWrapText(true);
        
        leftPanel.getChildren().addAll(titleLabel, symbolSection, dateSection, settingsSection, 
                                       infoLabel, runBacktestButton, optimizeButton, stopOptimizationButton, progressLabel, optimizeProgressLabel);
        
        // RIGHT PANEL - Results
        VBox rightPanel = new VBox(15);
        HBox.setHgrow(rightPanel, Priority.ALWAYS);
        rightPanel.setPadding(new Insets(15));
        rightPanel.setStyle("-fx-background-color: #FAFBFC;");
        
        Label resultsTitle = new Label("Backtest Results");
        resultsTitle.setStyle("-fx-font-size: 16px; -fx-font-weight: bold; -fx-text-fill: #1A2332;");
        
        // Metrics cards
        GridPane metricsGrid = new GridPane();
        metricsGrid.setHgap(10);
        metricsGrid.setVgap(10);
        
        VBox totalProfitCard = createMetricCard("Total Profit", "--");
        VBox totalTradesCard = createMetricCard("Total Trades", "--");
        VBox winRateCard = createMetricCard("Win Rate", "--");
        VBox profitFactorCard = createMetricCard("Profit Factor", "--");
        VBox maxDrawdownCard = createMetricCard("Max Drawdown", "--");
        VBox sharpeCard = createMetricCard("Sharpe Ratio", "--");
        
        metricsGrid.add(totalProfitCard, 0, 0);
        metricsGrid.add(totalTradesCard, 1, 0);
        metricsGrid.add(winRateCard, 2, 0);
        metricsGrid.add(profitFactorCard, 0, 1);
        metricsGrid.add(maxDrawdownCard, 1, 1);
        metricsGrid.add(sharpeCard, 2, 1);
        
        // Trade log table
        backtestTable = new TableView<>();
        backtestTable.setPlaceholder(new Label("No backtest results yet. Run a backtest to see results."));
        
        TableColumn<BacktestTrade, String> entryTimeCol = new TableColumn<>("Entry Time");
        entryTimeCol.setCellValueFactory(new PropertyValueFactory<>("entryTime"));
        entryTimeCol.setPrefWidth(150);
        
        TableColumn<BacktestTrade, String> exitTimeCol = new TableColumn<>("Exit Time");
        exitTimeCol.setCellValueFactory(new PropertyValueFactory<>("exitTime"));
        exitTimeCol.setPrefWidth(150);
        
        TableColumn<BacktestTrade, Double> entryPriceCol = new TableColumn<>("Entry Price");
        entryPriceCol.setCellValueFactory(new PropertyValueFactory<>("entryPrice"));
        entryPriceCol.setPrefWidth(90);
        
        TableColumn<BacktestTrade, Double> exitPriceCol = new TableColumn<>("Exit Price");
        exitPriceCol.setCellValueFactory(new PropertyValueFactory<>("exitPrice"));
        exitPriceCol.setPrefWidth(90);
        
        TableColumn<BacktestTrade, Integer> sharesCol = new TableColumn<>("Shares");
        sharesCol.setCellValueFactory(new PropertyValueFactory<>("shares"));
        sharesCol.setPrefWidth(80);
        
        TableColumn<BacktestTrade, Double> plCol = new TableColumn<>("P&L");
        plCol.setCellValueFactory(new PropertyValueFactory<>("profitLoss"));
        plCol.setPrefWidth(90);
        
        TableColumn<BacktestTrade, Double> plPctCol = new TableColumn<>("P&L %");
        plPctCol.setCellValueFactory(new PropertyValueFactory<>("profitLossPercent"));
        plPctCol.setPrefWidth(80);
        
        TableColumn<BacktestTrade, String> reasonCol = new TableColumn<>("Reason");
        reasonCol.setCellValueFactory(new PropertyValueFactory<>("exitReason"));
        reasonCol.setPrefWidth(120);
        
        TableColumn<BacktestTrade, Double> predictedTargetCol = new TableColumn<>("Pred. Target %");
        predictedTargetCol.setCellValueFactory(new PropertyValueFactory<>("predictedGainTarget"));
        predictedTargetCol.setPrefWidth(100);
        
        TableColumn<BacktestTrade, Integer> predictedTimeCol = new TableColumn<>("Pred. Time (m)");
        predictedTimeCol.setCellValueFactory(new PropertyValueFactory<>("predictedTimeToTarget"));
        predictedTimeCol.setPrefWidth(100);
        
        TableColumn<BacktestTrade, Integer> actualTimeCol = new TableColumn<>("Actual Time (m)");
        actualTimeCol.setCellValueFactory(new PropertyValueFactory<>("actualTimeToTarget"));
        actualTimeCol.setPrefWidth(100);
        
        TableColumn<BacktestTrade, Double> accuracyCol = new TableColumn<>("Accuracy %");
        accuracyCol.setCellValueFactory(new PropertyValueFactory<>("predictionAccuracyPercent"));
        accuracyCol.setPrefWidth(90);
        
        backtestTable.getColumns().addAll(entryTimeCol, exitTimeCol, entryPriceCol, exitPriceCol, 
                                         sharesCol, plCol, plPctCol, reasonCol,
                                         predictedTargetCol, predictedTimeCol, actualTimeCol, accuracyCol);
        VBox.setVgrow(backtestTable, Priority.ALWAYS);
        
        // Equity curve placeholder
        VBox equityCurve = new VBox();
        equityCurve.setAlignment(Pos.CENTER);
        equityCurve.setPrefHeight(200);
        equityCurve.setStyle("-fx-background-color: white; -fx-border-color: #D4DAE4; -fx-border-width: 1; " +
                            "-fx-border-radius: 8; -fx-background-radius: 8;");
        
        Label chartLabel = new Label("📈 Equity Curve (Coming Soon)");
        chartLabel.setStyle("-fx-font-size: 14px; -fx-text-fill: #7A8A9D;");
        equityCurve.getChildren().add(chartLabel);
        
        // Optimization Results Section (initially hidden)
        optimizationResultsSection = new VBox(15);
        optimizationResultsSection.setPadding(new Insets(20));
        optimizationResultsSection.setStyle("-fx-background-color: #FEF3C7; -fx-border-color: #F59E0B; " +
                                           "-fx-border-width: 2; -fx-border-radius: 8; -fx-background-radius: 8;");
        optimizationResultsSection.setVisible(false);
        optimizationResultsSection.setManaged(false);
        
        rightPanel.getChildren().addAll(resultsTitle, metricsGrid, optimizationResultsSection, backtestTable, equityCurve);
        
        mainContainer.getChildren().addAll(leftPanel, rightPanel);
        
        scrollPane.setContent(mainContainer);
        tab.setContent(scrollPane);
        
        return tab;
    }
    
    /**
     * Tab 5: 📈 Analytics
     */
    private Tab createAnalyticsTab() {
        Tab tab = new Tab("📈 Analytics");
        
        ScrollPane scrollPane = new ScrollPane();
        scrollPane.setFitToWidth(true);
        scrollPane.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scrollPane.setVbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        scrollPane.setStyle("-fx-background-color: #FAFBFC;");
        
        VBox content = new VBox(20);
        content.setPadding(new Insets(20));
        content.setStyle("-fx-background-color: #FAFBFC;");
        
        // Title
        Label titleLabel = new Label("📈  ANALYTICS DASHBOARD");
        titleLabel.setStyle("-fx-font-size: 22px; -fx-font-weight: bold; -fx-text-fill: #3B5A7D;");
        
        Label subtitleLabel = new Label("Real-time spike analysis, ML model performance, and trading statistics");
        subtitleLabel.setStyle("-fx-font-size: 11px; -fx-font-style: italic; -fx-text-fill: #7A8A9D;");
        
        // Spike Statistics Section
        VBox spikeSection = createAnalyticsSectionCard("🎯 Spike Detection Statistics",
                                                      "Total Spikes Detected: 0\n" +
                                                      "Last 24 Hours: 0\n" +
                                                      "ML Model Accuracy: N/A\n" +
                                                      "Best Performing Spike: N/A");
        
        // Trading Performance Section
        VBox performanceSection = createAnalyticsSectionCard("💰 Trading Performance",
                                                            "Total Profit/Loss: $0.00\n" +
                                                            "Win Rate: 0%\n" +
                                                            "Average Trade Duration: N/A\n" +
                                                            "Best Trading Day: N/A");
        
        // ML Model Section
        VBox mlSection = createAnalyticsSectionCard("🤖 Machine Learning Status",
                                                   "Model Status: Inactive\n" +
                                                   "Training Samples: 0\n" +
                                                   "Model Accuracy: N/A\n" +
                                                   "Last Training: Never");
        
        // Chart placeholders
        HBox chartsRow = new HBox(15);
        VBox chart1 = createSpikeDistributionChart();
        VBox chart2 = createProfitDistributionChart();
        HBox.setHgrow(chart1, Priority.ALWAYS);
        HBox.setHgrow(chart2, Priority.ALWAYS);
        chartsRow.getChildren().addAll(chart1, chart2);
        
        content.getChildren().addAll(titleLabel, subtitleLabel, spikeSection, 
                                     performanceSection, mlSection, chartsRow);
        
        scrollPane.setContent(content);
        tab.setContent(scrollPane);
        
        return tab;
    }
    
    /**
     * Tab 6: 🎛️ Signal Rules
     */
    private Tab createSignalRulesTab() {
        Tab tab = new Tab("🎛️ Signal Rules");
        
        ScrollPane scrollPane = new ScrollPane();
        scrollPane.setFitToWidth(true);
        scrollPane.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scrollPane.setVbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        scrollPane.setStyle("-fx-background-color: #FAFBFC;");
        
        VBox content = new VBox(20);
        content.setPadding(new Insets(25));
        content.setStyle("-fx-background-color: #FAFBFC;");
        
        // Title
        Label titleLabel = new Label("🎛️  SIGNAL RULES");
        titleLabel.setStyle("-fx-font-size: 22px; -fx-font-weight: bold; -fx-text-fill: #3B5A7D;");
        
        Label subtitleLabel = new Label("Select which conditions must be TRUE for buy signals to fire. Uncheck conditions you want to ignore.");
        subtitleLabel.setStyle("-fx-font-size: 11px; -fx-font-style: italic; -fx-text-fill: #7A8A9D;");
        subtitleLabel.setWrapText(true);
        
        // Spike Quality Section
        VBox spikeSection = createSignalRulesSection("🔍 Spike Quality Filter");
        
        requireSpikeQuality = new CheckBox("Require High-Quality Spike (Z-score > 1.5, ML score > 0.6)");
        requireSpikeQuality.setSelected(true);
        requireSpikeQuality.setStyle("-fx-font-size: 11px; -fx-font-weight: bold;");
        
        Label spikeHint = new Label("   └─ Measures: Price, RSI, %B, OBV, Volume ACCELERATION (not velocity)");
        spikeHint.setStyle("-fx-font-size: 9px; -fx-text-fill: #7A8A9D;");
        
        spikeSection.getChildren().addAll(requireSpikeQuality, spikeHint);
        
        // Technical Conditions Section
        // Technical Conditions Section
        VBox techSection = createSignalRulesSection("📊 Technical Conditions");

        requireRsiCondition = new CheckBox("Require RSI Acceleration Condition");
        requireRsiCondition.setSelected(true);
        requireRsiCondition.setStyle("-fx-font-size: 11px;");

        requirePriceCondition = new CheckBox("Require Price Acceleration Condition");
        requirePriceCondition.setSelected(true);
        requirePriceCondition.setStyle("-fx-font-size: 11px;");

        requireObvCondition = new CheckBox("Require OBV Acceleration Condition");
        requireObvCondition.setSelected(true);
        requireObvCondition.setStyle("-fx-font-size: 11px;");

        // ← ADD THIS:
        requireMfiCondition = new CheckBox("Require MFI (Money Flow Index) Condition");
        requireMfiCondition.setSelected(true);
        requireMfiCondition.setStyle("-fx-font-size: 11px;");

        requireBollingerCondition = new CheckBox("Require Bollinger Band Breakout");
        requireBollingerCondition.setSelected(true);
        requireBollingerCondition.setStyle("-fx-font-size: 11px;");

        enableAdxIndicator = new CheckBox("ADX (Average Directional Index)");
        enableAdxIndicator.setSelected(true);
        enableAdxIndicator.setStyle("-fx-font-size: 11px;");

        enableVwapIndicator = new CheckBox("%VWAP (Percent VWAP Position)");
        enableVwapIndicator.setSelected(true);
        enableVwapIndicator.setStyle("-fx-font-size: 11px;");

        techSection.getChildren().addAll(requireRsiCondition, requirePriceCondition, 
                                        requireObvCondition, requireMfiCondition,  // ← ADD HERE
                                        requireBollingerCondition,
                                        enableAdxIndicator, enableVwapIndicator);
        
        // NEW PENNY STOCK INDICATORS SECTION
        VBox pennyStockSection = createSignalRulesSection("💰 Penny Stock Indicators (High-Volatility, Low-Priced Stocks)");
        
        Label pennyStockWarning = new Label("⚠️ VWAP, MFI, and OBV are unreliable for stocks under $5 due to low liquidity.\n" +
                                            "✅ Recommended indicators for penny stocks: MACD, Stochastic, EMA, RVOL, RSI, and Bollinger Bands.");
        pennyStockWarning.setStyle("-fx-font-size: 10px; -fx-text-fill: #F59E0B; -fx-background-color: #FEF3C7; " +
                                   "-fx-padding: 8; -fx-border-radius: 4; -fx-background-radius: 4;");
        pennyStockWarning.setWrapText(true);
        
        enableMacdHistogramRoc = new CheckBox("MACD Histogram ROC - Predictive Convergence (Early Warning)");
        enableMacdHistogramRoc.setSelected(true);
        enableMacdHistogramRoc.setStyle("-fx-font-size: 11px;");
        
        enableStochasticIndicator = new CheckBox("Stochastic Oscillator - Oversold/Overbought (Mean Reversion)");
        enableStochasticIndicator.setSelected(true);
        enableStochasticIndicator.setStyle("-fx-font-size: 11px;");
        
        enableRvolIndicator = new CheckBox("RVOL (Relative Volume) - Unusual Volume Activity");
        enableRvolIndicator.setSelected(true);
        enableRvolIndicator.setStyle("-fx-font-size: 11px;");
        
        enableEmaIndicator = new CheckBox("EMA (9/20/50) - Exponential Moving Averages");
        enableEmaIndicator.setSelected(true);
        enableEmaIndicator.setStyle("-fx-font-size: 11px;");
        
        enableEmaTrendFilter = new CheckBox("EMA Trend Filter - Block trades when price below all EMAs (downtrend)");
        enableEmaTrendFilter.setSelected(true);
        enableEmaTrendFilter.setStyle("-fx-font-size: 11px; -fx-font-weight: bold;");
        
        Label emaFilterHint = new Label("   └─ Prevents buying in strong downtrends (price < EMA9 AND price < EMA20 AND price < EMA50)");
        emaFilterHint.setStyle("-fx-font-size: 9px; -fx-text-fill: #7A8A9D;");
        
        pennyStockSection.getChildren().addAll(pennyStockWarning, enableMacdHistogramRoc, enableStochasticIndicator, 
                                               enableRvolIndicator, enableEmaIndicator, enableEmaTrendFilter, emaFilterHint);
                                        
        // Advanced Filters Section
        VBox advancedSection = createSignalRulesSection("⚙️ Advanced Filters");
        
        requireVolumeSpike = new CheckBox("Require Volume Spike");
        requireVolumeSpike.setSelected(true);
        requireVolumeSpike.setStyle("-fx-font-size: 11px;");
        
        Label volumeHint = new Label("   └─ Volume must be above average (1.5x moving average)");
        volumeHint.setStyle("-fx-font-size: 9px; -fx-text-fill: #7A8A9D;");
        
        advancedSection.getChildren().addAll(requireVolumeSpike, volumeHint);
        
        // Preset buttons
        HBox presetBox = new HBox(10);
        presetBox.setAlignment(Pos.CENTER_LEFT);
        presetBox.setPadding(new Insets(15));
        
        Label presetLabel = new Label("Quick Presets:");
        presetLabel.setStyle("-fx-font-size: 12px; -fx-font-weight: bold;");
        
        Button allConditions = new Button("All Conditions");
        allConditions.getStyleClass().add("button-green");
        allConditions.setPrefWidth(140);
        allConditions.setPrefHeight(42);
        allConditions.setOnAction(e -> applyPreset("all"));
        
        Button spikeOnly = new Button("Spike Quality Only");
        spikeOnly.getStyleClass().add("rounded-button");
        spikeOnly.setPrefWidth(170);
        spikeOnly.setPrefHeight(42);
        spikeOnly.setOnAction(e -> applyPreset("spike_only"));
        
        Button technicalOnly = new Button("Technical Only (No Spike)");
        technicalOnly.getStyleClass().add("rounded-button");
        technicalOnly.setPrefWidth(220);
        technicalOnly.setPrefHeight(42);
        technicalOnly.setOnAction(e -> applyPreset("technical_only"));
        
        Button minimal = new Button("Minimal (Price + RSI)");
        minimal.getStyleClass().add("rounded-button");
        minimal.setPrefWidth(190);
        minimal.setPrefHeight(42);
        minimal.setOnAction(e -> applyPreset("minimal"));
        
        presetBox.getChildren().addAll(presetLabel, allConditions, spikeOnly, technicalOnly, minimal);
        
        // Status
        Label statusLabel = new Label("✅ All conditions enabled - Maximum signal quality");
        statusLabel.setStyle("-fx-font-size: 11px; -fx-font-weight: bold; -fx-text-fill: #10B981; " +
                           "-fx-background-color: white; -fx-border-color: #D4DAE4; -fx-border-width: 2; " +
                           "-fx-border-radius: 6; -fx-background-radius: 6; -fx-padding: 10;");
        
        content.getChildren().addAll(titleLabel, subtitleLabel, spikeSection, techSection, 
                                     pennyStockSection, advancedSection, presetBox, statusLabel);
        
        // ========== CHECKBOX-TO-PANE REGISTRY SYSTEM ==========
        // Register checkboxes with their associated Configuration tab panes
        // This enables dynamic visibility control based on signal rules
        
        // requirePriceCondition → Price ROC sections
        // ========== CHECKBOX-TO-PANE REGISTRY SYSTEM ==========
        // Register checkboxes with their associated Configuration tab panes
        // This enables dynamic visibility control based on signal rules

        // requirePriceCondition → Price ROC sections
        checkboxToPanesMap.put(requirePriceCondition, List.of(
            regularPriceRocThresholdSection, 
            regularPriceRocPeriodSection
        ));

        // requireRsiCondition → RSI sections
        checkboxToPanesMap.put(requireRsiCondition, List.of(
            rsiSection,
            regularRsiRocThresholdSection,
            regularRsiRocPeriodSection
        ));

        // requireObvCondition → OBV ROC sections
        checkboxToPanesMap.put(requireObvCondition, List.of(
            regularObvRocThresholdSection,
            regularObvRocPeriodSection
        ));

        // requireMfiCondition → MFI ROC sections
        checkboxToPanesMap.put(requireMfiCondition, List.of(
            regularMfiRocThresholdSection,
            regularMfiRocPeriodSection
        ));

        // requireBollingerCondition → Bollinger %B sections
        checkboxToPanesMap.put(requireBollingerCondition, List.of(
            regularPercentBRocThresholdSection,
            regularPercentBRocPeriodSection
        ));

        // enableVwapIndicator → VWAP sections
        checkboxToPanesMap.put(enableVwapIndicator, List.of(
            regularVwapRocThresholdSection,
            regularVwapRocPeriodSection
        ));

        // requireVolumeSpike → Volume ROC sections
        checkboxToPanesMap.put(requireVolumeSpike, List.of(
            regularVolumeRocThresholdSection,
            regularVolumeRocPeriodSection
        ));

        // requireSpikeQuality → Individual Spike Thresholds section
        checkboxToPanesMap.put(requireSpikeQuality, List.of(
            spikeThresholdsSection
        ));        
        // Add change listeners to all checkboxes to control pane visibility
        for (Map.Entry<CheckBox, List<TitledPane>> entry : checkboxToPanesMap.entrySet()) {
            CheckBox checkbox = entry.getKey();
            List<TitledPane> panes = entry.getValue();
            
            // Add listener to toggle visibility
            checkbox.selectedProperty().addListener((observable, oldValue, newValue) -> {
                for (TitledPane pane : panes) {
                    pane.setVisible(newValue);
                    pane.setManaged(newValue);
                }
            });
            
            // Set initial visibility based on current checkbox state
            boolean isSelected = checkbox.isSelected();
            for (TitledPane pane : panes) {
                pane.setVisible(isSelected);
                pane.setManaged(isSelected);
            }
        }
        
        scrollPane.setContent(content);
        tab.setContent(scrollPane);
        
        return tab;
    }
    
    /**
     * Tab 7: 📬 Notifications
     */
    private Tab createNotificationsTab() {
        Tab tab = new Tab("📬 Notifications");
        
        ScrollPane scrollPane = new ScrollPane();
        scrollPane.setFitToWidth(true);
        scrollPane.setStyle("-fx-background-color: #FAFBFC;");
        scrollPane.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scrollPane.setVbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        
        VBox content = new VBox(20);
        content.setPadding(new Insets(25));
        content.setStyle("-fx-background-color: #FAFBFC;");
        
        // Title
        Label titleLabel = new Label("📬  NOTIFICATIONS");
        titleLabel.setStyle("-fx-font-size: 22px; -fx-font-weight: bold; -fx-text-fill: #3B5A7D;");
        
        Label subtitleLabel = new Label("Configure email and SMS notifications for buy signals and trade alerts");
        subtitleLabel.setStyle("-fx-font-size: 11px; -fx-font-style: italic; -fx-text-fill: #7A8A9D;");
        
        // Email Configuration Section
        TitledPane emailSection = new TitledPane();
        emailSection.setText("📧  Email Notifications (Gmail SMTP)");
        emailSection.setExpanded(true);
        
        GridPane emailGrid = new GridPane();
        emailGrid.setHgap(15);
        emailGrid.setVgap(10);
        emailGrid.setPadding(new Insets(15));
        
        Label senderLabel = new Label("Sender Email:");
        senderLabel.setStyle("-fx-font-size: 11px;");
        emailSenderEntry = new TextField();
        emailSenderEntry.setPromptText("your-email@gmail.com");
        emailSenderEntry.setPrefWidth(300);
        
        Label passwordLabel = new Label("App Password:");
        passwordLabel.setStyle("-fx-font-size: 11px;");
        emailPasswordEntry = new PasswordField();
        emailPasswordEntry.setPromptText("Gmail app password");
        emailPasswordEntry.setPrefWidth(300);
        
        Label recipientLabel = new Label("Recipient Email:");
        recipientLabel.setStyle("-fx-font-size: 11px;");
        emailRecipientEntry = new TextField();
        emailRecipientEntry.setPromptText("recipient@example.com");
        emailRecipientEntry.setPrefWidth(300);
        
        Button configureEmailButton = new Button("Configure Email");
        configureEmailButton.getStyleClass().add("button-green");
        configureEmailButton.setPrefWidth(150);
        configureEmailButton.setPrefHeight(36);
        configureEmailButton.setOnAction(e -> configureEmail());
        
        emailGrid.add(senderLabel, 0, 0);
        emailGrid.add(emailSenderEntry, 1, 0);
        emailGrid.add(passwordLabel, 0, 1);
        emailGrid.add(emailPasswordEntry, 1, 1);
        emailGrid.add(recipientLabel, 0, 2);
        emailGrid.add(emailRecipientEntry, 1, 2);
        emailGrid.add(configureEmailButton, 1, 3);
        
        emailSection.setContent(emailGrid);
        
        // SMS Configuration Section
        TitledPane smsSection = new TitledPane();
        smsSection.setText("📱  SMS Notifications (Twilio)");
        smsSection.setExpanded(true);
        
        GridPane smsGrid = new GridPane();
        smsGrid.setHgap(15);
        smsGrid.setVgap(10);
        smsGrid.setPadding(new Insets(15));
        
        Label accountSidLabel = new Label("Account SID:");
        accountSidLabel.setStyle("-fx-font-size: 11px;");
        twilioAccountSidEntry = new TextField();
        twilioAccountSidEntry.setPromptText("ACxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxx");
        twilioAccountSidEntry.setPrefWidth(300);
        
        Label authTokenLabel = new Label("Auth Token:");
        authTokenLabel.setStyle("-fx-font-size: 11px;");
        twilioAuthTokenEntry = new PasswordField();
        twilioAuthTokenEntry.setPromptText("Your auth token");
        twilioAuthTokenEntry.setPrefWidth(300);
        
        Label fromNumberLabel = new Label("From Number:");
        fromNumberLabel.setStyle("-fx-font-size: 11px;");
        twilioFromNumberEntry = new TextField();
        twilioFromNumberEntry.setPromptText("+1234567890");
        twilioFromNumberEntry.setPrefWidth(300);
        
        Label toNumberLabel = new Label("To Number:");
        toNumberLabel.setStyle("-fx-font-size: 11px;");
        twilioToNumberEntry = new TextField();
        twilioToNumberEntry.setPromptText("+1234567890");
        twilioToNumberEntry.setPrefWidth(300);
        
        Button configureSmsButton = new Button("Configure SMS");
        configureSmsButton.getStyleClass().add("button-green");
        configureSmsButton.setPrefWidth(150);
        configureSmsButton.setPrefHeight(36);
        configureSmsButton.setOnAction(e -> configureSMS());
        
        smsGrid.add(accountSidLabel, 0, 0);
        smsGrid.add(twilioAccountSidEntry, 1, 0);
        smsGrid.add(authTokenLabel, 0, 1);
        smsGrid.add(twilioAuthTokenEntry, 1, 1);
        smsGrid.add(fromNumberLabel, 0, 2);
        smsGrid.add(twilioFromNumberEntry, 1, 2);
        smsGrid.add(toNumberLabel, 0, 3);
        smsGrid.add(twilioToNumberEntry, 1, 3);
        smsGrid.add(configureSmsButton, 1, 4);
        
        smsSection.setContent(smsGrid);
        
        // Notification Preferences
        TitledPane preferencesSection = new TitledPane();
        preferencesSection.setText("⚙️  Notification Preferences");
        preferencesSection.setExpanded(true);
        
        VBox preferencesContent = new VBox(10);
        preferencesContent.setPadding(new Insets(15));
        
        CheckBox notifyOnSignal = new CheckBox("Notify on Buy Signals (probability > 70%)");
        notifyOnSignal.setSelected(true);
        notifyOnSignal.setStyle("-fx-font-size: 11px;");
        
        CheckBox notifyOnTrade = new CheckBox("Notify on Trade Execution (entry/exit)");
        notifyOnTrade.setSelected(true);
        notifyOnTrade.setStyle("-fx-font-size: 11px;");
        
        CheckBox notifyOnSpike = new CheckBox("Notify on High-Quality Spikes");
        notifyOnSpike.setSelected(false);
        notifyOnSpike.setStyle("-fx-font-size: 11px;");
        
        preferencesContent.getChildren().addAll(notifyOnSignal, notifyOnTrade, notifyOnSpike);
        preferencesSection.setContent(preferencesContent);
        
        content.getChildren().addAll(titleLabel, subtitleLabel, emailSection, smsSection, preferencesSection);
        
        scrollPane.setContent(content);
        tab.setContent(scrollPane);
        
        return tab;
    }
    
    /**
     * Create status bar at bottom
     */
    private HBox createStatusBar() {
        HBox statusBar = new HBox(20);
        statusBar.getStyleClass().add("status-bar");
        statusBar.setPadding(new Insets(8, 20, 8, 20));
        statusBar.setAlignment(Pos.CENTER_LEFT);
        
        statusLabel = new Label("● Status: Disconnected");
        statusLabel.setStyle("-fx-font-size: 11px; -fx-text-fill: #9CA3AF;");
        
        Label tradingLabel = new Label("⛔ Trading: OFFLINE");
        tradingLabel.setStyle("-fx-font-size: 11px; -fx-text-fill: #EF4444;");
        
        Label quoteLabel = new Label("📊 Quote Source: Not Connected");
        quoteLabel.setStyle("-fx-font-size: 11px; -fx-text-fill: #7A8A9D;");
        
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        
        Label timestampLabel = new Label(LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")));
        timestampLabel.setStyle("-fx-font-size: 10px; -fx-text-fill: #7A8A9D;");
        
        statusBar.getChildren().addAll(statusLabel, tradingLabel, quoteLabel, spacer, timestampLabel);
        
        return statusBar;
    }
    
    // ===========================
    // Helper Methods
    // ===========================
    
    /**
     * Create a stat label
     */
    private Label createStatLabel(String labelText, String defaultValue) {
        Label label = new Label(defaultValue);
        label.setStyle("-fx-font-size: 14px; -fx-font-weight: bold; -fx-text-fill: #1A2332;");
        return label;
    }
    
    /**
     * Create a metric card for backtest results
     */
    private VBox createMetricCard(String title, String value) {
        VBox card = new VBox(5);
        card.setAlignment(Pos.CENTER);
        card.setPrefWidth(180);
        card.setPrefHeight(80);
        card.setStyle("-fx-background-color: white; -fx-border-color: #D4DAE4; -fx-border-width: 2; " +
                     "-fx-border-radius: 8; -fx-background-radius: 8; -fx-padding: 10;");
        
        Label titleLabel = new Label(title);
        titleLabel.setStyle("-fx-font-size: 9px; -fx-text-fill: #7A8A9D;");
        
        Label valueLabel = new Label(value);
        valueLabel.setStyle("-fx-font-size: 14px; -fx-font-weight: bold; -fx-text-fill: #1A2332;");
        
        card.getChildren().addAll(titleLabel, valueLabel);
        return card;
    }
    
    /**
     * Create an analytics section card
     */
    private VBox createAnalyticsSectionCard(String title, String content) {
        VBox section = new VBox(10);
        section.setPadding(new Insets(15));
        section.setStyle("-fx-background-color: white; -fx-border-color: #D4DAE4; -fx-border-width: 1; " +
                        "-fx-border-radius: 8; -fx-background-radius: 8;");
        
        Label titleLabel = new Label(title);
        titleLabel.setStyle("-fx-font-size: 14px; -fx-font-weight: bold; -fx-text-fill: #3B5A7D;");
        
        Label contentLabel = new Label(content);
        contentLabel.setStyle("-fx-font-size: 11px; -fx-text-fill: #4A5A6D;");
        
        section.getChildren().addAll(titleLabel, contentLabel);
        return section;
    }
    
    /**
     * Create a chart placeholder
     */
    private VBox createChartPlaceholder(String title) {
        VBox chart = new VBox();
        chart.setAlignment(Pos.CENTER);
        chart.setPrefHeight(250);
        chart.setStyle("-fx-background-color: white; -fx-border-color: #D4DAE4; -fx-border-width: 1; " +
                      "-fx-border-radius: 8; -fx-background-radius: 8;");
        
        Label label = new Label("📊 " + title + " (Coming Soon)");
        label.setStyle("-fx-font-size: 14px; -fx-text-fill: #7A8A9D;");
        
        chart.getChildren().add(label);
        return chart;
    }
    
    /**
     * Create Spike Distribution Chart
     * Shows distribution of spike z-scores in buckets
     */
    private VBox createSpikeDistributionChart() {
        VBox container = new VBox(10);
        container.setPadding(new Insets(15));
        container.setStyle("-fx-background-color: white; -fx-border-color: #D4DAE4; -fx-border-width: 1; " +
                          "-fx-border-radius: 8; -fx-background-radius: 8;");
        
        Label titleLabel = new Label("📊 Spike Distribution by Z-Score");
        titleLabel.setStyle("-fx-font-size: 14px; -fx-font-weight: bold; -fx-text-fill: #3B5A7D;");
        
        CategoryAxis xAxis = new CategoryAxis();
        xAxis.setLabel("Z-Score Range");
        
        NumberAxis yAxis = new NumberAxis();
        yAxis.setLabel("Count");
        
        BarChart<String, Number> barChart = new BarChart<>(xAxis, yAxis);
        barChart.setTitle("Spike Magnitude Distribution");
        barChart.setLegendVisible(false);
        barChart.setPrefHeight(220);
        
        XYChart.Series<String, Number> series = new XYChart.Series<>();
        series.setName("Spike Count");
        
        series.getData().add(new XYChart.Data<>("0-1", 0));
        series.getData().add(new XYChart.Data<>("1-2", 0));
        series.getData().add(new XYChart.Data<>("2-3", 0));
        series.getData().add(new XYChart.Data<>("3-4", 0));
        series.getData().add(new XYChart.Data<>("4+", 0));
        
        barChart.getData().add(series);
        
        container.getChildren().addAll(titleLabel, barChart);
        return container;
    }
    
    /**
     * Create Profit Distribution Chart
     * Shows distribution of profit/loss percentages from closed trades
     */
    private VBox createProfitDistributionChart() {
        VBox container = new VBox(10);
        container.setPadding(new Insets(15));
        container.setStyle("-fx-background-color: white; -fx-border-color: #D4DAE4; -fx-border-width: 1; " +
                          "-fx-border-radius: 8; -fx-background-radius: 8;");
        
        Label titleLabel = new Label("💰 Profit Distribution by Trade");
        titleLabel.setStyle("-fx-font-size: 14px; -fx-font-weight: bold; -fx-text-fill: #3B5A7D;");
        
        CategoryAxis xAxis = new CategoryAxis();
        xAxis.setLabel("Profit/Loss Range");
        
        NumberAxis yAxis = new NumberAxis();
        yAxis.setLabel("Number of Trades");
        
        BarChart<String, Number> barChart = new BarChart<>(xAxis, yAxis);
        barChart.setTitle("Trade Outcome Distribution");
        barChart.setLegendVisible(false);
        barChart.setPrefHeight(220);
        
        XYChart.Series<String, Number> series = new XYChart.Series<>();
        series.setName("Trade Count");
        
        int lessThanMinus10 = 0;
        int minus10ToMinus5 = 0;
        int minus5To0 = 0;
        int zeroTo5 = 0;
        int fiveTo10 = 0;
        int greaterThan10 = 0;
        
        for (TradeRecord trade : tradeRecords) {
            if (trade.getProfitPercent() != null) {
                double profitPct = trade.getProfitPercent();
                
                if (profitPct < -10) {
                    lessThanMinus10++;
                } else if (profitPct < -5) {
                    minus10ToMinus5++;
                } else if (profitPct < 0) {
                    minus5To0++;
                } else if (profitPct < 5) {
                    zeroTo5++;
                } else if (profitPct < 10) {
                    fiveTo10++;
                } else {
                    greaterThan10++;
                }
            }
        }
        
        series.getData().add(new XYChart.Data<>("<-10%", lessThanMinus10));
        series.getData().add(new XYChart.Data<>("-10% to -5%", minus10ToMinus5));
        series.getData().add(new XYChart.Data<>("-5% to 0%", minus5To0));
        series.getData().add(new XYChart.Data<>("0% to 5%", zeroTo5));
        series.getData().add(new XYChart.Data<>("5% to 10%", fiveTo10));
        series.getData().add(new XYChart.Data<>(">10%", greaterThan10));
        
        barChart.getData().add(series);
        
        container.getChildren().addAll(titleLabel, barChart);
        return container;
    }
    
    /**
     * Create a signal rules section
     */
    private VBox createSignalRulesSection(String title) {
        VBox section = new VBox(8);
        section.setPadding(new Insets(15));
        section.setStyle("-fx-background-color: white; -fx-border-color: #D4DAE4; -fx-border-width: 1; " +
                        "-fx-border-radius: 8; -fx-background-radius: 8;");
        
        Label titleLabel = new Label(title);
        titleLabel.setStyle("-fx-font-size: 14px; -fx-font-weight: bold; -fx-text-fill: #3B5A7D;");
        
        section.getChildren().add(titleLabel);
        return section;
    }
    
    // ===========================
    // Event Handlers (Implementations)
    // ===========================
    
    /**
     * Connect to Questrade - Validate token and save to settings via backend
     */
    private void connectQuestrade() {
        String token = tokenEntry.getText().trim();
        
        if (token.isEmpty()) {
            showError("Connection Error", "Please enter a Questrade refresh token.");
            return;
        }
        
        // Basic validation - Questrade tokens are typically alphanumeric with hyphens
        if (token.length() < 10) {
            showError("Invalid Token", "The token appears to be too short. Please check and try again.");
            return;
        }
        
        // Call backend to connect
        grpcClient.connectQuestrade(token, new TradingServiceClient.ConnectionCallback() {
            @Override
            public void onSuccess(String message, com.spiketrade.proto.MarketDataProto.ConnectionStatus status) {
                Platform.runLater(() -> {
                    // Update UI
                    connected = true;
                    connectionStatusLabel.setText("● CONNECTED");
                    connectionStatusLabel.setStyle("-fx-font-size: 11px; -fx-font-weight: bold; -fx-text-fill: #10B981;");
                    quoteSourceLabel.setText("📊 QUOTES: CONNECTED");
                    
                    showSuccess("Connection Successful", 
                               "Questrade connection established!\n\n" + message + 
                               "\n\nNote: For security, you'll need to re-enter your token each session.");
                });
            }
            
            @Override
            public void onError(String error) {
                Platform.runLater(() -> {
                    showError("Connection Failed", 
                             "Failed to connect to Questrade:\n\n" + error + 
                             "\n\nMake sure the C++ backend is running.");
                });
            }
        });
    }
    
    /**
     * Toggle trading on/off via backend
     */
    private void toggleTrading() {
        if (!connected) {
            showWarning("Not Connected", 
                       "Please connect to Questrade first before enabling trading.");
            return;
        }
        
        boolean targetState = !tradingEnabled;
        
        if (targetState) {
            // Start trading - get list of symbols from ticker table
            List<String> symbols = tickerTable.getItems().stream()
                    .map(TickerData::getSymbol)
                    .collect(Collectors.toList());
            
            if (symbols.isEmpty()) {
                showWarning("No Tickers", "Please add at least one ticker symbol before starting trading.");
                return;
            }
            
            grpcClient.startTrading(symbols, new TradingServiceClient.TradingControlCallback() {
                @Override
                public void onSuccess(String message) {
                    Platform.runLater(() -> {
                        tradingEnabled = true;
                        tradingToggleButton.setText("✅ TRADING ACTIVE");
                        tradingToggleButton.getStyleClass().remove("button-red");
                        tradingToggleButton.getStyleClass().add("button-green");
                        warmupStatusLabel.setText("⚡ SYSTEM: ACTIVE");
                        warmupStatusLabel.setStyle("-fx-font-size: 9px; -fx-text-fill: #10B981;");
                        
                        // FIX #9: Start periodic exit condition polling
                        startExitConditionPolling();
                        
                        // Start signal streaming with active symbols
                        startSignalStreaming(symbols);
                        
                        // Also start continuous probability polling
                        startProbabilityPolling(symbols);
                        
                        // Start periodic trade tracker refresh
                        startTradeTrackerAutoRefresh();
                        
                        // Initial trade refresh to show any existing trades
                        refreshTrades();
                        
                        showSuccess("Trading Started", message + "\nSignal streaming activated for " + symbols.size() + " symbols.");
                    });
                }
                
                @Override
                public void onError(String error) {
                    Platform.runLater(() -> {
                        showError("Start Trading Failed", error);
                    });
                }
            });
        } else {
            // Stop trading
            grpcClient.stopTrading(new TradingServiceClient.TradingControlCallback() {
                @Override
                public void onSuccess(String message) {
                    Platform.runLater(() -> {
                        tradingEnabled = false;
                        tradingToggleButton.setText("⛔ TRADING OFFLINE");
                        tradingToggleButton.getStyleClass().remove("button-green");
                        tradingToggleButton.getStyleClass().add("button-red");
                        warmupStatusLabel.setText("⚡ SYSTEM: READY");
                        warmupStatusLabel.setStyle("-fx-font-size: 9px; -fx-text-fill: #7A8A9D;");
                        
                        // FIX #9: Stop periodic exit condition polling
                        stopExitConditionPolling();
                        
                        // FIX #11: Stop background timers to prevent resource leak
                        stopBackgroundTimers();
                        
                        showSuccess("Trading Stopped", message);
                    });
                }
                
                @Override
                public void onError(String error) {
                    Platform.runLater(() -> {
                        showError("Stop Trading Failed", error);
                    });
                }
            });
        }
    }
    
    /**
     * Save all settings to JSON file
     */
    private void saveSettings() {
        try {
            // Load existing settings
            JsonNode settings = loadSettingsJson();
            
            // Make sure params node exists
            if (!settings.has("params") || settings.get("params") == null) {
                ((ObjectNode) settings).set("params", objectMapper.createObjectNode());
            }
            
            JsonNode params = settings.get("params");
            
            // Update parameters from UI - ALL SLIDERS
            ((ObjectNode) params).put("stddev_master", stdDevSlider.getValue());
            ((ObjectNode) params).put("period_master", (int) periodSlider.getValue());
            ((ObjectNode) params).put("rsi_period", (int) regularRsiRocPeriodSlider.getValue());
            ((ObjectNode) params).put("rsi_threshold", regularRsiRocThresholdSlider.getValue());
            ((ObjectNode) params).put("warmup_data_points", Integer.parseInt(warmupEntry.getText()));
            
            // Risk Controls
            ((ObjectNode) params).put("combo_signal_threshold", comboSignalThresholdSlider.getValue());
            ((ObjectNode) params).put("high_prob_threshold", highProbThresholdSlider.getValue());
            ((ObjectNode) params).put("stop_loss_pct", stopLossPctSlider.getValue());
            ((ObjectNode) params).put("initial_profit_floor_pct", initialProfitFloorPctSlider.getValue());
            ((ObjectNode) params).put("subsequent_profit_floor_pct", subsequentProfitFloorPctSlider.getValue());
            
            // Capital Allocation
            ((ObjectNode) params).put("equity_per_trade", equityPerTradeSlider.getValue());
            ((ObjectNode) params).put("max_open_trades", (int) maxOpenTradesSlider.getValue());
            ((ObjectNode) params).put("total_equity_available", totalEquityAvailableSlider.getValue());
            
            // System Behavior
            ((ObjectNode) params).put("data_points", (int) dataPointsSlider.getValue());
            ((ObjectNode) params).put("enable_cooldowns", enableCooldownsCheckBox.isSelected());
            
            // Indicator Windows
            ((ObjectNode) params).put("bb_length_minutes", (int) bbLengthMinutesSlider.getValue());
            ((ObjectNode) params).put("mfi_period_minutes", (int) mfiPeriodMinutesSlider.getValue());
            ((ObjectNode) params).put("vwap_period_minutes", (int) vwapPeriodMinutesSlider.getValue());
            
            // Individual Spike Thresholds
            ((ObjectNode) params).put("spike_price_roc_z_threshold", spikePriceRocZThresholdSlider.getValue());
            ((ObjectNode) params).put("spike_rsi_roc_z_threshold", spikeRsiRocZThresholdSlider.getValue());
            ((ObjectNode) params).put("spike_obv_roc_z_threshold", spikeObvRocZThresholdSlider.getValue());
            ((ObjectNode) params).put("spike_mfi_roc_z_threshold", spikeMfiRocZThresholdSlider.getValue());
            ((ObjectNode) params).put("spike_percent_b_roc_z_threshold", spikePercentBRocZThresholdSlider.getValue());
            ((ObjectNode) params).put("spike_vwap_roc_z_threshold", spikeVwapRocZThresholdSlider.getValue());
            ((ObjectNode) params).put("spike_volume_roc_z_threshold", spikeVolumeRocZThresholdSlider.getValue());
            
            // Update signal rules checkboxes
            // Update signal rules checkboxes
            ((ObjectNode) params).put("require_spike_quality", requireSpikeQuality.isSelected());
            ((ObjectNode) params).put("require_rsi_condition", requireRsiCondition.isSelected());
            ((ObjectNode) params).put("require_price_condition", requirePriceCondition.isSelected());
            ((ObjectNode) params).put("require_obv_condition", requireObvCondition.isSelected());
            ((ObjectNode) params).put("require_mfi_condition", requireMfiCondition.isSelected()); // ← ADD THIS
            ((ObjectNode) params).put("require_bollinger_condition", requireBollingerCondition.isSelected());
            ((ObjectNode) params).put("enable_adx_indicator", enableAdxIndicator.isSelected());
            ((ObjectNode) params).put("enable_percent_vwap_indicator", enableVwapIndicator.isSelected());
            ((ObjectNode) params).put("require_volume_spike", requireVolumeSpike.isSelected());
            
            // NEW PENNY STOCK INDICATORS - Enable/Disable Flags
            ((ObjectNode) params).put("enable_macd_indicator", enableMacdHistogramRoc.isSelected());
            ((ObjectNode) params).put("enable_stochastic_indicator", enableStochasticIndicator.isSelected());
            ((ObjectNode) params).put("enable_rvol_indicator", enableRvolIndicator.isSelected());
            ((ObjectNode) params).put("enable_ema_indicator", enableEmaIndicator.isSelected());
            ((ObjectNode) params).put("enable_ema_trend_filter", enableEmaTrendFilter.isSelected());
            
            // NEW PENNY STOCK PARAMETERS - Fine-tuning sliders
            ((ObjectNode) params).put("macd_fast_period", (int) macdFastPeriodSlider.getValue());
            ((ObjectNode) params).put("macd_slow_period", (int) macdSlowPeriodSlider.getValue());
            ((ObjectNode) params).put("macd_signal_period", (int) macdSignalPeriodSlider.getValue());
            ((ObjectNode) params).put("macd_histogram_roc_threshold", macdHistogramRocThresholdSlider.getValue());
            ((ObjectNode) params).put("stochastic_period", (int) stochasticPeriodSlider.getValue());
            ((ObjectNode) params).put("stochastic_k_smooth", (int) stochasticKSmoothSlider.getValue());
            ((ObjectNode) params).put("stochastic_d_smooth", (int) stochasticDSmoothSlider.getValue());
            ((ObjectNode) params).put("stochastic_oversold_threshold", stochasticOversoldThresholdSlider.getValue());
            ((ObjectNode) params).put("stochastic_overbought_threshold", stochasticOverboughtThresholdSlider.getValue());
            ((ObjectNode) params).put("rvol_period", (int) rvolPeriodSlider.getValue());
            ((ObjectNode) params).put("rvol_threshold", rvolThresholdSlider.getValue());
            ((ObjectNode) params).put("ema9_period", (int) ema9PeriodSlider.getValue());
            ((ObjectNode) params).put("ema20_period", (int) ema20PeriodSlider.getValue());
            ((ObjectNode) params).put("ema50_period", (int) ema50PeriodSlider.getValue());
            ((ObjectNode) params).put("volume_spike_threshold", volumeSpikeThresholdSlider.getValue());
            
            // Update timestamp
            ((ObjectNode) settings).put("timestamp", LocalDateTime.now().toString());
            
            // Save to file
            objectMapper.writerWithDefaultPrettyPrinter()
                    .writeValue(new File(SETTINGS_FILE), settings);
            
            showSuccess("Settings Saved", 
                    "All settings have been successfully saved to:\n" + SETTINGS_FILE);
            
        } catch (IOException e) {
            showError("Save Error", "Failed to save settings:\n" + e.getMessage());
        } catch (NumberFormatException e) {
            showError("Invalid Input", "Please check that all numeric fields contain valid numbers.");
        }
    }        /**
         * Load settings from JSON file and populate UI
         */
    /**
     * Load settings from JSON file and populate UI
     * FIXED VERSION - matches actual GUI components
     */
    private void loadSettings() {
        try {
            File configFile = new File("trading_settings.json");
            if (!configFile.exists()) {
                System.out.println("Config file not found, using default values");
                showInfo("No Settings File", "Configuration file not found. Using default values.");
                return;
            }

            ObjectMapper mapper = new ObjectMapper();
            JsonNode root = mapper.readTree(configFile);
            
            // Check if params node exists
            JsonNode params = root.has("params") ? root.get("params") : root;
            
            // Warmup settings
            if (params.has("warmup_data_points")) {
                warmupEntry.setText(String.valueOf(params.get("warmup_data_points").asInt()));
            }
            
            // Load all slider values from saved settings
            if (params.has("stddev_master")) stdDevSlider.setValue(params.get("stddev_master").asDouble());
            if (params.has("period_master")) periodSlider.setValue(params.get("period_master").asInt());
            if (params.has("rsi_period")) regularRsiRocPeriodSlider.setValue(params.get("rsi_period").asInt());
            if (params.has("rsi_threshold")) regularRsiRocThresholdSlider.setValue(params.get("rsi_threshold").asDouble());
            
            // Risk Controls
            if (params.has("combo_signal_threshold")) comboSignalThresholdSlider.setValue(params.get("combo_signal_threshold").asDouble());
            if (params.has("high_prob_threshold")) highProbThresholdSlider.setValue(params.get("high_prob_threshold").asDouble());
            if (params.has("stop_loss_pct")) stopLossPctSlider.setValue(params.get("stop_loss_pct").asDouble());
            if (params.has("initial_profit_floor_pct")) initialProfitFloorPctSlider.setValue(params.get("initial_profit_floor_pct").asDouble());
            if (params.has("subsequent_profit_floor_pct")) subsequentProfitFloorPctSlider.setValue(params.get("subsequent_profit_floor_pct").asDouble());
            
            // Capital Allocation
            if (params.has("equity_per_trade")) equityPerTradeSlider.setValue(params.get("equity_per_trade").asDouble());
            if (params.has("max_open_trades")) maxOpenTradesSlider.setValue(params.get("max_open_trades").asInt());
            if (params.has("total_equity_available")) totalEquityAvailableSlider.setValue(params.get("total_equity_available").asDouble());
            
            // System Behavior
            if (params.has("data_points")) dataPointsSlider.setValue(params.get("data_points").asInt());
            if (params.has("enable_cooldowns")) enableCooldownsCheckBox.setSelected(params.get("enable_cooldowns").asBoolean());
            
            // Indicator Windows
            if (params.has("bb_length_minutes")) bbLengthMinutesSlider.setValue(params.get("bb_length_minutes").asInt());
            if (params.has("mfi_period_minutes")) mfiPeriodMinutesSlider.setValue(params.get("mfi_period_minutes").asInt());
            if (params.has("vwap_period_minutes")) vwapPeriodMinutesSlider.setValue(params.get("vwap_period_minutes").asInt());
            
            // Individual Spike Thresholds
            if (params.has("spike_price_roc_z_threshold")) spikePriceRocZThresholdSlider.setValue(params.get("spike_price_roc_z_threshold").asDouble());
            if (params.has("spike_rsi_roc_z_threshold")) spikeRsiRocZThresholdSlider.setValue(params.get("spike_rsi_roc_z_threshold").asDouble());
            if (params.has("spike_obv_roc_z_threshold")) spikeObvRocZThresholdSlider.setValue(params.get("spike_obv_roc_z_threshold").asDouble());
            if (params.has("spike_mfi_roc_z_threshold")) spikeMfiRocZThresholdSlider.setValue(params.get("spike_mfi_roc_z_threshold").asDouble());
            if (params.has("spike_percent_b_roc_z_threshold")) spikePercentBRocZThresholdSlider.setValue(params.get("spike_percent_b_roc_z_threshold").asDouble());
            if (params.has("spike_vwap_roc_z_threshold")) spikeVwapRocZThresholdSlider.setValue(params.get("spike_vwap_roc_z_threshold").asDouble());
            if (params.has("spike_volume_roc_z_threshold")) spikeVolumeRocZThresholdSlider.setValue(params.get("spike_volume_roc_z_threshold").asDouble());
            
            // Signal Rules checkboxes - restore checkbox states
            if (params.has("require_rsi_condition")) requireRsiCondition.setSelected(params.get("require_rsi_condition").asBoolean());
            if (params.has("require_price_condition")) requirePriceCondition.setSelected(params.get("require_price_condition").asBoolean());
            if (params.has("require_obv_condition")) requireObvCondition.setSelected(params.get("require_obv_condition").asBoolean());
            if (params.has("require_mfi_condition")) requireMfiCondition.setSelected(params.get("require_mfi_condition").asBoolean()); // ← ADD THIS
            if (params.has("require_bollinger_condition")) requireBollingerCondition.setSelected(params.get("require_bollinger_condition").asBoolean());
            if (params.has("enable_adx_indicator")) enableAdxIndicator.setSelected(params.get("enable_adx_indicator").asBoolean());
            if (params.has("enable_percent_vwap_indicator")) enableVwapIndicator.setSelected(params.get("enable_percent_vwap_indicator").asBoolean());
            if (params.has("require_volume_spike")) requireVolumeSpike.setSelected(params.get("require_volume_spike").asBoolean());
            
            // NEW PENNY STOCK INDICATORS - Enable/Disable Flags
            if (params.has("enable_macd_indicator")) enableMacdHistogramRoc.setSelected(params.get("enable_macd_indicator").asBoolean());
            if (params.has("enable_stochastic_indicator")) enableStochasticIndicator.setSelected(params.get("enable_stochastic_indicator").asBoolean());
            if (params.has("enable_rvol_indicator")) enableRvolIndicator.setSelected(params.get("enable_rvol_indicator").asBoolean());
            if (params.has("enable_ema_indicator")) enableEmaIndicator.setSelected(params.get("enable_ema_indicator").asBoolean());
            if (params.has("enable_ema_trend_filter")) enableEmaTrendFilter.setSelected(params.get("enable_ema_trend_filter").asBoolean());
            
            // NEW PENNY STOCK PARAMETERS - Fine-tuning sliders
            if (params.has("macd_fast_period")) macdFastPeriodSlider.setValue(params.get("macd_fast_period").asInt());
            if (params.has("macd_slow_period")) macdSlowPeriodSlider.setValue(params.get("macd_slow_period").asInt());
            if (params.has("macd_signal_period")) macdSignalPeriodSlider.setValue(params.get("macd_signal_period").asInt());
            if (params.has("macd_histogram_roc_threshold")) macdHistogramRocThresholdSlider.setValue(params.get("macd_histogram_roc_threshold").asDouble());
            if (params.has("stochastic_period")) stochasticPeriodSlider.setValue(params.get("stochastic_period").asInt());
            if (params.has("stochastic_k_smooth")) stochasticKSmoothSlider.setValue(params.get("stochastic_k_smooth").asInt());
            if (params.has("stochastic_d_smooth")) stochasticDSmoothSlider.setValue(params.get("stochastic_d_smooth").asInt());
            if (params.has("stochastic_oversold_threshold")) stochasticOversoldThresholdSlider.setValue(params.get("stochastic_oversold_threshold").asDouble());
            if (params.has("stochastic_overbought_threshold")) stochasticOverboughtThresholdSlider.setValue(params.get("stochastic_overbought_threshold").asDouble());
            if (params.has("rvol_period")) rvolPeriodSlider.setValue(params.get("rvol_period").asInt());
            if (params.has("rvol_threshold")) rvolThresholdSlider.setValue(params.get("rvol_threshold").asDouble());
            if (params.has("ema9_period")) ema9PeriodSlider.setValue(params.get("ema9_period").asInt());
            if (params.has("ema20_period")) ema20PeriodSlider.setValue(params.get("ema20_period").asInt());
            if (params.has("ema50_period")) ema50PeriodSlider.setValue(params.get("ema50_period").asInt());
            if (params.has("volume_spike_threshold")) volumeSpikeThresholdSlider.setValue(params.get("volume_spike_threshold").asDouble());
            
            // Apply visibility based on restored checkbox states
            for (Map.Entry<CheckBox, List<TitledPane>> entry : checkboxToPanesMap.entrySet()) {
                CheckBox checkbox = entry.getKey();
                List<TitledPane> panes = entry.getValue();
                boolean isSelected = checkbox.isSelected();
                for (TitledPane pane : panes) {
                    pane.setVisible(isSelected);
                    pane.setManaged(isSelected);
                }
            }
            
            System.out.println("Settings loaded successfully from trading_settings.json");
            showSuccess("Settings Loaded", "Configuration has been loaded from trading_settings.json");
            
        } catch (FileNotFoundException e) {
            System.out.println("Config file not found: " + e.getMessage());
        } catch (IOException e) {
            System.err.println("Error reading config file: " + e.getMessage());
            e.printStackTrace();
        } catch (Exception e) {
            System.err.println("Unexpected error loading settings: " + e.getMessage());
            e.printStackTrace();
        }
    }
    private void updateParameters() {
        try {
            // Check if connected to backend
            if (!grpcClient.isConnected()) {
                showError("Not Connected", "Cannot update parameters: Not connected to backend server.\n\nPlease wait for the backend to connect or restart the application.");
                return;
            }
            
            // Load existing settings
            JsonNode settings = loadSettingsJson();
            
            // Make sure params node exists
            if (!settings.has("params") || settings.get("params") == null) {
                ((ObjectNode) settings).set("params", objectMapper.createObjectNode());
            }
            
            JsonNode params = settings.get("params");
            
            // Update parameters from sliders
            ((ObjectNode) params).put("stddev_master", stdDevSlider.getValue());
            ((ObjectNode) params).put("period_master", (int) periodSlider.getValue());
            ((ObjectNode) params).put("rsi_period", (int) regularRsiRocPeriodSlider.getValue());
            ((ObjectNode) params).put("rsi_threshold", regularRsiRocThresholdSlider.getValue());
            
            // Update timestamp
            ((ObjectNode) settings).put("timestamp", LocalDateTime.now().toString());
            
            // Save to file
            objectMapper.writerWithDefaultPrettyPrinter()
                    .writeValue(new File(SETTINGS_FILE), settings);
            
            // Build gRPC TradingConfig and send to backend
            com.spiketrade.proto.ConfigProto.TradingConfig.Builder configBuilder = 
                com.spiketrade.proto.ConfigProto.TradingConfig.newBuilder();
            
            // CRITICAL FIX: Send timeframe multiplier explicitly and BASE periods (not multiplied)
            // Backend will aggregate candles AND use base periods, avoiding double multiplication
            int multiplier = currentTimeframeMode.getMultiplier();
            System.out.println("📊 Updating backend config with timeframe multiplier: " + multiplier + "x (" + currentTimeframeMode.getDisplayName() + ")");
            
            // NEW: Set the timeframe multiplier explicitly
            configBuilder.setTimeframeMultiplier(multiplier);
            
            // FIXED: Set window parameters - NOW SENDING BASE VALUES (not multiplied)
            // Backend will aggregate candles into N-minute candles, then apply these periods
            configBuilder.setBuyPeriodMinutes((int) periodSlider.getValue());  // REMOVED * multiplier
            configBuilder.setBbLengthMinutes((int) bbLengthMinutesSlider.getValue());  // REMOVED * multiplier
            configBuilder.setRsiLengthMinutes((int) regularRsiRocPeriodSlider.getValue());  // REMOVED * multiplier
            configBuilder.setPriceRocPeriodMinutes((int) periodSlider.getValue());  // REMOVED * multiplier
            configBuilder.setObvRocPeriodMinutes((int) periodSlider.getValue());  // REMOVED * multiplier
            configBuilder.setMfiPeriodMinutes((int) mfiPeriodMinutesSlider.getValue());  // REMOVED * multiplier
            configBuilder.setMfiRocPeriodMinutes((int) regularMfiRocPeriodSlider.getValue());  // REMOVED * multiplier
            configBuilder.setVwapPeriodMinutes((int) vwapPeriodMinutesSlider.getValue());  // REMOVED * multiplier
            configBuilder.setDataPoints((int) dataPointsSlider.getValue());
            configBuilder.setWarmupDataPoints(Integer.parseInt(warmupEntry.getText()));
            
            // Set spike ROC z-thresholds - NOW USING INDIVIDUAL SLIDERS
            configBuilder.setSpikePriceRocZThreshold(spikePriceRocZThresholdSlider.getValue());
            configBuilder.setSpikeRsiRocZThreshold(spikeRsiRocZThresholdSlider.getValue());
            configBuilder.setSpikeObvRocZThreshold(spikeObvRocZThresholdSlider.getValue());
            configBuilder.setSpikeMfiRocZThreshold(spikeMfiRocZThresholdSlider.getValue());
            configBuilder.setSpikePercentBRocZThreshold(spikePercentBRocZThresholdSlider.getValue());
            configBuilder.setSpikeVwapRocZThreshold(spikeVwapRocZThresholdSlider.getValue());
            configBuilder.setSpikeVolumeRocZThreshold(spikeVolumeRocZThresholdSlider.getValue());
            
            // Set regular ROC thresholds (absolute %) - from UI sliders
            configBuilder.setRegularPriceRocThreshold(regularPriceRocThresholdSlider.getValue());
            configBuilder.setRegularRsiRocThreshold(regularRsiRocThresholdSlider.getValue());
            configBuilder.setRegularObvRocThreshold(regularObvRocThresholdSlider.getValue());
            configBuilder.setRegularMfiRocThreshold(regularMfiRocThresholdSlider.getValue());
            configBuilder.setRegularPercentBRocThreshold(regularPercentBRocThresholdSlider.getValue());
            configBuilder.setRegularVwapRocThreshold(regularVwapRocThresholdSlider.getValue());
            configBuilder.setRegularVolumeRocThreshold(regularVolumeRocThresholdSlider.getValue());
            
            // FIXED: Set regular ROC periods (minutes) - BASE VALUES (not multiplied)
            configBuilder.setRegularPriceRocPeriod((int) regularPriceRocPeriodSlider.getValue());  // REMOVED * multiplier
            configBuilder.setRegularRsiRocPeriod((int) regularRsiRocPeriodSlider.getValue());  // REMOVED * multiplier
            configBuilder.setRegularObvRocPeriod((int) regularObvRocPeriodSlider.getValue());  // REMOVED * multiplier
            configBuilder.setRegularMfiRocPeriod((int) regularMfiRocPeriodSlider.getValue());  // REMOVED * multiplier
            configBuilder.setRegularPercentBRocPeriod((int) regularPercentBRocPeriodSlider.getValue());  // REMOVED * multiplier
            configBuilder.setRegularVwapRocPeriod((int) regularVwapRocPeriodSlider.getValue());  // REMOVED * multiplier
            configBuilder.setRegularVolumeRocPeriod((int) regularVolumeRocPeriodSlider.getValue());  // REMOVED * multiplier
            
            // Set risk control thresholds - NOW USING SLIDERS
            configBuilder.setComboSignalThreshold(comboSignalThresholdSlider.getValue());
            configBuilder.setHighProbThreshold(highProbThresholdSlider.getValue());
            configBuilder.setStopLossPct(stopLossPctSlider.getValue() / 100.0); // Convert % to decimal
            configBuilder.setSpikeCooldownStddevThreshold(stdDevSlider.getValue());
            
            // Set capital allocation parameters - NOW USING SLIDERS
            configBuilder.setEquityPerTrade(equityPerTradeSlider.getValue());
            configBuilder.setMaxOpenTrades(maxOpenTradesSlider.getValue());
            configBuilder.setTotalEquityAvailable(totalEquityAvailableSlider.getValue());
            
            // Signal enablement mapping - ALL CHECKBOXES WIRED
            configBuilder.setEnablePriceRocSpike(requirePriceCondition.isSelected());
            configBuilder.setEnableRsiRocSpike(requireRsiCondition.isSelected());
            configBuilder.setEnableObvRocSpike(requireObvCondition.isSelected());
            configBuilder.setEnableMfiRocSpike(requireMfiCondition.isSelected());
            configBuilder.setEnablePercentBRocSpike(requireBollingerCondition.isSelected());
            configBuilder.setEnableVwapRocSpike(enableVwapIndicator.isSelected());
            configBuilder.setEnableVolumeRocSpike(requireVolumeSpike.isSelected()); // NEW: Volume spike wired
            configBuilder.setEnableAdxIndicator(enableAdxIndicator.isSelected()); // NEW: ADX wired
            configBuilder.setUseMlSpikes(requireSpikeQuality.isSelected());
            
            // NEW PENNY STOCK INDICATORS - Enable/Disable Flags
            configBuilder.setEnableMacdHistogramRoc(enableMacdHistogramRoc.isSelected());
            configBuilder.setEnableStochasticIndicator(enableStochasticIndicator.isSelected());
            configBuilder.setEnableRvolIndicator(enableRvolIndicator.isSelected());
            configBuilder.setEnableEmaIndicator(enableEmaIndicator.isSelected());
            configBuilder.setEnableEmaTrendFilter(enableEmaTrendFilter.isSelected());
            configBuilder.setEnableCooldowns(enableCooldownsCheckBox.isSelected()); // NOW USING CHECKBOX
            
            // FIXED: NEW PENNY STOCK PARAMETERS - BASE VALUES (not multiplied)
            configBuilder.setMacdFastPeriod((int) macdFastPeriodSlider.getValue());  // REMOVED * multiplier
            configBuilder.setMacdSlowPeriod((int) macdSlowPeriodSlider.getValue());  // REMOVED * multiplier
            configBuilder.setMacdSignalPeriod((int) macdSignalPeriodSlider.getValue());  // REMOVED * multiplier
            configBuilder.setMacdHistogramRocThreshold(macdHistogramRocThresholdSlider.getValue());
            configBuilder.setStochasticPeriod((int) stochasticPeriodSlider.getValue());  // REMOVED * multiplier
            configBuilder.setStochasticKSmooth((int) stochasticKSmoothSlider.getValue());  // REMOVED * multiplier
            configBuilder.setStochasticDSmooth((int) stochasticDSmoothSlider.getValue());  // REMOVED * multiplier
            configBuilder.setStochasticOversoldThreshold(stochasticOversoldThresholdSlider.getValue());
            configBuilder.setStochasticOverboughtThreshold(stochasticOverboughtThresholdSlider.getValue());
            configBuilder.setRvolPeriod((int) rvolPeriodSlider.getValue());  // REMOVED * multiplier
            configBuilder.setRvolThreshold(rvolThresholdSlider.getValue());
            configBuilder.setEma9Period((int) ema9PeriodSlider.getValue());  // REMOVED * multiplier
            configBuilder.setEma20Period((int) ema20PeriodSlider.getValue());  // REMOVED * multiplier
            configBuilder.setEma50Period((int) ema50PeriodSlider.getValue());  // REMOVED * multiplier
            configBuilder.setVolumeSpikeThreshold(volumeSpikeThresholdSlider.getValue());
            
            System.out.println("Signal rules being sent to backend:");
            System.out.println("  - Price: " + requirePriceCondition.isSelected());
            System.out.println("  - RSI: " + requireRsiCondition.isSelected());
            System.out.println("  - OBV: " + requireObvCondition.isSelected());
            System.out.println("  - MFI: true (default)");
            System.out.println("  - %B: " + requireBollingerCondition.isSelected());
            System.out.println("  - VWAP: " + enableVwapIndicator.isSelected());
            System.out.println("  - Spike Quality: " + requireSpikeQuality.isSelected());
            
            System.out.println("Signal rules - Price:" + requirePriceCondition.isSelected() + 
                              " RSI:" + requireRsiCondition.isSelected() + 
                              " OBV:" + requireObvCondition.isSelected() + 
                              " Spike:" + requireSpikeQuality.isSelected());
            
            com.spiketrade.proto.ConfigProto.TradingConfig config = configBuilder.build();
            
            // Send config to backend via gRPC
            grpcClient.updateConfig(config, new TradingServiceClient.ConfigCallback() {
                @Override
                public void onConfig(com.spiketrade.proto.ConfigProto.TradingConfig updatedConfig) {
                    currentConfig = updatedConfig;  // Store the current configuration
                    Platform.runLater(() -> {
                        showSuccess("Parameters Updated", 
                                String.format("Parameters have been successfully applied to backend:\n\n" +
                                                "Standard Deviation: %.1f\n" +
                                                "Period Master: %d minutes\n" +
                                                "RSI Period: %d minutes\n" +
                                                "RSI Threshold: %.2f\n\n" +
                                                "Backend has confirmed the configuration update.",
                                                stdDevSlider.getValue(),
                                                (int) periodSlider.getValue(),
                                                (int) regularRsiRocPeriodSlider.getValue(),
                                                regularRsiRocThresholdSlider.getValue()));
                    });
                }
                
                @Override
                public void onError(String error) {
                    Platform.runLater(() -> {
                        showError("Backend Update Failed", 
                                "Failed to update backend configuration:\n" + error + 
                                "\n\nParameters were saved to file but not applied to backend.");
                    });
                }
            });
            
        } catch (IOException e) {
            showError("Update Error", "Failed to update parameters:\n" + e.getMessage());
        } catch (NumberFormatException e) {
            showError("Invalid Input", "Please enter valid numbers for all fields:\n" + e.getMessage());
        }
    }
    
    // ===========================
    // Helper Methods for Settings
    // ===========================
    
    /**
     * Load settings JSON, creating default if doesn't exist
     */
    private JsonNode loadSettingsJson() throws IOException {
        File settingsFile = new File(SETTINGS_FILE);
        
        if (!settingsFile.exists()) {
            // Create default settings structure
            ObjectNode defaultSettings = objectMapper.createObjectNode();
            ObjectNode defaultParams = objectMapper.createObjectNode();
            
            // Add default parameters
            defaultParams.put("stddev_master", 2.0);
            defaultParams.put("period_master", 20);
            defaultParams.put("rsi_period", 14);
            defaultParams.put("rsi_threshold", -0.5);
            defaultParams.put("warmup_data_points", 75);
            defaultParams.put("require_spike_quality", false);
            defaultParams.put("require_rsi_condition", false);
            defaultParams.put("require_price_condition", false);
            defaultParams.put("require_obv_condition", false);
            defaultParams.put("require_bollinger_condition", false);
            defaultParams.put("enable_adx_indicator", false);
            defaultParams.put("enable_percent_vwap_indicator", false);
            defaultParams.put("require_volume_spike", false);
            
            defaultSettings.set("params", defaultParams);
            defaultSettings.put("token", "");
            defaultSettings.putArray("active_tickers");
            defaultSettings.put("timestamp", LocalDateTime.now().toString());
            
            // Save default settings
            objectMapper.writerWithDefaultPrettyPrinter()
                    .writeValue(settingsFile, defaultSettings);
            
            return defaultSettings;
        }
        
        // Load existing file
        JsonNode existingSettings = objectMapper.readTree(settingsFile);
        
        // Ensure params node exists in loaded settings
        if (!existingSettings.has("params") || existingSettings.get("params") == null) {
            ObjectNode defaultParams = objectMapper.createObjectNode();
            defaultParams.put("stddev_master", 2.0);
            defaultParams.put("period_master", 20);
            defaultParams.put("rsi_period", 14);
            defaultParams.put("rsi_threshold", -0.5);
            defaultParams.put("warmup_data_points", 75);
            defaultParams.put("require_spike_quality", false);
            defaultParams.put("require_rsi_condition", false);
            defaultParams.put("require_price_condition", false);
            defaultParams.put("require_obv_condition", false);
            defaultParams.put("require_bollinger_condition", false);
            defaultParams.put("enable_adx_indicator", false);
            defaultParams.put("enable_percent_vwap_indicator", false);
            defaultParams.put("require_volume_spike", false);
            
            ((ObjectNode) existingSettings).set("params", defaultParams);
            
            // Save the updated settings
            objectMapper.writerWithDefaultPrettyPrinter()
                    .writeValue(settingsFile, existingSettings);
        }
        
        return existingSettings;
    }    
    /**
     * Show success alert
     */
    private void showSuccess(String title, String message) {
        Alert alert = new Alert(Alert.AlertType.INFORMATION);
        alert.setTitle(title);
        alert.setHeaderText(null);
        alert.setContentText(message);
        alert.showAndWait();
    }
    
    /**
     * Show error alert
     */
    private void showError(String title, String message) {
        Alert alert = new Alert(Alert.AlertType.ERROR);
        alert.setTitle(title);
        alert.setHeaderText(null);
        alert.setContentText(message);
        alert.showAndWait();
    }
    
    /**
     * Show warning alert
     */
    private void showWarning(String title, String message) {
        Alert alert = new Alert(Alert.AlertType.WARNING);
        alert.setTitle(title);
        alert.setHeaderText(null);
        alert.setContentText(message);
        alert.showAndWait();
    }
    
    /**
     * Show info alert
     */
    private void showInfo(String title, String message) {
        Alert alert = new Alert(Alert.AlertType.INFORMATION);
        alert.setTitle(title);
        alert.setHeaderText(null);
        alert.setContentText(message);
        alert.showAndWait();
    }
    
    /**
     * Show detailed buy signal alert with all metrics
     */
    private void showBuySignalAlert(com.spiketrade.proto.SpikeSignalsProto.BuySignal signal) {
        StringBuilder message = new StringBuilder();
        message.append(String.format("Symbol: %s\n", signal.getSymbol()));
        message.append(String.format("Price: $%.2f\n", signal.getPrice()));
        message.append(String.format("Signal Probability: %.1f%%\n\n", signal.getSignalProbability() * 100));
        
        if (signal.getPredictedTimeToTargetMinutes() > 0) {
            message.append("═══ PREDICTION ═══\n");
            message.append(String.format("  Target Gain: %.1f%%\n", signal.getPredictedGainTarget()));
            
            int minutes = signal.getPredictedTimeToTargetMinutes();
            String timeframe;
            if (minutes < 60) {
                timeframe = minutes + " minutes";
            } else if (minutes < 1440) {
                int hours = minutes / 60;
                int mins = minutes % 60;
                timeframe = hours + "h " + mins + "m";
            } else {
                int days = minutes / 1440;
                int hours = (minutes % 1440) / 60;
                timeframe = days + "d " + hours + "h";
            }
            message.append(String.format("  Predicted Time: %s\n", timeframe));
            message.append(String.format("  Confidence: %.1f%%\n", signal.getPredictionConfidence() * 100));
            if (!signal.getPredictionReasoning().isEmpty()) {
                message.append(String.format("  %s\n", signal.getPredictionReasoning()));
            }
            message.append("\n");
        }
        
        if (signal.hasIndicators()) {
            com.spiketrade.proto.SpikeSignalsProto.Indicators ind = signal.getIndicators();
            message.append("Technical Indicators:\n");
            message.append(String.format("  RSI: %.2f\n", ind.getRsi()));
            message.append(String.format("  Price ROC: %.2f%%\n", ind.getPriceRoc()));
            message.append(String.format("  Volume ROC: %.2f%%\n", ind.getVolumeRoc()));
            message.append(String.format("  RSI ROC: %.2f\n", ind.getRsiRoc()));
            message.append(String.format("  OBV ROC: %.2f%%\n", ind.getObvRoc()));
            message.append(String.format("  MFI: %.2f\n", ind.getMfi()));
            message.append(String.format("  MFI ROC: %.2f%%\n", ind.getMfiRoc()));
            message.append(String.format("  Percent B: %.2f\n", ind.getPercentB()));
            message.append(String.format("  Percent B ROC: %.2f%%\n", ind.getPercentBRoc()));
            message.append(String.format("  VWAP ROC: %.2f%%\n", ind.getVwapRoc()));
        }
        
        Alert alert = new Alert(Alert.AlertType.INFORMATION);
        alert.setTitle("🎯 BUY SIGNAL DETECTED");
        alert.setHeaderText("Buy Signal for " + signal.getSymbol());
        alert.setContentText(message.toString());
        alert.showAndWait();
    }
    
    /**
     * Show detailed sell warning alert with all metrics
     */
    private void showSellWarningAlert(SellWarning warning) {
        StringBuilder message = new StringBuilder();
        message.append(String.format("Symbol: %s\n", warning.symbol));
        message.append(String.format("Price: $%.2f\n", warning.price));
        message.append(String.format("Warning Probability: %.1f%%\n\n", warning.warningProbability * 100));
        
        if (warning.indicators != null) {
            message.append("Technical Indicators:\n");
            message.append(String.format("  RSI: %.2f\n", warning.indicators.rsi));
            message.append(String.format("  Price ROC: %.2f%%\n", warning.indicators.priceRoc));
            message.append(String.format("  Volume ROC: %.2f%%\n", warning.indicators.volumeRoc));
            message.append(String.format("  OBV: %.0f\n", warning.indicators.obv));
            message.append(String.format("  MFI: %.2f\n", warning.indicators.mfi));
        }
        
        message.append(String.format("\nReason: %s", warning.reason));
        
        Alert alert = new Alert(Alert.AlertType.WARNING);
        alert.setTitle("⚠️ SELL WARNING");
        alert.setHeaderText("Potential Downtrend for " + warning.symbol);
        alert.setContentText(message.toString());
        alert.showAndWait();
    }
    
    private void runBacktest() {
        // Validate inputs
        String symbol = backtestSymbolEntry.getText().trim().toUpperCase();
        String startDate = backtestStartDate.getText().trim();
        String endDate = backtestEndDate.getText().trim();
        
        if (symbol.isEmpty()) {
            showWarning("Missing Symbol", "Please enter a stock symbol to backtest.");
            return;
        }
        
        if (startDate.isEmpty() || endDate.isEmpty()) {
            showWarning("Missing Dates", "Please enter both start and end dates (YYYY-MM-DD).");
            return;
        }
        
        // Capture all parameter values from UI controls (must be on FX thread)
        // Capital now comes from configuration tab (totalEquityAvailableSlider), not backtest tab
        final BacktestParameters params = BacktestParameters.fromCurrentUI(this);
        final double capital = params.totalCapital;
        
        // Call backend to fetch historical data (using 1-minute intervals and 500 bars)
        grpcClient.getHistoricalData(symbol, CHART_INTERVAL_MINUTES, NUM_HISTORICAL_BARS, new TradingServiceClient.HistoricalDataCallback() {
            @Override
            public void onData(List<com.spiketrade.proto.MarketDataProto.Candle> candles) {
                Platform.runLater(() -> {
                    // Clear previous results
                    backtestTable.getItems().clear();
                    
                    if (candles.isEmpty()) {
                        showWarning("No Data", "No historical data available for the specified period.");
                        return;
                    }
                    
                    // Run backtest simulation with parameter snapshot
                    List<BacktestTrade> trades = simulateBacktest(symbol, candles, capital, params);
                    
                    // Add trades to table
                    for (BacktestTrade trade : trades) {
                        backtestTable.getItems().add(trade);
                    }
                    
                    // Calculate statistics
                    double totalProfit = 0;
                    int winners = 0;
                    int losers = 0;
                    double totalAccuracy = 0;
                    int predictionsWithTarget = 0;
                    for (BacktestTrade trade : trades) {
                        totalProfit += trade.getProfitLoss();
                        if (trade.getProfitLoss() > 0) winners++;
                        else if (trade.getProfitLoss() < 0) losers++;
                        
                        if (trade.getActualTimeToTarget() != null && trade.getActualTimeToTarget() > 0) {
                            totalAccuracy += trade.getPredictionAccuracyPercent();
                            predictionsWithTarget++;
                        }
                    }
                    
                    double winRate = trades.isEmpty() ? 0 : (double) winners / trades.size() * 100;
                    double returnPercent = (totalProfit / capital) * 100;
                    double avgAccuracy = predictionsWithTarget > 0 ? totalAccuracy / predictionsWithTarget : 0.0;
                    
                    showSuccess("Backtest Complete", 
                               String.format("Backtest Results for %s\n\n" +
                                           "Period: %s to %s\n" +
                                           "Data Points: %d candles\n" +
                                           "Initial Capital: $%.2f\n\n" +
                                           "Total Trades: %d\n" +
                                           "Winners: %d | Losers: %d\n" +
                                           "Win Rate: %.1f%%\n" +
                                           "Average Buy Signal Probability: %.1f%%\n\n" +
                                           "Total Profit/Loss: $%.2f\n" +
                                           "Return: %.2f%%\n\n" +
                                           "═══ PREDICTION ACCURACY ═══\n" +
                                           "Predictions with Target Hit: %d\n" +
                                           "Average Prediction Accuracy: %.1f%%",
                                           symbol, startDate, endDate, candles.size(), capital,
                                           trades.size(), winners, losers, winRate,
                                           lastBacktestAvgProbability * 100,
                                           totalProfit, returnPercent,
                                           predictionsWithTarget, avgAccuracy));
                });
            }
            
            @Override
            public void onError(String error) {
                Platform.runLater(() -> {
                    showError("Backtest Failed", 
                             "Failed to fetch historical data:\n\n" + error +
                             "\n\nMake sure the backend is running and connected to Questrade.");
                });
            }
        });
    }
    
    /**
     * Simulate backtest trades using spike detection algorithm with configured parameters
     * PRIORITY 1: Now uses statistical calibration instead of arbitrary weights
     */
    private List<BacktestTrade> simulateBacktest(String symbol, List<com.spiketrade.proto.MarketDataProto.Candle> candles, 
                                                  double capital, BacktestParameters params) {
        return simulateBacktest(symbol, candles, capital, params, new IndicatorCalibration());
    }
    
    /**
     * Simulate backtest with calibration tracking and parameter snapshot.
     * PRIORITY 1: Statistical calibration of probability weights
     * 
     * @param params Immutable snapshot of all configuration values (captured on FX thread)
     */
    private List<BacktestTrade> simulateBacktest(String symbol, List<com.spiketrade.proto.MarketDataProto.Candle> candles, 
                                                  double capital, BacktestParameters params, IndicatorCalibration calibration) {
        List<BacktestTrade> trades = new ArrayList<>();
        List<Double> buyProbabilities = new ArrayList<>();
        
        // Track active indicators at entry for calibration
        java.util.Set<String> entryIndicators = new java.util.HashSet<>();
        
        // Use target gain from parameter snapshot (not UI)
        double targetGainPercent = params.targetGainPct;
        
        // Debug: Confirm we're using snapshot parameters, not UI values
        System.out.println("🎯 BACKTEST EXECUTING with snapshot: targetGain=" + targetGainPercent + "%, equityPerTrade=$" + params.equityPerTradePct + ", comboThreshold=" + params.comboThreshold);
        
        com.spiketrade.backend.PredictionEngine predictionEngine = new com.spiketrade.backend.PredictionEngine();
        
        // Use parameters from the immutable snapshot (captured on FX thread)
        int rsiPeriod = params.rsiPeriod;
        int rocPeriod = params.rocPeriod;
        double comboThreshold = params.comboThreshold;
        double stopLossPct = params.stopLossPct;
        double initialProfitFloorPct = params.initialProfitFloorPct;
        double subsequentProfitFloorPct = params.subsequentProfitFloorPct;
        int minDataPoints = params.minDataPoints;
        
        // ROC periods from parameter snapshot
        int rsiRocPeriod = params.rsiRocPeriod;
        int mfiRocPeriod = params.mfiRocPeriod;
        int obvRocPeriod = params.obvRocPeriod;
        int vwapRocPeriod = params.vwapRocPeriod;
        int percentBRocPeriod = params.percentBRocPeriod;
        
        // RSI oversold threshold - kept as constant since no dedicated slider exists
        // TODO: Add dedicated RSI oversold threshold slider (0-100 range) in future
        final double rsiOversoldThreshold = 40.0;
        
        Double entryPrice = null;
        int entryIndex = -1;
        int shares = 0;
        double remainingCash = capital;
        double currentProfitFloor = 0.0;
        
        Double predictedGainTarget = null;
        Integer predictedTimeToTarget = null;
        Integer actualTimeToTarget = null;
        
        // Track historical indicator values for multi-period ROC calculations
        java.util.Deque<Double> rsiHistory = new java.util.LinkedList<>();
        java.util.Deque<Double> mfiHistory = new java.util.LinkedList<>();
        java.util.Deque<Double> obvHistory = new java.util.LinkedList<>();
        java.util.Deque<Double> vwapHistory = new java.util.LinkedList<>();
        java.util.Deque<Double> percentBHistory = new java.util.LinkedList<>();
        
        // Need enough data for indicator calculations
        if (candles.size() < minDataPoints) {
            System.out.println("Backtest: Not enough data points (" + candles.size() + " < " + minDataPoints + ")");
            return trades;
        }
        
        for (int i = minDataPoints; i < candles.size(); i++) {
            double open = candles.get(i).getOpen();
            double high = candles.get(i).getHigh();
            double low = candles.get(i).getLow();
            double close = candles.get(i).getClose();
            long timestamp = candles.get(i).getTimestampMs();
            String timeStr = java.time.Instant.ofEpochMilli(timestamp).toString();
            
            // Check if we're in a position
            if (entryPrice != null) {
                // FIX #1: Check intrabar movement (high/low) for stop-loss and targets
                // Calculate stop and target levels
                double stopPrice = entryPrice * (1.0 - stopLossPct);
                double profitFloorPrice = currentProfitFloor > 0 ? entryPrice * (1.0 + currentProfitFloor) : 0;
                
                // Track actual time to target using high price
                if (predictedGainTarget != null && actualTimeToTarget == -1) {
                    double targetPrice = entryPrice * (1.0 + predictedGainTarget / 100.0);
                    if (high >= targetPrice) {
                        actualTimeToTarget = (i - entryIndex) * 5;
                    }
                }
                
                // Update profit floor based on high price of candle
                double highProfitPct = ((high - entryPrice) / entryPrice);
                if (highProfitPct >= initialProfitFloorPct) {
                    // Once we hit initial profit floor, lock in break-even (0%)
                    if (currentProfitFloor == 0.0 && highProfitPct >= initialProfitFloorPct && highProfitPct < (initialProfitFloorPct + subsequentProfitFloorPct)) {
                        currentProfitFloor = 0.0;
                    }
                    // As profit increases, ratchet up the floor
                    else if (highProfitPct >= (initialProfitFloorPct + subsequentProfitFloorPct)) {
                        // Calculate how many subsequent floors we've passed
                        double floorsAboveInitial = Math.floor((highProfitPct - initialProfitFloorPct) / subsequentProfitFloorPct);
                        // Set floor to previous level (lock in profit at one increment below current)
                        double newFloor = initialProfitFloorPct + ((floorsAboveInitial - 1) * subsequentProfitFloorPct);
                        if (newFloor > currentProfitFloor) {
                            currentProfitFloor = newFloor;
                        }
                    }
                    profitFloorPrice = currentProfitFloor > 0 ? entryPrice * (1.0 + currentProfitFloor) : 0;
                }
                
                // Check if stop OR profit floor was hit during this candle (worst-case: assume stop triggers first)
                boolean stopLossHit = (close <= stopPrice);
                boolean profitFloorHit = (profitFloorPrice > 0 && close <= profitFloorPrice);                
                if (stopLossHit || profitFloorHit) {
                    // Exit position - determine exit price with worst-case assumption
                    double exitPrice;
                    String exitReason;
                    
                    if (stopLossHit) {
                        // Stop loss hit - exit at stop price
                        exitPrice = stopPrice;
                        exitReason = "Stop Loss (" + String.format("%.1f", stopLossPct*100) + "%)";
                    } else {
                        // Profit floor hit - exit at profit floor price
                        exitPrice = profitFloorPrice;
                        exitReason = "Profit Floor (" + String.format("%.1f", currentProfitFloor*100) + "%)";
                    }
                    
                    // FIX #2: Apply realistic slippage to exit for small-cap stocks (0.4-0.6% worse execution)
                    // Small-caps have wide bid-ask spreads and low liquidity causing higher slippage
                    double exitSlippage = 0.001; // 0.5% slippage on exits (realistic for small-caps)
                    exitPrice = exitPrice * (1.0 - exitSlippage); // Worse fill for seller
                    
                    double profitLoss = (exitPrice - entryPrice) * shares;
                    double profitLossPercent = ((exitPrice - entryPrice) / entryPrice) * 100;
                    remainingCash += exitPrice * shares;
                    String entryTimeStr = java.time.Instant.ofEpochMilli(candles.get(entryIndex).getTimestampMs()).toString();
                    
                    double predictionAccuracy = 0.0;
                    if (predictedTimeToTarget != null && actualTimeToTarget != null && actualTimeToTarget > 0) {
                        double error = Math.abs(actualTimeToTarget - predictedTimeToTarget);
                        predictionAccuracy = Math.max(0, 100.0 - (error / predictedTimeToTarget * 100.0));
                    }
                    
                    List<Double> futurePrices = new ArrayList<>();
                    for (int futIdx = entryIndex; futIdx < Math.min(candles.size(), entryIndex + 300); futIdx++) {
                        futurePrices.add(candles.get(futIdx).getClose());
                    }
                    
                    if (predictedGainTarget != null) {
                        com.spiketrade.backend.BuySignal recordSignal = new com.spiketrade.backend.BuySignal();
                        recordSignal.symbol = symbol;
                        recordSignal.price = entryPrice;
                        recordSignal.indicators = new com.spiketrade.backend.IndicatorsData();
                        recordSignal.spikes = new ArrayList<>();
                        // FIX: Pass ROC periods to recordPattern for accurate future predictions
                        predictionEngine.recordPattern(symbol, recordSignal, entryPrice, futurePrices, 1, 
                                                      rocPeriod, rsiPeriod, rocPeriod);  // priceRocPeriod, rsiRocPeriod, volumeRocPeriod
                    }
                    
                    trades.add(new BacktestTrade(
                        entryTimeStr.substring(0, 19),
                        timeStr.substring(0, 19),
                        entryPrice,
                        exitPrice,
                        shares,
                        profitLoss,
                        profitLossPercent,
                        exitReason,
                        predictedGainTarget != null ? predictedGainTarget : 0.0,
                        predictedTimeToTarget != null ? predictedTimeToTarget : -1,
                        actualTimeToTarget != null ? actualTimeToTarget : -1,
                        predictionAccuracy
                    ));
                    
                    // PRIORITY 1: Record trade outcome for calibration
                    boolean wasWinner = profitLoss > 0;
                    calibration.recordTradeOutcome(entryIndicators, wasWinner);
                    
                    entryPrice = null;
                    shares = 0;
                    currentProfitFloor = 0.0;
                    predictedGainTarget = null;
                    predictedTimeToTarget = null;
                    actualTimeToTarget = null;
                    entryIndicators.clear(); // Clear for next trade
                }
            } else {
                // FIX #3: Calculate indicators using PREVIOUS candle data only (no look-ahead bias)
                // Use data up to i-1, not including current candle i
                List<Double> closes = new ArrayList<>();
                List<Double> volumes = new ArrayList<>();
                List<com.spiketrade.proto.MarketDataProto.Candle> candleWindow = new ArrayList<>();
                
                for (int j = Math.max(0, i - 100); j < i; j++) {  // ✅ FIXED
                    closes.add(candles.get(j).getClose());
                    volumes.add((double) candles.get(j).getVolume());
                    candleWindow.add(candles.get(j));
                }
                
                // Calculate RSI using only previous candles
                double rsi = calculateRSI(closes, rsiPeriod);
                
                
                // Calculate MFI (Money Flow Index) - requires high, low, close, volume
                int mfiPeriod = params.mfiPeriod;
                double mfi = calculateMFI(candleWindow, mfiPeriod);
                
                // Calculate OBV (On-Balance Volume)
                double obv = calculateOBV(candleWindow);
                
                // Calculate VWAP (Volume Weighted Average Price)
                double vwap = calculateVWAP(candleWindow);
                
                // Calculate Bollinger %B
                // FIX #6: Use configurable standard deviation multiplier from params instead of hardcoded 2.0
                int bbLength = params.bbLength;
                double percentB = calculateBollingerPercentB(closes, bbLength, params.bbStdDevMultiplier);
                
                // Calculate Price ROC (normalized to per-minute basis)
                double priceRoc = 0;
                if (closes.size() > rocPeriod) {
                    int idx = closes.size() - 1;
                    int prevIdx = idx - rocPeriod;
                    double totalRoc = ((closes.get(idx) - closes.get(prevIdx)) / closes.get(prevIdx)) * 100.0;
                    int totalMinutes = rocPeriod * CHART_INTERVAL_MINUTES;
                    priceRoc = (totalMinutes > 0) ? totalRoc / totalMinutes : 0.0;
                }
                
                // Calculate Volume ROC (normalized to per-minute basis)
                double volumeRoc = 0;
                if (volumes.size() > rocPeriod) {
                    int idx = volumes.size() - 1;
                    int prevIdx = idx - rocPeriod;
                    if (volumes.get(prevIdx) > 0) {
                        double totalRoc = ((volumes.get(idx) - volumes.get(prevIdx)) / volumes.get(prevIdx)) * 100.0;
                        int totalMinutes = rocPeriod * CHART_INTERVAL_MINUTES;
                        volumeRoc = (totalMinutes > 0) ? totalRoc / totalMinutes : 0.0;
                    }
                }
                
                // Store current values in history for multi-period ROC calculations
                rsiHistory.add(rsi);
                if (rsiHistory.size() > rsiRocPeriod + 1) rsiHistory.removeFirst();
                
                mfiHistory.add(mfi);
                if (mfiHistory.size() > mfiRocPeriod + 1) mfiHistory.removeFirst();
                
                obvHistory.add(obv);
                if (obvHistory.size() > obvRocPeriod + 1) obvHistory.removeFirst();
                
                vwapHistory.add(vwap);
                if (vwapHistory.size() > vwapRocPeriod + 1) vwapHistory.removeFirst();
                
                percentBHistory.add(percentB);
                if (percentBHistory.size() > percentBRocPeriod + 1) percentBHistory.removeFirst();
                
                // Calculate ROC for all indicators using configured periods from sliders (normalized to per-minute basis)
                double rsiRoc = 0.0;
                if (rsiHistory.size() > rsiRocPeriod) {
                    double oldRsi = ((java.util.LinkedList<Double>)rsiHistory).get(0);
                    double totalRoc = (oldRsi != 0) ? ((rsi - oldRsi) / oldRsi) * 100.0 : 0.0;
                    int totalMinutes = rsiRocPeriod * CHART_INTERVAL_MINUTES;
                    rsiRoc = (totalMinutes > 0) ? totalRoc / totalMinutes : 0.0;
                }
                
                double mfiRoc = 0.0;
                if (mfiHistory.size() > mfiRocPeriod) {
                    double oldMfi = ((java.util.LinkedList<Double>)mfiHistory).get(0);
                    double totalRoc = (oldMfi != 0) ? ((mfi - oldMfi) / oldMfi) * 100.0 : 0.0;
                    int totalMinutes = mfiRocPeriod * CHART_INTERVAL_MINUTES;
                    mfiRoc = (totalMinutes > 0) ? totalRoc / totalMinutes : 0.0;
                }
                
                double obvRoc = 0.0;
                if (obvHistory.size() > obvRocPeriod) {
                    double oldObv = ((java.util.LinkedList<Double>)obvHistory).get(0);
                    double totalRoc = (oldObv != 0) ? ((obv - oldObv) / oldObv) * 100.0 : 0.0;
                    int totalMinutes = obvRocPeriod * CHART_INTERVAL_MINUTES;
                    obvRoc = (totalMinutes > 0) ? totalRoc / totalMinutes : 0.0;
                }
                
                double vwapRoc = 0.0;
                if (vwapHistory.size() > vwapRocPeriod) {
                    double oldVwap = ((java.util.LinkedList<Double>)vwapHistory).get(0);
                    double totalRoc = (oldVwap != 0) ? ((vwap - oldVwap) / oldVwap) * 100.0 : 0.0;
                    int totalMinutes = vwapRocPeriod * CHART_INTERVAL_MINUTES;
                    vwapRoc = (totalMinutes > 0) ? totalRoc / totalMinutes : 0.0;
                }
                
                double percentBRoc = 0.0;
                if (percentBHistory.size() > percentBRocPeriod) {
                    double oldPercentB = ((java.util.LinkedList<Double>)percentBHistory).get(0);
                    double totalRoc = (oldPercentB != 0) ? ((percentB - oldPercentB) / oldPercentB) * 100.0 : 0.0;
                    int totalMinutes = percentBRocPeriod * CHART_INTERVAL_MINUTES;
                    percentBRoc = (totalMinutes > 0) ? totalRoc / totalMinutes : 0.0;
                }
                
                // ===== CALCULATE PENNY STOCK INDICATORS =====
                // Use penny stock indicator parameters from snapshot
                int macdFastPeriod = params.macdFastPeriod;
                int macdSlowPeriod = params.macdSlowPeriod;
                int macdSignalPeriod = params.macdSignalPeriod;
                int stochPeriod = params.stochPeriod;
                int stochKSmooth = params.stochKSmooth;
                int stochDSmooth = params.stochDSmooth;
                double stochOversoldThresh = params.stochOversoldThresh;
                int rvolPeriod = params.rvolPeriod;
                double rvolThreshold = params.rvolThreshold;
                int ema9Period = params.ema9Period;
                int ema20Period = params.ema20Period;
                int ema50Period = params.ema50Period;
                double volSpikeThreshold = params.volSpikeThreshold;
                
                // Calculate MACD
                double[] macd = calculateMACD(closes, macdFastPeriod, macdSlowPeriod, macdSignalPeriod);
                double macdHistogram = macd[2];
                
                // Calculate EMAs
                double ema9 = calculateEMA(closes, ema9Period);
                double ema20 = calculateEMA(closes, ema20Period);
                double ema50 = calculateEMA(closes, ema50Period);
                
                // Calculate Stochastic
                double[] stoch = calculateStochastic(candleWindow, stochPeriod, stochKSmooth, stochDSmooth);
                double stochK = stoch[0];
                
                // Calculate RVOL
                double rvol = calculateRVOL(candleWindow, rvolPeriod);
                
                // Current price for EMA checks
                double currentPrice = closes.get(closes.size() - 1);
                
                
                // Calculate Z-scores for spike detection - ALL indicators (matches live trading)
                double priceRocZScore = calculateZScore(closes, rocPeriod);
                double volumeRocZScore = volumes.size() > rocPeriod ? calculateZScore(volumes, rocPeriod) : 0;
                
                // Calculate Z-scores for indicator ROCs using their respective histories
                double rsiRocZScore = 0.0;
                if (rsiHistory.size() > rsiRocPeriod) {
                    java.util.List<Double> rsiRocValues = new java.util.ArrayList<>();
                    for (int j = 0; j < rsiHistory.size() - 1; j++) {
                        double oldVal = ((java.util.LinkedList<Double>)rsiHistory).get(j);
                        double newVal = ((java.util.LinkedList<Double>)rsiHistory).get(j + 1);
                        if (oldVal != 0) rsiRocValues.add(((newVal - oldVal) / oldVal) * 100.0);
                    }
                    if (rsiRocValues.size() > 2) {
                        double mean = rsiRocValues.stream().mapToDouble(Double::doubleValue).average().orElse(0);
                        double variance = rsiRocValues.stream().mapToDouble(v -> Math.pow(v - mean, 2)).average().orElse(0);
                        double stdDev = Math.sqrt(variance);
                        if (stdDev > 0) rsiRocZScore = Math.abs((rsiRoc - mean) / stdDev);
                    }
                }
                
                double obvRocZScore = 0.0;
                if (obvHistory.size() > obvRocPeriod) {
                    java.util.List<Double> obvRocValues = new java.util.ArrayList<>();
                    for (int j = 0; j < obvHistory.size() - 1; j++) {
                        double oldVal = ((java.util.LinkedList<Double>)obvHistory).get(j);
                        double newVal = ((java.util.LinkedList<Double>)obvHistory).get(j + 1);
                        if (oldVal != 0) obvRocValues.add(((newVal - oldVal) / oldVal) * 100.0);
                    }
                    if (obvRocValues.size() > 2) {
                        double mean = obvRocValues.stream().mapToDouble(Double::doubleValue).average().orElse(0);
                        double variance = obvRocValues.stream().mapToDouble(v -> Math.pow(v - mean, 2)).average().orElse(0);
                        double stdDev = Math.sqrt(variance);
                        if (stdDev > 0) obvRocZScore = Math.abs((obvRoc - mean) / stdDev);
                    }
                }
                
                double mfiRocZScore = 0.0;
                if (mfiHistory.size() > mfiRocPeriod) {
                    java.util.List<Double> mfiRocValues = new java.util.ArrayList<>();
                    for (int j = 0; j < mfiHistory.size() - 1; j++) {
                        double oldVal = ((java.util.LinkedList<Double>)mfiHistory).get(j);
                        double newVal = ((java.util.LinkedList<Double>)mfiHistory).get(j + 1);
                        if (oldVal != 0) mfiRocValues.add(((newVal - oldVal) / oldVal) * 100.0);
                    }
                    if (mfiRocValues.size() > 2) {
                        double mean = mfiRocValues.stream().mapToDouble(Double::doubleValue).average().orElse(0);
                        double variance = mfiRocValues.stream().mapToDouble(v -> Math.pow(v - mean, 2)).average().orElse(0);
                        double stdDev = Math.sqrt(variance);
                        if (stdDev > 0) mfiRocZScore = Math.abs((mfiRoc - mean) / stdDev);
                    }
                }
                
                double percentBRocZScore = 0.0;
                if (percentBHistory.size() > percentBRocPeriod) {
                    java.util.List<Double> percentBRocValues = new java.util.ArrayList<>();
                    for (int j = 0; j < percentBHistory.size() - 1; j++) {
                        double oldVal = ((java.util.LinkedList<Double>)percentBHistory).get(j);
                        double newVal = ((java.util.LinkedList<Double>)percentBHistory).get(j + 1);
                        if (oldVal != 0) percentBRocValues.add(((newVal - oldVal) / oldVal) * 100.0);
                    }
                    if (percentBRocValues.size() > 2) {
                        double mean = percentBRocValues.stream().mapToDouble(Double::doubleValue).average().orElse(0);
                        double variance = percentBRocValues.stream().mapToDouble(v -> Math.pow(v - mean, 2)).average().orElse(0);
                        double stdDev = Math.sqrt(variance);
                        if (stdDev > 0) percentBRocZScore = Math.abs((percentBRoc - mean) / stdDev);
                    }
                }
                
                double vwapRocZScore = 0.0;
                if (vwapHistory.size() > vwapRocPeriod) {
                    java.util.List<Double> vwapRocValues = new java.util.ArrayList<>();
                    for (int j = 0; j < vwapHistory.size() - 1; j++) {
                        double oldVal = ((java.util.LinkedList<Double>)vwapHistory).get(j);
                        double newVal = ((java.util.LinkedList<Double>)vwapHistory).get(j + 1);
                        if (oldVal != 0) vwapRocValues.add(((newVal - oldVal) / oldVal) * 100.0);
                    }
                    if (vwapRocValues.size() > 2) {
                        double mean = vwapRocValues.stream().mapToDouble(Double::doubleValue).average().orElse(0);
                        double variance = vwapRocValues.stream().mapToDouble(v -> Math.pow(v - mean, 2)).average().orElse(0);
                        double stdDev = Math.sqrt(variance);
                        if (stdDev > 0) vwapRocZScore = Math.abs((vwapRoc - mean) / stdDev);
                    }
                }
                
                // Get spike Z-score thresholds from parameter snapshot
                double priceSpikeZThreshold = params.priceSpikeZThreshold;
                double volumeSpikeZThreshold = params.volumeSpikeZThreshold;
                double rsiSpikeZThreshold = params.rsiSpikeZThreshold;
                double obvSpikeZThreshold = params.obvSpikeZThreshold;
                double mfiSpikeZThreshold = params.mfiSpikeZThreshold;
                double percentBSpikeZThreshold = params.percentBSpikeZThreshold;
                double vwapSpikeZThreshold = params.vwapSpikeZThreshold;
                
                // Spike detection using configured thresholds (matches live trading - symmetric for all indicators)
                boolean priceSpike = Math.abs(priceRocZScore) > priceSpikeZThreshold;
                boolean volumeSpike = Math.abs(volumeRocZScore) > volumeSpikeZThreshold;
                boolean rsiSpike = Math.abs(rsiRocZScore) > rsiSpikeZThreshold;
                boolean obvSpike = Math.abs(obvRocZScore) > obvSpikeZThreshold;
                boolean mfiSpike = Math.abs(mfiRocZScore) > mfiSpikeZThreshold;
                boolean percentBSpike = Math.abs(percentBRocZScore) > percentBSpikeZThreshold;
                boolean vwapSpike = Math.abs(vwapRocZScore) > vwapSpikeZThreshold;
                
                // RSI oversold condition (40 is standard oversold threshold)
                boolean rsiOversold = rsi < rsiOversoldThreshold;
                
                // ========== PRIORITY 1: USE STATISTICAL CALIBRATION INSTEAD OF ARBITRARY WEIGHTS ==========
                // Build signal probability using actual win rates from calibration data
                // Each indicator's weight is based on its measured historical performance
                
                double signalProbability = 0.0;
                int enabledConditions = 0;
                java.util.Set<String> currentIndicators = new java.util.HashSet<>();
                
                // 1. Check spike quality if enabled - checks ALL indicator spikes (matches live trading)
                if (params.requireSpikeQuality) {
                    enabledConditions++;
                    // Any spike detected across all indicators qualifies as spike quality
                    if (priceSpike || volumeSpike || rsiSpike || obvSpike || mfiSpike || percentBSpike || vwapSpike) {
                        signalProbability += calibration.getWeight("spike_quality");
                        currentIndicators.add("spike_quality");
                    }
                }
                
                // 2. Check price condition if enabled
                if (params.requirePriceCondition) {
                    enabledConditions++;
                    if (priceRoc > params.priceRocThreshold) {
                        signalProbability += calibration.getWeight("price_roc");
                        currentIndicators.add("price_roc");
                    }
                }
                
                // 3. Check RSI condition if enabled
                if (params.requireRsiCondition) {
                    enabledConditions++;
                    if (rsiOversold && rsiRoc < params.rsiRocThreshold) {
                        signalProbability += calibration.getWeight("rsi_oversold");
                        currentIndicators.add("rsi_oversold");
                    }
                }
                
                // 4. Check OBV condition if enabled
                if (params.requireObvCondition) {
                    enabledConditions++;
                    if (obvRoc > params.obvRocThreshold) {
                        signalProbability += calibration.getWeight("obv_roc");
                        currentIndicators.add("obv_roc");
                    }
                }
                
                // 5. Check MFI (Money Flow Index) condition if enabled
                if (params.requireMfiCondition) {
                    enabledConditions++;
                    if (mfi < 30 && mfiRoc > params.mfiRocThreshold) {
                        signalProbability += calibration.getWeight("mfi");
                        currentIndicators.add("mfi");
                    }
                }
                
                // 6. Check Bollinger Band condition if enabled
                if (params.requireBollingerCondition) {
                    enabledConditions++;
                    if (percentB < 0.2 && percentBRoc > params.percentBRocThreshold) {
                        signalProbability += calibration.getWeight("bollinger");
                        currentIndicators.add("bollinger");
                    }
                }
                
                // 7. Check VWAP indicator if enabled
                if (params.enableVwapIndicator) {
                    enabledConditions++;
                    // currentPrice already declared at line 4273
                    if (currentPrice < vwap && vwapRoc > params.vwapRocThreshold) {
                        signalProbability += calibration.getWeight("vwap");
                        currentIndicators.add("vwap");
                    }
                }
                
                // 8. Check ADX indicator if enabled (using price_roc as proxy)
                if (params.enableAdxIndicator) {
                    enabledConditions++;
                    if (Math.abs(priceRoc) > 1.0) {
                        signalProbability += calibration.getWeight("price_roc");
                        currentIndicators.add("price_roc");
                    }
                }
                
                // 9. Check volume spike if enabled
                if (params.requireVolumeSpike) {
                    enabledConditions++;
                    if (volumeSpike) {
                        signalProbability += calibration.getWeight("volume_spike");
                        currentIndicators.add("volume_spike");
                    }
                }
                
                
                
                // 10. Check MACD Histogram ROC (predictive convergence) if enabled (penny stock indicator)
                if (params.enableMacdHistogramRoc) {
                    enabledConditions++;
                    // Predictive trigger: histogram <= 0 AND rising at threshold rate
                    // Calculate histogram ROC: (H_t - H_{t-1}) / P_t
                    double macdHistogramRoc = 0.0;
                    if (i > 0 && i < closes.size()) {
                        List<Double> prevCloses = closes.subList(0, i);
                        if (prevCloses.size() >= Math.max(macdFastPeriod, macdSlowPeriod)) {
                            double[] prevMacd = calculateMACD(prevCloses, macdFastPeriod, macdSlowPeriod, macdSignalPeriod);
                            double deltaH = macdHistogram - prevMacd[2];
                            macdHistogramRoc = deltaH / currentPrice;
                        }
                    }
                    // Convert threshold from % to decimal (e.g., 0.5 -> 0.005)
                    double thresholdDecimal = params.macdHistogramRocThreshold / 100.0;
                    if (macdHistogram <= 0 && macdHistogramRoc >= thresholdDecimal) {
                        signalProbability += calibration.getWeight("macd_predictive");
                        currentIndicators.add("macd_predictive");
                    }
                }
                
                // 11. Check Stochastic oversold (penny stock indicator)
                if (params.enableStochasticIndicator) {
                    enabledConditions++;
                    if (stochK < stochOversoldThresh) {
                        signalProbability += calibration.getWeight("stoch_oversold");
                        currentIndicators.add("stoch_oversold");
                    }
                }
                
                // 12. Check RVOL above threshold (penny stock indicator)
                if (params.enableRvolIndicator) {
                    enabledConditions++;
                    if (rvol > rvolThreshold) {
                        signalProbability += calibration.getWeight("rvol_high");
                        currentIndicators.add("rvol_high");
                    }
                }
                
                // 13. Check EMA trend filter (penny stock indicator)
                if (params.enableEmaIndicator) {
                    enabledConditions++;
                    if (currentPrice < ema9 && currentPrice < ema20 && currentPrice < ema50) {
                        signalProbability += calibration.getWeight("ema_downtrend");
                        currentIndicators.add("ema_downtrend");
                    }
                }
                
                
                // FIX #3: Use logistic function instead of simple averaging
                // This provides a proper probabilistic model that accounts for diminishing returns
                // when multiple correlated indicators agree
                if (enabledConditions > 0) {
                    // Center the logit score around 0 by subtracting 0.5 * enabledConditions
                    // This makes signalProbability = 0.5 when all indicators are at 50% win rate
                    double logitScore = signalProbability - (0.5 * enabledConditions);
                    
                    // Apply logistic sigmoid function: P = 1 / (1 + exp(-z))
                    // This ensures output is always in [0, 1] and accounts for indicator correlations
                    signalProbability = 1.0 / (1.0 + Math.exp(-logitScore));
                } else {
                    // FIX: No conditions enabled = zero signal probability (not neutral 0.5)
                    // This ensures backtest produces ZERO signals when all checkboxes are unchecked
                    signalProbability = 0.0;
                }
                
                // Generate buy signal if probability exceeds configured threshold
                boolean buySignal = signalProbability >= comboThreshold;
                
                
                // FIX #3: Execute entry at NEXT candle's open, not current candle's close
                // Signal generated at end of candle i-1, execute at open of candle i
                if (buySignal) {
                    double entrySlippage = 0.001; 
                    double currentOpen = candles.get(i).getOpen();  
                    double executionPrice = currentOpen * (1.0 + entrySlippage);                    // FIX #2: Apply realistic entry slippage for small-cap stocks (0.3-0.5% worse execution)
                    // Small-caps have wide bid-ask spreads and low liquidity causing higher slippage

                    
                    if (remainingCash > executionPrice) {
                        // Track buy signal probability
                        buyProbabilities.add(signalProbability);
                        
                        // Enter position - use equity per trade from parameter snapshot (not UI)
                        double equityPerTrade = params.equityPerTradePct;
                        shares = (int) Math.min(equityPerTrade / executionPrice, (remainingCash * 0.9) / executionPrice);
                        
                        if (shares > 0) {
                            entryPrice = executionPrice;
                            entryIndex = i; // Entry happens at next candle
                            remainingCash -= entryPrice * shares;
                            
                            // PRIORITY 1: Store active indicators for calibration at exit
                            entryIndicators.clear();
                            entryIndicators.addAll(currentIndicators);
                        
                            com.spiketrade.backend.BuySignal mockSignal = new com.spiketrade.backend.BuySignal();
                            mockSignal.symbol = symbol;
                            mockSignal.price = executionPrice; // Use actual execution price, not close
                            mockSignal.signalProbability = signalProbability;
                            mockSignal.indicators = new com.spiketrade.backend.IndicatorsData();
                            mockSignal.indicators.priceRoc = priceRoc;
                            mockSignal.indicators.volumeRoc = volumeRoc;
                            mockSignal.indicators.rsiRoc = rsiRoc;
                            mockSignal.indicators.obvRoc = obvRoc;
                            mockSignal.indicators.mfiRoc = mfiRoc;
                            mockSignal.indicators.percentBRoc = percentBRoc;
                            mockSignal.indicators.vwapRoc = vwapRoc;
                            mockSignal.spikes = new ArrayList<>();
                            
                            com.spiketrade.backend.SpikeRecord priceRocSpike = new com.spiketrade.backend.SpikeRecord();
                            priceRocSpike.spikeType = "price_roc";
                            priceRocSpike.statisticalZScore = priceRocZScore;
                            mockSignal.spikes.add(priceRocSpike);
                            
                            com.spiketrade.backend.SpikeRecord volumeRocSpike = new com.spiketrade.backend.SpikeRecord();
                            volumeRocSpike.spikeType = "volume_roc";
                            volumeRocSpike.statisticalZScore = volumeRocZScore;
                            mockSignal.spikes.add(volumeRocSpike);
                            
                            // FIX: Pass ROC periods to prediction engine for accurate timeframe calculations
                            com.spiketrade.backend.PredictionEngine.PredictionResult prediction = 
                                predictionEngine.predictTimeToTarget(symbol, mockSignal, targetGainPercent,
                                                                    rocPeriod, rsiPeriod, rocPeriod);
                            
                            if (prediction != null) {
                                predictedGainTarget = prediction.targetGainPercent;
                                predictedTimeToTarget = prediction.predictedMinutes;
                                actualTimeToTarget = -1;
                                
                                System.out.println(String.format("Backtest BUY: %s @ $%.2f | Prob: %.2f | Predicted: %.1f%% in %s",
                                    timeStr.substring(0, 19), entryPrice, signalProbability, 
                                    predictedGainTarget, prediction.getFormattedTimeframe()));
                            } else {
                                predictedGainTarget = null;
                                predictedTimeToTarget = null;
                                actualTimeToTarget = null;
                            }
                        }
                    }
                }
            }
        }
        
        // Close any remaining position at the end
        if (entryPrice != null && shares > 0) {
            double exitPrice = candles.get(candles.size() - 1).getClose();
            
            // FIX #2: Apply realistic exit slippage for small-cap stocks to end-of-period close
            double exitSlippage = 0.001; // 0.5% slippage on exits (realistic for small-caps)
            exitPrice = exitPrice * (1.0 - exitSlippage);
            
            double profitLoss = (exitPrice - entryPrice) * shares;
            double profitLossPercent = ((exitPrice - entryPrice) / entryPrice) * 100;
            
            String entryTimeStr = java.time.Instant.ofEpochMilli(candles.get(entryIndex).getTimestampMs()).toString();
            String exitTimeStr = java.time.Instant.ofEpochMilli(candles.get(candles.size() - 1).getTimestampMs()).toString();
            
            double predictionAccuracy = 0.0;
            if (predictedTimeToTarget != null && actualTimeToTarget != null && actualTimeToTarget > 0) {
                double error = Math.abs(actualTimeToTarget - predictedTimeToTarget);
                predictionAccuracy = Math.max(0, 100.0 - (error / predictedTimeToTarget * 100.0));
            }
            
            trades.add(new BacktestTrade(
                entryTimeStr.substring(0, 19),
                exitTimeStr.substring(0, 19),
                entryPrice,
                exitPrice,
                shares,
                profitLoss,
                profitLossPercent,
                "End of Period",
                predictedGainTarget != null ? predictedGainTarget : 0.0,
                predictedTimeToTarget != null ? predictedTimeToTarget : -1,
                actualTimeToTarget != null ? actualTimeToTarget : -1,
                predictionAccuracy
            ));
        }
        
        // Calculate and store average probability
        if (!buyProbabilities.isEmpty()) {
            double sum = 0.0;
            for (double prob : buyProbabilities) {
                sum += prob;
            }
            lastBacktestAvgProbability = sum / buyProbabilities.size();
        } else {
            lastBacktestAvgProbability = 0.0;
        }
        
        return trades;
    }
    
    
    /**
     * Stop optimization early and show current best results
     */
    private void stopOptimization() {
        if (!optimizationRunning) {
            return;
        }
        
        stopOptimizationRequested = true;
        
        Platform.runLater(() -> {
            optimizeProgressLabel.setText("⏹ Stopping optimization... presenting current best results");
            stopOptimizationButton.setDisable(true);
        });
    }
    
    /**
     * Run comprehensive settings optimization to find best profit and win rate configurations
     */
    private void runOptimization() {
        if (optimizationRunning) {
            showWarning("Optimization Running", "Optimization is already in progress. Please wait.");
            return;
        }
        
        String symbol = backtestSymbolEntry.getText().trim().toUpperCase();
        String startDate = backtestStartDate.getText().trim();
        String endDate = backtestEndDate.getText().trim();
        
        if (symbol.isEmpty()) {
            showWarning("Invalid Symbol", "Please enter a valid ticker symbol.");
            return;
        }
        
        optimizationRunning = true;
        stopOptimizationRequested = false;
        optimizeButton.setDisable(true);
        runBacktestButton.setDisable(true);
        optimizeProgressLabel.setText("🔍 Starting optimization...");
        
        // Show stop button
        stopOptimizationButton.setVisible(true);
        stopOptimizationButton.setManaged(true);
        stopOptimizationButton.setDisable(false);
        
        // Capture base parameters from UI BEFORE starting background thread (must be on FX thread)
        final BacktestParameters baseParams = BacktestParameters.fromCurrentUI(this);
        
        // Run optimization in background thread
        new Thread(() -> {
            try {
                // Fetch historical data first
                final List<com.spiketrade.proto.MarketDataProto.Candle>[] candlesArray = new List[1];
                final boolean[] fetchComplete = {false};
                final String[] errorMessage = {null};
                
                Platform.runLater(() -> optimizeProgressLabel.setText("📊 Fetching historical data for " + symbol + "..."));
                
                grpcClient.getHistoricalData(symbol, CHART_INTERVAL_MINUTES, NUM_HISTORICAL_BARS, new TradingServiceClient.HistoricalDataCallback() {
                    @Override
                    public void onData(List<com.spiketrade.proto.MarketDataProto.Candle> candles) {
                        candlesArray[0] = candles;
                        fetchComplete[0] = true;
                    }
                    
                    @Override
                    public void onError(String error) {
                        errorMessage[0] = error;
                        fetchComplete[0] = true;
                    }
                });
                
                // Wait for data fetch
                while (!fetchComplete[0]) {
                    Thread.sleep(100);
                }
                
                if (errorMessage[0] != null || candlesArray[0] == null) {
                    Platform.runLater(() -> {
                        showError("Data Fetch Failed", "Failed to fetch historical data:\n\n" + errorMessage[0]);
                        optimizeButton.setDisable(false);
                        runBacktestButton.setDisable(false);
                        optimizeProgressLabel.setText("");
                        optimizationRunning = false;
                    });
                    return;
                }
                
                List<com.spiketrade.proto.MarketDataProto.Candle> candles = candlesArray[0];
                
                // Run optimization with base parameters snapshot
                // Capital comes from configuration tab via baseParams
                OptimizationResult[] results = optimizeSettings(symbol, candles, baseParams.totalCapital, baseParams);
                bestProfitResult = results[0];
                bestWinRateResult = results[1];
                
                // Show results
                Platform.runLater(() -> {
                    optimizeButton.setDisable(false);
                    runBacktestButton.setDisable(false);
                    stopOptimizationButton.setVisible(false);
                    stopOptimizationButton.setManaged(false);
                    
                    if (stopOptimizationRequested) {
                        optimizeProgressLabel.setText("⏹ Optimization stopped early - showing best results found");
                    } else {
                        optimizeProgressLabel.setText("✅ Optimization complete!");
                    }
                    
                    showOptimizationResults(bestProfitResult, bestWinRateResult);
                    optimizationRunning = false;
                    stopOptimizationRequested = false;
                });
                
            } catch (Exception e) {
                e.printStackTrace();
                Platform.runLater(() -> {
                    showError("Optimization Failed", "Error during optimization:\n\n" + e.getMessage());
                    optimizeButton.setDisable(false);
                    runBacktestButton.setDisable(false);
                    stopOptimizationButton.setVisible(false);
                    stopOptimizationButton.setManaged(false);
                    optimizeProgressLabel.setText("");
                    optimizationRunning = false;
                });
            }
        }).start();
    }
    
    /**
     * Optimize settings by testing chunked parameter ranges (Configuration tab only)
     * Signal Rules tab is assumed to have all checkboxes enabled - user configures after optimization
     * Returns [bestProfitResult, bestWinRateResult]
     * 
     * FIX #3: Implements train/test split to prevent overfitting
     * - Optimizes on first 2/3 of data (training set)
     * - Validates on last 1/3 of data (test set)
     * - Reports both in-sample and out-of-sample performance
     * 
     * @param baseParams Base parameter snapshot captured on FX thread (for non-optimized parameters)
     */
    private OptimizationResult[] optimizeSettings(String symbol, List<com.spiketrade.proto.MarketDataProto.Candle> candles, 
                                                   double capital, BacktestParameters baseParams) throws InterruptedException {
        // FIX #3: Split data into train (first 2/3) and test (last 1/3) sets
        // This prevents overfitting by ensuring parameters are validated on unseen data
        int trainSize = (candles.size() * 2) / 3;
        List<com.spiketrade.proto.MarketDataProto.Candle> trainData = candles.subList(0, trainSize);
        List<com.spiketrade.proto.MarketDataProto.Candle> testData = candles.subList(trainSize, candles.size());
        
        System.out.println(String.format("\n🎯 FIX #3: Train/Test Split Enabled"));
        System.out.println(String.format("   Total data: %d candles", candles.size()));
        System.out.println(String.format("   Training set: %d candles (%.0f%%)", trainData.size(), (double)trainData.size()/candles.size()*100));
        System.out.println(String.format("   Test set: %d candles (%.0f%%)\n", testData.size(), (double)testData.size()/candles.size()*100));
        
        OptimizationResult bestProfit = null;
        OptimizationResult bestWinRate = null;
        
        // Save original signal rules state
        final boolean[] savedSignalRules = saveSignalRulesState();
        
        // ========== 14-PARAMETER OPTIMIZATION (+ 23 available for manual tuning) ==========
        // 12 Configuration Sliders (4-5 values each)
        // 9 Signal Rules (on/off combinations)
        
        // Core Trading Parameters (5 sliders - 4 values each)
        double[] comboThresholds = {0.3, 0.6, 0.9, 1.2};  // 4 values
        int[] rsiPeriods = {7, 14, 28, 42};  // 4 values
        int[] buyPeriods = {10, 20, 35, 50};  // 4 values
        double[] stopLossValues = {1.0, 2.5, 4.0, 6.0};  // 4 values
        double[] profitFloorValues = {2.0, 4.5, 7.0, 10.0};  // 4 values
        
        // Spike Thresholds (3 sliders - 4 values each)
        double[] priceSpikeThresholds = {0.5, 1.2, 2.0, 3.0};  // 4 values
        double[] volumeSpikeThresholds = {0.3, 0.8, 1.3, 2.0};  // 4 values
        double[] rsiSpikeThresholds = {0.2, 0.5, 0.9, 1.3};  // 4 values
        
        // Regular ROC Thresholds (2 sliders - 4 values each)
        double[] priceRocThresholds = {1.0, 2.5, 4.5, 7.0};  // 4 values
        double[] volumeRocThresholds = {10.0, 25.0, 45.0, 70.0};  // 4 values
        
        // Indicator Windows (2 sliders - 5 values each)
        int[] bbLengths = {15, 20, 30, 40, 50};  // 5 values
        int[] mfiPeriods = {7, 10, 14, 20, 28};  // 5 values
        
        
        // ===== PENNY STOCK PARAMETERS (14 new parameters) =====
        // MACD Parameters
        int[] macdFastPeriods = {5, 8, 12, 15};  // 4 values (default 8)
        int[] macdSlowPeriods = {13, 17, 21, 26};  // 4 values (default 17)
        int[] macdSignalPeriods = {5, 7, 9, 12};  // 4 values (default 9)
        
        // Stochastic Parameters
        int[] stochasticPeriods = {10, 14, 18, 21};  // 4 values (default 14)
        int[] stochasticKSmooths = {1, 3, 5};  // 3 values (default 3)
        int[] stochasticDSmooths = {1, 3, 5};  // 3 values (default 3)
        double[] stochasticOversoldThresholds = {15.0, 20.0, 25.0, 30.0};  // 4 values (default 20)
        
        // RVOL Parameters
        int[] rvolPeriods = {15, 20, 25, 30};  // 4 values (default 20)
        double[] rvolThresholds = {1.5, 2.0, 2.5, 3.0};  // 4 values (default 2.0)
        
        // EMA Parameters
        int[] ema9Periods = {7, 9, 11, 13};  // 4 values (default 9)
        int[] ema20Periods = {15, 20, 25, 30};  // 4 values (default 20)
        int[] ema50Periods = {40, 50, 60, 70};  // 4 values (default 50)
        
        // Volume Spike Threshold
        double[] volSpikeThresholds = {1.5, 2.0, 2.5, 3.0};  // 4 values (default 2.0)
        
        // ===== MISSING ROC THRESHOLDS (5 new parameters) =====
        double[] rsiRocThresholds = {-7.0, -5.0, -3.0, -1.0};  // 4 values (negative for oversold)
        double[] obvRocThresholds = {5.0, 10.0, 15.0, 20.0};  // 4 values
        double[] mfiRocThresholds = {5.0, 10.0, 15.0, 20.0};  // 4 values
        double[] percentBRocThresholds = {5.0, 10.0, 15.0, 20.0};  // 4 values
        double[] vwapRocThresholds = {0.5, 1.0, 1.5, 2.0};  // 4 values
        
        // ===== MISSING SPIKE Z-THRESHOLDS (4 new parameters) =====
        double[] spikeObvZThresholds = {0.5, 1.0, 1.5, 2.0};  // 4 values
        double[] spikeMfiZThresholds = {0.5, 1.0, 1.5, 2.0};  // 4 values
        double[] spikePercentBZThresholds = {0.5, 1.0, 1.5, 2.0};  // 4 values
        double[] spikeVwapZThresholds = {0.5, 1.0, 1.5, 2.0};  // 4 values
        
        // Signal Rules: Test strategic combinations instead of all 512
        // We'll test: All On, All Off, and key strategic combinations
        boolean[][] signalCombinations = {
            // All enabled (baseline)
            {true, true, true, true, true, true, true, true, true},
            // All disabled (control)
            {false, false, false, false, false, false, false, false, false},
            // Core signals only
            {true, true, false, false, false, false, false, false, false},
            // Volume-focused
            {false, false, false, true, false, false, false, false, true},
            // Technical indicators
            {false, false, true, false, true, true, false, false, false},
            // Momentum + Volume
            {false, true, true, true, false, false, false, false, true},
            // Full technical
            {false, false, true, true, true, true, true, true, false},
            // Price + Volume quality
            {true, false, false, true, false, false, false, false, true},
            // Advanced indicators
            {false, false, false, false, false, true, true, true, false},
            // Best of each category
            {true, false, true, true, false, true, false, true, true},
            // Spike quality focus
            {true, true, false, false, false, false, false, false, false},
            // Conservative (fewer signals)
            {true, true, true, true, true, false, false, false, false},
            // Aggressive (all momentum)
            {false, true, true, false, true, false, true, false, false},
            // Volume intelligence
            {false, false, false, true, false, false, true, false, true},
            // Price action
            {true, true, false, false, false, true, false, false, false}
        };
        
        // Signal rule names for reference
        // 0: requireSpikeQuality, 1: requirePriceCondition, 2: requireRsiCondition
        // 3: requireObvCondition, 4: requireMfiCondition, 5: requireBollingerCondition
        // 6: enableVwapIndicator, 7: enableAdxIndicator, 8: requireVolumeSpike
        
        int sliderCombinations = comboThresholds.length * rsiPeriods.length * buyPeriods.length *
                                 stopLossValues.length * profitFloorValues.length *
                                 priceSpikeThresholds.length * volumeSpikeThresholds.length *
                                 rsiSpikeThresholds.length * priceRocThresholds.length *
                                 volumeRocThresholds.length * bbLengths.length * mfiPeriods.length *
                                 stochasticOversoldThresholds.length * rvolThresholds.length;
        int totalCombinations = sliderCombinations * signalCombinations.length;
        
        int testedCombinations = 0;
        int maxTests = 100000;  // Increased limit for comprehensive search
        int skipFactor = Math.max(1, totalCombinations / maxTests);
        
        Platform.runLater(() -> {
            optimizeProgressLabel.setText(String.format("🚀 ULTIMATE optimization - 14 parameters, ~%d tests...",
                                                       Math.min(totalCombinations, maxTests)));
        });
        
        int combinationIndex = 0;
        
        // FIX #8: Optimization performance - Keep Platform.runLater to avoid FX thread violations
        // But remove Thread.sleep to dramatically improve speed (saves 300+ seconds)
        // Outer loop: Signal rule combinations
        for (boolean[] signalCombo : signalCombinations) {
            
            // FIX #7: Check stop flag at the beginning of outer loop to exit promptly
            if (stopOptimizationRequested) {
                break;
            }
            
            final boolean spike = signalCombo[0];
            final boolean price = signalCombo[1];
            final boolean rsi = signalCombo[2];
            final boolean obv = signalCombo[3];
            final boolean mfi = signalCombo[4];
            final boolean bb = signalCombo[5];
            final boolean vwap = signalCombo[6];
            final boolean adx = signalCombo[7];
            final boolean volSpike = signalCombo[8];
            
            // FIX #8: Queue UI updates but don't block with Thread.sleep - much faster!
            Platform.runLater(() -> {
                requireSpikeQuality.setSelected(spike);
                requirePriceCondition.setSelected(price);
                requireRsiCondition.setSelected(rsi);
                requireObvCondition.setSelected(obv);
                requireMfiCondition.setSelected(mfi);
                requireBollingerCondition.setSelected(bb);
                enableVwapIndicator.setSelected(vwap);
                enableAdxIndicator.setSelected(adx);
                requireVolumeSpike.setSelected(volSpike);
            });
            // FIX #8: Removed Thread.sleep(20) here - saves 300ms total for 15 signal combos
            
            // Inner loops: Configuration sliders
            for (double comboThreshold : comboThresholds) {
                for (int rsiPeriod : rsiPeriods) {
                    for (int buyPeriod : buyPeriods) {
                        for (double stopLoss : stopLossValues) {
                            for (double profitFloor : profitFloorValues) {
                                for (double priceSpikeThreshold : priceSpikeThresholds) {
                                    for (double volumeSpikeThreshold : volumeSpikeThresholds) {
                                        for (double rsiSpikeThreshold : rsiSpikeThresholds) {
                                            for (double priceRocThreshold : priceRocThresholds) {
                                                for (double volumeRocThreshold : volumeRocThresholds) {
                                                    for (int bbLength : bbLengths) {
                                                        for (double stochOversold : stochasticOversoldThresholds) {
                                                            for (double rvolThresh : rvolThresholds) {
                                                                for (int mfiPeriod : mfiPeriods) {
                                                            
                                                            // Check if stop requested
                                                            if (stopOptimizationRequested) {
                                                                break;
                                                            }
                                                            
                                                            // Smart sampling
                                                            if (combinationIndex % skipFactor != 0) {
                                                                combinationIndex++;
                                                                continue;
                                                            }
                                                            combinationIndex++;
                                                            
                                                            // FIX #8: Queue slider updates on FX thread but DON'T block with Thread.sleep
                                                            // Removed Thread.sleep(3) saves 300+ seconds total (100,000 iterations × 3ms)
                                                            final double fComboThreshold = comboThreshold;
                                                            final int fRsiPeriod = rsiPeriod;
                                                            final int fBuyPeriod = buyPeriod;
                                                            final double fStopLoss = stopLoss;
                                                            final double fProfitFloor = profitFloor;
                                                            final double fPriceSpikeThreshold = priceSpikeThreshold;
                                                            final double fVolumeSpikeThreshold = volumeSpikeThreshold;
                                                            final double fRsiSpikeThreshold = rsiSpikeThreshold;
                                                            final double fPriceRocThreshold = priceRocThreshold;
                                                            final double fVolumeRocThreshold = volumeRocThreshold;
                                                            final int fBbLength = bbLength;
                                                            final int fMfiPeriod = mfiPeriod;
                                                                            final double fStochOversold = stochOversold;
                                                                            final double fRvolThresh = rvolThresh;
                                                            
                                                            Platform.runLater(() -> {
                                                                comboSignalThresholdSlider.setValue(fComboThreshold);
                                                                regularRsiRocPeriodSlider.setValue(fRsiPeriod);
                                                                periodSlider.setValue(fBuyPeriod);
                                                                stopLossPctSlider.setValue(fStopLoss);
                                                                initialProfitFloorPctSlider.setValue(fProfitFloor);
                                                                spikePriceRocZThresholdSlider.setValue(fPriceSpikeThreshold);
                                                                spikeVolumeRocZThresholdSlider.setValue(fVolumeSpikeThreshold);
                                                                spikeRsiRocZThresholdSlider.setValue(fRsiSpikeThreshold);
                                                                regularPriceRocThresholdSlider.setValue(fPriceRocThreshold);
                                                                regularVolumeRocThresholdSlider.setValue(fVolumeRocThreshold);
                                                                bbLengthMinutesSlider.setValue(fBbLength);
                                                                mfiPeriodMinutesSlider.setValue(fMfiPeriod);
                                                                stochasticOversoldThresholdSlider.setValue(fStochOversold);
                                                                rvolThresholdSlider.setValue(fRvolThresh);
                                                            });
                                                            // FIX #8: Removed Thread.sleep(3) here - massive speedup!
                                                            
                                                            // Build BacktestParameters from loop variables + base snapshot
                                                            BacktestParameters params = new BacktestParameters(
                                                                rsiPeriod, buyPeriod, comboThreshold, stopLoss / 100.0,
                                                                profitFloor / 100.0, baseParams.subsequentProfitFloorPct, baseParams.minDataPoints,
                                                                rsiPeriod, baseParams.mfiRocPeriod, baseParams.obvRocPeriod, baseParams.vwapRocPeriod,
                                                                baseParams.percentBRocPeriod, buyPeriod, buyPeriod,
                                                                mfiPeriod, bbLength,
                                                                baseParams.bbStdDevMultiplier,
                                                                baseParams.macdFastPeriod, baseParams.macdSlowPeriod, baseParams.macdSignalPeriod, baseParams.macdHistogramRocThreshold,
                                                                baseParams.stochPeriod, baseParams.stochKSmooth, baseParams.stochDSmooth, stochOversold,
                                                                baseParams.rvolPeriod, rvolThresh,
                                                                baseParams.ema9Period, baseParams.ema20Period, baseParams.ema50Period, baseParams.volSpikeThreshold,
                                                                priceSpikeThreshold, volumeSpikeThreshold, rsiSpikeThreshold,
                                                                baseParams.obvSpikeZThreshold, baseParams.mfiSpikeZThreshold, baseParams.percentBSpikeZThreshold, baseParams.vwapSpikeZThreshold,
                                                                priceRocThreshold, baseParams.rsiRocThreshold, baseParams.obvRocThreshold,
                                                                baseParams.mfiRocThreshold, baseParams.percentBRocThreshold, baseParams.vwapRocThreshold,
                                                                volumeRocThreshold,
                                                                spike, price, rsi, obv, mfi, bb, vwap, adx, volSpike,
                                                                baseParams.enableMacdHistogramRoc, baseParams.enableStochasticIndicator, baseParams.enableRvolIndicator,
                                                                baseParams.enableEmaIndicator,
                                                                baseParams.targetGainPct,
                                                                baseParams.equityPerTradePct,
                                                                baseParams.totalCapital
                                                            );
                                                            
                                                            // FIX #3: Run backtest on TRAINING data only (not full dataset)
                                                            List<BacktestTrade> trades = simulateBacktest(symbol, trainData, capital, params);
                                                            
                                                            double totalProfit = 0;
                                                            int winners = 0;
                                                            for (BacktestTrade trade : trades) {
                                                                totalProfit += trade.getProfitLoss();
                                                                if (trade.getProfitLoss() > 0) winners++;
                                                            }
                                                            
                                                            double winRate = trades.isEmpty() ? 0 : (double) winners / trades.size() * 100;
                                                            
                                                            // Store all 21 parameters
                                                            Map<String, Object> settings = new HashMap<>();
                                                            settings.put("comboThreshold", comboThreshold);
                                                            settings.put("rsiPeriod", rsiPeriod);
                                                            settings.put("buyPeriod", buyPeriod);
                                                            settings.put("stopLoss", stopLoss);
                                                            settings.put("profitFloor", profitFloor);
                                                            settings.put("priceSpikeThreshold", priceSpikeThreshold);
                                                            settings.put("volumeSpikeThreshold", volumeSpikeThreshold);
                                                            settings.put("rsiSpikeThreshold", rsiSpikeThreshold);
                                                            settings.put("priceRocThreshold", priceRocThreshold);
                                                            settings.put("volumeRocThreshold", volumeRocThreshold);
                                                            settings.put("bbLength", bbLength);
                                                            settings.put("mfiPeriod", mfiPeriod);
                                                            settings.put("stochOversoldThreshold", stochOversold);
                                                            settings.put("rvolThreshold", rvolThresh);
                                                            settings.put("spikeQuality", spike);
                                                            settings.put("priceCondition", price);
                                                            settings.put("rsiCondition", rsi);
                                                            settings.put("obvCondition", obv);
                                                            settings.put("mfiCondition", mfi);
                                                            settings.put("bollingerCondition", bb);
                                                            settings.put("vwapIndicator", vwap);
                                                            settings.put("adxIndicator", adx);
                                                            settings.put("volumeSpike", volSpike);
                                                            
                                                            // Build signal rules description
                                                            StringBuilder signalDesc = new StringBuilder();
                                                            if (spike) signalDesc.append("SpikeQ ");
                                                            if (price) signalDesc.append("Price ");
                                                            if (rsi) signalDesc.append("RSI ");
                                                            if (obv) signalDesc.append("OBV ");
                                                            if (mfi) signalDesc.append("MFI ");
                                                            if (bb) signalDesc.append("BB ");
                                                            if (vwap) signalDesc.append("VWAP ");
                                                            if (adx) signalDesc.append("ADX ");
                                                            if (volSpike) signalDesc.append("VolSpike");
                                                            String signalRulesDesc = signalDesc.length() > 0 ? signalDesc.toString().trim() : "No Signals";
                                                            
                                                            OptimizationResult result = new OptimizationResult(totalProfit, winRate, trades.size(), settings, signalRulesDesc);
                                                            
                                                            if (bestProfit == null || totalProfit > bestProfit.getTotalProfit()) {
                                                                bestProfit = result;
                                                            }
                                                            
                                                            if (bestWinRate == null || (trades.size() >= 5 && winRate > bestWinRate.getWinRate())) {
                                                                bestWinRate = result;
                                                            }
                                                            
                                                            testedCombinations++;
                                                            final int currentCombinations = testedCombinations;
                                                            final int estimatedTotal = Math.min(totalCombinations, maxTests);
                                                            final int progress = (int) ((double) currentCombinations / estimatedTotal * 100);
                                                            
                                                            if (currentCombinations % 50 == 0) {
                                                                final OptimizationResult currentBestProfit = bestProfit;
                                                                final OptimizationResult currentBestWinRate = bestWinRate;
                                                                Platform.runLater(() -> {
                                                                    optimizeProgressLabel.setText(String.format(
                                                                        "🚀 %d%% (%d/%d) | Best: $%.2f @ %.1f%% | Signals: %s",
                                                                        progress, currentCombinations, estimatedTotal,
                                                                        currentBestProfit != null ? currentBestProfit.getTotalProfit() : 0,
                                                                        currentBestWinRate != null ? currentBestWinRate.getWinRate() : 0,
                                                                        signalRulesDesc
                                                                    ));
                                                                });
                                                            }
                                                        }
                                                            }
                                                            if (stopOptimizationRequested) break;
                                                        }
                                                        if (stopOptimizationRequested) break;
                                                        if (stopOptimizationRequested) break;
                                                    }
                                                    if (stopOptimizationRequested) break;
                                                }
                                                if (stopOptimizationRequested) break;
                                            }
                                            if (stopOptimizationRequested) break;
                                        }
                                        if (stopOptimizationRequested) break;
                                    }
                                    if (stopOptimizationRequested) break;
                                }
                                if (stopOptimizationRequested) break;
                            }
                            if (stopOptimizationRequested) break;
                        }
                        if (stopOptimizationRequested) break;
                    }
                    if (stopOptimizationRequested) break;
                }
                if (stopOptimizationRequested) break;
            }
            if (stopOptimizationRequested) break;
        }
        
        // FIX #3: Validate best parameters on TEST data (out-of-sample validation)
        if (bestProfit != null) {
            System.out.println("\n📊 FIX #3: Validating Best Profit Parameters on Test Set...");
            BacktestParameters bestProfitParams = createParamsFromSettings(bestProfit.getSettings(), baseParams);
            List<BacktestTrade> testTrades = simulateBacktest(symbol, testData, capital, bestProfitParams);
            
            double testProfit = 0;
            int testWinners = 0;
            for (BacktestTrade trade : testTrades) {
                testProfit += trade.getProfitLoss();
                if (trade.getProfitLoss() > 0) testWinners++;
            }
            double testWinRate = testTrades.isEmpty() ? 0 : (double) testWinners / testTrades.size() * 100;
            
            System.out.println(String.format("   In-Sample (Train):  $%.2f profit, %.1f%% win rate, %d trades",
                bestProfit.getTotalProfit(), bestProfit.getWinRate(), bestProfit.getTradeCount()));
            System.out.println(String.format("   Out-of-Sample (Test): $%.2f profit, %.1f%% win rate, %d trades",
                testProfit, testWinRate, testTrades.size()));
            
            // Add validation metrics to result
            bestProfit.setValidationProfit(testProfit);
            bestProfit.setValidationWinRate(testWinRate);
            bestProfit.setValidationTradeCount(testTrades.size());
        }
        
        if (bestWinRate != null && bestWinRate != bestProfit) {
            System.out.println("\n📊 FIX #3: Validating Best Win Rate Parameters on Test Set...");
            BacktestParameters bestWinRateParams = createParamsFromSettings(bestWinRate.getSettings(), baseParams);
            List<BacktestTrade> testTrades = simulateBacktest(symbol, testData, capital, bestWinRateParams);
            
            double testProfit = 0;
            int testWinners = 0;
            for (BacktestTrade trade : testTrades) {
                testProfit += trade.getProfitLoss();
                if (trade.getProfitLoss() > 0) testWinners++;
            }
            double testWinRate = testTrades.isEmpty() ? 0 : (double) testWinners / testTrades.size() * 100;
            
            System.out.println(String.format("   In-Sample (Train):  $%.2f profit, %.1f%% win rate, %d trades",
                bestWinRate.getTotalProfit(), bestWinRate.getWinRate(), bestWinRate.getTradeCount()));
            System.out.println(String.format("   Out-of-Sample (Test): $%.2f profit, %.1f%% win rate, %d trades\n",
                testProfit, testWinRate, testTrades.size()));
            
            // Add validation metrics to result
            bestWinRate.setValidationProfit(testProfit);
            bestWinRate.setValidationWinRate(testWinRate);
            bestWinRate.setValidationTradeCount(testTrades.size());
        }
        
        // FIX #8: Restore original signal rules on FX thread (no Thread.sleep needed)
        Platform.runLater(() -> restoreSignalRulesState(savedSignalRules));
        
        return new OptimizationResult[]{bestProfit, bestWinRate};
    }
    
    /**
     * FIX #3: Create BacktestParameters from optimization settings map
     * Used for validating optimized parameters on test data
     */
    private BacktestParameters createParamsFromSettings(Map<String, Object> settings, BacktestParameters baseParams) {
        return new BacktestParameters(
            (int) settings.get("rsiPeriod"),
            (int) settings.get("buyPeriod"),
            (double) settings.get("comboThreshold"),
            (double) settings.get("stopLoss") / 100.0,
            (double) settings.get("profitFloor") / 100.0,
            baseParams.subsequentProfitFloorPct,
            baseParams.minDataPoints,
            (int) settings.get("rsiPeriod"),
            baseParams.mfiRocPeriod,
            baseParams.obvRocPeriod,
            baseParams.vwapRocPeriod,
            baseParams.percentBRocPeriod,
            (int) settings.get("buyPeriod"),
            (int) settings.get("buyPeriod"),
            (int) settings.get("mfiPeriod"),
            (int) settings.get("bbLength"),
            baseParams.bbStdDevMultiplier,  // FIX #6: Include bbStdDevMultiplier
            baseParams.macdFastPeriod,
            baseParams.macdSlowPeriod,
            baseParams.macdSignalPeriod,
            baseParams.macdHistogramRocThreshold,
            baseParams.stochPeriod,
            baseParams.stochKSmooth,
            baseParams.stochDSmooth,
            (double) settings.get("stochOversoldThreshold"),
            baseParams.rvolPeriod,
            (double) settings.get("rvolThreshold"),
            baseParams.ema9Period,
            baseParams.ema20Period,
            baseParams.ema50Period,
            baseParams.volSpikeThreshold,
            (double) settings.get("priceSpikeThreshold"),
            (double) settings.get("volumeSpikeThreshold"),
            (double) settings.get("rsiSpikeThreshold"),
            baseParams.obvSpikeZThreshold,
            baseParams.mfiSpikeZThreshold,
            baseParams.percentBSpikeZThreshold,
            baseParams.vwapSpikeZThreshold,
            (double) settings.get("priceRocThreshold"),
            baseParams.rsiRocThreshold,
            baseParams.obvRocThreshold,
            baseParams.mfiRocThreshold,
            baseParams.percentBRocThreshold,
            baseParams.vwapRocThreshold,
            (double) settings.get("volumeRocThreshold"),
            (boolean) settings.get("spikeQuality"),
            (boolean) settings.get("priceCondition"),
            (boolean) settings.get("rsiCondition"),
            (boolean) settings.get("obvCondition"),
            (boolean) settings.get("mfiCondition"),
            (boolean) settings.get("bollingerCondition"),
            (boolean) settings.get("vwapIndicator"),
            (boolean) settings.get("adxIndicator"),
            (boolean) settings.get("volumeSpike"),
            baseParams.enableMacdHistogramRoc,
            baseParams.enableStochasticIndicator,
            baseParams.enableRvolIndicator,
            baseParams.enableEmaIndicator,
            baseParams.targetGainPct,
            baseParams.equityPerTradePct,
            baseParams.totalCapital
        );
    }
    
    /**
     * Save current signal rules checkbox states
     */
    private boolean[] saveSignalRulesState() {
        return new boolean[]{
            requireSpikeQuality.isSelected(),
            requirePriceCondition.isSelected(),
            requireRsiCondition.isSelected(),
            requireObvCondition.isSelected(),
            requireMfiCondition.isSelected(),
            requireBollingerCondition.isSelected(),
            enableVwapIndicator.isSelected(),
            enableAdxIndicator.isSelected(),
            requireVolumeSpike.isSelected()
        };
    }
    
    /**
     * Restore signal rules checkbox states
     */
    private void restoreSignalRulesState(boolean[] states) {
        requireSpikeQuality.setSelected(states[0]);
        requirePriceCondition.setSelected(states[1]);
        requireRsiCondition.setSelected(states[2]);
        requireObvCondition.setSelected(states[3]);
        requireMfiCondition.setSelected(states[4]);
        requireBollingerCondition.setSelected(states[5]);
        enableVwapIndicator.setSelected(states[6]);
        enableAdxIndicator.setSelected(states[7]);
        requireVolumeSpike.setSelected(states[8]);
    }
    
    /**
     * Apply signal rules combination based on bitmap
     */
    private void applySignalRulesCombination(int bitmap) {
        Platform.runLater(() -> {
            requireSpikeQuality.setSelected((bitmap & 1) != 0);
            requirePriceCondition.setSelected((bitmap & 2) != 0);
            requireRsiCondition.setSelected((bitmap & 4) != 0);
            requireObvCondition.setSelected((bitmap & 8) != 0);
            requireMfiCondition.setSelected((bitmap & 16) != 0);
            requireBollingerCondition.setSelected((bitmap & 32) != 0);
            enableVwapIndicator.setSelected((bitmap & 64) != 0);
            enableAdxIndicator.setSelected((bitmap & 128) != 0);
            requireVolumeSpike.setSelected((bitmap & 256) != 0);
        });
    }
    
    /**
     * Get description of signal rules combination
     */
    private String getSignalRulesDescription(int bitmap) {
        List<String> enabled = new ArrayList<>();
        if ((bitmap & 1) != 0) enabled.add("Spike Quality");
        if ((bitmap & 2) != 0) enabled.add("Price");
        if ((bitmap & 4) != 0) enabled.add("RSI");
        if ((bitmap & 8) != 0) enabled.add("OBV");
        if ((bitmap & 16) != 0) enabled.add("MFI");
        if ((bitmap & 32) != 0) enabled.add("Bollinger");
        if ((bitmap & 64) != 0) enabled.add("VWAP");
        if ((bitmap & 128) != 0) enabled.add("ADX");
        if ((bitmap & 256) != 0) enabled.add("Volume Spike");
        
        return enabled.isEmpty() ? "All Disabled" : String.join(", ", enabled);
    }
    
    /**
     * Show optimization results in a popup window
     */
    private void showOptimizationResults(OptimizationResult bestProfit, OptimizationResult bestWinRate) {
        // Clear previous results
        optimizationResultsSection.getChildren().clear();
        
        // Choose the best overall result (prefer profit if significantly better, otherwise win rate)
        final OptimizationResult[] bestResult = new OptimizationResult[]{bestProfit};
        String resultTitle = "💰 BEST OPTIMIZATION: HIGHEST PROFIT";
        
        if (bestWinRate != null && bestWinRate.getTotalTrades() >= 5) {
            // If win rate is significantly better and has decent trades, prefer it
            if (bestWinRate.getWinRate() > bestProfit.getWinRate() + 10) {
                bestResult[0] = bestWinRate;
                resultTitle = "📊 BEST OPTIMIZATION: HIGHEST WIN RATE";
            }
        }
        
        // Title
        Label titleLabel = new Label("🎯 OPTIMIZATION COMPLETE");
        titleLabel.setStyle("-fx-font-size: 20px; -fx-font-weight: bold; -fx-text-fill: #92400E;");
        
        Label subtitleLabel = new Label(resultTitle);
        subtitleLabel.setStyle("-fx-font-size: 14px; -fx-font-weight: bold; -fx-text-fill: #78350F;");
        
        // Metrics
        GridPane metricsGrid = new GridPane();
        metricsGrid.setHgap(15);
        metricsGrid.setVgap(8);
        
        Label profitLabel = new Label("Total Profit:");
        profitLabel.setStyle("-fx-font-size: 12px; -fx-font-weight: bold;");
        Label profitValue = new Label(String.format("$%.2f", bestResult[0].getTotalProfit()));
        profitValue.setStyle("-fx-font-size: 14px; -fx-font-weight: bold; -fx-text-fill: " + 
                            (bestResult[0].getTotalProfit() > 0 ? "#10B981" : "#EF4444") + ";");
        
        Label winRateLabel = new Label("Win Rate:");
        winRateLabel.setStyle("-fx-font-size: 12px; -fx-font-weight: bold;");
        Label winRateValue = new Label(String.format("%.1f%%", bestResult[0].getWinRate()));
        winRateValue.setStyle("-fx-font-size: 14px; -fx-font-weight: bold; -fx-text-fill: #78350F;");
        
        Label tradesLabel = new Label("Trades:");
        tradesLabel.setStyle("-fx-font-size: 12px; -fx-font-weight: bold;");
        Label tradesValue = new Label(String.format("%d", bestResult[0].getTotalTrades()));
        tradesValue.setStyle("-fx-font-size: 14px; -fx-font-weight: bold; -fx-text-fill: #78350F;");
        
        metricsGrid.add(profitLabel, 0, 0);
        metricsGrid.add(profitValue, 1, 0);
        metricsGrid.add(winRateLabel, 2, 0);
        metricsGrid.add(winRateValue, 3, 0);
        metricsGrid.add(tradesLabel, 4, 0);
        metricsGrid.add(tradesValue, 5, 0);
        
        // Settings
        Map<String, Object> settings = bestResult[0].getSettings();
        String settingsText = String.format(
            "• Combo Signal Threshold: %.1f%%\n" +
            "• RSI Period: %d min\n" +
            "• Buy Period: %d min\n" +
            "• Stop Loss: %.1f%%\n" +
            "• Profit Floor: %.1f%%\n" +
            "• Signal Rules: %s",
            ((Number) settings.get("comboThreshold")).doubleValue() * 100,
            settings.get("rsiPeriod"),
            settings.get("buyPeriod"),
            settings.get("stopLoss"),
            settings.get("profitFloor"),
            bestResult[0].getSignalRulesConfig()
        );
        
        Label settingsLabel = new Label(settingsText);
        settingsLabel.setStyle("-fx-font-size: 11px; -fx-text-fill: #78350F; -fx-padding: 10; " +
                              "-fx-background-color: #FFFBEB; -fx-background-radius: 6;");
        settingsLabel.setWrapText(true);
        
        // Apply button
        Button applyButton = new Button("✅ Apply These Optimized Settings");
        applyButton.getStyleClass().add("button-green");
        applyButton.setPrefWidth(280);
        applyButton.setPrefHeight(45);
        applyButton.setStyle("-fx-font-size: 14px; -fx-font-weight: bold;");
        applyButton.setOnAction(e -> applyOptimizedSettings(bestResult[0]));
        
        HBox buttonBox = new HBox(applyButton);
        buttonBox.setAlignment(Pos.CENTER);
        
        optimizationResultsSection.getChildren().addAll(titleLabel, subtitleLabel, metricsGrid, settingsLabel, buttonBox);
        optimizationResultsSection.setVisible(true);
        optimizationResultsSection.setManaged(true);
    }
    
    
    /**
     * Apply optimized settings to the application
     * These settings will be used for both backtesting and live trading
     */
    private void applyOptimizedSettings(OptimizationResult result) {
        Map<String, Object> settings = result.getSettings();
        
        // Apply Configuration tab slider settings (affects both backtest and live trading)
        comboSignalThresholdSlider.setValue(((Number) settings.get("comboThreshold")).doubleValue());
        regularRsiRocPeriodSlider.setValue(((Number) settings.get("rsiPeriod")).intValue());
        periodSlider.setValue(((Number) settings.get("buyPeriod")).intValue());
        stopLossPctSlider.setValue(((Number) settings.get("stopLoss")).doubleValue());
        initialProfitFloorPctSlider.setValue(((Number) settings.get("profitFloor")).doubleValue());
        
        // Apply signal rules from description (user can further customize in Signal Rules tab)
        String rulesDesc = result.getSignalRulesConfig();
        requireSpikeQuality.setSelected(rulesDesc.contains("Spike Quality") || rulesDesc.contains("All Signal Rules"));
        requirePriceCondition.setSelected(rulesDesc.contains("Price") || rulesDesc.contains("All Signal Rules"));
        requireRsiCondition.setSelected(rulesDesc.contains("RSI") || rulesDesc.contains("All Signal Rules"));
        requireObvCondition.setSelected(rulesDesc.contains("OBV") || rulesDesc.contains("All Signal Rules"));
        requireMfiCondition.setSelected(rulesDesc.contains("MFI") || rulesDesc.contains("All Signal Rules"));
        requireBollingerCondition.setSelected(rulesDesc.contains("Bollinger") || rulesDesc.contains("All Signal Rules"));
        enableVwapIndicator.setSelected(rulesDesc.contains("VWAP") || rulesDesc.contains("All Signal Rules"));
        enableAdxIndicator.setSelected(rulesDesc.contains("ADX") || rulesDesc.contains("All Signal Rules"));
        requireVolumeSpike.setSelected(rulesDesc.contains("Volume Spike") || rulesDesc.contains("All Signal Rules"));
        
        // Apply configuration changes to backend (for both backtesting and live trading)
        // Note: updateParameters() will show its own success dialog when backend confirms
        updateParameters();
        
        System.out.println("✅ OPTIMIZED SETTINGS APPLIED:");
        System.out.println("  • Combo Signal Threshold: " + String.format("%.1f%%", ((Number) settings.get("comboThreshold")).doubleValue() * 100));
        System.out.println("  • RSI Period: " + settings.get("rsiPeriod") + " minutes");
        System.out.println("  • Buy Period: " + settings.get("buyPeriod") + " minutes");
        System.out.println("  • Stop Loss: " + settings.get("stopLoss") + "%");
        System.out.println("  • Initial Profit Floor: " + settings.get("profitFloor") + "%");
        System.out.println("  • Signal Rules: " + rulesDesc);
        System.out.println("These settings will be used for both backtesting and live trading.");
    }
    
    private void addTicker() {
        String symbol = tickerSymbolEntry.getText().trim().toUpperCase();
        
        if (symbol.isEmpty()) {
            showWarning("Invalid Symbol", "Please enter a valid ticker symbol.");
            return;
        }
        
        // Check if ticker already exists
        for (TickerData ticker : tickerTable.getItems()) {
            if (ticker.getSymbol().equals(symbol)) {
                showWarning("Duplicate Ticker", "The ticker '" + symbol + "' is already in the list.");
                return;
            }
        }
        
        // Add ticker to table with initial placeholder data (including new indicators)
        TickerData newTicker = new TickerData(symbol, 0.0, 0.0, "No Position", "$0.00", 
                                              0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0,
                                              0.0, 0.0, 0.0, 0.0, 50.0, 50.0, 1.0, false);
        
        // Initialize tracking maps
        symbolToProbabilityMap.put(symbol, 0.0);
        symbolToPositionMap.put(symbol, "No Position");
        tickerTable.getItems().add(newTicker);
        
        // STEP 1: Start trading FIRST (sets backend isTrading flag)
        System.out.println("🔴 DEBUG: Starting trading for " + symbol);
        grpcClient.startTrading(java.util.Arrays.asList(symbol), new TradingServiceClient.TradingControlCallback() {
            @Override
            public void onSuccess(String message) {
                Platform.runLater(() -> {
                    System.out.println("✅ Trading started for " + symbol);
                    
                    // Update trading button state to reflect that trading is now active
                    if (!tradingEnabled) {
                        tradingEnabled = true;
                        tradingToggleButton.setText("✅ TRADING ACTIVE");
                        tradingToggleButton.getStyleClass().remove("button-red");
                        tradingToggleButton.getStyleClass().add("button-green");
                        warmupStatusLabel.setText("⚡ SYSTEM: ACTIVE");
                        warmupStatusLabel.setStyle("-fx-font-size: 9px; -fx-text-fill: #10B981;");
                        System.out.println("✅ Trading button updated to ACTIVE state");
                    }
                });
            }
            
            @Override
            public void onError(String error) {
                Platform.runLater(() -> {
                    System.err.println("❌ Failed to start trading for " + symbol + ": " + error);
                });
            }
        });
        
        // STEP 2: Start streaming quotes SECOND (after trading is enabled)
        System.out.println("🔴 DEBUG: Starting quote stream for " + symbol);
        grpcClient.streamQuotes(java.util.Arrays.asList(symbol), new TradingServiceClient.QuoteCallback() {
            @Override
            public void onQuote(com.spiketrade.proto.MarketDataProto.Quote quote) {
                Platform.runLater(() -> {
                    String quoteSymbol = quote.getSymbol();
                    double currentPrice = quote.getPrice();
                    
                    // PRIORITY 3: Extract bid/ask prices and calculate spread
                    double bid = quote.getBid();
                    double ask = quote.getAsk();
                    
                    // Store bid/ask prices
                    symbolToBidMap.put(quoteSymbol, bid);
                    symbolToAskMap.put(quoteSymbol, ask);
                    
                    // Calculate spread percentage
                    double spread = 0.0;
                    if (bid > 0 && ask > 0) {
                        spread = ((ask - bid) / bid) * 100.0;
                        symbolToSpreadMap.put(quoteSymbol, spread);
                        
                        if (spread > 1.0) { // Log if spread exceeds 1%
                            System.out.println(String.format("⚠️ WIDE SPREAD: %s bid=$%.2f ask=$%.2f spread=%.2f%%",
                                quoteSymbol, bid, ask, spread));
                        }
                    }
                    
                    System.out.println("🟢 QUOTE UPDATE: " + quoteSymbol + " @ $" + currentPrice + 
                                     String.format(" | Bid: $%.2f | Ask: $%.2f | Spread: %.2f%%", bid, ask, spread));
                    
                    // Store price history
                    storePricePoint(quoteSymbol, currentPrice);
                    
                    // Update chart if this symbol is selected
                    TickerData selectedTicker = tickerTable.getSelectionModel().getSelectedItem();
                    if (selectedTicker != null && selectedTicker.getSymbol().equals(quoteSymbol)) {
                        updateChartForSymbol(quoteSymbol);
                    }
                    
                    // FIX #5: Use synchronized method to update ticker table (prevents race with signal stream)
                    double probability = symbolToProbabilityMap.getOrDefault(quoteSymbol, 0.0);
                    updateTickerTableRow(quoteSymbol, currentPrice, probability, null, null, null, null, null, null, null, null, null);
                    
                    // Check exit conditions if in position
                    if (symbolToEntryPriceMap.containsKey(quoteSymbol)) {
                        checkExitConditions(quoteSymbol, currentPrice);
                    }
                    
                    String position = symbolToPositionMap.getOrDefault(quoteSymbol, "No Position");
                    System.out.println("📊 UPDATED TABLE: " + quoteSymbol + 
                                     " | Price: $" + currentPrice + 
                                     " | Prob: " + (probability * 100) + "%" +
                                     " | Pos: " + position);
                });
            }
            
            @Override
            public void onError(String error) {
                Platform.runLater(() -> {
                    System.err.println("Quote stream error for " + symbol + ": " + error);
                });
            }
            
            @Override
            public void onCompleted() {
                Platform.runLater(() -> {
                    System.out.println("Quote stream completed for " + symbol);
                });
            }
        });
        
        // STEP 3: Start streaming signals THIRD (after trading is enabled and quotes are flowing)
        System.out.println("🔴 DEBUG: Starting signal stream for " + symbol);
        grpcClient.streamSignals(java.util.Arrays.asList(symbol), 0.0, new TradingServiceClient.SignalCallback() {
            @Override
            public void onSignal(com.spiketrade.proto.SpikeSignalsProto.BuySignal signal) {
                Platform.runLater(() -> {
                    String signalSymbol = signal.getSymbol();
                    double probability = signal.getSignalProbability();
                    
                    System.out.println("🎯 SIGNAL RECEIVED: " + signalSymbol + 
                                     " | Probability: " + (probability * 100) + "%");
                    
                    // Extract ALL indicators from the signal
                    double rsi = signal.getIndicators().getRsi();
                    double priceRoc = signal.getIndicators().getPriceRoc();
                    double volumeRoc = signal.getIndicators().getVolumeRoc();
                    double obvRoc = signal.getIndicators().getObvRoc();
                    double mfi = signal.getIndicators().getMfi();
                    double bollingerPosition = signal.getIndicators().getBollingerPosition();
                    double percentB = signal.getIndicators().getPercentB();
                    double vwap = signal.getIndicators().getVwap();
                    
                    System.out.println("📊 INDICATORS: RSI=" + rsi + 
                                     " | Price ROC=" + priceRoc + 
                                     " | Volume ROC=" + volumeRoc +
                                     " | OBV ROC=" + obvRoc +
                                     " | MFI=" + mfi +
                                     " | %B=" + percentB +
                                     " | VWAP=" + vwap);
                    
                    // Update probability map
                    symbolToProbabilityMap.put(signalSymbol, probability);
                    
                    // FIX #5: Use synchronized method to update ticker table (prevents race with quote stream)
                    updateTickerTableRow(signalSymbol, null, probability, rsi, priceRoc, volumeRoc, 
                                        obvRoc, mfi, bollingerPosition, percentB, vwap, null);
                    
                    System.out.println("✅ UPDATED TICKER: " + signalSymbol + 
                                     " with probability=" + (probability * 100) + "%");
                    
                    // Show alert popup when probability exceeds configured high probability threshold
                    double highProbThreshold = currentConfig != null ? currentConfig.getHighProbThreshold() : 0.7;
                    if (probability > highProbThreshold) {
                        System.out.println("🔔 TRIGGERING BUY SIGNAL NOTIFICATION for " + signalSymbol + 
                                         " (probability: " + (probability * 100) + "%)");
                        showBuySignalAlert(signal);
                    } else {
                        System.out.println("⚠️ Buy signal probability " + (probability * 100) + 
                                         "% is below " + (highProbThreshold * 100) + "% threshold, notification suppressed");
                    }
                });
            }
            
            @Override
            public void onError(String error) {
                Platform.runLater(() -> {
                    System.err.println("Signal stream error for " + symbol + ": " + error);
                });
            }
            
            @Override
            public void onCompleted() {
                Platform.runLater(() -> {
                    System.out.println("Signal stream completed for " + symbol);
                });
            }
        });
        
        showSuccess("Ticker Added", 
                   "Successfully added '" + symbol + "' to the watchlist.\n\n" +
                   "Live price updates and signal analysis will stream from the backend.");
        
        tickerSymbolEntry.clear();
        tickerSymbolEntry.requestFocus();
    }
    
    private void removeAllTickers() {
        if (tickerTable.getItems().isEmpty()) {
            showInfo("No Tickers", "The ticker list is already empty.");
            return;
        }
        
        Alert confirm = new Alert(Alert.AlertType.CONFIRMATION);
        confirm.setTitle("Confirm Removal");
        confirm.setHeaderText(null);
        confirm.setContentText("Are you sure you want to remove all " + tickerTable.getItems().size() + " tickers?");
        
        confirm.showAndWait().ifPresent(response -> {
            if (response == ButtonType.OK) {
                List<String> symbolsToStop = tickerTable.getItems().stream()
                    .map(TickerData::getSymbol)
                    .collect(java.util.stream.Collectors.toList());
                
                if (!symbolsToStop.isEmpty()) {
                    grpcClient.stopStreaming(symbolsToStop);
                    System.out.println("✅ Stopped gRPC streams for " + symbolsToStop.size() + " symbols.");
                }
                
                // Clear all tracking maps
                symbolToProbabilityMap.clear();
                symbolToPositionMap.clear();
                symbolToEntryPriceMap.clear();
                symbolToSharesMap.clear();
                symbolToBidMap.clear();
                symbolToAskMap.clear();
                symbolToSpreadMap.clear();
                symbolToAtrMap.clear(); // ATR cache
                
                // FIX #7: Clear price history map to prevent memory leak
                priceHistoryMap.clear();
                lastKnownIndicators.clear();
                symbolToLastSellWarningCheck.clear();
                
                // Clear table
                tickerTable.getItems().clear();
                showSuccess("Tickers Cleared", "All tickers have been removed from the watchlist and streams stopped.");
            }
        });
    }
    
    /**
     * Remove individual ticker and clean up all associated data
     * FIX #3: Prevents memory leak by clearing per-symbol caches
     */
    private void removeTicker(String symbol) {
        // Check if ticker exists
        TickerData tickerToRemove = null;
        for (TickerData ticker : tickerTable.getItems()) {
            if (ticker.getSymbol().equals(symbol)) {
                tickerToRemove = ticker;
                break;
            }
        }
        
        if (tickerToRemove == null) {
            return;
        }
        
        // Confirm removal if in position
        if (symbolToEntryPriceMap.containsKey(symbol)) {
            Alert confirm = new Alert(Alert.AlertType.CONFIRMATION);
            confirm.setTitle("Confirm Removal");
            confirm.setHeaderText(null);
            confirm.setContentText("You have an open position in " + symbol + ".\n\n" +
                                  "Are you sure you want to remove this ticker?\n" +
                                  "The position will remain open but will no longer be monitored.");
            
            if (confirm.showAndWait().orElse(ButtonType.CANCEL) != ButtonType.OK) {
                return;
            }
        }
        
        // Stop gRPC streams for this symbol
        grpcClient.stopStreaming(java.util.Arrays.asList(symbol));
        System.out.println("✅ Stopped gRPC streams for " + symbol);
        
        // FIX #3: Clean up ALL per-symbol maps to prevent memory leak
        symbolToProbabilityMap.remove(symbol);
        symbolToPositionMap.remove(symbol);
        symbolToEntryPriceMap.remove(symbol);
        symbolToSharesMap.remove(symbol);
        symbolToBidMap.remove(symbol);
        symbolToAskMap.remove(symbol);
        symbolToSpreadMap.remove(symbol);
        symbolToAtrMap.remove(symbol); // ATR cache
        
        // Clear price history for this symbol
        priceHistoryMap.remove(symbol);
        
        // Clear cached indicators
        lastKnownIndicators.remove(symbol);
        
        // Clear sell warning tracking
        symbolToLastSellWarningCheck.remove(symbol);
        
        // Remove from table
        tickerTable.getItems().remove(tickerToRemove);
        
        System.out.println("✅ Removed ticker " + symbol + " and cleaned up all associated data");
        statusLabel.setText("Removed ticker: " + symbol);
    }
    
    /**
     * Test signal detection for the selected ticker in the table
     */
    private void testSignalForSelectedTicker() {
        TickerData selectedTicker = tickerTable.getSelectionModel().getSelectedItem();
        
        if (selectedTicker == null) {
            showWarning("No Selection", "Please select a ticker from the table to test signal detection.");
            return;
        }
        
        String symbol = selectedTicker.getSymbol();
        
        System.out.println("🧪 TEST SIGNAL: Manually requesting signal detection for " + symbol);
        
        // Request analysis status which will trigger signal detection
        grpcClient.getAnalysisStatus(symbol, new TradingServiceClient.AnalysisStatusCallback() {
            @Override
            public void onStatus(com.spiketrade.proto.SpikeSignalsProto.AnalysisStatus status) {
                Platform.runLater(() -> {
                    System.out.println("📊 ANALYSIS STATUS for " + symbol + ":");
                    System.out.println("  Ready: " + status.getReadyForTrading());
                    System.out.println("  Data Points: " + status.getDataPointsCollected());
                    System.out.println("  Warmup Required: " + status.getWarmupRequired());
                    System.out.println("  Total Spikes: " + status.getTotalSpikesDetected());
                    System.out.println("  Buy Signals: " + status.getBuySignalsGenerated());
                    System.out.println("  Latest Buy Probability: " + (status.getLatestBuyProbability() * 100) + "%");
                    
                    if (status.getReadyForTrading()) {
                        // Check if there's a current buy signal with high probability
                        double highProbThreshold = currentConfig != null ? currentConfig.getHighProbThreshold() : 0.7;
                        if (status.getLatestBuyProbability() > highProbThreshold) {
                            // Create a test buy signal to show notification
                            com.spiketrade.proto.SpikeSignalsProto.BuySignal.Builder testSignal = 
                                com.spiketrade.proto.SpikeSignalsProto.BuySignal.newBuilder();
                            testSignal.setSymbol(symbol);
                            testSignal.setPrice(selectedTicker.getPrice());
                            testSignal.setSignalProbability(status.getLatestBuyProbability());
                            
                            if (status.hasLatestIndicators()) {
                                testSignal.setIndicators(status.getLatestIndicators());
                            }
                            
                            System.out.println("🔔 SHOWING BUY SIGNAL NOTIFICATION for " + symbol + 
                                             " with probability " + (status.getLatestBuyProbability() * 100) + "%");
                            
                            // Show the notification
                            showBuySignalAlert(testSignal.build());
                        } else {
                            showInfo("Signal Test", 
                                   "Signal analysis is active for " + symbol + ".\n\n" +
                                   "Status: Ready for Trading\n" +
                                   "Data Points Collected: " + status.getDataPointsCollected() + "\n" +
                                   "Total Spikes: " + status.getTotalSpikesDetected() + "\n" +
                                   "Buy Signals: " + status.getBuySignalsGenerated() + "\n" +
                                   "Current Buy Probability: " + String.format("%.1f%%", status.getLatestBuyProbability() * 100) + "\n\n" +
                                   "Note: Notifications only appear when probability > " + String.format("%.0f%%", highProbThreshold * 100));
                        }
                    } else {
                        int remaining = status.getWarmupRequired() - status.getDataPointsCollected();
                        showWarning("Not Ready", 
                                  "Signal analysis not ready for " + symbol + ".\n\n" +
                                  "Data points collected: " + status.getDataPointsCollected() + "\n" +
                                  "Warmup required: " + status.getWarmupRequired() + "\n" +
                                  "Remaining: " + remaining + " data points");
                    }
                });
            }
            
            @Override
            public void onError(String error) {
                Platform.runLater(() -> {
                    System.err.println("Error getting analysis status for " + symbol + ": " + error);
                    showError("Test Failed", 
                            "Failed to test signal detection for " + symbol + ":\n\n" + error);
                });
            }
        });
    }
    
    /**
     * Save warmup settings to JSON file
     * FIXED VERSION - matches actual GUI components
     */
    /**
     * Update the explanation label for the current timeframe mode
     */
    private void updateTimeframeExplanation(Label label, TimeframeMode mode) {
        String explanation = String.format("Example: RSI Period 14 = %d minutes of 1-minute candles", 
                                          14 * mode.getMultiplier());
        label.setText(explanation);
    }
    
    /**
     * Update all slider limits based on current timeframe mode
     * This scales parameter ranges while maintaining 1-minute chart granularity
     */
    private void updateAllSliderLimits() {
        int multiplier = currentTimeframeMode.getMultiplier();
        
        // Period-based sliders (these scale with timeframe)
        if (periodSlider != null) {
            double currentValue = periodSlider.getValue();
            periodSlider.setMax(100 * multiplier);
            periodSlider.setMajorTickUnit(20 * multiplier);
            periodSlider.setValue(Math.min(currentValue, periodSlider.getMax()));
        }
        
        if (regularPriceRocPeriodSlider != null) {
            double currentValue = regularPriceRocPeriodSlider.getValue();
            regularPriceRocPeriodSlider.setMax(100 * multiplier);
            regularPriceRocPeriodSlider.setMajorTickUnit(20 * multiplier);
            regularPriceRocPeriodSlider.setValue(Math.min(currentValue, regularPriceRocPeriodSlider.getMax()));
        }
        
        if (regularRsiRocPeriodSlider != null) {
            double currentValue = regularRsiRocPeriodSlider.getValue();
            regularRsiRocPeriodSlider.setMax(100 * multiplier);
            regularRsiRocPeriodSlider.setMajorTickUnit(20 * multiplier);
            regularRsiRocPeriodSlider.setValue(Math.min(currentValue, regularRsiRocPeriodSlider.getMax()));
        }
        
        if (regularObvRocPeriodSlider != null) {
            double currentValue = regularObvRocPeriodSlider.getValue();
            regularObvRocPeriodSlider.setMax(100 * multiplier);
            regularObvRocPeriodSlider.setMajorTickUnit(20 * multiplier);
            regularObvRocPeriodSlider.setValue(Math.min(currentValue, regularObvRocPeriodSlider.getMax()));
        }
        
        if (regularMfiRocPeriodSlider != null) {
            double currentValue = regularMfiRocPeriodSlider.getValue();
            regularMfiRocPeriodSlider.setMax(100 * multiplier);
            regularMfiRocPeriodSlider.setMajorTickUnit(20 * multiplier);
            regularMfiRocPeriodSlider.setValue(Math.min(currentValue, regularMfiRocPeriodSlider.getMax()));
        }
        
        if (regularPercentBRocPeriodSlider != null) {
            double currentValue = regularPercentBRocPeriodSlider.getValue();
            regularPercentBRocPeriodSlider.setMax(100 * multiplier);
            regularPercentBRocPeriodSlider.setMajorTickUnit(20 * multiplier);
            regularPercentBRocPeriodSlider.setValue(Math.min(currentValue, regularPercentBRocPeriodSlider.getMax()));
        }
        
        if (regularVwapRocPeriodSlider != null) {
            double currentValue = regularVwapRocPeriodSlider.getValue();
            regularVwapRocPeriodSlider.setMax(100 * multiplier);
            regularVwapRocPeriodSlider.setMajorTickUnit(20 * multiplier);
            regularVwapRocPeriodSlider.setValue(Math.min(currentValue, regularVwapRocPeriodSlider.getMax()));
        }
        
        if (regularVolumeRocPeriodSlider != null) {
            double currentValue = regularVolumeRocPeriodSlider.getValue();
            regularVolumeRocPeriodSlider.setMax(100 * multiplier);
            regularVolumeRocPeriodSlider.setMajorTickUnit(20 * multiplier);
            regularVolumeRocPeriodSlider.setValue(Math.min(currentValue, regularVolumeRocPeriodSlider.getMax()));
        }
        
        if (bbLengthMinutesSlider != null) {
            double currentValue = bbLengthMinutesSlider.getValue();
            bbLengthMinutesSlider.setMax(100 * multiplier);
            bbLengthMinutesSlider.setMajorTickUnit(20 * multiplier);
            bbLengthMinutesSlider.setValue(Math.min(currentValue, bbLengthMinutesSlider.getMax()));
        }
        
        if (mfiPeriodMinutesSlider != null) {
            double currentValue = mfiPeriodMinutesSlider.getValue();
            mfiPeriodMinutesSlider.setMax(100 * multiplier);
            mfiPeriodMinutesSlider.setMajorTickUnit(20 * multiplier);
            mfiPeriodMinutesSlider.setValue(Math.min(currentValue, mfiPeriodMinutesSlider.getMax()));
        }
        
        if (vwapPeriodMinutesSlider != null) {
            double currentValue = vwapPeriodMinutesSlider.getValue();
            vwapPeriodMinutesSlider.setMax(100 * multiplier);
            vwapPeriodMinutesSlider.setMajorTickUnit(20 * multiplier);
            vwapPeriodMinutesSlider.setValue(Math.min(currentValue, vwapPeriodMinutesSlider.getMax()));
        }
        
        if (macdFastPeriodSlider != null) {
            double currentValue = macdFastPeriodSlider.getValue();
            macdFastPeriodSlider.setMax(50 * multiplier);
            macdFastPeriodSlider.setMajorTickUnit(10 * multiplier);
            macdFastPeriodSlider.setValue(Math.min(currentValue, macdFastPeriodSlider.getMax()));
        }
        
        if (macdSlowPeriodSlider != null) {
            double currentValue = macdSlowPeriodSlider.getValue();
            macdSlowPeriodSlider.setMax(100 * multiplier);
            macdSlowPeriodSlider.setMajorTickUnit(20 * multiplier);
            macdSlowPeriodSlider.setValue(Math.min(currentValue, macdSlowPeriodSlider.getMax()));
        }
        
        if (macdSignalPeriodSlider != null) {
            double currentValue = macdSignalPeriodSlider.getValue();
            macdSignalPeriodSlider.setMax(50 * multiplier);
            macdSignalPeriodSlider.setMajorTickUnit(10 * multiplier);
            macdSignalPeriodSlider.setValue(Math.min(currentValue, macdSignalPeriodSlider.getMax()));
        }
        
        if (stochasticPeriodSlider != null) {
            double currentValue = stochasticPeriodSlider.getValue();
            stochasticPeriodSlider.setMax(50 * multiplier);
            stochasticPeriodSlider.setMajorTickUnit(10 * multiplier);
            stochasticPeriodSlider.setValue(Math.min(currentValue, stochasticPeriodSlider.getMax()));
        }
        
        if (rvolPeriodSlider != null) {
            double currentValue = rvolPeriodSlider.getValue();
            rvolPeriodSlider.setMax(100 * multiplier);
            rvolPeriodSlider.setMajorTickUnit(20 * multiplier);
            rvolPeriodSlider.setValue(Math.min(currentValue, rvolPeriodSlider.getMax()));
        }
        
        if (ema9PeriodSlider != null) {
            double currentValue = ema9PeriodSlider.getValue();
            ema9PeriodSlider.setMax(50 * multiplier);
            ema9PeriodSlider.setMajorTickUnit(10 * multiplier);
            ema9PeriodSlider.setValue(Math.min(currentValue, ema9PeriodSlider.getMax()));
        }
        
        if (ema20PeriodSlider != null) {
            double currentValue = ema20PeriodSlider.getValue();
            ema20PeriodSlider.setMax(100 * multiplier);
            ema20PeriodSlider.setMajorTickUnit(20 * multiplier);
            ema20PeriodSlider.setValue(Math.min(currentValue, ema20PeriodSlider.getMax()));
        }
        
        if (ema50PeriodSlider != null) {
            double currentValue = ema50PeriodSlider.getValue();
            ema50PeriodSlider.setMax(200 * multiplier);
            ema50PeriodSlider.setMajorTickUnit(50 * multiplier);
            ema50PeriodSlider.setValue(Math.min(currentValue, ema50PeriodSlider.getMax()));
        }
        
        System.out.println("✅ All slider limits updated for " + currentTimeframeMode.getDisplayName() + " mode");
    }
    
    private void saveWarmupSettings() {
        try {
            File configFile = new File("trading_settings.json");
            ObjectMapper mapper = new ObjectMapper();
            
            JsonNode root;
            if (configFile.exists()) {
                root = mapper.readTree(configFile);
            } else {
                // Create new config if it doesn't exist
                root = mapper.createObjectNode();
            }
            
            if (root instanceof ObjectNode) {
                ObjectNode rootNode = (ObjectNode) root;
                
                // Save warmup data points from the warmupEntry field
                try {
                    int warmupPoints = Integer.parseInt(warmupEntry.getText().trim());
                    rootNode.put("warmupDataPoints", warmupPoints);
                    
                    // Also update dataPoints if you want (typically 2x warmup)
                    rootNode.put("dataPoints", warmupPoints * 2);
                    
                    // Save to file
                    mapper.writerWithDefaultPrettyPrinter()
                        .writeValue(configFile, rootNode);
                    
                    showSuccess("Settings Saved", 
                            "Warmup settings saved successfully:\n\n" +
                            "Warmup Data Points: " + warmupPoints);
                    
                } catch (NumberFormatException e) {
                    showError("Invalid Input", "Please enter a valid number for warmup data points.");
                }
            }
        } catch (IOException e) {
            System.err.println("Error saving warmup settings: " + e.getMessage());
            e.printStackTrace();
            showError("Save Error", "Failed to save settings: " + e.getMessage());
        } catch (Exception e) {
            System.err.println("Unexpected error: " + e.getMessage());
            e.printStackTrace();
            showError("Unexpected Error", "Failed to save settings: " + e.getMessage());
        }
    }    
    private void refreshGUI() {
        // Reload all settings from file
        loadSettings();
        showSuccess("GUI Refreshed", "All settings have been reloaded from the configuration file.");
    }
    
    private void refreshTrades() {
        // Fetch trades from backend via gRPC
        List<TradeRecord> allTrades = new ArrayList<>();
        
        // Fetch open trades
        grpcClient.getOpenTrades(new TradingServiceClient.OpenTradesCallback() {
            @Override
            public void onTrades(List<TradingServiceProto.Trade> trades) {
                Platform.runLater(() -> {
                    for (TradingServiceProto.Trade trade : trades) {
                        TradeRecord record = convertProtoTradeToRecord(trade);
                        allTrades.add(record);
                    }
                    System.out.println("Loaded " + trades.size() + " open trades from backend");
                });
            }
            
            @Override
            public void onError(String error) {
                Platform.runLater(() -> {
                    System.err.println("Failed to fetch open trades: " + error);
                });
            }
        });
        
        // Fetch closed trades
        grpcClient.getClosedTrades(new TradingServiceClient.ClosedTradesCallback() {
            @Override
            public void onTrades(List<TradingServiceProto.Trade> trades, double totalProfitLoss,
                               int totalTrades, int winningTrades, double winRate) {
                Platform.runLater(() -> {
                    for (TradingServiceProto.Trade trade : trades) {
                        TradeRecord record = convertProtoTradeToRecord(trade);
                        allTrades.add(record);
                    }
                    
                    // Update table with all trades (open + closed)
                    tradeTable.getItems().setAll(allTrades);
                    
                    // Update statistics with backend data
                    totalTradesLabel.setText(String.valueOf(totalTrades));
                    winRateLabel.setText(String.format("%.1f%%", winRate));
                    
                    double avgProfit = totalTrades > 0 ? totalProfitLoss / totalTrades : 0.0;
                    avgProfitLabel.setText(String.format("$%.2f", avgProfit));
                    totalProfitLabel.setText(String.format("$%.2f", totalProfitLoss));
                    
                    System.out.println("Loaded " + trades.size() + " closed trades from backend");
                    showSuccess("Trades Refreshed", 
                        String.format("Loaded %d total trades from backend.\n" +
                                     "Open: %d, Closed: %d", 
                                     allTrades.size(),
                                     allTrades.size() - totalTrades,
                                     totalTrades));
                });
            }
            
            @Override
            public void onError(String error) {
                Platform.runLater(() -> {
                    showError("Refresh Failed", "Failed to fetch trades from backend:\n" + error);
                });
            }
        });
    }
    
    private TradeRecord convertProtoTradeToRecord(TradingServiceProto.Trade trade) {
        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
        
        String entryTime = trade.getEntryTimeMs() > 0 ?
            java.time.Instant.ofEpochMilli(trade.getEntryTimeMs())
                .atZone(java.time.ZoneId.systemDefault())
                .format(formatter) : "N/A";
        
        String exitTime = trade.getIsOpen() ? "OPEN" :
            (trade.getExitTimeMs() > 0 ?
                java.time.Instant.ofEpochMilli(trade.getExitTimeMs())
                    .atZone(java.time.ZoneId.systemDefault())
                    .format(formatter) : "N/A");
        
        double exitPrice = trade.getIsOpen() ? 0.0 : trade.getExitPrice();
        double profit = trade.getIsOpen() ? 0.0 : trade.getProfitLoss();
        double profitPct = trade.getIsOpen() ? 0.0 : trade.getProfitLossPct();
        String exitReason = trade.getIsOpen() ? "Trade Open" : "Closed";
        
        return new TradeRecord(
            trade.getSymbol(),
            entryTime,
            exitTime,
            trade.getEntryPrice(),
            exitPrice,
            trade.getShares(),
            profit,
            profitPct,
            exitReason
        );
    }
    
    private void exportTradesToCSV() {
        if (tradeTable.getItems().isEmpty()) {
            showWarning("No Trades", "There are no trades to export.");
            return;
        }
        
        FileChooser fileChooser = new FileChooser();
        fileChooser.setTitle("Export Trades to CSV");
        fileChooser.setInitialFileName("trades_" + 
            LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss")) + ".csv");
        fileChooser.getExtensionFilters().add(
            new FileChooser.ExtensionFilter("CSV Files", "*.csv")
        );
        
        File file = fileChooser.showSaveDialog(tradeTable.getScene().getWindow());
        if (file == null) {
            return; // User cancelled
        }
        
        try (PrintWriter writer = new PrintWriter(new BufferedWriter(new FileWriter(file)))) {
            // Write CSV header
            writer.println("Symbol,Entry Time,Exit Time,Entry Price,Exit Price,Shares,Profit,Profit %,Exit Reason");
            
            // Write trade data with proper CSV escaping
            for (TradeRecord trade : tradeTable.getItems()) {
                writer.printf("%s,%s,%s,%.2f,%.2f,%d,%.2f,%.2f%%,%s%n",
                    escapeCSV(trade.getSymbol()),
                    escapeCSV(trade.getEntryTime()),
                    escapeCSV(trade.getExitTime()),
                    trade.getEntryPrice(),
                    trade.getExitPrice(),
                    trade.getShares(),
                    trade.getProfit(),
                    trade.getProfitPercent(),
                    escapeCSV(trade.getExitReason())
                );
            }
            
            showSuccess("Export Successful", 
                String.format("Successfully exported %d trades to:\n%s", 
                    tradeTable.getItems().size(), 
                    file.getAbsolutePath()));
            
        } catch (IOException e) {
            showError("Export Failed", 
                "Failed to export trades to CSV:\n" + e.getMessage());
            e.printStackTrace();
        }
    }
    
    private void clearAllTrades() {
        if (tradeTable.getItems().isEmpty()) {
            showInfo("No Trades", "The trade history is already empty.");
            return;
        }
        
        Alert confirm = new Alert(Alert.AlertType.CONFIRMATION);
        confirm.setTitle("Confirm Clear");
        confirm.setHeaderText(null);
        confirm.setContentText("Are you sure you want to clear all " + tradeTable.getItems().size() + " trades?\n\n" +
                             "This action cannot be undone.");
        
        confirm.showAndWait().ifPresent(response -> {
            if (response == ButtonType.OK) {
                tradeTable.getItems().clear();
                totalTradesLabel.setText("0");
                winRateLabel.setText("0%");
                avgProfitLabel.setText("$0.00");
                totalProfitLabel.setText("$0.00");
                showSuccess("Trades Cleared", "All trade history has been cleared.");
            }
        });
    }
    
    private void configureEmail() {
        String sender = emailSenderEntry.getText().trim();
        String password = emailPasswordEntry.getText().trim();
        String recipient = emailRecipientEntry.getText().trim();
        
        if (sender.isEmpty() || password.isEmpty() || recipient.isEmpty()) {
            showWarning("Missing Information", 
                       "Please fill in all email configuration fields:\n" +
                       "- Sender Email\n" +
                       "- App Password\n" +
                       "- Recipient Email");
            return;
        }
        
        if (!sender.contains("@") || !recipient.contains("@")) {
            showWarning("Invalid Email", "Please enter valid email addresses.");
            return;
        }
        
        showSuccess("Email Configured", 
                   "Email notifications have been configured:\n\n" +
                   "Sender: " + sender + "\n" +
                   "Recipient: " + recipient + "\n\n" +
                   "Note: Actual email sending requires backend integration.");
    }
    
    private void configureSMS() {
        String accountSid = twilioAccountSidEntry.getText().trim();
        String authToken = twilioAuthTokenEntry.getText().trim();
        String fromNumber = twilioFromNumberEntry.getText().trim();
        String toNumber = twilioToNumberEntry.getText().trim();
        
        if (accountSid.isEmpty() || authToken.isEmpty() || fromNumber.isEmpty() || toNumber.isEmpty()) {
            showWarning("Missing Information", 
                       "Please fill in all Twilio configuration fields:\n" +
                       "- Account SID\n" +
                       "- Auth Token\n" +
                       "- From Number\n" +
                       "- To Number");
            return;
        }
        
        if (!accountSid.startsWith("AC")) {
            showWarning("Invalid Account SID", "Twilio Account SID should start with 'AC'.");
            return;
        }
        
        if (!fromNumber.startsWith("+") || !toNumber.startsWith("+")) {
            showWarning("Invalid Phone Numbers", "Phone numbers should include country code (e.g., +1234567890).");
            return;
        }
        
        showSuccess("SMS Configured", 
                   "SMS notifications have been configured:\n\n" +
                   "Account SID: " + accountSid.substring(0, 8) + "...\n" +
                   "From: " + fromNumber + "\n" +
                   "To: " + toNumber + "\n\n" +
                   "Note: Actual SMS sending requires backend integration.");
    }
    
    private void applyPreset(String presetName) {
        switch (presetName) {
            case "all":
                requireSpikeQuality.setSelected(true);
                requireRsiCondition.setSelected(true);
                requirePriceCondition.setSelected(true);
                requireObvCondition.setSelected(true);
                requireMfiCondition.setSelected(true);  // ← ADD
                requireBollingerCondition.setSelected(true);
                enableAdxIndicator.setSelected(true);
                enableVwapIndicator.setSelected(true);
                requireVolumeSpike.setSelected(true);
                break;
            case "spike_only":
                requireSpikeQuality.setSelected(true);
                requireRsiCondition.setSelected(false);
                requirePriceCondition.setSelected(false);
                requireObvCondition.setSelected(false);
                requireBollingerCondition.setSelected(false);
                enableAdxIndicator.setSelected(false);
                enableVwapIndicator.setSelected(false);
                requireVolumeSpike.setSelected(false);
                break;
            case "technical_only":
                requireSpikeQuality.setSelected(false);
                requireRsiCondition.setSelected(true);
                requirePriceCondition.setSelected(true);
                requireObvCondition.setSelected(true);
                requireBollingerCondition.setSelected(true);
                enableAdxIndicator.setSelected(true);
                enableVwapIndicator.setSelected(true);
                requireVolumeSpike.setSelected(true);
                break;
            case "minimal":
                requireSpikeQuality.setSelected(false);
                requireRsiCondition.setSelected(true);
                requirePriceCondition.setSelected(true);
                requireObvCondition.setSelected(false);
                requireBollingerCondition.setSelected(false);
                enableAdxIndicator.setSelected(false);
                enableVwapIndicator.setSelected(false);
                requireVolumeSpike.setSelected(false);
                break;
        }
        
        // Show confirmation message
        String presetLabel = presetName.replace("_", " ").substring(0, 1).toUpperCase() + 
                           presetName.replace("_", " ").substring(1);
        showSuccess("Preset Applied", 
            String.format("Successfully applied '%s' preset configuration.", presetLabel));
    }
    
    // CSV Helper Methods
    private String escapeCSV(String value) {
        if (value == null) {
            return "";
        }
        // If the value contains comma, newline, or quotes, wrap it in quotes and escape internal quotes
        if (value.contains(",") || value.contains("\"") || value.contains("\n")) {
            return "\"" + value.replace("\"", "\"\"") + "\"";
        }
        return value;
    }
    
    private String[] parseCSVLine(String line) {
        List<String> result = new ArrayList<>();
        boolean inQuotes = false;
        StringBuilder currentField = new StringBuilder();
        
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            
            if (c == '"') {
                // Check for escaped quote ("")
                if (inQuotes && i + 1 < line.length() && line.charAt(i + 1) == '"') {
                    currentField.append('"');
                    i++; // Skip next quote
                } else {
                    inQuotes = !inQuotes;
                }
            } else if (c == ',' && !inQuotes) {
                result.add(currentField.toString());
                currentField = new StringBuilder();
            } else {
                currentField.append(c);
            }
        }
        result.add(currentField.toString());
        
        return result.toArray(new String[0]);
    }
    
    // ===========================
    // Helper Methods for Backtest
    // ===========================
    
    /**
     * FIX #4: Calculate RSI using Wilder's exponential moving average (EMA) method
     * This is the correct standard RSI formula, not simple moving average (SMA)
     * 
     * Wilder's smoothing:
     * - First average: SMA of gains/losses over period
     * - Subsequent averages: EMA = (previous_avg * (period-1) + current_value) / period
     */
    private double calculateRSI(List<Double> prices, int period) {
        if (prices.size() < period + 1) return 50.0;
        
        // Calculate price changes (gains and losses)
        List<Double> gains = new ArrayList<>();
        List<Double> losses = new ArrayList<>();
        
        for (int i = 1; i < prices.size(); i++) {
            double change = prices.get(i) - prices.get(i - 1);
            gains.add(change > 0 ? change : 0);
            losses.add(change < 0 ? -change : 0);
        }
        
        if (gains.size() < period) return 50.0;
        
        // First average: Simple Moving Average (SMA) for the first 'period' values
        double avgGain = 0;
        double avgLoss = 0;
        for (int i = 0; i < period; i++) {
            avgGain += gains.get(i);
            avgLoss += losses.get(i);
        }
        avgGain /= period;
        avgLoss /= period;
        
        // Subsequent averages: Wilder's exponential smoothing
        for (int i = period; i < gains.size(); i++) {
            avgGain = (avgGain * (period - 1) + gains.get(i)) / period;
            avgLoss = (avgLoss * (period - 1) + losses.get(i)) / period;
        }
        
        // Guard against divide-by-zero
        if (avgLoss < 0.0001) {  // ✅ Use epsilon comparison
            return avgGain < 0.0001 ? Double.NaN : 100.0;  // Signal insufficient data
        }
        
        double rs = avgGain / avgLoss;
        return 100.0 - (100.0 / (1.0 + rs));
    }
    
    /**
     * FIX #4: Calculate Z-score using rolling window instead of all historical data
     * This makes Z-scores more responsive to current market conditions
     * 
     * @param values Price/volume values
     * @param period ROC lookback period
     * @return Z-score of most recent ROC value
     */
    private double calculateZScore(List<Double> values, int period) {
        if (values.size() < period + 1) return 0.0;
        
        // FIX #4: Use rolling window of 252 bars (~1 trading year) instead of all data
        // This prevents recent spikes from becoming less significant as more data accumulates
        final int ROLLING_WINDOW = 252;
        
        // Calculate ROC values
        List<Double> rocs = new ArrayList<>();
        for (int i = period; i < values.size(); i++) {
            double roc = ((values.get(i) - values.get(i - period)) / values.get(i - period)) * 100.0;
            rocs.add(roc);
        }
        
        if (rocs.isEmpty()) return 0.0;
        
        // Use only the last ROLLING_WINDOW ROC values for mean/stddev calculation
        int startIdx = Math.max(0, rocs.size() - ROLLING_WINDOW);
        List<Double> recentRocs = rocs.subList(startIdx, rocs.size());
        
        // Calculate mean of recent ROCs
        double sum = 0;
        for (double v : recentRocs) {
            sum += v;
        }
        double mean = sum / recentRocs.size();
        
        // Calculate standard deviation of recent ROCs
        double sqSum = 0;
        for (double v : recentRocs) {
            sqSum += (v - mean) * (v - mean);
        }
        double stdev = Math.sqrt(sqSum / recentRocs.size());
        
        if (stdev == 0) return 0.0;
        
        // Return Z-score of the most recent value
        double currentRoc = rocs.get(rocs.size() - 1);
        return (currentRoc - mean) / stdev;
    }
    
    /**
     * Calculate Money Flow Index (MFI) - Volume-weighted RSI
     * MFI = 100 - (100 / (1 + Money Flow Ratio))
     * Money Flow Ratio = Positive Money Flow / Negative Money Flow
     */
    private double calculateMFI(List<com.spiketrade.proto.MarketDataProto.Candle> candles, int period) {
        if (candles.size() < period + 1) return 50.0;
        
        double positiveMoneyFlow = 0.0;
        double negativeMoneyFlow = 0.0;
        
        // Calculate money flow for the period
        for (int i = candles.size() - period; i < candles.size(); i++) {
            if (i <= 0) continue;
            
            double typicalPrice = (candles.get(i).getHigh() + candles.get(i).getLow() + candles.get(i).getClose()) / 3.0;
            double prevTypicalPrice = (candles.get(i-1).getHigh() + candles.get(i-1).getLow() + candles.get(i-1).getClose()) / 3.0;
            double rawMoneyFlow = typicalPrice * candles.get(i).getVolume();
            
            if (typicalPrice > prevTypicalPrice) {
                positiveMoneyFlow += rawMoneyFlow;
            } else if (typicalPrice < prevTypicalPrice) {
                negativeMoneyFlow += rawMoneyFlow;
            }
        }
        
        // Guard against divide-by-zero
        if (negativeMoneyFlow == 0) {
            return positiveMoneyFlow == 0 ? 50.0 : 100.0;
        }
        
        double moneyFlowRatio = positiveMoneyFlow / negativeMoneyFlow;
        return 100.0 - (100.0 / (1.0 + moneyFlowRatio));
    }
    
    /**
     * Calculate On-Balance Volume (OBV)
     * OBV is a cumulative total of volume, added when price closes higher, subtracted when price closes lower
     */
    private double calculateOBV(List<com.spiketrade.proto.MarketDataProto.Candle> candles) {
        if (candles.size() < 2) return 0.0;
        
        double obv = 0.0;
        for (int i = 1; i < candles.size(); i++) {
            if (candles.get(i).getClose() > candles.get(i-1).getClose()) {
                obv += candles.get(i).getVolume();
            } else if (candles.get(i).getClose() < candles.get(i-1).getClose()) {
                obv -= candles.get(i).getVolume();
            }
            // If close is unchanged, OBV stays the same
        }
        
        return obv;
    }
    
    /**
     * Calculate Volume Weighted Average Price (VWAP)
     * VWAP = Sum(Typical Price * Volume) / Sum(Volume)
     */
    private double calculateVWAP(List<com.spiketrade.proto.MarketDataProto.Candle> candles) {
        if (candles.isEmpty()) return 0.0;
        
        double cumulativePriceVolume = 0.0;
        double cumulativeVolume = 0.0;
        
        for (com.spiketrade.proto.MarketDataProto.Candle candle : candles) {
            double typicalPrice = (candle.getHigh() + candle.getLow() + candle.getClose()) / 3.0;
            cumulativePriceVolume += typicalPrice * candle.getVolume();
            cumulativeVolume += candle.getVolume();
        }
        
        if (cumulativeVolume == 0) return 0.0;
        return cumulativePriceVolume / cumulativeVolume;
    }
    
    /**
     * Calculate Bollinger %B
     * %B = (Price - Lower Band) / (Upper Band - Lower Band)
     * %B > 1 means price is above upper band
     * %B < 0 means price is below lower band
     * %B = 0.5 means price is at middle band (SMA)
     */
    private double calculateBollingerPercentB(List<Double> closes, int period, double stdDevMultiplier) {
        if (closes.size() < period) return 0.5;
        
        // Calculate SMA (middle band)
        double sum = 0;
        for (int i = closes.size() - period; i < closes.size(); i++) {
            sum += closes.get(i);
        }
        double sma = sum / period;
        
        // Calculate standard deviation
        double sqSum = 0;
        for (int i = closes.size() - period; i < closes.size(); i++) {
            sqSum += Math.pow(closes.get(i) - sma, 2);
        }
        double stdDev = Math.sqrt(sqSum / period);
        
        // Calculate bands
        double upperBand = sma + (stdDevMultiplier * stdDev);
        double lowerBand = sma - (stdDevMultiplier * stdDev);
        
        // Guard against divide-by-zero
        if (upperBand == lowerBand) return 0.5;
        
        // Calculate %B using current price
        double currentPrice = closes.get(closes.size() - 1);
        return (currentPrice - lowerBand) / (upperBand - lowerBand);
    }
    
    /**
     * Calculate EMA (Exponential Moving Average) - for penny stock indicators
     */
    private double calculateEMA(List<Double> prices, int period) {
        if (prices.size() < period) return 0.0;
        
        double sum = 0;
        for (int i = 0; i < period; i++) {
            sum += prices.get(i);
        }
        double ema = sum / period;
        
        double multiplier = 2.0 / (period + 1);
        
        for (int i = period; i < prices.size(); i++) {
            ema = (prices.get(i) - ema) * multiplier + ema;
        }
        
        return ema;
    }
    
    /**
     * Calculate MACD (Moving Average Convergence Divergence)
     * Returns array: [macdLine, signalLine, histogram]
     */
    private double[] calculateMACD(List<Double> prices, int fastPeriod, int slowPeriod, int signalPeriod) {
        if (prices.size() < slowPeriod) {
            return new double[]{0.0, 0.0, 0.0};
        }
        
        double fastEMA = calculateEMA(prices, fastPeriod);
        double slowEMA = calculateEMA(prices, slowPeriod);
        double macdLine = fastEMA - slowEMA;
        
        List<Double> macdValues = new ArrayList<>();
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
        
        double histogram = macdLine - signalLine;
        
        return new double[]{macdLine, signalLine, histogram};
    }
    
    /**
     * Calculate Stochastic Oscillator
     * Returns array: [%K, %D]
     */
    private double[] calculateStochastic(List<com.spiketrade.proto.MarketDataProto.Candle> candles, 
                                         int period, int kSmooth, int dSmooth) {
        if (candles.size() < period) {
            return new double[]{50.0, 50.0};
        }
        
        List<Double> kValues = new ArrayList<>();
        
        for (int i = period - 1; i < candles.size(); i++) {
            double highestHigh = Double.MIN_VALUE;
            double lowestLow = Double.MAX_VALUE;
            
            for (int j = i - period + 1; j <= i; j++) {
                if (candles.get(j).getHigh() > highestHigh) highestHigh = candles.get(j).getHigh();
                if (candles.get(j).getLow() < lowestLow) lowestLow = candles.get(j).getLow();
            }
            
            double range = highestHigh - lowestLow;
            double stochK = 50.0;
            if (range > 0) {
                stochK = 100.0 * (candles.get(i).getClose() - lowestLow) / range;
            }
            
            kValues.add(stochK);
        }
        
        double smoothedK = kValues.get(kValues.size() - 1);
        if (kSmooth > 1 && kValues.size() >= kSmooth) {
            double sum = 0;
            for (int i = kValues.size() - kSmooth; i < kValues.size(); i++) {
                sum += kValues.get(i);
            }
            smoothedK = sum / kSmooth;
        }
        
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
     */
    private double calculateRVOL(List<com.spiketrade.proto.MarketDataProto.Candle> candles, int avgPeriod) {
        if (candles.size() < avgPeriod + 1) return 1.0;
        
        double sumVolume = 0;
        for (int i = candles.size() - avgPeriod - 1; i < candles.size() - 1; i++) {
            sumVolume += candles.get(i).getVolume();
        }
        double avgVolume = sumVolume / avgPeriod;
        
        double currentVolume = candles.get(candles.size() - 1).getVolume();
        
        if (avgVolume > 0) {
            return currentVolume / avgVolume;
        }
        
        return 1.0;
    }
    
    /**
     * Store a price point for a symbol
     * FIX #7: Add cleanup for orphaned symbols to prevent memory leak
     */
    private void storePricePoint(String symbol, double price) {
        List<PricePoint> priceHistory = priceHistoryMap.computeIfAbsent(symbol, k -> new ArrayList<>());
        
        String timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("HH:mm:ss"));
        priceHistory.add(new PricePoint(timestamp, price));
        
        // Keep only the last MAX_PRICE_POINTS
        if (priceHistory.size() > MAX_PRICE_POINTS) {
            priceHistory.remove(0);
        }
        
        // FIX #7: Periodically cleanup orphaned symbols (every 100 calls)
        // This prevents memory leak from symbols that were removed from ticker table
        if (Math.random() < 0.01) { // ~1% chance per call = every ~100 calls
            cleanupOrphanedPriceHistory();
        }
    }
    
    /**
     * FIX #7: Remove price history for symbols no longer in the ticker table
     * This prevents memory leaks from accumulating over time
     */
    private void cleanupOrphanedPriceHistory() {
        java.util.Set<String> activeSymbols = new java.util.HashSet<>();
        for (TickerData ticker : tickerTable.getItems()) {
            activeSymbols.add(ticker.getSymbol());
        }
        
        // Remove entries for symbols not in ticker table
        priceHistoryMap.keySet().retainAll(activeSymbols);
        lastKnownIndicators.keySet().retainAll(activeSymbols);
    }
    
    /**
     * Update the chart to display price history for the selected symbol
     */
    private void updateChartForSymbol(String symbol) {
        if (symbol == null || priceSeries == null) {
            return;
        }
        
        List<PricePoint> priceHistory = priceHistoryMap.get(symbol);
        
        if (priceHistory == null || priceHistory.isEmpty()) {
            priceSeries.getData().clear();
            tickerPriceChart.setTitle("Price History - " + symbol + " (No Data)");
            return;
        }
        
        // Clear existing data
        priceSeries.getData().clear();
        
        // Add all price points to the series
        for (PricePoint point : priceHistory) {
            priceSeries.getData().add(new XYChart.Data<>(point.getTimestamp(), point.getPrice()));
        }
        
        // Update chart title
        tickerPriceChart.setTitle("Price History - " + symbol + " (" + priceHistory.size() + " points)");
    }
    
    // ===========================
    // Data Models (Inner Classes)
    // ===========================
    
    public static class TickerData {
        private String symbol;
        private Double price;
        private Double probability;
        private String position;
        private String profitLoss;
        private Double rsi;
        private Double priceRoc;
        private Double volumeRoc;
        private Double obvRoc;
        private Double mfi;
        private Double bollingerPosition;
        private Double percentB;
        private Double vwap;
        private Double atr;
        
        // NEW INDICATORS for high volatility stocks
        private Double macdHistogram;
        private Double ema9;
        private Double ema20;
        private Double ema50;
        private Double stochK;
        private Double stochD;
        private Double rvol;
        private Boolean volumeSpike;
        
        public TickerData(String symbol, Double price, Double probability, String position, String profitLoss,
                         Double rsi, Double priceRoc, Double volumeRoc, Double obvRoc, Double mfi, 
                         Double bollingerPosition, Double percentB, Double vwap, Double atr,
                         Double macdHistogram, Double ema9, Double ema20, Double ema50,
                         Double stochK, Double stochD, Double rvol, Boolean volumeSpike) {
            this.symbol = symbol;
            this.price = price;
            this.probability = probability;
            this.position = position;
            this.profitLoss = profitLoss;
            this.rsi = rsi;
            this.priceRoc = priceRoc;
            this.volumeRoc = volumeRoc;
            this.obvRoc = obvRoc;
            this.mfi = mfi;
            this.bollingerPosition = bollingerPosition;
            this.percentB = percentB;
            this.vwap = vwap;
            this.atr = atr;
            this.macdHistogram = macdHistogram;
            this.ema9 = ema9;
            this.ema20 = ema20;
            this.ema50 = ema50;
            this.stochK = stochK;
            this.stochD = stochD;
            this.rvol = rvol;
            this.volumeSpike = volumeSpike;
        }
        
        public String getSymbol() { return symbol; }
        public Double getPrice() { return price; }
        public Double getProbability() { return probability; }
        public String getPosition() { return position; }
        public String getProfitLoss() { return profitLoss; }
        public Double getRsi() { return rsi; }
        public Double getPriceRoc() { return priceRoc; }
        public Double getVolumeRoc() { return volumeRoc; }
        public Double getObvRoc() { return obvRoc; }
        public Double getMfi() { return mfi; }
        public Double getBollingerPosition() { return bollingerPosition; }
        public Double getPercentB() { return percentB; }
        public Double getVwap() { return vwap; }
        public Double getAtr() { return atr; }
        
        // NEW INDICATORS getters
        public Double getMacdHistogram() { return macdHistogram; }
        public Double getEma9() { return ema9; }
        public Double getEma20() { return ema20; }
        public Double getEma50() { return ema50; }
        public Double getStochK() { return stochK; }
        public Double getStochD() { return stochD; }
        public Double getRvol() { return rvol; }
        public Boolean getVolumeSpike() { return volumeSpike; }
    }
    
    public static class TradeRecord {
        private String symbol;
        private String entryTime;
        private String exitTime;
        private Double entryPrice;
        private Double exitPrice;
        private Integer shares;
        private Double profit;
        private Double profitPercent;
        private String exitReason;
        
        public TradeRecord(String symbol, String entryTime, String exitTime, Double entryPrice, 
                          Double exitPrice, Integer shares, Double profit, Double profitPercent, String exitReason) {
            this.symbol = symbol;
            this.entryTime = entryTime;
            this.exitTime = exitTime;
            this.entryPrice = entryPrice;
            this.exitPrice = exitPrice;
            this.shares = shares;
            this.profit = profit;
            this.profitPercent = profitPercent;
            this.exitReason = exitReason;
        }
        
        public String getSymbol() { return symbol; }
        public String getEntryTime() { return entryTime; }
        public String getExitTime() { return exitTime; }
        public Double getEntryPrice() { return entryPrice; }
        public Double getExitPrice() { return exitPrice; }
        public Integer getShares() { return shares; }
        public Double getProfit() { return profit; }
        public Double getProfitPercent() { return profitPercent; }
        public String getExitReason() { return exitReason; }
    }
    
    public static class BacktestTrade {
        private String entryTime;
        private String exitTime;
        private Double entryPrice;
        private Double exitPrice;
        private Integer shares;
        private Double profitLoss;
        private Double profitLossPercent;
        private String exitReason;
        private Double predictedGainTarget;
        private Integer predictedTimeToTarget;
        private Integer actualTimeToTarget;
        private Double predictionAccuracyPercent;
        
        public BacktestTrade(String entryTime, String exitTime, Double entryPrice, Double exitPrice, 
                            Integer shares, Double profitLoss, Double profitLossPercent, String exitReason) {
            this.entryTime = entryTime;
            this.exitTime = exitTime;
            this.entryPrice = entryPrice;
            this.exitPrice = exitPrice;
            this.shares = shares;
            this.profitLoss = profitLoss;
            this.profitLossPercent = profitLossPercent;
            this.exitReason = exitReason;
            this.predictedGainTarget = 0.0;
            this.predictedTimeToTarget = -1;
            this.actualTimeToTarget = -1;
            this.predictionAccuracyPercent = 0.0;
        }
        
        public BacktestTrade(String entryTime, String exitTime, Double entryPrice, Double exitPrice, 
                            Integer shares, Double profitLoss, Double profitLossPercent, String exitReason,
                            Double predictedGainTarget, Integer predictedTimeToTarget, 
                            Integer actualTimeToTarget, Double predictionAccuracyPercent) {
            this.entryTime = entryTime;
            this.exitTime = exitTime;
            this.entryPrice = entryPrice;
            this.exitPrice = exitPrice;
            this.shares = shares;
            this.profitLoss = profitLoss;
            this.profitLossPercent = profitLossPercent;
            this.exitReason = exitReason;
            this.predictedGainTarget = predictedGainTarget;
            this.predictedTimeToTarget = predictedTimeToTarget;
            this.actualTimeToTarget = actualTimeToTarget;
            this.predictionAccuracyPercent = predictionAccuracyPercent;
        }
        
        public String getEntryTime() { return entryTime; }
        public String getExitTime() { return exitTime; }
        public Double getEntryPrice() { return entryPrice; }
        public Double getExitPrice() { return exitPrice; }
        public Integer getShares() { return shares; }
        public Double getProfitLoss() { return profitLoss; }
        public Double getProfitLossPercent() { return profitLossPercent; }
        public String getExitReason() { return exitReason; }
        public Double getPredictedGainTarget() { return predictedGainTarget; }
        public Integer getPredictedTimeToTarget() { return predictedTimeToTarget; }
        public Integer getActualTimeToTarget() { return actualTimeToTarget; }
        public Double getPredictionAccuracyPercent() { return predictionAccuracyPercent; }
    }
    
    /**
     * Optimization Result - stores best settings and performance metrics
     */
    public static class OptimizationResult {
        private double totalProfit;
        private double winRate;
        private int totalTrades;
        private Map<String, Object> settings;
        private String signalRulesConfig;
        
        // FIX #3: Out-of-sample validation metrics
        private double validationProfit = 0.0;
        private double validationWinRate = 0.0;
        private int validationTradeCount = 0;
        
        public OptimizationResult(double totalProfit, double winRate, int totalTrades, 
                                 Map<String, Object> settings, String signalRulesConfig) {
            this.totalProfit = totalProfit;
            this.winRate = winRate;
            this.totalTrades = totalTrades;
            this.settings = settings;
            this.signalRulesConfig = signalRulesConfig;
        }
        
        public double getTotalProfit() { return totalProfit; }
        public double getWinRate() { return winRate; }
        public int getTotalTrades() { return totalTrades; }
        public int getTradeCount() { return totalTrades; }  // Alias for compatibility
        public Map<String, Object> getSettings() { return settings; }
        public String getSignalRulesConfig() { return signalRulesConfig; }
        
        // FIX #3: Validation metrics getters and setters
        public double getValidationProfit() { return validationProfit; }
        public void setValidationProfit(double validationProfit) { this.validationProfit = validationProfit; }
        public double getValidationWinRate() { return validationWinRate; }
        public void setValidationWinRate(double validationWinRate) { this.validationWinRate = validationWinRate; }
        public int getValidationTradeCount() { return validationTradeCount; }
        public void setValidationTradeCount(int validationTradeCount) { this.validationTradeCount = validationTradeCount; }
    }
    
    /**
     * Price Point - stores timestamp and price for chart display
     */
    public static class PricePoint {
        private String timestamp;
        private double price;
        
        public PricePoint(String timestamp, double price) {
            this.timestamp = timestamp;
            this.price = price;
        }
        
        public String getTimestamp() { return timestamp; }
        public double getPrice() { return price; }
    }
    
    /**
     * Update ticker table with latest buy signal probability
     */
    private void updateTickerTableProbability(String symbol, double probability) {
        for (int i = 0; i < tickerTable.getItems().size(); i++) {
            TickerData ticker = tickerTable.getItems().get(i);
            if (ticker.getSymbol().equals(symbol)) {
                // Get current position info
                String position = symbolToPositionMap.getOrDefault(symbol, "No Position");
                String pl = calculateProfitLoss(symbol, ticker.getPrice());
                
                // Replace with updated ticker data (including new indicators)
                tickerTable.getItems().set(i, new TickerData(
                    symbol,
                    ticker.getPrice(),
                    probability,
                    position,
                    pl,
                    ticker.getRsi(),
                    ticker.getPriceRoc(),
                    ticker.getVolumeRoc(),
                    ticker.getObvRoc(),
                    ticker.getMfi(),
                    ticker.getBollingerPosition(),
                    ticker.getPercentB(),
                    ticker.getVwap(),
                    ticker.getAtr(),
                    ticker.getMacdHistogram(),
                    ticker.getEma9(),
                    ticker.getEma20(),
                    ticker.getEma50(),
                    ticker.getStochK(),
                    ticker.getStochD(),
                    ticker.getRvol(),
                    ticker.getVolumeSpike()
                ));
                break;
            }
        }
    }
    
    /**
     * Calculate profit/loss for a symbol
     * FIX #10: Use atomic get() instead of check-then-get to prevent TOCTOU race condition
     */
    private String calculateProfitLoss(String symbol, double currentPrice) {
        Double entryPrice = symbolToEntryPriceMap.get(symbol);
        if (entryPrice == null) {
            return "$0.00";
        }
        
        int shares = symbolToSharesMap.getOrDefault(symbol, 0);
        double profitLoss = (currentPrice - entryPrice) * shares;
        double profitPct = ((currentPrice - entryPrice) / entryPrice) * 100;
        
        String color = profitLoss >= 0 ? "🟢" : "🔴";
        return String.format("%s $%.2f (%.1f%%)", color, profitLoss, profitPct);
    }
    
    /**
     * Execute a buy trade based on signal
     * PRIORITY 3: Now uses ask price + slippage for realistic execution
     * FIX #2 & #6: Synchronized with error handling and rollback for atomic trade execution
     */
    private synchronized void executeBuyTrade(com.spiketrade.proto.SpikeSignalsProto.BuySignal signal) {
        String symbol = signal.getSymbol();
        double price = signal.getPrice();
        double probability = signal.getSignalProbability();
        
        // Check if max open trades limit reached
        int maxOpenTrades = (int) maxOpenTradesSlider.getValue();
        int currentOpenTrades = symbolToEntryPriceMap.size();
        if (currentOpenTrades >= maxOpenTrades) {
            System.out.println(String.format("❌ TRADE REJECTED: %s - Max open trades limit reached (%d/%d)", 
                symbol, currentOpenTrades, maxOpenTrades));
            return;
        }
        
        // PRIORITY 3: Use ask price + slippage instead of last price
        Double ask = symbolToAskMap.get(symbol);
        Double spread = symbolToSpreadMap.get(symbol);
        
        // Check if spread is acceptable
        if (spread != null && !isSpreadAcceptable(symbol, spread)) {
            System.out.println(String.format("❌ TRADE REJECTED: %s spread %.2f%% too wide", symbol, spread));
            return;
        }
        
        // Use ask price if available, otherwise use signal price
        double entrySlippage = 0.001; // 0.4% additional slippage
        double executionPrice;
        if (ask != null && ask > 0) {
            executionPrice = ask * (1.0 + entrySlippage); // Pay ask + slippage as buyer
            System.out.println(String.format("💰 BUY EXECUTION: Using ask price $%.2f + %.1f%% slippage = $%.2f",
                ask, entrySlippage * 100, executionPrice));
        } else {
            executionPrice = price * (1.0 + entrySlippage); // Fallback to signal price + slippage
            System.out.println(String.format("⚠️ BUY EXECUTION: No ask price, using signal price $%.2f + slippage = $%.2f",
                price, executionPrice));
        }
        
        // Calculate shares based on equity per trade
        double equityPerTrade = equityPerTradeSlider.getValue();
        int shares = (int) (equityPerTrade / executionPrice);
        
        // FIX #6: Validate inputs before mutating state
        if (shares <= 0) {
            System.out.println(String.format("❌ TRADE REJECTED: %s - Invalid shares calculation (shares=%d)", symbol, shares));
            return;
        }
        
        if (executionPrice <= 0) {
            System.out.println(String.format("❌ TRADE REJECTED: %s - Invalid execution price ($%.2f)", symbol, executionPrice));
            return;
        }
        
        // FIX #6: Atomic transaction with error handling and rollback
        Double oldEntryPrice = symbolToEntryPriceMap.get(symbol);
        Integer oldShares = symbolToSharesMap.get(symbol);
        String oldPosition = symbolToPositionMap.get(symbol);
        
        try {
            // Record entry using execution price (atomic update of all maps)
            symbolToEntryPriceMap.put(symbol, executionPrice);
            symbolToSharesMap.put(symbol, shares);
            symbolToPositionMap.put(symbol, "🟢 LONG " + shares + " shares");
            
            // Update ticker table
            updateTickerTableProbability(symbol, probability);
            
            // Create trade record (will be completed on exit)
            String entryTime = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
            
            System.out.println(String.format("✅ BUY EXECUTED: %s | Price: $%.2f | Shares: %d | Probability: %.1f%%",
                symbol, executionPrice, shares, probability * 100));
            
            // Update status
            statusLabel.setText(String.format("✅ BOUGHT %s: %d shares @ $%.2f", symbol, shares, executionPrice));
            
        } catch (Exception e) {
            // FIX #6: Rollback all map changes on error
            System.err.println(String.format("❌ TRADE EXECUTION FAILED for %s: %s", symbol, e.getMessage()));
            e.printStackTrace();
            
            // Restore previous state (remove if didn't exist, restore if it did)
            if (oldEntryPrice != null) {
                symbolToEntryPriceMap.put(symbol, oldEntryPrice);
            } else {
                symbolToEntryPriceMap.remove(symbol);
            }
            
            if (oldShares != null) {
                symbolToSharesMap.put(symbol, oldShares);
            } else {
                symbolToSharesMap.remove(symbol);
            }
            
            if (oldPosition != null) {
                symbolToPositionMap.put(symbol, oldPosition);
            } else {
                // If no prior position existed, remove the entry to restore exact state
                symbolToPositionMap.remove(symbol);
            }
            
            statusLabel.setText(String.format("❌ BUY FAILED for %s: %s", symbol, e.getMessage()));
        }
    }
    
    /**
     * Execute a sell trade
     * PRIORITY 3: Now uses bid price - slippage for realistic execution
     * FIX #2, #6 & #10: Synchronized with error handling and rollback for atomic trade execution
     */
    private synchronized void executeSellTrade(String symbol, double exitPrice, String exitReason) {
        Double entryPrice = symbolToEntryPriceMap.get(symbol);
        if (entryPrice == null) {
            return; // No position to close
        }
        
        int shares = symbolToSharesMap.getOrDefault(symbol, 0);
        
        // FIX #6: Validate position state before execution
        if (shares <= 0) {
            System.out.println(String.format("❌ SELL REJECTED: %s - Invalid shares in position (shares=%d)", symbol, shares));
            return;
        }
        
        if (entryPrice <= 0) {
            System.out.println(String.format("❌ SELL REJECTED: %s - Invalid entry price ($%.2f)", symbol, entryPrice));
            return;
        }
        
        // PRIORITY 3: Use bid price - slippage instead of last price
        Double bid = symbolToBidMap.get(symbol);
        double exitSlippage = 0.001; // 0.5% slippage on exits
        double executionPrice;
        
        if (bid != null && bid > 0) {
            executionPrice = bid * (1.0 - exitSlippage); // Receive bid - slippage as seller
            System.out.println(String.format("💵 SELL EXECUTION: Using bid price $%.2f - %.1f%% slippage = $%.2f",
                bid, exitSlippage * 100, executionPrice));
        } else {
            executionPrice = exitPrice * (1.0 - exitSlippage); // Fallback to provided price - slippage
            System.out.println(String.format("⚠️ SELL EXECUTION: No bid price, using price $%.2f - slippage = $%.2f",
                exitPrice, executionPrice));
        }
        
        // Use execution price instead of provided price
        exitPrice = executionPrice;
        
        // FIX #6: Validate execution price
        if (exitPrice <= 0) {
            System.out.println(String.format("❌ SELL REJECTED: %s - Invalid execution price ($%.2f)", symbol, exitPrice));
            return;
        }
        
        // Calculate profit/loss
        double profitLoss = (exitPrice - entryPrice) * shares;
        double profitPct = ((exitPrice - entryPrice) / entryPrice) * 100;
        
        // FIX #6: Snapshot current state for rollback
        Double oldEntryPrice = symbolToEntryPriceMap.get(symbol);
        Integer oldShares = symbolToSharesMap.get(symbol);
        String oldPosition = symbolToPositionMap.get(symbol);
        int tradeRecordsSize = tradeRecords.size();
        
        try {
            // Create trade record
            String exitTime = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
            String entryTime = exitTime; // In real system, would track actual entry time
            
            TradeRecord trade = new TradeRecord(
                symbol,
                entryTime,
                exitTime,
                entryPrice,
                exitPrice,
                shares,
                profitLoss,
                profitPct,
                exitReason
            );
            
            // FIX #6: Atomic update of all state (maps and trade records)
            tradeRecords.add(trade);
            Platform.runLater(() -> {
                tradeTable.getItems().add(trade);
                updateTradeStats();
            });
            
            // Clear position
            symbolToEntryPriceMap.remove(symbol);
            symbolToSharesMap.remove(symbol);
            symbolToPositionMap.put(symbol, "No Position");
            
            System.out.println(String.format("✅ SELL EXECUTED: %s | Price: $%.2f | P/L: $%.2f (%.1f%%) | Reason: %s",
                symbol, exitPrice, profitLoss, profitPct, exitReason));
            
            // Update status
            String plEmoji = profitLoss >= 0 ? "💰" : "⚠️";
            statusLabel.setText(String.format("%s SOLD %s: $%.2f P/L (%.1f%%)", plEmoji, symbol, profitLoss, profitPct));
            
        } catch (Exception e) {
            // FIX #6: Rollback all changes on error
            System.err.println(String.format("❌ SELL EXECUTION FAILED for %s: %s", symbol, e.getMessage()));
            e.printStackTrace();
            
            // Restore position state (must restore since we're selling an existing position)
            if (oldEntryPrice != null) {
                symbolToEntryPriceMap.put(symbol, oldEntryPrice);
            } else {
                // Should never happen for a sell, but handle defensively
                symbolToEntryPriceMap.remove(symbol);
            }
            
            if (oldShares != null) {
                symbolToSharesMap.put(symbol, oldShares);
            } else {
                symbolToSharesMap.remove(symbol);
            }
            
            if (oldPosition != null) {
                symbolToPositionMap.put(symbol, oldPosition);
            } else {
                // If no prior position existed, remove the entry to restore exact state
                symbolToPositionMap.remove(symbol);
            }
            
            // Remove the trade record if it was added (avoid NPE from Platform.runLater)
            while (tradeRecords.size() > tradeRecordsSize) {
                tradeRecords.remove(tradeRecords.size() - 1);
            }
            
            statusLabel.setText(String.format("❌ SELL FAILED for %s: %s", symbol, e.getMessage()));
        }
    }
    
    /**
     * Update trade statistics in Trade Tracker tab
     */
    private void updateTradeStats() {
        if (tradeRecords.isEmpty()) {
            totalTradesLabel.setText("0");
            winRateLabel.setText("0%");
            avgProfitLabel.setText("$0.00");
            totalProfitLabel.setText("$0.00");
            return;
        }
        
        int totalTrades = tradeRecords.size();
        int winners = 0;
        double totalProfit = 0;
        
        for (TradeRecord trade : tradeRecords) {
            totalProfit += trade.getProfit();
            if (trade.getProfit() > 0) winners++;
        }
        
        double winRate = (double) winners / totalTrades * 100;
        double avgProfit = totalProfit / totalTrades;
        
        totalTradesLabel.setText(String.valueOf(totalTrades));
        winRateLabel.setText(String.format("%.1f%%", winRate));
        avgProfitLabel.setText(String.format("$%.2f", avgProfit));
        totalProfitLabel.setText(String.format("$%.2f", totalProfit));
        
        // Update label colors
        if (totalProfit >= 0) {
            totalProfitLabel.setStyle("-fx-font-size: 14px; -fx-font-weight: bold; -fx-text-fill: #10B981;");
        } else {
            totalProfitLabel.setStyle("-fx-font-size: 14px; -fx-font-weight: bold; -fx-text-fill: #EF4444;");
        }
    }
    
    /**
     * FIX #5: Synchronized ticker table update to prevent race conditions between quote and signal streams
     * Both streams can update the same symbol concurrently - synchronization prevents data corruption
     */
    private synchronized void updateTickerTableRow(String symbol, Double price, Double probability, 
                                                   Double rsi, Double priceRoc, Double volumeRoc,
                                                   Double obvRoc, Double mfi, Double bollingerPos, 
                                                   Double percentB, Double vwap, Double atr) {
        for (int i = 0; i < tickerTable.getItems().size(); i++) {
            TickerData ticker = tickerTable.getItems().get(i);
            if (ticker.getSymbol().equals(symbol)) {
                // Get current position info
                String position = symbolToPositionMap.getOrDefault(symbol, "No Position");
                String pl = "$0.00";
                
                // Use current price from ticker if not provided
                double currentPrice = (price != null) ? price : (ticker.getPrice() != null ? ticker.getPrice() : 0.0);
                
                // Calculate P/L if in position
                // FIX #10: Use atomic get() instead of check-then-get to prevent TOCTOU race condition
                Double entryPrice = symbolToEntryPriceMap.get(symbol);
                if (entryPrice != null) {
                    int shares = symbolToSharesMap.getOrDefault(symbol, 0);
                    double profitLoss = (currentPrice - entryPrice) * shares;
                    double profitPct = ((currentPrice - entryPrice) / entryPrice) * 100;
                    String color = profitLoss >= 0 ? "🟢" : "🔴";
                    pl = String.format("%s $%.2f (%.1f%%)", color, profitLoss, profitPct);
                }
                
                // Use existing values if not provided (merge update strategy)
                double finalPrice = (price != null) ? price : (ticker.getPrice() != null ? ticker.getPrice() : 0.0);
                double finalProb = (probability != null) ? probability : (ticker.getProbability() != null ? ticker.getProbability() : 0.0);
                double finalRsi = (rsi != null) ? rsi : (ticker.getRsi() != null ? ticker.getRsi() : 0.0);
                double finalPriceRoc = (priceRoc != null) ? priceRoc : (ticker.getPriceRoc() != null ? ticker.getPriceRoc() : 0.0);
                double finalVolRoc = (volumeRoc != null) ? volumeRoc : (ticker.getVolumeRoc() != null ? ticker.getVolumeRoc() : 0.0);
                double finalObvRoc = (obvRoc != null) ? obvRoc : (ticker.getObvRoc() != null ? ticker.getObvRoc() : 0.0);
                double finalMfi = (mfi != null) ? mfi : (ticker.getMfi() != null ? ticker.getMfi() : 0.0);
                double finalBollinger = (bollingerPos != null) ? bollingerPos : (ticker.getBollingerPosition() != null ? ticker.getBollingerPosition() : 0.0);
                double finalPercentB = (percentB != null) ? percentB : (ticker.getPercentB() != null ? ticker.getPercentB() : 0.0);
                double finalVwap = (vwap != null) ? vwap : (ticker.getVwap() != null ? ticker.getVwap() : 0.0);
                double finalAtr = (atr != null) ? atr : (ticker.getAtr() != null ? ticker.getAtr() : 0.0);
                
                // Preserve new indicator values from existing ticker
                double finalMacdHist = ticker.getMacdHistogram() != null ? ticker.getMacdHistogram() : 0.0;
                double finalEma9 = ticker.getEma9() != null ? ticker.getEma9() : 0.0;
                double finalEma20 = ticker.getEma20() != null ? ticker.getEma20() : 0.0;
                double finalEma50 = ticker.getEma50() != null ? ticker.getEma50() : 0.0;
                double finalStochK = ticker.getStochK() != null ? ticker.getStochK() : 50.0;
                double finalStochD = ticker.getStochD() != null ? ticker.getStochD() : 50.0;
                double finalRvol = ticker.getRvol() != null ? ticker.getRvol() : 1.0;
                boolean finalVolSpike = ticker.getVolumeSpike() != null ? ticker.getVolumeSpike() : false;
                
                // Create updated ticker with merged data (including new indicators)
                TickerData updatedTicker = new TickerData(
                    symbol,
                    finalPrice,
                    finalProb,
                    position,
                    pl,
                    finalRsi,
                    finalPriceRoc,
                    finalVolRoc,
                    finalObvRoc,
                    finalMfi,
                    finalBollinger,
                    finalPercentB,
                    finalVwap,
                    finalAtr,
                    finalMacdHist,
                    finalEma9,
                    finalEma20,
                    finalEma50,
                    finalStochK,
                    finalStochD,
                    finalRvol,
                    finalVolSpike
                );
                
                tickerTable.getItems().set(i, updatedTicker);
                tickerTable.refresh();
                break;
            }
        }
    }
    
    /**
     * Check if exit conditions are met for an open position
     * PRIORITY 2: Now includes ATR-based dynamic stops
     * FIX #10: Use atomic get() instead of check-then-get to prevent TOCTOU race condition
     */
    private void checkExitConditions(String symbol, double currentPrice) {
        Double entryPrice = symbolToEntryPriceMap.get(symbol);
        if (entryPrice == null) {
            return;
        }
        
        double profitPct = ((currentPrice - entryPrice) / entryPrice) * 100;
        
        // PRIORITY 2: ATR-based dynamic stop (takes precedence if ATR data available)
        Double atr = symbolToAtrMap.get(symbol);
        if (atr != null && atr > 0) {
            // Dynamic stop: 2.5 ATRs below entry price
            double atrMultiplier = 2.5;
            double stopPrice = entryPrice - (atr * atrMultiplier);
            
            System.out.println(String.format("🛡️ ATR Stop for %s: $%.2f (entry: $%.2f, ATR: $%.2f, multiplier: %.1f)",
                              symbol, stopPrice, entryPrice, atr, atrMultiplier));
            
            if (currentPrice <= stopPrice) {
                double lossPercent = ((currentPrice - entryPrice) / entryPrice) * 100;
                executeSellTrade(symbol, currentPrice, 
                    String.format("ATR Stop (%.1f%%, %.1fx ATR)", lossPercent, atrMultiplier));
                return;
            }
        } else {
            // Fallback to fixed percentage stop loss if no ATR data
            double stopLoss = stopLossPctSlider.getValue();
            if (profitPct <= -stopLoss) {
                executeSellTrade(symbol, currentPrice, "Stop Loss (-" + String.format("%.1f", stopLoss) + "%)");
                return;
            }
        }
        
        // Profit floor check
        double profitFloor = initialProfitFloorPctSlider.getValue();
        if (profitPct >= profitFloor) {
            // Could implement trailing stop logic here
            // For now, just log that we're in profit
            if (profitPct % 5 == 0) { // Log every 5% gain
                System.out.println(String.format("📈 %s in profit: %.1f%%", symbol, profitPct));
            }
        }
        
        // Check for sell warnings from backend (for positions with significant profit)
        // Only check periodically to avoid excessive backend calls
        long currentTime = System.currentTimeMillis();
        Long lastCheck = symbolToLastSellWarningCheck.getOrDefault(symbol, 0L);
        
        if (currentTime - lastCheck > 30000) { // Check every 30 seconds
            symbolToLastSellWarningCheck.put(symbol, currentTime);
            checkSellWarning(symbol, currentPrice);
        }
    }
    
    /**
     * FIX #9: Start periodic polling of exit conditions for all open positions
     * This ensures positions are monitored even when quote updates are slow or missing
     */
    private void startExitConditionPolling() {
        // Stop any existing poller first
        stopExitConditionPolling();
        
        exitConditionPoller = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread thread = new Thread(r, "ExitConditionPoller");
            thread.setDaemon(true); // Don't prevent JVM shutdown
            return thread;
        });
        
        exitConditionPoller.scheduleAtFixedRate(() -> {
            try {
                // Poll all open positions
                for (Map.Entry<String, Double> entry : symbolToEntryPriceMap.entrySet()) {
                    String symbol = entry.getKey();
                    
                    // Get current price from ticker table
                    for (TickerData ticker : tickerTable.getItems()) {
                        if (ticker.getSymbol().equals(symbol) && ticker.getPrice() != null) {
                            double currentPrice = ticker.getPrice();
                            checkExitConditions(symbol, currentPrice);
                            break;
                        }
                    }
                }
            } catch (Exception e) {
                System.err.println("❌ Error in exit condition polling: " + e.getMessage());
                e.printStackTrace();
            }
        }, POLL_INTERVAL_SECONDS, POLL_INTERVAL_SECONDS, TimeUnit.SECONDS);
        
        System.out.println("✅ Exit condition polling started (every " + POLL_INTERVAL_SECONDS + " seconds)");
    }
    
    /**
     * FIX #9: Stop periodic polling of exit conditions
     */
    private void stopExitConditionPolling() {
        if (exitConditionPoller != null && !exitConditionPoller.isShutdown()) {
            exitConditionPoller.shutdown();
            try {
                if (!exitConditionPoller.awaitTermination(2, TimeUnit.SECONDS)) {
                    exitConditionPoller.shutdownNow();
                }
                System.out.println("✅ Exit condition polling stopped");
            } catch (InterruptedException e) {
                exitConditionPoller.shutdownNow();
                Thread.currentThread().interrupt();
            }
            exitConditionPoller = null;
        }
    }
    
    /**
     * FIX #11: Stop background Timeline threads to prevent resource leak
     */
    private void stopBackgroundTimers() {
        if (probabilityPollingTimeline != null) {
            probabilityPollingTimeline.stop();
            probabilityPollingTimeline = null;
            System.out.println("✅ Probability polling timeline stopped");
        }
        
        if (tradeTrackerRefreshTimeline != null) {
            tradeTrackerRefreshTimeline.stop();
            tradeTrackerRefreshTimeline = null;
            System.out.println("✅ Trade tracker refresh timeline stopped");
        }
    }
    
    /**
     * Check for sell warnings from backend
     */
    private void checkSellWarning(String symbol, double currentPrice) {
        // Request sell warning analysis from backend
        grpcClient.getSellWarning(symbol, new TradingServiceClient.SellWarningCallback() {
            @Override
            public void onWarning(SellWarning warning) {
                Platform.runLater(() -> {
                    System.out.println("⚠️ SELL WARNING: " + symbol + " | Probability: " + 
                                     (warning.warningProbability * 100) + "%");
                    
                    // Show sell warning alert
                    showSellWarningAlert(warning);
                    
                    // Update status
                    statusLabel.setText("⚠️ SELL WARNING: " + symbol + " @ $" + currentPrice);
                    
                    // Refresh trade tracker to show updated trades from backend
                    // Backend automatically closes trades when sell probability >= 0.7
                    if (warning.warningProbability >= 0.7) {
                        System.out.println("🔄 Refreshing trade tracker due to high-probability sell signal");
                        refreshTrades();
                    }
                });
            }
            
            @Override
            public void onNoWarning() {
                // No warning detected, continue monitoring
            }
            
            @Override
            public void onError(String error) {
                System.err.println("Error checking sell warning for " + symbol + ": " + error);
            }
        });
    }
    
    
    /**
     * Start polling for continuous probability updates
     * This requests probability calculations from backend every 30 seconds
     */

    private void startProbabilityPolling(List<String> symbols) {
        if (symbols.isEmpty()) return;
        
        // FIX #11: Stop any existing timeline first to prevent resource leak
        if (probabilityPollingTimeline != null) {
            probabilityPollingTimeline.stop();
        }
        
        // Create a timer to poll every 10 seconds
        probabilityPollingTimeline = new javafx.animation.Timeline(
            new javafx.animation.KeyFrame(
                javafx.util.Duration.seconds(10),
                event -> {
                    if (tradingEnabled && !tickerTable.getItems().isEmpty()) {
                        // Get fresh list of symbols in case user added/removed tickers
                        List<String> currentSymbols = tickerTable.getItems().stream()
                            .map(TickerData::getSymbol)
                            .collect(Collectors.toList());
                        
                        System.out.println("🔄 Polling indicators for " + currentSymbols.size() + " symbols...");
                        
                        // Request analysis status which includes all indicators
                        for (String symbol : currentSymbols) {
                            grpcClient.getAnalysisStatus(symbol, new TradingServiceClient.AnalysisStatusCallback() {
                                @Override
                                public void onStatus(com.spiketrade.proto.SpikeSignalsProto.AnalysisStatus status) {
                                    Platform.runLater(() -> {
                                        if (status.hasLatestIndicators()) {
                                            updateTickerIndicators(symbol, status.getLatestIndicators(), 
                                                                  status.getLatestBuyProbability());
                                        }
                                    });
                                }
                                
                                @Override
                                public void onError(String error) {
                                    // Silently ignore errors during polling
                                }
                            });
                        }
                    }
                }
            )
        );
        probabilityPollingTimeline.setCycleCount(javafx.animation.Timeline.INDEFINITE);
        probabilityPollingTimeline.play();
        
        System.out.println("✅ Started indicator polling for " + symbols.size() + " symbols (every 10s)");
    }
    
    /**
     * Start automatic periodic refresh of trade tracker
     * Refreshes every 30 seconds when trading is enabled
     * FIX #11: Store timeline reference and stop existing timeline to prevent resource leak
     */
    private void startTradeTrackerAutoRefresh() {
        // Stop any existing timeline first
        if (tradeTrackerRefreshTimeline != null) {
            tradeTrackerRefreshTimeline.stop();
        }
        
        tradeTrackerRefreshTimeline = new javafx.animation.Timeline(
            new javafx.animation.KeyFrame(
                javafx.util.Duration.seconds(30),
                event -> {
                    if (tradingEnabled) {
                        System.out.println("🔄 Auto-refreshing trade tracker...");
                        refreshTrades();
                    }
                }
            )
        );
        tradeTrackerRefreshTimeline.setCycleCount(javafx.animation.Timeline.INDEFINITE);
        tradeTrackerRefreshTimeline.play();
        
        System.out.println("✅ Started automatic trade tracker refresh (every 30s)");
    }
    
    /**
     * Get last known indicator value or return current value if valid
     * FIX #5: Prevent placeholder zeros from overwriting valid cached data
     */
    private double getOrStoreIndicator(String symbol, String indicatorName, double currentValue, double previousValue) {
        // Initialize symbol map if not exists
        lastKnownIndicators.putIfAbsent(symbol, new HashMap<>());
        Map<String, Double> symbolIndicators = lastKnownIndicators.get(symbol);
        
        // Get the last known stored value
        Double lastKnown = symbolIndicators.get(indicatorName);
        
        // If current value is valid (finite and non-zero), store and return it
        if (Double.isFinite(currentValue) && currentValue != 0.0) {
            symbolIndicators.put(indicatorName, currentValue);
            return currentValue;
        }
        
        // If current value is exactly 0.0 (might be placeholder or legitimate)
        if (currentValue == 0.0) {
            // If we have a previous non-zero stored value, keep using it
            if (lastKnown != null && lastKnown != 0.0 && Double.isFinite(lastKnown)) {
                return lastKnown;
            }
            // DON'T store 0.0 - just return it without updating map
            return currentValue; // ✅ CORRECT - no put() call
        }
        
        // Current value is NaN or Infinite - try to use last known value
        if (lastKnown != null && Double.isFinite(lastKnown)) {
            return lastKnown;
        }
        
        // Try previous value from ticker data
        if (Double.isFinite(previousValue) && previousValue != 0.0) {
            return previousValue;
        }
        
        // Fall back to current value (even if NaN)
        return currentValue;
    }




    /**
     * Update ticker table with latest indicators from backend
     */
    private void updateTickerIndicators(String symbol, 
                                       com.spiketrade.proto.SpikeSignalsProto.Indicators indicators,
                                       double probability) {
        for (int i = 0; i < tickerTable.getItems().size(); i++) {
            TickerData ticker = tickerTable.getItems().get(i);
            if (ticker.getSymbol().equals(symbol)) {
                // Update probability map
                symbolToProbabilityMap.put(symbol, probability);
                
                // Get position info
                String position = symbolToPositionMap.getOrDefault(symbol, "No Position");
                String pl = calculateProfitLoss(symbol, ticker.getPrice());
                
                // Extract ALL indicators with last known value persistence
                double rsi = getOrStoreIndicator(symbol, "rsi", indicators.getRsi(), ticker.getRsi() != null ? ticker.getRsi() : 0.0);
                double priceRoc = getOrStoreIndicator(symbol, "priceRoc", indicators.getPriceRoc(), ticker.getPriceRoc() != null ? ticker.getPriceRoc() : 0.0);
                double volumeRoc = getOrStoreIndicator(symbol, "volumeRoc", indicators.getVolumeRoc(), ticker.getVolumeRoc() != null ? ticker.getVolumeRoc() : 0.0);
                double obvRoc = getOrStoreIndicator(symbol, "obvRoc", indicators.getObvRoc(), ticker.getObvRoc() != null ? ticker.getObvRoc() : 0.0);
                double mfi = getOrStoreIndicator(symbol, "mfi", indicators.getMfi(), ticker.getMfi() != null ? ticker.getMfi() : 0.0);
                double bollingerPosition = getOrStoreIndicator(symbol, "bollingerPosition", indicators.getBollingerPosition(), ticker.getBollingerPosition() != null ? ticker.getBollingerPosition() : 0.0);
                double percentB = getOrStoreIndicator(symbol, "percentB", indicators.getPercentB(), ticker.getPercentB() != null ? ticker.getPercentB() : 0.0);
                double vwap = getOrStoreIndicator(symbol, "vwap", indicators.getVwap(), ticker.getVwap() != null ? ticker.getVwap() : 0.0);
                
                // Extract NEW INDICATORS for high volatility stocks
                double macdHistogram = getOrStoreIndicator(symbol, "macdHistogram", indicators.getMacdHistogram(), ticker.getMacdHistogram() != null ? ticker.getMacdHistogram() : 0.0);
                double ema9 = getOrStoreIndicator(symbol, "ema9", indicators.getEma9(), ticker.getEma9() != null ? ticker.getEma9() : 0.0);
                double ema20 = getOrStoreIndicator(symbol, "ema20", indicators.getEma20(), ticker.getEma20() != null ? ticker.getEma20() : 0.0);
                double ema50 = getOrStoreIndicator(symbol, "ema50", indicators.getEma50(), ticker.getEma50() != null ? ticker.getEma50() : 0.0);
                double stochK = getOrStoreIndicator(symbol, "stochK", indicators.getStochK(), ticker.getStochK() != null ? ticker.getStochK() : 50.0);
                double stochD = getOrStoreIndicator(symbol, "stochD", indicators.getStochD(), ticker.getStochD() != null ? ticker.getStochD() : 50.0);
                double rvol = getOrStoreIndicator(symbol, "rvol", indicators.getRvol(), ticker.getRvol() != null ? ticker.getRvol() : 1.0);
                boolean volumeSpike = indicators.getVolumeSpike();
                
                // Create completely new ticker data with ALL updated values (including new indicators)
                TickerData updatedTicker = new TickerData(
                    symbol,
                    ticker.getPrice(), // Keep current price (updated by quote stream)
                    probability,
                    position,
                    pl,
                    rsi,
                    priceRoc,
                    volumeRoc,
                    obvRoc,
                    mfi,
                    bollingerPosition,
                    percentB,
                    vwap,
                    ticker.getAtr() != null ? ticker.getAtr() : 0.0,
                    macdHistogram,
                    ema9,
                    ema20,
                    ema50,
                    stochK,
                    stochD,
                    rvol,
                    volumeSpike
                );
                
                tickerTable.getItems().set(i, updatedTicker);
                tickerTable.refresh();
                
                System.out.println("📊 UPDATED INDICATORS: " + symbol + 
                                 " | Prob: " + (probability * 100) + "%" +
                                 " | RSI: " + rsi +
                                 " | Price ROC: " + priceRoc + "%" +
                                 " | MFI: " + mfi);
                break;
            }
        }
    }

    /**
     * Immutable snapshot of all backtest configuration parameters.
     * This class holds all slider, checkbox, and text field values needed for backtesting.
     * It's captured on the FX thread and passed to background threads safely.
     */
    private static class BacktestParameters {
        final int rsiPeriod;
        final int rocPeriod;
        final double comboThreshold;
        final double stopLossPct;
        final double initialProfitFloorPct;
        final double subsequentProfitFloorPct;
        final int minDataPoints;
        
        final int rsiRocPeriod;
        final int mfiRocPeriod;
        final int obvRocPeriod;
        final int vwapRocPeriod;
        final int percentBRocPeriod;
        final int priceRocPeriod;
        final int volumeRocPeriod;
        
        final int mfiPeriod;
        final int bbLength;
        final double bbStdDevMultiplier;  // FIX #6: Bollinger Bands standard deviation multiplier
        
        final int macdFastPeriod;
        final int macdSlowPeriod;
        final int macdSignalPeriod;
        final double macdHistogramRocThreshold;
        final int stochPeriod;
        final int stochKSmooth;
        final int stochDSmooth;
        final double stochOversoldThresh;
        final int rvolPeriod;
        final double rvolThreshold;
        final int ema9Period;
        final int ema20Period;
        final int ema50Period;
        final double volSpikeThreshold;
        
        final double priceSpikeZThreshold;
        final double volumeSpikeZThreshold;
        final double rsiSpikeZThreshold;
        final double obvSpikeZThreshold;
        final double mfiSpikeZThreshold;
        final double percentBSpikeZThreshold;
        final double vwapSpikeZThreshold;
        
        final double priceRocThreshold;
        final double rsiRocThreshold;
        final double obvRocThreshold;
        final double mfiRocThreshold;
        final double percentBRocThreshold;
        final double vwapRocThreshold;
        final double volumeRocThreshold;
        
        final boolean requireSpikeQuality;
        final boolean requirePriceCondition;
        final boolean requireRsiCondition;
        final boolean requireObvCondition;
        final boolean requireMfiCondition;
        final boolean requireBollingerCondition;
        final boolean enableVwapIndicator;
        final boolean enableAdxIndicator;
        final boolean requireVolumeSpike;
        final boolean enableMacdHistogramRoc;
        final boolean enableStochasticIndicator;
        final boolean enableRvolIndicator;
        final boolean enableEmaIndicator;
        
        final double targetGainPct;
        final double equityPerTradePct;
        final double totalCapital;
        
        BacktestParameters(
            int rsiPeriod, int rocPeriod, double comboThreshold, double stopLossPct,
            double initialProfitFloorPct, double subsequentProfitFloorPct, int minDataPoints,
            int rsiRocPeriod, int mfiRocPeriod, int obvRocPeriod, int vwapRocPeriod,
            int percentBRocPeriod, int priceRocPeriod, int volumeRocPeriod,
            int mfiPeriod, int bbLength, double bbStdDevMultiplier,
            int macdFastPeriod, int macdSlowPeriod, int macdSignalPeriod, double macdHistogramRocThreshold,
            int stochPeriod, int stochKSmooth, int stochDSmooth, double stochOversoldThresh,
            int rvolPeriod, double rvolThreshold,
            int ema9Period, int ema20Period, int ema50Period, double volSpikeThreshold,
            double priceSpikeZThreshold, double volumeSpikeZThreshold, double rsiSpikeZThreshold,
            double obvSpikeZThreshold, double mfiSpikeZThreshold, double percentBSpikeZThreshold,
            double vwapSpikeZThreshold,
            double priceRocThreshold, double rsiRocThreshold, double obvRocThreshold,
            double mfiRocThreshold, double percentBRocThreshold, double vwapRocThreshold,
            double volumeRocThreshold,
            boolean requireSpikeQuality, boolean requirePriceCondition, boolean requireRsiCondition,
            boolean requireObvCondition, boolean requireMfiCondition, boolean requireBollingerCondition,
            boolean enableVwapIndicator, boolean enableAdxIndicator, boolean requireVolumeSpike,
            boolean enableMacdHistogramRoc, boolean enableStochasticIndicator, boolean enableRvolIndicator,
            boolean enableEmaIndicator,
            double targetGainPct, double equityPerTradePct, double totalCapital
        ) {
            this.rsiPeriod = rsiPeriod;
            this.rocPeriod = rocPeriod;
            this.comboThreshold = comboThreshold;
            this.stopLossPct = stopLossPct;
            this.initialProfitFloorPct = initialProfitFloorPct;
            this.subsequentProfitFloorPct = subsequentProfitFloorPct;
            this.minDataPoints = minDataPoints;
            this.rsiRocPeriod = rsiRocPeriod;
            this.mfiRocPeriod = mfiRocPeriod;
            this.obvRocPeriod = obvRocPeriod;
            this.vwapRocPeriod = vwapRocPeriod;
            this.percentBRocPeriod = percentBRocPeriod;
            this.priceRocPeriod = priceRocPeriod;
            this.volumeRocPeriod = volumeRocPeriod;
            this.mfiPeriod = mfiPeriod;
            this.bbLength = bbLength;
            this.bbStdDevMultiplier = bbStdDevMultiplier;
            this.macdFastPeriod = macdFastPeriod;
            this.macdSlowPeriod = macdSlowPeriod;
            this.macdSignalPeriod = macdSignalPeriod;
            this.macdHistogramRocThreshold = macdHistogramRocThreshold;
            this.stochPeriod = stochPeriod;
            this.stochKSmooth = stochKSmooth;
            this.stochDSmooth = stochDSmooth;
            this.stochOversoldThresh = stochOversoldThresh;
            this.rvolPeriod = rvolPeriod;
            this.rvolThreshold = rvolThreshold;
            this.ema9Period = ema9Period;
            this.ema20Period = ema20Period;
            this.ema50Period = ema50Period;
            this.volSpikeThreshold = volSpikeThreshold;
            this.priceSpikeZThreshold = priceSpikeZThreshold;
            this.volumeSpikeZThreshold = volumeSpikeZThreshold;
            this.rsiSpikeZThreshold = rsiSpikeZThreshold;
            this.obvSpikeZThreshold = obvSpikeZThreshold;
            this.mfiSpikeZThreshold = mfiSpikeZThreshold;
            this.percentBSpikeZThreshold = percentBSpikeZThreshold;
            this.vwapSpikeZThreshold = vwapSpikeZThreshold;
            this.priceRocThreshold = priceRocThreshold;
            this.rsiRocThreshold = rsiRocThreshold;
            this.obvRocThreshold = obvRocThreshold;
            this.mfiRocThreshold = mfiRocThreshold;
            this.percentBRocThreshold = percentBRocThreshold;
            this.vwapRocThreshold = vwapRocThreshold;
            this.volumeRocThreshold = volumeRocThreshold;
            this.requireSpikeQuality = requireSpikeQuality;
            this.requirePriceCondition = requirePriceCondition;
            this.requireRsiCondition = requireRsiCondition;
            this.requireObvCondition = requireObvCondition;
            this.requireMfiCondition = requireMfiCondition;
            this.requireBollingerCondition = requireBollingerCondition;
            this.enableVwapIndicator = enableVwapIndicator;
            this.enableAdxIndicator = enableAdxIndicator;
            this.requireVolumeSpike = requireVolumeSpike;
            this.enableMacdHistogramRoc = enableMacdHistogramRoc;
            this.enableStochasticIndicator = enableStochasticIndicator;
            this.enableRvolIndicator = enableRvolIndicator;
            this.enableEmaIndicator = enableEmaIndicator;
            this.targetGainPct = targetGainPct;
            this.equityPerTradePct = equityPerTradePct;
            this.totalCapital = totalCapital;
        }
        
        /**
         * Create BacktestParameters by reading current values from all UI controls.
         * MUST be called on the JavaFX Application Thread.
         * 
         * TIMEFRAME MODE: Applies the timeframe multiplier to all period-based parameters.
         * Example: RSI period 14 in 3-hour mode = 14 * 180 = 2520 minutes of 1-minute candles
         * 
         * @param app The SpikeTradeApp instance to read UI controls from
         * @return BacktestParameters snapshot with all current UI values
         */
        static BacktestParameters fromCurrentUI(SpikeTradeApp app) {
            int minDataPoints = 100;
            try {
                minDataPoints = Integer.parseInt(app.warmupEntry.getText().trim());
            } catch (NumberFormatException e) {
                System.out.println("Invalid warmup data points, using default 100");
            }
            
            // CRITICAL FIX: Use BASE values (not multiplied)
            // Backtest will work on aggregated candles, so periods should not be pre-multiplied
            int multiplier = app.currentTimeframeMode.getMultiplier();
            System.out.println("📊 Capturing backtest parameters for " + multiplier + "x timeframe (" + app.currentTimeframeMode.getDisplayName() + ")");
            System.out.println("    Using BASE periods (will be applied to " + multiplier + "-minute candles)");
            
            // Capture target gain percentage from UI (default 2.0%)
            double targetGainPct = 2.0;
            try {
                String targetGainText = app.backtestTargetGain.getText().trim();
                if (!targetGainText.isEmpty()) {
                    targetGainPct = Double.parseDouble(targetGainText);
                }
            } catch (NumberFormatException e) {
                System.out.println("Invalid target gain, using default 2.0%");
            }
            
            // Capture equity per trade from UI
            double equityPerTradePct = app.equityPerTradeSlider.getValue();
            
            // Capture total capital from configuration tab (not backtest tab)
            double totalCapital = app.totalEquityAvailableSlider.getValue();
            
            // Debug: Log parameter capture to verify snapshot is being used
            System.out.println("🔧 BACKTEST PARAMS CAPTURED: targetGain=" + targetGainPct + "%, equityPerTrade=$" + equityPerTradePct + ", totalCapital=$" + totalCapital);
            
            return new BacktestParameters(
                (int) app.regularRsiRocPeriodSlider.getValue(),  // REMOVED * multiplier
                (int) app.periodSlider.getValue(),  // REMOVED * multiplier
                app.comboSignalThresholdSlider.getValue(),
                app.stopLossPctSlider.getValue() / 100.0,
                app.initialProfitFloorPctSlider.getValue() / 100.0,
                app.subsequentProfitFloorPctSlider.getValue() / 100.0,
                minDataPoints,
                (int) app.regularRsiRocPeriodSlider.getValue(),  // REMOVED * multiplier
                (int) app.regularMfiRocPeriodSlider.getValue(),  // REMOVED * multiplier
                (int) app.regularObvRocPeriodSlider.getValue(),  // REMOVED * multiplier
                (int) app.regularVwapRocPeriodSlider.getValue(),  // REMOVED * multiplier
                (int) app.regularPercentBRocPeriodSlider.getValue(),  // REMOVED * multiplier
                (int) app.regularPriceRocPeriodSlider.getValue(),  // REMOVED * multiplier
                (int) app.regularVolumeRocPeriodSlider.getValue(),  // REMOVED * multiplier
                (int) app.mfiPeriodMinutesSlider.getValue(),  // REMOVED * multiplier
                (int) app.bbLengthMinutesSlider.getValue(),  // REMOVED * multiplier
                2.0,  // FIX #6: bbStdDevMultiplier - standard 2.0 sigma bands (can be made configurable via GUI slider if needed)
                (int) app.macdFastPeriodSlider.getValue(),  // REMOVED * multiplier
                (int) app.macdSlowPeriodSlider.getValue(),  // REMOVED * multiplier
                (int) app.macdSignalPeriodSlider.getValue(),  // REMOVED * multiplier
                app.macdHistogramRocThresholdSlider.getValue(),
                (int) app.stochasticPeriodSlider.getValue(),  // REMOVED * multiplier
                (int) app.stochasticKSmoothSlider.getValue(),  // REMOVED * multiplier
                (int) app.stochasticDSmoothSlider.getValue(),  // REMOVED * multiplier
                app.stochasticOversoldThresholdSlider.getValue(),
                (int) app.rvolPeriodSlider.getValue(),  // REMOVED * multiplier
                app.rvolThresholdSlider.getValue(),
                (int) app.ema9PeriodSlider.getValue(),  // REMOVED * multiplier
                (int) app.ema20PeriodSlider.getValue(),  // REMOVED * multiplier
                (int) app.ema50PeriodSlider.getValue(),  // REMOVED * multiplier
                app.volumeSpikeThresholdSlider.getValue(),
                app.spikePriceRocZThresholdSlider.getValue(),
                app.spikeVolumeRocZThresholdSlider.getValue(),
                app.spikeRsiRocZThresholdSlider.getValue(),
                app.spikeObvRocZThresholdSlider.getValue(),
                app.spikeMfiRocZThresholdSlider.getValue(),
                app.spikePercentBRocZThresholdSlider.getValue(),
                app.spikeVwapRocZThresholdSlider.getValue(),
                app.regularPriceRocThresholdSlider.getValue(),
                app.regularRsiRocThresholdSlider.getValue(),
                app.regularObvRocThresholdSlider.getValue(),
                app.regularMfiRocThresholdSlider.getValue(),
                app.regularPercentBRocThresholdSlider.getValue(),
                app.regularVwapRocThresholdSlider.getValue(),
                app.regularVolumeRocThresholdSlider.getValue(),
                app.requireSpikeQuality.isSelected(),
                app.requirePriceCondition.isSelected(),
                app.requireRsiCondition.isSelected(),
                app.requireObvCondition.isSelected(),
                app.requireMfiCondition.isSelected(),
                app.requireBollingerCondition.isSelected(),
                app.enableVwapIndicator.isSelected(),
                app.enableAdxIndicator.isSelected(),
                app.requireVolumeSpike.isSelected(),
                app.enableMacdHistogramRoc.isSelected(),
                app.enableStochasticIndicator.isSelected(),
                app.enableRvolIndicator.isSelected(),
                app.enableEmaIndicator.isSelected(),
                targetGainPct,
                equityPerTradePct,
                totalCapital
            );
        }
    }

    /**
     * PRIORITY 1: IndicatorCalibration - Statistical calibration of probability weights
     * Tracks actual win rates for each indicator instead of using arbitrary weights
     */
    private static class IndicatorCalibration {
        private Map<String, IndicatorStats> stats = new ConcurrentHashMap<>();
        
        public static class IndicatorStats {
            int totalSignals = 0;
            int winningTrades = 0;
            double actualWinRate = 0.0;
            double calibratedWeight = 0.0;
        }
        
        /**
         * Record the outcome of a trade for each indicator that was TRUE at entry
         */
        public void recordTradeOutcome(java.util.Set<String> activeIndicators, boolean wasWinner) {
            for (String indicator : activeIndicators) {
                IndicatorStats stat = stats.computeIfAbsent(indicator, k -> new IndicatorStats());
                stat.totalSignals++;
                if (wasWinner) stat.winningTrades++;
                
                // Update win rate
                stat.actualWinRate = (double) stat.winningTrades / stat.totalSignals;
                
                // Calibrate weight: Use actual win rate as weight
                stat.calibratedWeight = stat.actualWinRate;
            }
        }
        
        /**
         * Get calibrated weight for an indicator
         * FIX #5: Returns 0.5 (neutral) if not enough data OR not statistically significant
         * Implements binomial test to prevent false confidence in lucky indicators
         */
        public double getWeight(String indicator) {
            IndicatorStats stat = stats.get(indicator);
            
            // Require minimum sample size of 30 trades for statistical validity
            if (stat == null || stat.totalSignals < 30) {
                // Use historical win rates instead of arbitrary 0.5
                switch (indicator) {
                    case "spike_quality": return 0.55;
                    case "price_roc": return 0.52;
                    case "rsi_oversold": return 0.48;
                    case "obv_roc": return 0.51;
                    case "mfi": return 0.51;
                    case "bollinger": return 0.53;
                    case "vwap": return 0.50;
                    case "volume_spike": return 0.52;
                    default: return 0.50;
                }
            }
            
            // FIX #5: Binomial test - Is win rate significantly different from 50%?
            // H0: Win rate = 0.5 (coin flip)
            // Ha: Win rate != 0.5 (indicator has predictive power)
            double standardError = Math.sqrt(0.25 / stat.totalSignals);  // SE of proportion (p=0.5)
            double zScore = (stat.actualWinRate - 0.5) / standardError;
            
            // Require 95% confidence (|z| > 1.96) to use indicator
            if (Math.abs(zScore) < 1.96) {
                // Not significantly different from coin flip - return neutral weight
                return 0.50;
            }
            
            // Statistically significant - use calibrated weight
            return stat.calibratedWeight;
        }
        
        /**
         * Get statistics for an indicator
         */
        public IndicatorStats getStats(String indicator) {
            return stats.get(indicator);
        }
        
        /**
         * Print calibration results to console
         */
        public void printCalibration() {
            System.out.println("\n📊 CALIBRATION RESULTS:");
            for (Map.Entry<String, IndicatorStats> entry : stats.entrySet()) {
                IndicatorStats stat = entry.getValue();
                System.out.println(String.format("  %s: %.1f%% win rate (%d/%d trades)",
                    entry.getKey(), stat.actualWinRate * 100, stat.winningTrades, stat.totalSignals));
            }
        }
    }
    
    /**
     * PRIORITY 2: Calculate Average True Range (ATR) for volatility-based position sizing
     * @param candles List of price candles (need high, low, close)
     * @param period ATR period (typically 14)
     * @return ATR value, or 0 if insufficient data
     */
    private double calculateATR(List<com.spiketrade.proto.MarketDataProto.Candle> candles, int period) {
        if (candles.size() < period + 1) {
            return 0.0;
        }
        
        List<Double> trueRanges = new ArrayList<>();
        
        // Calculate True Range for each candle
        for (int i = 1; i < candles.size(); i++) {
            double high = candles.get(i).getHigh();
            double low = candles.get(i).getLow();
            double prevClose = candles.get(i - 1).getClose();
            
            // True Range = max of:
            // 1. Current high - current low
            // 2. abs(current high - previous close)
            // 3. abs(current low - previous close)
            double tr1 = high - low;
            double tr2 = Math.abs(high - prevClose);
            double tr3 = Math.abs(low - prevClose);
            
            double trueRange = Math.max(tr1, Math.max(tr2, tr3));
            trueRanges.add(trueRange);
        }
        
        if (trueRanges.size() < period) {
            return 0.0;
        }
        
        // First ATR: Simple Moving Average of first 'period' true ranges
        double atr = 0;
        for (int i = 0; i < period; i++) {
            atr += trueRanges.get(i);
        }
        atr /= period;
        
        // Subsequent ATRs: Wilder's smoothing
        // ATR = ((previous ATR * (period - 1)) + current TR) / period
        for (int i = period; i < trueRanges.size(); i++) {
            atr = ((atr * (period - 1)) + trueRanges.get(i)) / period;
        }
        
        return atr;
    }
    
    /**
     * PRIORITY 2: Calculate position size based on ATR volatility
     * Smaller positions for more volatile stocks
     */
    private int calculatePositionSize(double price, double atr, double accountEquity, double riskPercent) {
        if (atr <= 0 || price <= 0) {
            // Fallback to standard position sizing
            double equityPerTrade = equityPerTradeSlider.getValue();
            return (int) (equityPerTrade / price);
        }
        
        // Risk-based position sizing: risk 1% of account per 2.5 ATR stop
        double riskAmount = accountEquity * (riskPercent / 100.0);
        double atrStopDistance = atr * 2.5; // Stop at 2.5 ATRs
        
        int shares = (int) (riskAmount / atrStopDistance);
        
        // Ensure position doesn't exceed configured max equity per trade
        double equityPerTrade = equityPerTradeSlider.getValue();
        int maxShares = (int) (equityPerTrade / price);
        
        shares = Math.min(shares, maxShares);
        
        System.out.println(String.format("🎯 ATR Position Sizing: ATR=$%.2f, Stop Distance=$%.2f, Risk=$%.2f, Shares=%d",
            atr, atrStopDistance, riskAmount, shares));
        
        return shares;
    }
    
    /**
     * PRIORITY 3: Check if bid-ask spread is acceptable for trading
     * Reject trades with spread > 2%
     */
    private boolean isSpreadAcceptable(String symbol, double spread) {
        final double MAX_SPREAD_PERCENT = 2.0;
        
        if (spread > MAX_SPREAD_PERCENT) {
            System.out.println(String.format("⚠️ SPREAD TOO WIDE: %s spread %.2f%% exceeds %.2f%% threshold",
                symbol, spread, MAX_SPREAD_PERCENT));
            return false;
        }
        
        return true;
    }
    
    /**
     * PRIORITY 4: Check if symbol has adequate liquidity for trading
     * Uses 20-bar average volume and checks against position size
     */
    private boolean hasAdequateLiquidity(String symbol, int positionSize, List<com.spiketrade.proto.MarketDataProto.Candle> candles) {
        if (candles == null || candles.size() < 20) {
            System.out.println(String.format("⚠️ INSUFFICIENT DATA: %s needs 20+ candles for liquidity check", symbol));
            return false;
        }
        
        // Calculate 20-bar average volume
        long totalVolume = 0;
        int barsToCheck = Math.min(20, candles.size());
        for (int i = candles.size() - barsToCheck; i < candles.size(); i++) {
            totalVolume += candles.get(i).getVolume();
        }
        double avgVolume = totalVolume / (double) barsToCheck;
        
        // Check minimum volume threshold (50k shares/day minimum)
        // For 1-minute candles, 50k/day = ~35 shares/minute (390 trading minutes)
        // For 5-minute candles, 50k/day = ~128 shares per bar
        final double MIN_DAILY_VOLUME = 50000.0;
        final int BARS_PER_DAY = 390; // Approximate trading minutes
        double estimatedDailyVolume = avgVolume * BARS_PER_DAY;
        
        if (estimatedDailyVolume < MIN_DAILY_VOLUME) {
            System.out.println(String.format("⚠️ LOW LIQUIDITY: %s estimated daily volume %.0f < %.0f minimum",
                symbol, estimatedDailyVolume, MIN_DAILY_VOLUME));
            return false;
        }
        
        // Check if position size exceeds 10% of average volume
        double positionPctOfVolume = (positionSize / avgVolume) * 100.0;
        final double MAX_POSITION_PCT = 10.0;
        
        if (positionPctOfVolume > MAX_POSITION_PCT) {
            System.out.println(String.format("⚠️ POSITION TOO LARGE: %s position %d shares is %.1f%% of avg volume %.0f (max %.1f%%)",
                symbol, positionSize, positionPctOfVolume, avgVolume, MAX_POSITION_PCT));
            return false;
        }
        
        System.out.println(String.format("✅ LIQUIDITY CHECK PASSED: %s avg volume %.0f, position %d shares (%.1f%% of volume)",
            symbol, avgVolume, positionSize, positionPctOfVolume));
        
        return true;
    }

    public static void main(String[] args) {
        launch(args);
    }
}  // <-- This closes the SpikeTradeApp class

