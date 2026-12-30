package com.alphaflow.engine.downloaders.angelone;

import com.alphaflow.engine.configs.AngelOneConfig;
import com.alphaflow.engine.configs.AngelOneWebSocketConfig;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PreDestroy;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.net.http.WebSocketHandshakeException;
import java.nio.ByteBuffer;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

@Component
@Slf4j
public class AngelOneWebSocketClient implements WebSocket.Listener {

  private static final int ACTION_SUBSCRIBE = 1;
  private static final int MODE_1_LTP = 1;
  private static final int EXCHANGE_TYPE_NSE_CM = 1;
  private static final String CORRELATION_ID = "alphaflow1";

  private final AngelOneConfig angelOneConfig;
  private final AngelOneWebSocketConfig webSocketConfig;
  private final AngelOneAuthManager authManager;
  private final ObjectMapper objectMapper;
  private final AngelOneBinaryTickParser tickParser;
  private final AngelOneLiveQuoteCache liveQuoteCache;
  private final HttpClient httpClient;
  private final ScheduledExecutorService heartbeatExecutor;

  private final AtomicBoolean connected = new AtomicBoolean(false);
  private final AtomicReference<WebSocket> activeSocket = new AtomicReference<>();
  private final ByteArrayOutputStream binaryAccumulator = new ByteArrayOutputStream();
  private volatile ScheduledFuture<?> heartbeatFuture;

  public AngelOneWebSocketClient(
      AngelOneConfig angelOneConfig,
      AngelOneWebSocketConfig webSocketConfig,
      AngelOneAuthManager authManager,
      ObjectMapper objectMapper,
      AngelOneBinaryTickParser tickParser,
      AngelOneLiveQuoteCache liveQuoteCache,
      @Autowired(required = false) HttpClient httpClient) {
    this.angelOneConfig = angelOneConfig;
    this.webSocketConfig = webSocketConfig;
    this.authManager = authManager;
    this.objectMapper = objectMapper;
    this.tickParser = tickParser;
    this.liveQuoteCache = liveQuoteCache;
    this.httpClient = httpClient != null ? httpClient : HttpClient.newHttpClient();
    this.heartbeatExecutor =
        Executors.newSingleThreadScheduledExecutor(runnable -> {
          Thread thread = new Thread(runnable, "angelone-ws-heartbeat");
          thread.setDaemon(true);
          return thread;
        });
  }

  public boolean isConnected() {
    return connected.get();
  }

  public synchronized boolean ensureConnected(List<String> symbolTokens) {
    if (connected.get()) {
      return true;
    } else {
      return connectAndSubscribe(symbolTokens);
    }
  }

  public synchronized boolean connectAndSubscribe(List<String> symbolTokens) {
    if (symbolTokens != null && !symbolTokens.isEmpty()) {
      String jwt = authManager.getValidJwtToken();
      String feedToken = authManager.getValidFeedToken();
      if (StringUtils.isNotBlank(jwt) && StringUtils.isNotBlank(feedToken)) {
        try {
          WebSocket webSocket =
              httpClient
                  .newWebSocketBuilder()
                  .header("Authorization", jwt)
                  .header("x-api-key", angelOneConfig.getApiKey())
                  .header("x-client-code", angelOneConfig.getClientCode())
                  .header("x-feed-token", feedToken)
                  .buildAsync(URI.create(webSocketConfig.getUrl()), this)
                  .join();
          activeSocket.set(webSocket);
          connected.set(true);
          String subscribePayload = buildSubscribePayload(symbolTokens);
          webSocket.sendText(subscribePayload, true).join();
          startHeartbeat();
          log.info(
              "Connected to Angel One WebSocket v2 and subscribed {} tokens in Mode 1 (LTP).",
              symbolTokens.size());
          return true;
        } catch (RuntimeException exception) {
          connected.set(false);
          activeSocket.set(null);
          Throwable cause = exception.getCause() != null ? exception.getCause() : exception;
          if (cause instanceof WebSocketHandshakeException handshakeException) {
            log.error(
                "Failed to connect to Angel One WebSocket v2 (HTTP {}): {}",
                handshakeException.getResponse().statusCode(),
                handshakeException.getResponse().body());
          } else {
            log.error("Failed to connect to Angel One WebSocket v2: {}", cause.getMessage());
          }
          return false;
        }
      } else {
        log.error("Cannot connect to Angel One WebSocket v2: missing JWT or feedToken.");
        return false;
      }
    } else {
      log.warn("Skipping Angel One WebSocket v2 connection: symbolTokens is empty.");
      return false;
    }
  }

  public synchronized void disconnect() {
    stopHeartbeat();
    connected.set(false);
    WebSocket socket = activeSocket.getAndSet(null);
    if (socket != null) {
      socket.sendClose(WebSocket.NORMAL_CLOSURE, "Session closed");
      log.info("Disconnected from Angel One WebSocket v2.");
    }
  }

  @PreDestroy
  public void shutdown() {
    disconnect();
    heartbeatExecutor.shutdownNow();
  }

  @Override
  public void onOpen(WebSocket webSocket) {
    webSocket.request(1);
  }

  @Override
  public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
    String message = data.toString();
    if ("pong".equalsIgnoreCase(message.trim())) {
      log.debug("Angel One WebSocket pong received.");
    } else {
      log.warn("Angel One WebSocket text message: {}", message);
    }
    webSocket.request(1);
    return CompletableFuture.completedFuture(null);
  }

  @Override
  public CompletionStage<?> onBinary(WebSocket webSocket, ByteBuffer data, boolean last) {
    byte[] chunk = new byte[data.remaining()];
    data.get(chunk);
    synchronized (binaryAccumulator) {
      binaryAccumulator.writeBytes(chunk);
      if (last) {
        byte[] fullPayload = binaryAccumulator.toByteArray();
        binaryAccumulator.reset();
        tickParser.parseMode1Packet(fullPayload, Instant.now()).ifPresent(liveQuoteCache::put);
      }
    }
    webSocket.request(1);
    return CompletableFuture.completedFuture(null);
  }

  @Override
  public CompletionStage<?> onClose(WebSocket webSocket, int statusCode, String reason) {
    log.error("Angel One WebSocket disconnected (status={}, reason={}).", statusCode, reason);
    handleDisconnect();
    return CompletableFuture.completedFuture(null);
  }

  @Override
  public void onError(WebSocket webSocket, Throwable error) {
    log.error("Angel One WebSocket error: {}", error.getMessage());
    handleDisconnect();
  }

  void sendHeartbeatPing() {
    WebSocket socket = activeSocket.get();
    if (socket != null) {
      socket.sendText("ping", true);
    }
  }

  String buildSubscribePayload(List<String> symbolTokens) {
    Map<String, Object> tokenGroup =
        Map.ofEntries(
            Map.entry("exchangeType", EXCHANGE_TYPE_NSE_CM), Map.entry("tokens", symbolTokens));
    Map<String, Object> params =
        Map.ofEntries(Map.entry("mode", MODE_1_LTP), Map.entry("tokenList", List.of(tokenGroup)));
    Map<String, Object> payload =
        Map.ofEntries(
            Map.entry("correlationID", CORRELATION_ID),
            Map.entry("action", ACTION_SUBSCRIBE),
            Map.entry("params", params));
    try {
      return objectMapper.writeValueAsString(payload);
    } catch (JsonProcessingException exception) {
      throw new IllegalStateException(
          "Failed to serialize WebSocket subscribe payload.", exception);
    }
  }

  private void startHeartbeat() {
    stopHeartbeat();
    long intervalSeconds = webSocketConfig.getHeartbeatSeconds();
    heartbeatFuture =
        heartbeatExecutor.scheduleAtFixedRate(
            this::sendHeartbeatPing, intervalSeconds, intervalSeconds, TimeUnit.SECONDS);
  }

  private void stopHeartbeat() {
    ScheduledFuture<?> currentFuture = heartbeatFuture;
    if (currentFuture != null) {
      currentFuture.cancel(false);
      heartbeatFuture = null;
    }
  }

  private void handleDisconnect() {
    connected.set(false);
    activeSocket.set(null);
    stopHeartbeat();
    synchronized (binaryAccumulator) {
      binaryAccumulator.reset();
    }
  }
}
