package com.alphaflow.engine.downloaders.angelone;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.alphaflow.engine.configs.AngelOneConfig;
import com.alphaflow.engine.configs.AngelOneWebSocketConfig;
import com.alphaflow.engine.downloaders.angelone.dtos.AngelOneQuote;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.net.http.WebSocketHandshakeException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class AngelOneWebSocketClientTest {

  private AngelOneConfig angelOneConfig;
  private AngelOneWebSocketConfig webSocketConfig;
  private AngelOneAuthManager authManager;
  private ObjectMapper objectMapper;
  private AngelOneBinaryTickParser tickParser;
  private AngelOneLiveQuoteCache liveQuoteCache;
  private HttpClient httpClient;
  private WebSocket.Builder webSocketBuilder;
  private WebSocket webSocket;
  private AngelOneWebSocketClient client;

  @BeforeEach
  void setUp() {
    angelOneConfig = new AngelOneConfig();
    angelOneConfig.setApiKey("test-api-key");
    angelOneConfig.setClientCode("TESTCLIENT");

    webSocketConfig = new AngelOneWebSocketConfig();
    webSocketConfig.setUrl("wss://smartapisocket.angelone.in/smart-stream");
    webSocketConfig.setHeartbeatSeconds(60L);
    webSocketConfig.setStaleThresholdSeconds(90L);

    authManager = mock(AngelOneAuthManager.class);
    objectMapper = new ObjectMapper();
    tickParser = new AngelOneBinaryTickParser();
    liveQuoteCache = new AngelOneLiveQuoteCache();
    httpClient = mock(HttpClient.class);
    webSocketBuilder = mock(WebSocket.Builder.class);
    webSocket = mock(WebSocket.class);

    when(httpClient.newWebSocketBuilder()).thenReturn(webSocketBuilder);
    when(webSocketBuilder.header(anyString(), anyString())).thenReturn(webSocketBuilder);
    when(webSocketBuilder.buildAsync(any(URI.class), any(WebSocket.Listener.class)))
        .thenReturn(CompletableFuture.completedFuture(webSocket));
    when(webSocket.sendText(anyString(), anyBoolean()))
        .thenReturn(CompletableFuture.completedFuture(webSocket));
    when(webSocket.sendClose(anyInt(), anyString()))
        .thenReturn(CompletableFuture.completedFuture(webSocket));

    client =
        new AngelOneWebSocketClient(
            angelOneConfig,
            webSocketConfig,
            authManager,
            objectMapper,
            tickParser,
            liveQuoteCache,
            httpClient);
  }

  @AfterEach
  void tearDown() {
    client.shutdown();
  }

  @Test
  void testDefaultHttpClientConstructor() {
    AngelOneWebSocketClient defaultClient =
        new AngelOneWebSocketClient(
            angelOneConfig,
            webSocketConfig,
            authManager,
            objectMapper,
            tickParser,
            liveQuoteCache,
            null);
    assertFalse(defaultClient.isConnected());
    defaultClient.shutdown();
  }

  @Test
  void testConnectAndSubscribeSuccessAndEnsureConnectedIdempotent() {
    when(authManager.getValidJwtToken()).thenReturn("jwt-123");
    when(authManager.getValidFeedToken()).thenReturn("feed-456");

    boolean connected = client.ensureConnected(List.of("99926000", "25"));

    assertTrue(connected);
    assertTrue(client.isConnected());
    verify(webSocketBuilder).header("Authorization", "jwt-123");
    verify(webSocketBuilder).header("x-api-key", "test-api-key");
    verify(webSocketBuilder).header("x-client-code", "TESTCLIENT");
    verify(webSocketBuilder).header("x-feed-token", "feed-456");
    verify(webSocket, times(1)).sendText(anyString(), eq(true));

    // Calling ensureConnected again does not reconnect
    assertTrue(client.ensureConnected(List.of("99926000", "25")));
    verify(httpClient, times(1)).newWebSocketBuilder();

    client.sendHeartbeatPing();
    verify(webSocket, times(1)).sendText("ping", true);

    client.disconnect();
    assertFalse(client.isConnected());
    verify(webSocket, times(1)).sendClose(WebSocket.NORMAL_CLOSURE, "Session closed");
    // Heartbeat after disconnect is a no-op
    client.sendHeartbeatPing();
    verify(webSocket, times(1)).sendText("ping", true);
  }

  @Test
  void testConnectAndSubscribeValidationAndFailureBranches() {
    assertFalse(client.connectAndSubscribe(null));
    assertFalse(client.connectAndSubscribe(List.of()));

    when(authManager.getValidJwtToken()).thenReturn(" ");
    when(authManager.getValidFeedToken()).thenReturn("feed-456");
    assertFalse(client.connectAndSubscribe(List.of("99926000")));

    when(authManager.getValidJwtToken()).thenReturn("jwt-123");
    when(authManager.getValidFeedToken()).thenReturn("");
    assertFalse(client.connectAndSubscribe(List.of("99926000")));

    when(authManager.getValidFeedToken()).thenReturn("feed-456");
    when(webSocketBuilder.buildAsync(any(URI.class), any(WebSocket.Listener.class)))
        .thenReturn(CompletableFuture.failedFuture(new RuntimeException("Handshake failed")));
    assertFalse(client.connectAndSubscribe(List.of("99926000")));

    @SuppressWarnings("unchecked")
    HttpResponse<Object> handshakeResponse = mock(HttpResponse.class);
    when(handshakeResponse.statusCode()).thenReturn(403);
    when(handshakeResponse.body()).thenReturn("Forbidden");
    when(webSocketBuilder.buildAsync(any(URI.class), any(WebSocket.Listener.class)))
        .thenReturn(
            CompletableFuture.failedFuture(new WebSocketHandshakeException(handshakeResponse)));
    assertFalse(client.connectAndSubscribe(List.of("99926000")));
    assertFalse(client.isConnected());
    verify(webSocket, never()).sendClose(anyInt(), anyString());
  }

  @Test
  void testWebSocketListenerCallbacksAndFragmentedBinaryFrame() {
    client.onOpen(webSocket);
    verify(webSocket, times(1)).request(1);

    client.onText(webSocket, "pong", true);
    client.onText(webSocket, "{\"error\":\"invalid\"}", true);
    verify(webSocket, times(3)).request(1);

    byte[] packet = buildMode1Packet("99926000", 1735540200000L, 2450125L);
    byte[] firstHalf = new byte[20];
    byte[] secondHalf = new byte[packet.length - 20];
    System.arraycopy(packet, 0, firstHalf, 0, 20);
    System.arraycopy(packet, 20, secondHalf, 0, secondHalf.length);

    client.onBinary(webSocket, ByteBuffer.wrap(firstHalf), false);
    assertEquals(0, liveQuoteCache.size());

    client.onBinary(webSocket, ByteBuffer.wrap(secondHalf), true);
    Optional<AngelOneQuote> cached = liveQuoteCache.getFreshQuote("99926000", Instant.now(), 60);
    assertTrue(cached.isPresent());
    assertEquals(new BigDecimal("24501.2500"), cached.get().lastPrice());

    when(authManager.getValidJwtToken()).thenReturn("jwt-123");
    when(authManager.getValidFeedToken()).thenReturn("feed-456");
    assertTrue(client.connectAndSubscribe(List.of("99926000")));
    assertTrue(client.isConnected());

    client.onClose(webSocket, 1000, "Normal");
    assertFalse(client.isConnected());

    assertTrue(client.connectAndSubscribe(List.of("99926000")));
    client.onError(webSocket, new RuntimeException("Socket reset"));
    assertFalse(client.isConnected());
  }

  @Test
  void testBuildSubscribePayloadThrowsOnSerializationFailure() throws Exception {
    ObjectMapper failingMapper = mock(ObjectMapper.class);
    when(failingMapper.writeValueAsString(any()))
        .thenThrow(new JsonProcessingException("Serialization error") {});

    AngelOneWebSocketClient failingClient =
        new AngelOneWebSocketClient(
            angelOneConfig,
            webSocketConfig,
            authManager,
            failingMapper,
            tickParser,
            liveQuoteCache,
            httpClient);

    assertThrows(
        IllegalStateException.class,
        () -> failingClient.buildSubscribePayload(List.of("99926000")));
    failingClient.shutdown();
  }

  private byte[] buildMode1Packet(String token, long exchangeTimestampMs, long ltpPaise) {
    ByteBuffer buffer =
        ByteBuffer.allocate(AngelOneBinaryTickParser.MODE_1_MIN_BYTES)
            .order(ByteOrder.LITTLE_ENDIAN);
    buffer.put(0, AngelOneBinaryTickParser.MODE_1_LTP);
    buffer.put(1, (byte) 1);
    byte[] tokenBytes = token.getBytes(StandardCharsets.US_ASCII);
    for (int i = 0; i < tokenBytes.length; i++) {
      buffer.put(2 + i, tokenBytes[i]);
    }
    buffer.putLong(27, 1L);
    buffer.putLong(35, exchangeTimestampMs);
    buffer.putLong(43, ltpPaise);
    return buffer.array();
  }
}
