package com.alphaflow.engine.downloaders.angelone;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.alphaflow.common.enums.Timeframe;
import com.alphaflow.engine.configs.AngelOneConfig;
import com.alphaflow.engine.configs.MarketConfig;
import com.alphaflow.engine.configs.RateLimiterConfig;
import com.alphaflow.engine.downloaders.RateLimiter;
import com.alphaflow.engine.downloaders.angelone.dtos.AngelOneCandle;
import com.alphaflow.engine.downloaders.angelone.dtos.AngelOneQuote;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

class AngelOneClientTest {

  private HttpServer server;
  private AngelOneConfig config;
  private AngelOneAuthManager authManager;
  private ObjectMapper objectMapper;
  private AngelOneClient client;

  @BeforeEach
  void setUp() throws Exception {
    server = HttpServer.create(new InetSocketAddress(0), 0);
    server.start();

    int port = server.getAddress().getPort();
    config = new AngelOneConfig();
    config.setCandleUrl(
        "http://localhost:" + port + "/rest/secure/angelbroking/historical/v1/getCandleData");
    config.setQuoteUrl("http://localhost:" + port + "/rest/secure/angelbroking/market/v1/quote");
    config.setApiKey("test-key");

    authManager = mock(AngelOneAuthManager.class);
    when(authManager.getValidJwtToken()).thenReturn("mock-bearer-token");

    objectMapper = new ObjectMapper();
    AngelOneNetworkHelper networkHelper = new AngelOneNetworkHelper();
    RateLimiterConfig rateLimiterConfig =
        RateLimiterConfig.builder()
            .delayMilliseconds(0L)
            .interChunkDelayMilliseconds(0L)
            .initialBackoffMs(0L)
            .jitterRangeMs(1L)
            .maxRateLimitRetries(3)
            .build();
    RateLimiter rateLimiter = new RateLimiter(rateLimiterConfig);
    client =
        new AngelOneClient(
            config, authManager, objectMapper, networkHelper, rateLimiter, RestClient.builder());
  }

  @AfterEach
  void tearDown() {
    if (server != null) {
      server.stop(0);
    }
  }

  @Test
  void testGetCandleDataSuccess() {
    String jsonResponse =
        """
        {
          "status": true,
          "message": "SUCCESS",
          "errorcode": "",
          "data": [
            ["2026-09-23T09:15:00+05:30", 25000.5, 25050.0, 24980.25, 25040.0, 15000],
            ["2026-09-23 09:30:00", 25040.0, 25080.0, 25020.0, 25070.0, 0]
          ]
        }
        """;

    server.createContext(
        "/rest/secure/angelbroking/historical/v1/getCandleData",
        exchange -> {
          assertEquals(
              "Bearer mock-bearer-token", exchange.getRequestHeaders().getFirst("Authorization"));
          assertEquals("test-key", exchange.getRequestHeaders().getFirst("X-PrivateKey"));
          assertNotNull(exchange.getRequestHeaders().getFirst("X-MACaddress"));
          assertNotNull(exchange.getRequestHeaders().getFirst("X-ClientLocalIP"));
          assertNotNull(exchange.getRequestHeaders().getFirst("X-ClientPublicIP"));

          byte[] bytes = jsonResponse.getBytes(StandardCharsets.UTF_8);
          exchange.getResponseHeaders().set("Content-Type", "application/json");
          exchange.sendResponseHeaders(200, bytes.length);
          try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
          }
        });

    List<AngelOneCandle> candles =
        client.getCandleData(
            MarketConfig.EXCHANGE_NSE,
            "99926000",
            Timeframe._15M,
            "2026-09-23 09:15",
            "2026-09-23 15:30");

    assertNotNull(candles);
    assertEquals(2, candles.size());
    assertEquals(new BigDecimal("25000.5"), candles.getFirst().open());
    assertEquals(new BigDecimal("25040.0"), candles.getFirst().close());
    assertEquals(new BigDecimal("15000"), candles.getFirst().volume());
    assertEquals(new BigDecimal("25070.0"), candles.get(1).close());
    assertEquals(BigDecimal.ZERO, candles.get(1).volume());
  }

  @Test
  void testGetCandleDataNoJwtToken() {
    when(authManager.getValidJwtToken()).thenReturn(null);
    List<AngelOneCandle> candles =
        client.getCandleData(
            MarketConfig.EXCHANGE_NSE,
            "99926000",
            Timeframe._15M,
            "2026-09-23 09:15",
            "2026-09-23 15:30");
    assertNull(candles);
  }

  @Test
  void testGetCandleDataStatusFalseTokenError() {
    String failJson =
        """
        {
          "status": false,
          "message": "Invalid Token",
          "errorcode": "AG8001",
          "data": null
        }
        """;

    server.createContext(
        "/rest/secure/angelbroking/historical/v1/getCandleData",
        exchange -> {
          byte[] bytes = failJson.getBytes(StandardCharsets.UTF_8);
          exchange.sendResponseHeaders(200, bytes.length);
          try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
          }
        });

    List<AngelOneCandle> candles =
        client.getCandleData(
            MarketConfig.EXCHANGE_NSE,
            "99926000",
            Timeframe._15M,
            "2026-09-23 09:15",
            "2026-09-23 15:30");

    assertNull(candles);
    verify(authManager, atLeastOnce()).invalidateSession();
  }

  @Test
  void testResolveToken() {
    assertEquals("99926000", AngelOneClient.resolveToken("NIFTY50"));
    assertEquals("99926009", AngelOneClient.resolveToken("BANKNIFTY"));
    assertEquals("UNKNOWN", AngelOneClient.resolveToken("UNKNOWN"));
  }

  @Test
  void testMapToAngelOneInterval() {
    assertEquals("FIFTEEN_MINUTE", AngelOneClient.mapToAngelOneInterval(Timeframe._15M));
    assertEquals("", AngelOneClient.mapToAngelOneInterval(null));
  }

  @Test
  void testGetMarketQuotesSuccess() {
    String jsonResponse =
        """
        {
          "status": true,
          "message": "SUCCESS",
          "errorcode": "",
          "data": {
            "fetched": [
              {
                "exchange": "NFO",
                "symbolToken": "12345",
                "ltp": 620.50,
                "exchFeedTime": "23-Sep-2026 15:30:00"
              },
              {
                "exchange": "NFO",
                "symbolToken": "12346",
                "ltp": 710.00
              }
            ]
          }
        }
        """;

    server.createContext(
        "/rest/secure/angelbroking/market/v1/quote/bulk",
        exchange -> {
          byte[] bytes = jsonResponse.getBytes(StandardCharsets.UTF_8);
          exchange.getResponseHeaders().set("Content-Type", "application/json");
          exchange.sendResponseHeaders(200, bytes.length);
          try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
          }
        });
    config.setQuoteUrl(
        "http://localhost:"
            + server.getAddress().getPort()
            + "/rest/secure/angelbroking/market/v1/quote/bulk");

    Map<String, AngelOneQuote> quotes =
        client.getMarketQuotes(MarketConfig.EXCHANGE_SEGMENT_NFO, List.of("12345", "12346"));

    assertEquals(2, quotes.size());
    assertEquals(0, new BigDecimal("620.50").compareTo(quotes.get("12345").lastPrice()));
    assertEquals("23-Sep-2026 15:30:00", quotes.get("12345").timestamp());
    assertEquals(0, new BigDecimal("710.00").compareTo(quotes.get("12346").lastPrice()));
    assertNotNull(quotes.get("12346").timestamp());
  }

  @Test
  void testGetMarketQuotesNullOrEmpty() {
    Map<String, AngelOneQuote> nullQuotes =
        client.getMarketQuotes(MarketConfig.EXCHANGE_SEGMENT_NFO, null);
    assertTrue(nullQuotes.isEmpty());

    Map<String, AngelOneQuote> emptyQuotes =
        client.getMarketQuotes(MarketConfig.EXCHANGE_SEGMENT_NFO, List.of());
    assertTrue(emptyQuotes.isEmpty());
  }

  @Test
  void testGetMarketQuotesNoJwt() {
    when(authManager.getValidJwtToken()).thenReturn(null);
    Map<String, AngelOneQuote> quotes =
        client.getMarketQuotes(MarketConfig.EXCHANGE_SEGMENT_NFO, List.of("12345"));
    assertTrue(quotes.isEmpty());
  }

  @Test
  void testGetMarketQuotesErrorResponseAndInvalidToken() {
    String errorJson =
        """
        {
          "status": false,
          "message": "Invalid token",
          "errorcode": "AG8001"
        }
        """;

    server.createContext(
        "/rest/secure/angelbroking/market/v1/quote/error",
        exchange -> {
          byte[] bytes = errorJson.getBytes(StandardCharsets.UTF_8);
          exchange.sendResponseHeaders(200, bytes.length);
          try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
          }
        });
    config.setQuoteUrl(
        "http://localhost:"
            + server.getAddress().getPort()
            + "/rest/secure/angelbroking/market/v1/quote/error");

    Map<String, AngelOneQuote> quotes =
        client.getMarketQuotes(MarketConfig.EXCHANGE_SEGMENT_NFO, List.of("12345"));
    assertTrue(quotes.isEmpty());
    verify(authManager, atLeastOnce()).invalidateSession();
  }

  @Test
  void testFetch15mCandlesSuccess() {
    String jsonResponse =
        """
        {
          "status": true,
          "message": "SUCCESS",
          "errorcode": "",
          "data": [
            ["2026-09-23T09:15:00+05:30", 25000.5, 25050.0, 24980.25, 25040.0, 15000]
          ]
        }
        """;

    server.createContext(
        "/rest/secure/angelbroking/historical/v1/getCandleData/fetch15m",
        exchange -> {
          byte[] bytes = jsonResponse.getBytes(StandardCharsets.UTF_8);
          exchange.getResponseHeaders().set("Content-Type", "application/json");
          exchange.sendResponseHeaders(200, bytes.length);
          try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
          }
        });
    config.setCandleUrl(
        "http://localhost:"
            + server.getAddress().getPort()
            + "/rest/secure/angelbroking/historical/v1/getCandleData/fetch15m");

    OffsetDateTime start = OffsetDateTime.now(MarketConfig.IST_ZONE).minusDays(10);
    OffsetDateTime end = OffsetDateTime.now(MarketConfig.IST_ZONE);

    List<AngelOneCandle> candles =
        client.fetch15mCandles(MarketConfig.EXCHANGE_NSE, "99926000", start, end);
    assertFalse(candles.isEmpty());
    assertEquals(1, candles.size());
  }

  @Test
  void testFetch15mCandlesMultiChunk() {
    AtomicInteger callCount = new AtomicInteger(0);

    server.createContext(
        "/rest/secure/angelbroking/historical/v1/getCandleData/multichunk",
        exchange -> {
          int call = callCount.incrementAndGet();
          String ts = (call == 1) ? "2026-09-23T09:15:00+05:30" : "2026-09-24T09:15:00+05:30";
          String jsonResponse =
              "{\"status\": true, \"message\": \"SUCCESS\", \"errorcode\": \"\", \"data\": [[\""
                  + ts
                  + "\", 25000.5, 25050.0, 24980.25, 25040.0, 15000]]}";
          byte[] bytes = jsonResponse.getBytes(StandardCharsets.UTF_8);
          exchange.getResponseHeaders().set("Content-Type", "application/json");
          exchange.sendResponseHeaders(200, bytes.length);
          try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
          }
        });
    config.setCandleUrl(
        "http://localhost:"
            + server.getAddress().getPort()
            + "/rest/secure/angelbroking/historical/v1/getCandleData/multichunk");

    OffsetDateTime start = OffsetDateTime.now(MarketConfig.IST_ZONE).minusDays(250);
    OffsetDateTime end = OffsetDateTime.now(MarketConfig.IST_ZONE);

    List<AngelOneCandle> candles =
        client.fetch15mCandles(MarketConfig.EXCHANGE_NSE, "99926000", start, end);
    assertEquals(2, candles.size());
  }

  @Test
  void testFetch15mCandlesMultiChunkDeduplicatesOverlappingCandles() {
    String jsonResponse =
        """
        {
          "status": true,
          "message": "SUCCESS",
          "errorcode": "",
          "data": [
            ["2026-09-23T09:15:00+05:30", 25000.5, 25050.0, 24980.25, 25040.0, 15000]
          ]
        }
        """;

    server.createContext(
        "/rest/secure/angelbroking/historical/v1/getCandleData/dedup",
        exchange -> {
          byte[] bytes = jsonResponse.getBytes(StandardCharsets.UTF_8);
          exchange.getResponseHeaders().set("Content-Type", "application/json");
          exchange.sendResponseHeaders(200, bytes.length);
          try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
          }
        });
    config.setCandleUrl(
        "http://localhost:"
            + server.getAddress().getPort()
            + "/rest/secure/angelbroking/historical/v1/getCandleData/dedup");

    OffsetDateTime start = OffsetDateTime.now(MarketConfig.IST_ZONE).minusDays(250);
    OffsetDateTime end = OffsetDateTime.now(MarketConfig.IST_ZONE);

    List<AngelOneCandle> candles =
        client.fetch15mCandles(MarketConfig.EXCHANGE_NSE, "99926000", start, end);
    assertEquals(
        1,
        candles.size(),
        "Expected overlapping identical candles across chunks to be deduplicated");
  }

  @Test
  void testFetch15mCandlesMissingParams() {
    assertTrue(
        client
            .fetch15mCandles(null, "99926000", OffsetDateTime.now(), OffsetDateTime.now())
            .isEmpty());
    assertTrue(
        client.fetch15mCandles("NSE", null, OffsetDateTime.now(), OffsetDateTime.now()).isEmpty());
    assertTrue(client.fetch15mCandles("NSE", "99926000", null, OffsetDateTime.now()).isEmpty());
    assertTrue(client.fetch15mCandles("NSE", "99926000", OffsetDateTime.now(), null).isEmpty());
  }

  @Test
  void testGetCandleDataHttp403RateLimitBackoffSuccess() {
    AtomicInteger attemptCounter = new AtomicInteger(0);
    String successJson =
        """
        {
          "status": true,
          "message": "SUCCESS",
          "errorcode": "",
          "data": [
            ["2026-09-23T09:15:00+05:30", 25000.5, 25050.0, 24980.25, 25040.0, 15000]
          ]
        }
        """;

    server.createContext(
        "/rest/secure/angelbroking/historical/v1/getCandleData/rate-limit-retry",
        exchange -> {
          int currentAttempt = attemptCounter.incrementAndGet();
          if (currentAttempt == 1) {
            byte[] bytes =
                "Access denied because of exceeding access rate".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(403, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
              os.write(bytes);
            }
          } else {
            byte[] bytes = successJson.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
              os.write(bytes);
            }
          }
        });

    config.setCandleUrl(
        "http://localhost:"
            + server.getAddress().getPort()
            + "/rest/secure/angelbroking/historical/v1/getCandleData/rate-limit-retry");

    List<AngelOneCandle> candles =
        client.getCandleData(
            MarketConfig.EXCHANGE_NSE,
            "99926000",
            Timeframe._15M,
            "2026-09-23 09:15",
            "2026-09-23 15:30");

    assertEquals(2, attemptCounter.get(), "Expected 1 retry after 403 rate limit");
    assertNotNull(candles);
    assertEquals(1, candles.size());
    assertEquals(new BigDecimal("25000.5"), candles.getFirst().open());
  }

  @Test
  void testGetCandleDataHttp403RateLimitMaxRetriesExceeded() {
    AtomicInteger attemptCounter = new AtomicInteger(0);

    server.createContext(
        "/rest/secure/angelbroking/historical/v1/getCandleData/rate-limit-max",
        exchange -> {
          attemptCounter.incrementAndGet();
          byte[] bytes =
              "Access denied because of exceeding access rate".getBytes(StandardCharsets.UTF_8);
          exchange.sendResponseHeaders(403, bytes.length);
          try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
          }
        });

    config.setCandleUrl(
        "http://localhost:"
            + server.getAddress().getPort()
            + "/rest/secure/angelbroking/historical/v1/getCandleData/rate-limit-max");

    List<AngelOneCandle> candles =
        client.getCandleData(
            MarketConfig.EXCHANGE_NSE,
            "99926000",
            Timeframe._15M,
            "2026-09-23 09:15",
            "2026-09-23 15:30");

    assertEquals(4, attemptCounter.get(), "Expected initial attempt + 3 retries (4 total)");
    assertNull(candles);
  }

  @Test
  void testGetCandleDataJsonRateLimitBackoffSuccess() {
    AtomicInteger attemptCounter = new AtomicInteger(0);
    String rateLimitJson =
        """
        {
          "status": false,
          "message": "Access denied because of exceeding access rate",
          "errorcode": "AG8003",
          "data": null
        }
        """;
    String successJson =
        """
        {
          "status": true,
          "message": "SUCCESS",
          "errorcode": "",
          "data": [
            ["2026-09-23T09:15:00+05:30", 25000.5, 25050.0, 24980.25, 25040.0, 15000]
          ]
        }
        """;

    server.createContext(
        "/rest/secure/angelbroking/historical/v1/getCandleData/json-rate-limit",
        exchange -> {
          int currentAttempt = attemptCounter.incrementAndGet();
          byte[] bytes =
              (currentAttempt == 1 ? rateLimitJson : successJson).getBytes(StandardCharsets.UTF_8);
          exchange.getResponseHeaders().set("Content-Type", "application/json");
          exchange.sendResponseHeaders(200, bytes.length);
          try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
          }
        });

    config.setCandleUrl(
        "http://localhost:"
            + server.getAddress().getPort()
            + "/rest/secure/angelbroking/historical/v1/getCandleData/json-rate-limit");

    List<AngelOneCandle> candles =
        client.getCandleData(
            MarketConfig.EXCHANGE_NSE,
            "99926000",
            Timeframe._15M,
            "2026-09-23 09:15",
            "2026-09-23 15:30");

    assertEquals(2, attemptCounter.get(), "Expected 1 retry after JSON status=false rate limit");
    assertEquals(1, candles.size());
  }

  @Test
  void testGetMarketQuotesHttp403RateLimitBackoffSuccess() {
    AtomicInteger attemptCounter = new AtomicInteger(0);
    String successJson =
        """
        {
          "status": true,
          "message": "SUCCESS",
          "errorcode": "",
          "data": {
            "fetched": [
              {
                "symbolToken": "99926000",
                "ltp": 25000.5,
                "open": 24950.0,
                "high": 25050.0,
                "low": 24900.0,
                "close": 24980.0,
                "changePercent": 0.5,
                "exchFeedTime": "2026-09-23T15:30:00+05:30"
              }
            ]
          }
        }
        """;

    server.createContext(
        "/rest/secure/angelbroking/market/v1/quote/rate-limit",
        exchange -> {
          int currentAttempt = attemptCounter.incrementAndGet();
          if (currentAttempt == 1) {
            byte[] bytes =
                "Access denied because of exceeding access rate".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(403, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
              os.write(bytes);
            }
          } else {
            byte[] bytes = successJson.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
              os.write(bytes);
            }
          }
        });

    config.setQuoteUrl(
        "http://localhost:"
            + server.getAddress().getPort()
            + "/rest/secure/angelbroking/market/v1/quote/rate-limit");

    Map<String, AngelOneQuote> quotes =
        client.getMarketQuotes(MarketConfig.EXCHANGE_NSE, List.of("99926000"));

    assertEquals(2, attemptCounter.get(), "Expected 1 retry after 403 quote rate limit");
    assertNotNull(quotes);
    assertEquals(1, quotes.size());
    assertEquals(new BigDecimal("25000.5"), quotes.get("99926000").lastPrice());
  }

  @Test
  void testGetCandleDataStatusTrueWithNullDataReturnsEmptyList() {
    String jsonResponse =
        """
        {
          "status": true,
          "message": "SUCCESS",
          "errorcode": "",
          "data": null
        }
        """;

    server.createContext(
        "/rest/secure/angelbroking/historical/v1/getCandleData/null-data",
        exchange -> {
          byte[] bytes = jsonResponse.getBytes(StandardCharsets.UTF_8);
          exchange.getResponseHeaders().set("Content-Type", "application/json");
          exchange.sendResponseHeaders(200, bytes.length);
          try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
          }
        });
    config.setCandleUrl(
        "http://localhost:"
            + server.getAddress().getPort()
            + "/rest/secure/angelbroking/historical/v1/getCandleData/null-data");

    List<AngelOneCandle> candles =
        client.getCandleData(
            MarketConfig.EXCHANGE_NSE,
            "99926000",
            Timeframe._15M,
            "2026-09-23 09:15",
            "2026-09-23 15:30");

    assertNotNull(candles);
    assertTrue(candles.isEmpty());
  }

  @Test
  void testFetch15mCandlesMultiChunkWithHolidayEmptyWindow() {
    AtomicInteger callCount = new AtomicInteger(0);

    server.createContext(
        "/rest/secure/angelbroking/historical/v1/getCandleData/holiday-multichunk",
        exchange -> {
          int call = callCount.incrementAndGet();
          String jsonResponse;
          if (call == 1) {
            jsonResponse =
                """
                {
                  "status": true,
                  "message": "SUCCESS",
                  "errorcode": "",
                  "data": [
                    ["2025-11-01T09:15:00+05:30", 24000.0, 24050.0, 23980.0, 24040.0, 10000]
                  ]
                }
                """;
          } else if (call == 2) {
            jsonResponse =
                """
                {
                  "status": true,
                  "message": "SUCCESS",
                  "errorcode": "",
                  "data": []
                }
                """;
          } else {
            jsonResponse =
                """
                {
                  "status": true,
                  "message": "SUCCESS",
                  "errorcode": "",
                  "data": [
                    ["2026-12-20T09:15:00+05:30", 25000.0, 25050.0, 24980.0, 25040.0, 12000]
                  ]
                }
                """;
          }
          byte[] bytes = jsonResponse.getBytes(StandardCharsets.UTF_8);
          exchange.getResponseHeaders().set("Content-Type", "application/json");
          exchange.sendResponseHeaders(200, bytes.length);
          try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
          }
        });
    config.setCandleUrl(
        "http://localhost:"
            + server.getAddress().getPort()
            + "/rest/secure/angelbroking/historical/v1/getCandleData/holiday-multichunk");

    OffsetDateTime end = OffsetDateTime.now(MarketConfig.IST_ZONE);
    OffsetDateTime start = end.minusDays(450);

    List<AngelOneCandle> candles =
        client.fetch15mCandles(MarketConfig.EXCHANGE_NSE, "99926000", start, end);

    assertEquals(3, callCount.get());
    assertEquals(2, candles.size());
  }

  @Test
  void testFetch15mCandlesStopsOnIntermediateChunkStatusFalse() {
    AtomicInteger callCount = new AtomicInteger(0);

    server.createContext(
        "/rest/secure/angelbroking/historical/v1/getCandleData/halt-status-false",
        exchange -> {
          int call = callCount.incrementAndGet();
          String jsonResponse;
          if (call == 1) {
            jsonResponse =
                """
                {
                  "status": true,
                  "message": "SUCCESS",
                  "errorcode": "",
                  "data": [
                    ["2025-11-01T09:15:00+05:30", 24000.0, 24050.0, 23980.0, 24040.0, 10000]
                  ]
                }
                """;
          } else {
            jsonResponse =
                """
                {
                  "status": false,
                  "message": "Internal error",
                  "errorcode": "AB1004",
                  "data": null
                }
                """;
          }
          byte[] bytes = jsonResponse.getBytes(StandardCharsets.UTF_8);
          exchange.getResponseHeaders().set("Content-Type", "application/json");
          exchange.sendResponseHeaders(200, bytes.length);
          try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
          }
        });
    config.setCandleUrl(
        "http://localhost:"
            + server.getAddress().getPort()
            + "/rest/secure/angelbroking/historical/v1/getCandleData/halt-status-false");

    OffsetDateTime end = OffsetDateTime.now(MarketConfig.IST_ZONE);
    OffsetDateTime start = end.minusDays(450);

    List<AngelOneCandle> candles =
        client.fetch15mCandles(MarketConfig.EXCHANGE_NSE, "99926000", start, end);

    assertEquals(2, callCount.get(), "Loop must terminate on Chunk 2 without requesting Chunk 3");
    assertEquals(1, candles.size());
  }

  @Test
  void testFetch15mCandlesStopsOnIntermediateChunkHttpError() {
    AtomicInteger callCount = new AtomicInteger(0);

    server.createContext(
        "/rest/secure/angelbroking/historical/v1/getCandleData/halt-http-error",
        exchange -> {
          int call = callCount.incrementAndGet();
          if (call == 1) {
            String jsonResponse =
                """
                {
                  "status": true,
                  "message": "SUCCESS",
                  "errorcode": "",
                  "data": [
                    ["2025-11-01T09:15:00+05:30", 24000.0, 24050.0, 23980.0, 24040.0, 10000]
                  ]
                }
                """;
            byte[] bytes = jsonResponse.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
              os.write(bytes);
            }
          } else {
            byte[] bytes = "Internal Server Error".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(500, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
              os.write(bytes);
            }
          }
        });
    config.setCandleUrl(
        "http://localhost:"
            + server.getAddress().getPort()
            + "/rest/secure/angelbroking/historical/v1/getCandleData/halt-http-error");

    OffsetDateTime end = OffsetDateTime.now(MarketConfig.IST_ZONE);
    OffsetDateTime start = end.minusDays(450);

    List<AngelOneCandle> candles =
        client.fetch15mCandles(MarketConfig.EXCHANGE_NSE, "99926000", start, end);

    assertEquals(2, callCount.get(), "Loop must terminate on Chunk 2 HTTP 500 without Chunk 3");
    assertEquals(1, candles.size());
  }
}
