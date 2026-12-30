package com.alphaflow.engine.downloaders.angelone;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.alphaflow.engine.configs.AngelOneConfig;
import com.alphaflow.engine.downloaders.angelone.dtos.AngelOneInstrument;
import com.alphaflow.persistence.entities.AngelOneScrip;
import com.alphaflow.persistence.entities.Ticker;
import com.alphaflow.persistence.enums.TickerType;
import com.alphaflow.persistence.repositories.AngelOneScripRepository;
import com.alphaflow.persistence.repositories.TickerRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.web.client.RestClient;

class AngelOneScripMasterManagerTest {

  private static HttpServer mockServer;
  private static String serverBaseUrl;
  private static final AtomicInteger responseStatusCode = new AtomicInteger(200);
  private static final AtomicReference<String> responseContent = new AtomicReference<>("");
  private static final AtomicInteger requestCount = new AtomicInteger(0);

  private AngelOneConfig config;
  private ObjectMapper objectMapper;
  private TickerRepository tickerRepository;
  private AngelOneScripRepository angelOneScripRepository;
  private AngelOneScripMasterManager manager;
  private Ticker niftyTicker;

  @BeforeAll
  static void startMockServer() throws Exception {
    mockServer = HttpServer.create(new InetSocketAddress(0), 0);
    mockServer.createContext(
        "/",
        exchange -> {
          requestCount.incrementAndGet();
          int status = responseStatusCode.get();
          byte[] bytes = responseContent.get().getBytes(StandardCharsets.UTF_8);
          exchange.sendResponseHeaders(status, bytes.length);
          try (OutputStream outputStream = exchange.getResponseBody()) {
            outputStream.write(bytes);
          }
        });
    mockServer.start();
    serverBaseUrl = "http://localhost:" + mockServer.getAddress().getPort();
  }

  @AfterAll
  static void stopMockServer() {
    if (mockServer != null) {
      mockServer.stop(0);
    }
  }

  @BeforeEach
  void setUp() {
    responseStatusCode.set(200);
    responseContent.set("[]");
    requestCount.set(0);
    config = new AngelOneConfig();
    config.setScripMasterUrl(serverBaseUrl + "/scripMaster.json");
    objectMapper = new ObjectMapper();
    tickerRepository = mock(TickerRepository.class);
    angelOneScripRepository = mock(AngelOneScripRepository.class);
    manager =
        new AngelOneScripMasterManager(
            config, objectMapper, tickerRepository, angelOneScripRepository, RestClient.builder());

    niftyTicker =
        Ticker.builder()
            .tickerId((short) 1)
            .tickerSymbol("NIFTY50")
            .tickerName("NIFTY 50")
            .token("99926000")
            .scripSymbol("NIFTY")
            .tickerType(TickerType.INDEX)
            .isActive(true)
            .build();
  }

  @Test
  void testNonTradingDaySkipsHttpAndDb() {
    LocalDate sunday = LocalDate.of(2026, 10, 18);
    manager.syncScripMaster(sunday);
    List<AngelOneInstrument> instruments = manager.getNfoOptions(niftyTicker, sunday);

    assertTrue(instruments.isEmpty());
    assertEquals(0, requestCount.get());
    verify(tickerRepository, never()).findByIsActiveTrueAndTickerType(TickerType.INDEX);
    verify(angelOneScripRepository, never()).deleteBySessionDateBefore(any());
    verify(angelOneScripRepository, never()).saveAll(anyList());
  }

  @Test
  void testGetNfoOptionsWithNullTickerReturnsEmpty() {
    LocalDate tradingDay = LocalDate.of(2026, 10, 16);
    List<AngelOneInstrument> instruments = manager.getNfoOptions(null, tradingDay);
    assertTrue(instruments.isEmpty());
    assertEquals(0, requestCount.get());
  }

  @Test
  void testNoActiveTickersWithScripNameSkipsHttp() {
    LocalDate tradingDay = LocalDate.of(2026, 10, 16);
    when(tickerRepository.findByIsActiveTrueAndTickerType(TickerType.INDEX))
        .thenReturn(Collections.emptyList());

    manager.syncScripMaster(tradingDay);

    assertEquals(0, requestCount.get());
    verify(angelOneScripRepository, never()).saveAll(anyList());
  }

  @Test
  void testBlankScripNameIgnoredAndSkipsHttp() {
    LocalDate tradingDay = LocalDate.of(2026, 10, 16);
    Ticker blankScripTicker =
        Ticker.builder()
            .tickerId((short) 2)
            .tickerSymbol("TEST")
            .scripSymbol("   ")
            .tickerType(TickerType.INDEX)
            .build();
    when(tickerRepository.findByIsActiveTrueAndTickerType(TickerType.INDEX))
        .thenReturn(List.of(blankScripTicker));

    manager.syncScripMaster(tradingDay);

    assertEquals(0, requestCount.get());
    verify(angelOneScripRepository, never()).saveAll(anyList());
  }

  @Test
  void testCacheHitSkipsHttpDownload() {
    LocalDate tradingDay = LocalDate.of(2026, 10, 16);
    when(tickerRepository.findByIsActiveTrueAndTickerType(TickerType.INDEX))
        .thenReturn(List.of(niftyTicker));
    when(angelOneScripRepository.existsByTickerAndSessionDate(niftyTicker, tradingDay))
        .thenReturn(true);

    AngelOneScrip savedScrip =
        AngelOneScrip.builder()
            .scripId(10)
            .ticker(niftyTicker)
            .sessionDate(tradingDay)
            .token("39756")
            .symbol("NIFTY09NOV2620300CE")
            .name("NIFTY")
            .expiryDate(LocalDate.of(2026, 11, 9))
            .strikePrice(new BigDecimal("20300.0000"))
            .lotSize((short) 65)
            .instrumentType("OPTIDX")
            .exchange("NFO")
            .tickSize(new BigDecimal("0.0500"))
            .build();
    when(angelOneScripRepository.findByTickerAndSessionDateOrderByExpiryDateAscStrikePriceAsc(
            niftyTicker, tradingDay))
        .thenReturn(List.of(savedScrip));

    manager.syncScripMaster(tradingDay);
    List<AngelOneInstrument> instruments = manager.getNfoOptions(niftyTicker, tradingDay);

    assertEquals(0, requestCount.get());
    assertEquals(1, instruments.size());
    assertEquals("39756", instruments.getFirst().token());
    assertEquals(new BigDecimal("20300.0000"), instruments.getFirst().strike());
    verify(angelOneScripRepository, never()).deleteBySessionDateBefore(any());
  }

  @Test
  @SuppressWarnings("unchecked")
  void testSyncScripMasterPurgesOldAndSavesMatching() {
    LocalDate tradingDay = LocalDate.of(2026, 10, 16);
    when(tickerRepository.findByIsActiveTrueAndTickerType(TickerType.INDEX))
        .thenReturn(List.of(niftyTicker));
    when(angelOneScripRepository.existsByTickerAndSessionDate(niftyTicker, tradingDay))
        .thenReturn(false);

    String sampleJson =
        """
        [
          {
            "token": "39756",
            "symbol": "NIFTY09NOV2620300CE",
            "name": "NIFTY",
            "expiry": "09NOV2026",
            "strike": "2030000.000000",
            "lotsize": "65",
            "instrumenttype": "OPTIDX",
            "exch_seg": "NFO",
            "tick_size": "0.05",
            "extra_field": {"nested": "ignored"}
          },
          {
            "token": "39764",
            "symbol": "NIFTY09NOV2620400PE",
            "name": "NIFTY",
            "expiry": "09NOV2026",
            "strike": "20400.00",
            "lotsize": "invalid",
            "instrumenttype": "OPTIDX",
            "exch_seg": "NFO",
            "tick_size": ""
          },
          {
            "token": "40001",
            "symbol": "BANKNIFTY09NOV2650000CE",
            "name": "BANKNIFTY",
            "expiry": "09NOV2026",
            "strike": "5000000.000000",
            "lotsize": "30",
            "instrumenttype": "OPTIDX",
            "exch_seg": "NFO",
            "tick_size": "0.05"
          },
          {
            "token": "99999",
            "symbol": "RELIANCE26NOV26EQ",
            "name": "RELIANCE",
            "expiry": "",
            "strike": "-1.0",
            "lotsize": "1",
            "instrumenttype": "",
            "exch_seg": "NSE",
            "tick_size": "0.05"
          },
          {
            "token": "88888",
            "symbol": "INVALIDEXP",
            "name": "NIFTY",
            "expiry": "INVALID_DATE",
            "strike": "2050000",
            "lotsize": "65",
            "instrumenttype": "OPTIDX",
            "exch_seg": "NFO",
            "tick_size": "0.05"
          },
          {
            "token": "77777",
            "symbol": "INVALIDSTRIKE",
            "name": "NIFTY",
            "expiry": "09NOV2026",
            "strike": "NOT_A_NUMBER",
            "lotsize": "65",
            "instrumenttype": "OPTIDX",
            "exch_seg": "NFO",
            "tick_size": "invalid"
          },
          {
            "token": "11111",
            "symbol": "NIFTYNOEXP",
            "name": "NIFTY",
            "expiry": "",
            "strike": "2050000",
            "lotsize": "65",
            "instrumenttype": "OPTIDX",
            "exch_seg": "NFO"
          },
          {
            "token": "22222",
            "symbol": "NIFTYNOSTRIKE",
            "name": "NIFTY",
            "expiry": "09NOV2026",
            "strike": "",
            "lotsize": "65",
            "instrumenttype": "OPTIDX",
            "exch_seg": "NFO"
          },
          {
            "token": "33333",
            "symbol": "NIFTYFUT",
            "name": "NIFTY",
            "expiry": "09NOV2026",
            "strike": "-1",
            "lotsize": "65",
            "instrumenttype": "FUTIDX",
            "exch_seg": "NFO"
          },
          {
            "token": "   ",
            "symbol": "NIFTYBLANKTOKEN",
            "name": "NIFTY",
            "expiry": "09NOV2026",
            "strike": "2050000",
            "lotsize": "65",
            "instrumenttype": "OPTIDX",
            "exch_seg": "NFO"
          },
          {
            "token": "44444",
            "symbol": "NONAME",
            "expiry": "09NOV2026",
            "strike": "2050000",
            "lotsize": "65",
            "instrumenttype": "OPTIDX",
            "exch_seg": "NFO"
          }
        ]
        """;

    responseContent.set(sampleJson);
    manager.syncScripMaster(tradingDay);

    assertEquals(1, requestCount.get());
    verify(angelOneScripRepository, times(1)).deleteBySessionDateBefore(tradingDay);

    ArgumentCaptor<List<AngelOneScrip>> captor = ArgumentCaptor.forClass(List.class);
    verify(angelOneScripRepository, times(1)).saveAll(captor.capture());
    List<AngelOneScrip> saved = captor.getValue();
    assertEquals(2, saved.size());

    AngelOneScrip first = saved.get(0);
    assertEquals("39756", first.getToken());
    assertEquals("NIFTY", first.getName());
    assertEquals(new BigDecimal("20300.0000"), first.getStrikePrice());
    assertEquals((short) 65, first.getLotSize());
    assertEquals(new BigDecimal("0.0500"), first.getTickSize());

    AngelOneScrip second = saved.get(1);
    assertEquals("39764", second.getToken());
    assertEquals(new BigDecimal("20400.0000"), second.getStrikePrice());
    assertEquals((short) 1, second.getLotSize());
    assertEquals(new BigDecimal("0.0000"), second.getTickSize());
  }

  @Test
  @SuppressWarnings("unchecked")
  void testBatchPersistenceSplitsLargePayload() {
    LocalDate tradingDay = LocalDate.of(2026, 10, 16);
    when(tickerRepository.findByIsActiveTrueAndTickerType(TickerType.INDEX))
        .thenReturn(List.of(niftyTicker));
    when(angelOneScripRepository.existsByTickerAndSessionDate(niftyTicker, tradingDay))
        .thenReturn(false);

    StringBuilder jsonBuilder = new StringBuilder("[");
    for (int i = 0; i < 505; i++) {
      if (i > 0) {
        jsonBuilder.append(',');
      }
      jsonBuilder
          .append("{\"token\":\"")
          .append(10000 + i)
          .append("\",\"symbol\":\"NIFTY09NOV26")
          .append(20000 + i)
          .append("CE\",\"name\":\"NIFTY\",\"expiry\":\"09NOV2026\",\"strike\":\"")
          .append((20000 + i) * 100)
          .append(
              "\",\"lotsize\":\"65\",\"instrumenttype\":\"OPTIDX\",\"exch_seg\":\"NFO\",\"tick_size\":\"0.05\"}");
    }
    jsonBuilder.append(']');
    responseContent.set(jsonBuilder.toString());

    manager.syncScripMaster(tradingDay);

    ArgumentCaptor<List<AngelOneScrip>> captor = ArgumentCaptor.forClass(List.class);
    verify(angelOneScripRepository, times(2)).saveAll(captor.capture());
    List<List<AngelOneScrip>> batches = captor.getAllValues();
    assertEquals(500, batches.get(0).size());
    assertEquals(5, batches.get(1).size());
  }

  @Test
  void testGetNfoOptionsTriggersSyncOnCacheMiss() {
    LocalDate tradingDay = LocalDate.of(2026, 10, 16);
    when(tickerRepository.findByIsActiveTrueAndTickerType(TickerType.INDEX))
        .thenReturn(List.of(niftyTicker));
    when(angelOneScripRepository.existsByTickerAndSessionDate(niftyTicker, tradingDay))
        .thenReturn(false);
    when(angelOneScripRepository.findByTickerAndSessionDateOrderByExpiryDateAscStrikePriceAsc(
            niftyTicker, tradingDay))
        .thenReturn(Collections.emptyList());

    responseContent.set("[]");
    List<AngelOneInstrument> instruments = manager.getNfoOptions(niftyTicker, tradingDay);

    assertTrue(instruments.isEmpty());
    assertEquals(1, requestCount.get());
    verify(angelOneScripRepository, times(1)).deleteBySessionDateBefore(tradingDay);
  }

  @Test
  void testEmptyAndNonArrayResponses() {
    LocalDate tradingDay = LocalDate.of(2026, 10, 16);
    when(tickerRepository.findByIsActiveTrueAndTickerType(TickerType.INDEX))
        .thenReturn(List.of(niftyTicker));
    when(angelOneScripRepository.existsByTickerAndSessionDate(niftyTicker, tradingDay))
        .thenReturn(false);

    responseContent.set("");
    manager.syncScripMaster(tradingDay);
    verify(angelOneScripRepository, never()).saveAll(anyList());

    responseContent.set("{\"status\":\"error\"}");
    manager.syncScripMaster(tradingDay);
    verify(angelOneScripRepository, never()).saveAll(anyList());
  }

  @Test
  void testHttpErrorAndMalformedJsonAllowRetry() {
    LocalDate tradingDay = LocalDate.of(2026, 10, 16);
    when(tickerRepository.findByIsActiveTrueAndTickerType(TickerType.INDEX))
        .thenReturn(List.of(niftyTicker));
    when(angelOneScripRepository.existsByTickerAndSessionDate(niftyTicker, tradingDay))
        .thenReturn(false);

    responseStatusCode.set(500);
    responseContent.set("Internal Server Error");
    manager.syncScripMaster(tradingDay);
    verify(angelOneScripRepository, never()).deleteBySessionDateBefore(any());
    verify(angelOneScripRepository, never()).saveAll(anyList());

    responseStatusCode.set(200);
    responseContent.set("[{\"token\": \"1\", \"bad_json");
    manager.syncScripMaster(tradingDay);
    verify(angelOneScripRepository, never()).deleteBySessionDateBefore(any());
    verify(angelOneScripRepository, never()).saveAll(anyList());

    // Retry succeeds cleanly
    responseContent.set(
        """
        [
          {
            "token": "39756",
            "symbol": "NIFTY09NOV2620300CE",
            "name": "NIFTY",
            "expiry": "09NOV2026",
            "strike": "2030000",
            "lotsize": "",
            "instrumenttype": "OPTIDX",
            "exch_seg": "NFO",
            "tick_size": "0.05"
          }
        ]
        """);
    manager.syncScripMaster(tradingDay);
    verify(angelOneScripRepository, times(1)).deleteBySessionDateBefore(tradingDay);
    verify(angelOneScripRepository, times(1)).saveAll(anyList());
  }

  @Test
  void testNullRestClientBuilderAndNoArgSync() {
    AngelOneScripMasterManager defaultManager =
        new AngelOneScripMasterManager(
            config, objectMapper, tickerRepository, angelOneScripRepository, null);
    defaultManager.syncScripMaster();
    assertTrue(defaultManager.getNfoOptions(niftyTicker, LocalDate.of(2026, 10, 18)).isEmpty());
  }

  @Test
  void testInvalidTickSizeFallsBackToZero() {
    LocalDate tradingDay = LocalDate.of(2026, 10, 16);
    when(tickerRepository.findByIsActiveTrueAndTickerType(TickerType.INDEX))
        .thenReturn(List.of(niftyTicker));
    when(angelOneScripRepository.existsByTickerAndSessionDate(niftyTicker, tradingDay))
        .thenReturn(false);

    responseContent.set(
        """
        [
          {
            "token": "39756",
            "symbol": "NIFTY09NOV2620300CE",
            "name": "NIFTY",
            "expiry": "09NOV2026",
            "strike": "2030000",
            "lotsize": "",
            "instrumenttype": "OPTIDX",
            "exch_seg": "NFO",
            "tick_size": "bad"
          }
        ]
        """);
    manager.syncScripMaster(tradingDay);

    ArgumentCaptor<List<AngelOneScrip>> captor = ArgumentCaptor.forClass(List.class);
    verify(angelOneScripRepository, times(1)).saveAll(captor.capture());
    assertEquals(new BigDecimal("0.0000"), captor.getValue().getFirst().getTickSize());
  }

  @Test
  void testMalformedArrayElementThrowsIoException() {
    LocalDate tradingDay = LocalDate.of(2026, 10, 16);
    when(tickerRepository.findByIsActiveTrueAndTickerType(TickerType.INDEX))
        .thenReturn(List.of(niftyTicker));
    when(angelOneScripRepository.existsByTickerAndSessionDate(niftyTicker, tradingDay))
        .thenReturn(false);

    responseContent.set("[\"not-an-object\"]");
    manager.syncScripMaster(tradingDay);

    verify(angelOneScripRepository, never()).deleteBySessionDateBefore(any());
    verify(angelOneScripRepository, never()).saveAll(anyList());
  }
}
