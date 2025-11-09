package com.spiketrade.backend;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.JsonNode;

public class QuestradeClient {
    private String refreshToken;
    private String accessToken;
    private String apiServer;
    private Instant tokenExpiry;
    
    private ConnectionState connectionState;
    private boolean usingFallback;
    private String fallbackReason;
    private int consecutiveFailures;
    private Instant lastSuccessfulRequest;
    
    private ConnectionStatus.Stats stats;
    private final Object lock = new Object();
    
    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;
    private final YahooFinanceClient yahooClient;
    
    // Cache for symbol name to symbol ID mapping
    private final Map<String, Integer> symbolIdCache = new HashMap<>();
    
    public QuestradeClient(String refreshToken) {
        this.refreshToken = refreshToken;
        this.connectionState = ConnectionState.DISCONNECTED;
        this.usingFallback = false;
        this.consecutiveFailures = 0;
        this.stats = new ConnectionStatus.Stats();
        this.lastSuccessfulRequest = Instant.now();
        
        this.httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();
        this.objectMapper = new ObjectMapper();
        this.yahooClient = new YahooFinanceClient();
    }
    
    public void setRefreshToken(String refreshToken) {
        synchronized (lock) {
            this.refreshToken = refreshToken;
            this.connectionState = ConnectionState.DISCONNECTED;
            this.accessToken = null;
            this.apiServer = null;
            this.tokenExpiry = null;
        }
    }
    
    public boolean authenticate() {
        try {
            System.out.println("Authenticating with Questrade...");
            System.out.println("Refresh token: " + (refreshToken != null ? refreshToken.substring(0, Math.min(10, refreshToken.length())) + "..." : "NULL"));
            
            String url = "https://login.questrade.com/oauth2/token";
            String params = "grant_type=refresh_token&refresh_token=" + refreshToken;
            
            HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(params))
                .build();
            
            HttpResponse<String> response = httpClient.send(request, 
                HttpResponse.BodyHandlers.ofString());
            
            System.out.println("Auth response status: " + response.statusCode());
            
            if (response.statusCode() != 200) {
                System.err.println("Authentication failed with status: " + response.statusCode());
                System.err.println("Response body: " + response.body());
                recordFailure("Authentication failed with status: " + response.statusCode());
                return false;
            }
            
            JsonNode json = objectMapper.readTree(response.body());
            accessToken = json.get("access_token").asText();
            apiServer = json.get("api_server").asText();
            
            // NOTE: Questrade returns a NEW refresh token that should be used next time.
            // We store it in memory only (never persisted to disk for security).
            // When the app restarts, user must provide a fresh token.
            if (json.has("refresh_token")) {
                String newRefreshToken = json.get("refresh_token").asText();
                System.out.println("New refresh token received from Questrade");
                System.out.println("IMPORTANT: Token is kept in memory only and will be lost on restart");
                System.out.println("If app restarts, you'll need to provide a new token via the GUI");
                refreshToken = newRefreshToken;
            }
            
            int expiresIn = json.get("expires_in").asInt();
            tokenExpiry = Instant.now().plusSeconds(expiresIn);
            
            System.out.println("Authentication successful!");
            System.out.println("API Server: " + apiServer);
            System.out.println("Token expires in: " + expiresIn + " seconds");
            
            recordSuccess();
            return true;
            
        } catch (Exception e) {
            System.err.println("Authentication exception: " + e.getMessage());
            e.printStackTrace();
            recordFailure("Authentication exception: " + e.getMessage());
            return false;
        }
    }
    
    public boolean isAuthenticated() {
        return accessToken != null && !accessToken.isEmpty() 
            && tokenExpiry != null && Instant.now().isBefore(tokenExpiry);
    }
    
    /**
     * Ensure the client is authenticated, auto-refreshing the token if needed.
     * This method should be called before each API request to prevent token expiry issues.
     * 
     * @return true if authenticated (or successfully refreshed), false otherwise
     */
    private boolean ensureAuthenticated() {
        // Check if we need to authenticate or refresh token
        // Refresh if token is null, expired, or will expire within 60 seconds
        if (accessToken == null || tokenExpiry == null || 
            Instant.now().plusSeconds(60).isAfter(tokenExpiry)) {
            
            if (refreshToken == null || refreshToken.isEmpty()) {
                System.err.println("Cannot authenticate: No refresh token available");
                return false;
            }
            
            System.out.println("Token expired or about to expire - auto-refreshing...");
            return authenticate();
        }
        
        return true;
    }
    
    private Integer getSymbolId(String symbol) {
        // Check cache first
        if (symbolIdCache.containsKey(symbol)) {
            return symbolIdCache.get(symbol);
        }
        
        try {
            // Ensure we're authenticated before making the API call
            if (!ensureAuthenticated()) {
                System.err.println("Not authenticated with Questrade - cannot search symbol");
                return null;
            }
            
            // Debug: Print authentication status
            System.out.println("DEBUG: Searching for symbol: " + symbol);
            System.out.println("DEBUG: API Server: " + apiServer);
            System.out.println("DEBUG: Access Token: " + (accessToken != null ? "Present" : "NULL"));
            
            String url = apiServer + "v1/symbols/search?prefix=" + symbol;
            System.out.println("DEBUG: Symbol search URL: " + url);
            
            HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .timeout(Duration.ofSeconds(10))
                .header("Authorization", "Bearer " + accessToken)
                .GET()
                .build();
            
            HttpResponse<String> response = httpClient.send(request, 
                HttpResponse.BodyHandlers.ofString());
            
            System.out.println("DEBUG: Response status: " + response.statusCode());
            System.out.println("DEBUG: Response body: " + response.body());
            
            if (response.statusCode() != 200) {
                System.err.println("Symbol search failed with status: " + response.statusCode());
                System.err.println("Response body: " + response.body());
                recordFailure("Symbol search failed: " + response.statusCode());
                return null;
            }
            
            JsonNode json = objectMapper.readTree(response.body());
            JsonNode symbols = json.get("symbols");
            
            if (symbols == null || !symbols.isArray()) {
                System.err.println("No 'symbols' array in response");
                return null;
            }
            
            if (symbols.size() == 0) {
                System.err.println("No symbols found for: " + symbol);
                return null;
            }
            
            // Find exact match (try both with and without .TO suffix for TSX symbols)
            for (JsonNode symbolNode : symbols) {
                String symbolName = symbolNode.get("symbol").asText();
                System.out.println("DEBUG: Found symbol: " + symbolName);
                
                if (symbolName.equals(symbol) || 
                    symbolName.equals(symbol + ".TO") ||
                    symbolName.equals(symbol + ".US")) {
                    int symbolId = symbolNode.get("symbolId").asInt();
                    symbolIdCache.put(symbol, symbolId);
                    System.out.println("Symbol " + symbol + " matched to ID: " + symbolId);
                    recordSuccess();
                    return symbolId;
                }
            }
            
            // If no exact match, use first result if it's close
            JsonNode firstSymbol = symbols.get(0);
            String firstName = firstSymbol.get("symbol").asText();
            
            if (firstName.startsWith(symbol)) {
                int symbolId = firstSymbol.get("symbolId").asInt();
                symbolIdCache.put(symbol, symbolId);
                System.out.println("Using closest match: " + firstName + " (ID: " + symbolId + ")");
                recordSuccess();
                return symbolId;
            }
            
            System.err.println("No matching symbol found for: " + symbol);
            return null;
            
        } catch (Exception e) {
            System.err.println("Symbol search exception for " + symbol + ": " + e.getMessage());
            e.printStackTrace();
            recordFailure("Symbol search exception: " + e.getMessage());
            return null;
        }
    }
    
    public List<Candle> getHistoricalData(String symbol, int intervalMinutes, int numBars) {
        List<Candle> candles = new ArrayList<>();
        
        // Ensure we're authenticated before making API calls
        if (ensureAuthenticated()) {
            try {
                Integer symbolId = getSymbolId(symbol);
                if (symbolId != null) {
                    // Calculate time range accounting for market hours
                    ZonedDateTime endTime = ZonedDateTime.now(ZoneId.of("America/New_York"));
                    ZonedDateTime startTime;

                    // For intraday data, account for market hours (390 minutes/day)
                    if (intervalMinutes < 1440) { // Intraday
                        int barsPerDay = 390 / intervalMinutes; // 390 = market minutes per day
                        int tradingDaysNeeded = (numBars / barsPerDay) + 2;
                        startTime = endTime.minusDays(tradingDaysNeeded * 2); // *2 for weekends
                    } else { // Daily or longer
                        startTime = endTime.minusDays(numBars + 10);
                    }                    
                    DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssXXX");
                    String startTimeStr = startTime.format(formatter);
                    String endTimeStr = endTime.format(formatter);
                    
                    // Map interval minutes to Questrade interval
                    String interval = mapInterval(intervalMinutes);
                    
                    String url = apiServer + "v1/markets/candles/" + symbolId + 
                        "?startTime=" + startTimeStr + 
                        "&endTime=" + endTimeStr + 
                        "&interval=" + interval;
                    
                    System.out.println("DEBUG: Fetching candles from: " + url);
                    
                    HttpRequest request = HttpRequest.newBuilder()
                        .uri(URI.create(url))
                        .timeout(Duration.ofSeconds(30))
                        .header("Authorization", "Bearer " + accessToken)
                        .GET()
                        .build();
                    
                    HttpResponse<String> response = httpClient.send(request, 
                        HttpResponse.BodyHandlers.ofString());
                    
                    System.out.println("DEBUG: Candles response status: " + response.statusCode());
                    
                    if (response.statusCode() == 200) {
                        JsonNode json = objectMapper.readTree(response.body());
                        JsonNode candlesArray = json.get("candles");
                        
                        if (candlesArray != null && candlesArray.isArray()) {
                            for (JsonNode candleNode : candlesArray) {
                                Candle candle = new Candle();
                                candle.timestamp = Instant.parse(candleNode.get("start").asText());
                                candle.open = candleNode.get("open").asDouble();
                                candle.high = candleNode.get("high").asDouble();
                                candle.low = candleNode.get("low").asDouble();
                                candle.close = candleNode.get("close").asDouble();
                                candle.volume = candleNode.get("volume").asLong();
                                candles.add(candle);
                            }
                            
                            if (!candles.isEmpty()) {
                                recordSuccess();
                                System.out.println("Questrade: Fetched " + candles.size() + " candles for " + symbol);
                                return candles;
                            }
                        }
                    } else {
                        System.err.println("Candles response body: " + response.body());
                        recordFailure("Questrade candles request failed with status: " + response.statusCode());
                    }
                } else {
                    System.err.println("Failed to get symbol ID for: " + symbol);
                }
            } catch (Exception e) {
                recordFailure("Questrade historical data exception: " + e.getMessage());
                System.err.println("Questrade error: " + e.getMessage());
                e.printStackTrace();
            }
        } else {
            System.err.println("Not authenticated with Questrade");
        }
        
        // Fallback to Yahoo Finance (supports intraday for last 7 days only)
        if (intervalMinutes < 1440) {
            int requestedDays = (numBars * intervalMinutes) / 1440;
            if (requestedDays > 7) {
                System.err.println("WARNING: Requested " + requestedDays + " days of intraday data, but Yahoo Finance only provides last 7 days");
                System.err.println("You will get limited data. For full historical intraday data, use a valid Questrade token.");
            } else {
                System.out.println("Using Yahoo Finance for intraday data (limited to last 7 days)");
            }
            
            if (!usingFallback) {
                usingFallback = true;
                fallbackReason = "Questrade unavailable - using Yahoo (7-day intraday limit)";
                stats.failovers++;
            }
        }
        
        if (!usingFallback) {
            System.out.println("Falling back to Yahoo Finance for daily data: " + symbol);
            usingFallback = true;
            fallbackReason = "Questrade unavailable - using Yahoo daily data";
            stats.failovers++;
        }
        
        try {
            candles = yahooClient.getHistoricalData(symbol, intervalMinutes, numBars);
            if (!candles.isEmpty()) {
                stats.yahooRequests++;
                System.out.println("Successfully retrieved daily data from Yahoo Finance");
            } else {
                stats.yahooFailures++;
            }
        } catch (Exception e) {
            System.err.println("Yahoo Finance error: " + e.getMessage());
            stats.yahooFailures++;
        }
        
        return candles;
    }
    
    public Quote getQuote(String symbol) {
        Quote quote = new Quote();
        quote.symbol = symbol;
        quote.timestamp = Instant.now();
        
        // Ensure we're authenticated before making API calls
        if (ensureAuthenticated()) {
            try {
                Integer symbolId = getSymbolId(symbol);
                if (symbolId != null) {
                    String url = apiServer + "v1/markets/quotes?ids=" + symbolId;
                    
                    HttpRequest request = HttpRequest.newBuilder()
                        .uri(URI.create(url))
                        .timeout(Duration.ofSeconds(10))
                        .header("Authorization", "Bearer " + accessToken)
                        .GET()
                        .build();
                    
                    HttpResponse<String> response = httpClient.send(request, 
                        HttpResponse.BodyHandlers.ofString());
                    
                    if (response.statusCode() == 200) {
                        JsonNode json = objectMapper.readTree(response.body());
                        JsonNode quotes = json.get("quotes");
                        
                        if (quotes != null && quotes.isArray() && quotes.size() > 0) {
                            JsonNode quoteData = quotes.get(0);
                            quote.price = quoteData.get("lastTradePrice").asDouble();
                            quote.volume = quoteData.get("volume").asLong();
                            quote.bid = quoteData.get("bidPrice").asDouble();
                            quote.ask = quoteData.get("askPrice").asDouble();
                            quote.timestamp = Instant.parse(quoteData.get("lastTradeTime").asText());
                            
                            recordSuccess();
                            return quote;
                        }
                    } else {
                        recordFailure("Questrade quote request failed with status: " + response.statusCode());
                    }
                }
            } catch (Exception e) {
                recordFailure("Questrade quote exception: " + e.getMessage());
                System.err.println("Questrade quote error: " + e.getMessage());
            }
        }
        
        // Fallback to Yahoo Finance for quotes (real-time quotes available)
        if (!usingFallback) {
            System.out.println("Falling back to Yahoo Finance for quotes (delayed 15-20 minutes)");
            usingFallback = true;
            fallbackReason = "Questrade unavailable - using delayed Yahoo quotes";
            stats.failovers++;
        }
        
        try {
            quote = yahooClient.getQuote(symbol);
            if (quote.price > 0) {
                stats.yahooRequests++;
            } else {
                stats.yahooFailures++;
            }
        } catch (Exception e) {
            System.err.println("Yahoo Finance quote error: " + e.getMessage());
            stats.yahooFailures++;
            quote.price = 0.0;
            quote.volume = 0;
            quote.bid = 0.0;
            quote.ask = 0.0;
        }
        
        return quote;
    }
    
    private String mapInterval(int minutes) {
        if (minutes == 1) return "OneMinute";
        if (minutes == 5) return "FiveMinutes";
        if (minutes == 10) return "TenMinutes";
        if (minutes == 30) return "HalfHour";
        if (minutes == 60) return "OneHour";
        if (minutes >= 1440) return "OneDay";
        
        // Default to closest match
        if (minutes < 5) return "OneMinute";
        if (minutes < 10) return "FiveMinutes";
        if (minutes < 30) return "TenMinutes";
        if (minutes < 60) return "HalfHour";
        return "OneHour";
    }
    
    public ConnectionStatus getConnectionStatus() {
        synchronized (lock) {
            ConnectionStatus status = new ConnectionStatus();
            status.state = connectionState;
            status.usingFallback = usingFallback;
            status.fallbackReason = fallbackReason;
            status.consecutiveFailures = consecutiveFailures;
            status.lastSuccessfulRequest = lastSuccessfulRequest;
            status.stats = stats;
            return status;
        }
    }
    
    private void recordSuccess() {
        synchronized (lock) {
            consecutiveFailures = 0;
            lastSuccessfulRequest = Instant.now();
            connectionState = ConnectionState.CONNECTED;
            stats.questradeRequests++;
            
            if (usingFallback) {
                usingFallback = false;
                fallbackReason = "";
                stats.reconnections++;
            }
        }
    }
    
    private void recordFailure(String reason) {
        synchronized (lock) {
            consecutiveFailures++;
            stats.questradeFailures++;
            
            if (consecutiveFailures >= 3) {
                connectionState = ConnectionState.FAILED;
                usingFallback = true;
                fallbackReason = reason;
                stats.failovers++;
            }
        }
    }
}