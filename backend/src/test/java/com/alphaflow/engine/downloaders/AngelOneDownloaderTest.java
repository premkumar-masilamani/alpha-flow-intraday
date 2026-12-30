package com.alphaflow.engine.downloaders;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.alphaflow.common.enums.Timeframe;
import com.alphaflow.engine.configs.AngelOneConfig;
import com.alphaflow.engine.configs.AngelOneWebSocketConfig;
import com.alphaflow.engine.configs.MarketConfig;
import com.alphaflow.engine.downloaders.angelone.AngelOneClient;
import com.alphaflow.engine.downloaders.angelone.AngelOneLiveQuoteCache;
import com.alphaflow.engine.downloaders.angelone.AngelOneLiveQuoteCacheEntry;
import com.alphaflow.engine.downloaders.angelone.AngelOneWebSocketClient;
import com.alphaflow.engine.downloaders.angelone.dtos.AngelOneCandle;
import com.alphaflow.engine.downloaders.angelone.dtos.AngelOneQuote;
import com.alphaflow.engine.services.TradingCalendarService;
import com.alphaflow.persistence.entities.LiveQuote;
import com.alphaflow.persistence.entities.Ticker;
import com.alphaflow.persistence.repositories.IntradayPriceRepository;
import com.alphaflow.persistence.repositories.LiveQuoteRepository;
import com.alphaflow.persistence.repositories.TickerRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.annotation.Transactional;

class AngelOneDownloaderTest {

  private AngelOneConfig config;
  private AngelOneWebSocketConfig webSocketConfig;
  private AngelOneClient client;
  private AngelOneWebSocketClient webSocketClient;
  private AngelOneLiveQuoteCache liveQuoteCache;
  private IntradayPriceRepository intradayRepo;
  private TickerRepository tickerRepo;
  private LiveQuoteRepository liveQuoteRepo;
  private AngelOneDownloader downloader;
  private final ZoneId istZone = MarketConfig.IST_ZONE;

  @BeforeEach
  void setUp() {
    config = new AngelOneConfig();
    config.setApiKey("test-key");
    config.setClientCode("test-code");
    config.setPassword("test-pwd");
    config.setTotpKey("test-totp");
    config.setSessionStartTime(LocalTime.of(9, 15));
    config.setSessionEndTime(LocalTime.of(15, 30));
    config.setBackfillStartDate(LocalDate.of(2015, 1, 1));

    webSocketConfig = new AngelOneWebSocketConfig();
    webSocketConfig.setUrl("wss://smartapisocket.angelone.in/smart-stream");
    webSocketConfig.setHeartbeatSeconds(10L);
    webSocketConfig.setStaleThresholdSeconds(90L);

    client = mock(AngelOneClient.class);
    webSocketClient = mock(AngelOneWebSocketClient.class);
    liveQuoteCache = new AngelOneLiveQuoteCache();
    intradayRepo = mock(IntradayPriceRepository.class);
    tickerRepo = mock(TickerRepository.class);
    liveQuoteRepo = mock(LiveQuoteRepository.class);
    downloader =
        new AngelOneDownloader(
            config,
            webSocketConfig,
            client,
            webSocketClient,
            liveQuoteCache,
            intradayRepo,
            tickerRepo,
            liveQuoteRepo);
  }

  @Test
  void testDownloadEmptyActiveTickers() {
    when(intradayRepo.findLatestPriceTimesForActiveTickers(Timeframe._15M.getValue()))
        .thenReturn(Map.of());

    int result = downloader.downloadAndPersistIntradayPrices();

    assertEquals(0, result);
    verify(client, never()).fetch15mCandles(any(), any(), any(), any());
  }

  @Test
  void testDownloadTickerUpToDateSkipped() {
    Ticker ticker =
        Ticker.builder().tickerSymbol("NIFTY50").token("99926000").scripSymbol("NIFTY").build();

    // Latest saved time is far in future (greater than expected completed time)
    OffsetDateTime futureTime = OffsetDateTime.now(istZone).plusDays(1);
    when(intradayRepo.findLatestPriceTimesForActiveTickers(Timeframe._15M.getValue()))
        .thenReturn(Map.of(ticker, futureTime));

    int result = downloader.downloadAndPersistIntradayPrices();

    assertEquals(0, result);
    verify(client, never()).fetch15mCandles(any(), any(), any(), any());
  }

  @Test
  void testDownloadTickerOutdatedSyncSuccessSingleChunk() {
    Ticker ticker =
        Ticker.builder().tickerSymbol("NIFTY50").token("99926000").scripSymbol("NIFTY").build();

    OffsetDateTime expectedCompletedTime =
        TradingCalendarService.getExpectedLatestCompletedCandleTime(
            ZonedDateTime.now(istZone),
            config.getSessionStartTime(),
            config.getSessionEndTime(),
            15);
    OffsetDateTime latestTime = expectedCompletedTime.minusMinutes(30);
    when(intradayRepo.findLatestPriceTimesForActiveTickers(Timeframe._15M.getValue()))
        .thenReturn(Map.of(ticker, latestTime));

    // Candle 1: older than latestTime (filtered out by timestamp > effectiveMinTime)
    AngelOneCandle oldCandle =
        new AngelOneCandle(
            latestTime.minusMinutes(15),
            new BigDecimal("25000.00"),
            new BigDecimal("25050.00"),
            new BigDecimal("24990.00"),
            new BigDecimal("25040.00"),
            BigDecimal.ZERO);

    // Candle 2: valid new candle
    AngelOneCandle validCandle =
        new AngelOneCandle(
            latestTime.plusMinutes(15),
            new BigDecimal("25040.00"),
            new BigDecimal("25080.00"),
            new BigDecimal("25030.00"),
            new BigDecimal("25075.00"),
            BigDecimal.TEN);

    // Candle 3: far in future beyond overallEnd (filtered out by !timestamp.isAfter(overallEnd))
    AngelOneCandle futureCandle =
        new AngelOneCandle(
            expectedCompletedTime.plusDays(5),
            new BigDecimal("25075.00"),
            new BigDecimal("25090.00"),
            new BigDecimal("25070.00"),
            new BigDecimal("25085.00"),
            BigDecimal.ONE);

    when(client.fetch15mCandles(eq(MarketConfig.EXCHANGE_NSE), eq("99926000"), any(), any()))
        .thenReturn(List.of(oldCandle, validCandle, futureCandle));

    int result = downloader.downloadAndPersistIntradayPrices();

    assertEquals(1, result);
    verify(intradayRepo, times(1)).saveAll(any());
  }

  @Test
  void testDownloadNewTickerHistoricalBackfillMultiChunk() {
    Ticker ticker =
        Ticker.builder().tickerSymbol("NIFTY50").token("99926000").scripSymbol("NIFTY").build();

    // No existing candles (latestSavedTime == null)
    Map<Ticker, OffsetDateTime> tickerMap = new LinkedHashMap<>();
    tickerMap.put(ticker, null);
    when(intradayRepo.findLatestPriceTimesForActiveTickers(Timeframe._15M.getValue()))
        .thenReturn(tickerMap);

    OffsetDateTime expectedCompletedTime =
        TradingCalendarService.getExpectedLatestCompletedCandleTime(
            ZonedDateTime.now(istZone),
            config.getSessionStartTime(),
            config.getSessionEndTime(),
            15);

    config.setBackfillStartDate(expectedCompletedTime.toLocalDate().minusDays(3));

    OffsetDateTime chunk1Time =
        config.getBackfillStartDate().atTime(10, 0).atZone(istZone).toOffsetDateTime();
    AngelOneCandle candleChunk1 =
        new AngelOneCandle(
            chunk1Time,
            new BigDecimal("24000"),
            new BigDecimal("24100"),
            new BigDecimal("23900"),
            new BigDecimal("24050"),
            BigDecimal.ONE);

    OffsetDateTime chunk2Time = expectedCompletedTime.minusMinutes(15);
    AngelOneCandle candleChunk2 =
        new AngelOneCandle(
            chunk2Time,
            new BigDecimal("24050"),
            new BigDecimal("24150"),
            new BigDecimal("24000"),
            new BigDecimal("24120"),
            BigDecimal.TEN);

    when(client.fetch15mCandles(eq(MarketConfig.EXCHANGE_NSE), eq("99926000"), any(), any()))
        .thenReturn(List.of(candleChunk1, candleChunk2));

    int result = downloader.downloadAndPersistIntradayPrices();

    assertEquals(2, result);
    verify(client, times(1)).fetch15mCandles(any(), any(), any(), any());
    verify(intradayRepo, times(1)).saveAll(any());
  }

  @Test
  void testDownloadDeduplicatesDuplicateCandlesInBatch() {
    Ticker ticker =
        Ticker.builder().tickerSymbol("NIFTY50").token("99926000").scripSymbol("NIFTY").build();

    OffsetDateTime expectedCompletedTime =
        TradingCalendarService.getExpectedLatestCompletedCandleTime(
            ZonedDateTime.now(istZone),
            config.getSessionStartTime(),
            config.getSessionEndTime(),
            15);
    OffsetDateTime latestTime = expectedCompletedTime.minusMinutes(30);
    when(intradayRepo.findLatestPriceTimesForActiveTickers(Timeframe._15M.getValue()))
        .thenReturn(Map.of(ticker, latestTime));

    OffsetDateTime candleTime = expectedCompletedTime.minusMinutes(15);
    AngelOneCandle candle1 =
        new AngelOneCandle(
            candleTime,
            new BigDecimal("24000"),
            new BigDecimal("24100"),
            new BigDecimal("23900"),
            new BigDecimal("24050"),
            BigDecimal.ONE);
    AngelOneCandle candleDuplicate =
        new AngelOneCandle(
            candleTime,
            new BigDecimal("24000"),
            new BigDecimal("24100"),
            new BigDecimal("23900"),
            new BigDecimal("24050"),
            BigDecimal.ONE);

    when(client.fetch15mCandles(eq(MarketConfig.EXCHANGE_NSE), eq("99926000"), any(), any()))
        .thenReturn(List.of(candle1, candleDuplicate));

    int result = downloader.downloadAndPersistIntradayPrices();

    assertEquals(1, result);
    verify(intradayRepo, times(1)).saveAll(any());
  }

  @Test
  void testDownloadChunkReturnsEmptyCandles() {
    Ticker ticker =
        Ticker.builder().tickerSymbol("NIFTY50").token("99926000").scripSymbol("NIFTY").build();

    OffsetDateTime expectedCompletedTime =
        TradingCalendarService.getExpectedLatestCompletedCandleTime(
            ZonedDateTime.now(istZone),
            config.getSessionStartTime(),
            config.getSessionEndTime(),
            15);
    OffsetDateTime latestTime = expectedCompletedTime.minusMinutes(30);
    when(intradayRepo.findLatestPriceTimesForActiveTickers(Timeframe._15M.getValue()))
        .thenReturn(Map.of(ticker, latestTime));

    when(client.fetch15mCandles(any(), any(), any(), any())).thenReturn(List.of());

    int result = downloader.downloadAndPersistIntradayPrices();

    assertEquals(0, result);
    verify(client, times(1)).fetch15mCandles(any(), any(), any(), any());
    verify(intradayRepo, never()).saveAll(any());
  }

  @Test
  void testDownloadChunkReturnsCandlesButAllFilteredOut() {
    Ticker ticker =
        Ticker.builder().tickerSymbol("NIFTY50").token("99926000").scripSymbol("NIFTY").build();

    OffsetDateTime expectedCompletedTime =
        TradingCalendarService.getExpectedLatestCompletedCandleTime(
            ZonedDateTime.now(istZone),
            config.getSessionStartTime(),
            config.getSessionEndTime(),
            15);
    OffsetDateTime latestTime = expectedCompletedTime.minusMinutes(30);
    when(intradayRepo.findLatestPriceTimesForActiveTickers(Timeframe._15M.getValue()))
        .thenReturn(Map.of(ticker, latestTime));

    // Candle equal to latestTime -> timestamp.isAfter(latestTime) is false
    AngelOneCandle oldCandle =
        new AngelOneCandle(
            latestTime,
            new BigDecimal("25000.00"),
            new BigDecimal("25050.00"),
            new BigDecimal("24990.00"),
            new BigDecimal("25040.00"),
            BigDecimal.ZERO);

    when(client.fetch15mCandles(any(), any(), any(), any())).thenReturn(List.of(oldCandle));

    int result = downloader.downloadAndPersistIntradayPrices();

    assertEquals(0, result);
    verify(client, times(1)).fetch15mCandles(any(), any(), any(), any());
    verify(intradayRepo, never()).saveAll(any());
  }

  @Test
  void testDownloadLiveQuotesBatchesThreeTickers() {
    Ticker ticker1 =
        Ticker.builder()
            .tickerId(1L)
            .tickerSymbol("NIFTY50")
            .token("99926000")
            .scripSymbol("NIFTY")
            .isActive(true)
            .build();
    Ticker ticker2 =
        Ticker.builder()
            .tickerId(2L)
            .tickerSymbol("BANKNIFTY")
            .token(null)
            .scripSymbol("BANKNIFTY")
            .isActive(true)
            .build();
    Ticker ticker3 =
        Ticker.builder()
            .tickerId(3L)
            .tickerSymbol("RELIANCE")
            .token("2885")
            .scripSymbol("RELIANCE")
            .isActive(true)
            .build();

    List<Ticker> activeTickers = List.of(ticker1, ticker2, ticker3);
    when(tickerRepo.findByIsActiveTrue()).thenReturn(activeTickers);

    Map<String, AngelOneQuote> quotesResponse = new LinkedHashMap<>();
    quotesResponse.put(
        "99926000", new AngelOneQuote(new BigDecimal("25125.75"), "2026-10-16T10:00:00+05:30"));
    quotesResponse.put(
        "99926009", new AngelOneQuote(new BigDecimal("52000.50"), "2026-10-16T10:00:00+05:30"));
    quotesResponse.put(
        "2885", new AngelOneQuote(new BigDecimal("2950.25"), "2026-10-16T10:00:00+05:30"));

    when(client.getMarketQuotes(MarketConfig.EXCHANGE_NSE, List.of("99926000", "99926009", "2885")))
        .thenReturn(quotesResponse);

    OffsetDateTime currentTimestamp = OffsetDateTime.now(MarketConfig.IST_ZONE);
    LiveQuote existingQuote1 =
        LiveQuote.builder()
            .liveQuoteId(10L)
            .ticker(ticker1)
            .lastPrice(new BigDecimal("25000.00"))
            .quoteTime(currentTimestamp.minusMinutes(1))
            .build();
    when(liveQuoteRepo.findByTickerIn(activeTickers)).thenReturn(List.of(existingQuote1));
    when(liveQuoteRepo.saveAll(any()))
        .thenAnswer(invocation -> new ArrayList<>(invocation.getArgument(0)));

    List<LiveQuote> results = downloader.downloadLiveQuotes(currentTimestamp);

    assertEquals(3, results.size());
    assertEquals(10L, results.getFirst().getLiveQuoteId());
    assertEquals(new BigDecimal("25125.75"), results.getFirst().getLastPrice());
    assertSame(ticker1, results.getFirst().getTicker());
    assertEquals(new BigDecimal("52000.50"), results.get(1).getLastPrice());
    assertEquals(BigDecimal.ZERO, results.get(1).getVolume());
    assertEquals(new BigDecimal("2950.25"), results.getLast().getLastPrice());

    verify(client, times(1))
        .getMarketQuotes(MarketConfig.EXCHANGE_NSE, List.of("99926000", "99926009", "2885"));
    verify(liveQuoteRepo, times(1)).findByTickerIn(activeTickers);
    verify(liveQuoteRepo, times(1)).saveAll(any());
  }

  @Test
  void testDownloadLiveQuotesChunksOverFiftyTokens() {
    List<Ticker> activeTickers = new ArrayList<>();
    List<String> firstBatchTokens = new ArrayList<>();
    List<String> secondBatchTokens = new ArrayList<>();
    Map<String, AngelOneQuote> firstBatchResponse = new LinkedHashMap<>();
    Map<String, AngelOneQuote> secondBatchResponse = new LinkedHashMap<>();

    for (int index = 1; index <= 60; index++) {
      String token = "T" + index;
      Ticker ticker =
          Ticker.builder()
              .tickerId((long) index)
              .tickerSymbol("SYM" + index)
              .token(token)
              .scripSymbol("SYM" + index)
              .isActive(true)
              .build();
      activeTickers.add(ticker);
      AngelOneQuote quote =
          new AngelOneQuote(new BigDecimal("100.00"), "2026-10-16T10:00:00+05:30");
      if (index <= 50) {
        firstBatchTokens.add(token);
        firstBatchResponse.put(token, quote);
      } else {
        secondBatchTokens.add(token);
        secondBatchResponse.put(token, quote);
      }
    }

    when(tickerRepo.findByIsActiveTrue()).thenReturn(activeTickers);
    when(client.getMarketQuotes(MarketConfig.EXCHANGE_NSE, firstBatchTokens))
        .thenReturn(firstBatchResponse);
    when(client.getMarketQuotes(MarketConfig.EXCHANGE_NSE, secondBatchTokens))
        .thenReturn(secondBatchResponse);
    when(liveQuoteRepo.findByTickerIn(activeTickers)).thenReturn(List.of());
    when(liveQuoteRepo.saveAll(any()))
        .thenAnswer(invocation -> new ArrayList<>(invocation.getArgument(0)));

    List<LiveQuote> results =
        downloader.downloadLiveQuotes(OffsetDateTime.now(MarketConfig.IST_ZONE));

    assertEquals(60, results.size());
    verify(client, times(1)).getMarketQuotes(MarketConfig.EXCHANGE_NSE, firstBatchTokens);
    verify(client, times(1)).getMarketQuotes(MarketConfig.EXCHANGE_NSE, secondBatchTokens);
    verify(liveQuoteRepo, times(1)).findByTickerIn(activeTickers);
    verify(liveQuoteRepo, times(1)).saveAll(any());
  }

  @Test
  void testDownloadLiveQuotesEmptyActiveTickers() {
    when(tickerRepo.findByIsActiveTrue()).thenReturn(List.of());

    List<LiveQuote> results =
        downloader.downloadLiveQuotes(OffsetDateTime.now(MarketConfig.IST_ZONE));

    assertTrue(results.isEmpty());
    verify(client, never()).getMarketQuotes(any(), any());
    verify(liveQuoteRepo, never()).findByTickerIn(any());
    verify(liveQuoteRepo, never()).saveAll(any());
  }

  @Test
  void testDownloadLiveQuotesPartialResponseAndExistingUpdate() {
    Ticker ticker1 =
        Ticker.builder()
            .tickerId(1L)
            .tickerSymbol("NIFTY50")
            .token("99926000")
            .scripSymbol("NIFTY")
            .isActive(true)
            .build();
    Ticker ticker2 =
        Ticker.builder()
            .tickerId(2L)
            .tickerSymbol("BANKNIFTY")
            .token("99926009")
            .scripSymbol("BANKNIFTY")
            .isActive(true)
            .build();
    Ticker ticker3 =
        Ticker.builder()
            .tickerId(3L)
            .tickerSymbol("INFY")
            .token("1594")
            .scripSymbol("INFY")
            .isActive(true)
            .build();

    List<Ticker> activeTickers = List.of(ticker1, ticker2, ticker3);
    OffsetDateTime currentTimestamp = OffsetDateTime.now(MarketConfig.IST_ZONE);

    when(tickerRepo.findByIsActiveTrue()).thenReturn(activeTickers);
    when(client.getMarketQuotes(MarketConfig.EXCHANGE_NSE, List.of("99926000", "99926009", "1594")))
        .thenReturn(
            Map.of(
                "99926000",
                new AngelOneQuote(new BigDecimal("25125.75"), "2026-10-16T10:00:00+05:30"),
                "1594",
                new AngelOneQuote(new BigDecimal("1850.00"), "2026-10-16T10:00:00+05:30")));

    LiveQuote existingQuote =
        LiveQuote.builder()
            .liveQuoteId(10L)
            .ticker(ticker1)
            .lastPrice(new BigDecimal("25000.00"))
            .quoteTime(currentTimestamp.minusMinutes(1))
            .build();
    when(liveQuoteRepo.findByTickerIn(activeTickers)).thenReturn(List.of(existingQuote));
    when(liveQuoteRepo.saveAll(any()))
        .thenAnswer(invocation -> new ArrayList<>(invocation.getArgument(0)));

    List<LiveQuote> results = downloader.downloadLiveQuotes(currentTimestamp);

    assertEquals(2, results.size());
    assertEquals(ticker1, results.getFirst().getTicker());
    assertEquals(ticker3, results.getLast().getTicker());
    verify(liveQuoteRepo, times(1)).saveAll(any());
  }

  @Test
  void testDownloadLiveQuotesEmptyMarketResponse() {
    Ticker ticker =
        Ticker.builder()
            .tickerId(1L)
            .tickerSymbol("NIFTY50")
            .token("99926000")
            .scripSymbol("NIFTY")
            .isActive(true)
            .build();

    when(tickerRepo.findByIsActiveTrue()).thenReturn(List.of(ticker));
    when(client.getMarketQuotes(MarketConfig.EXCHANGE_NSE, List.of("99926000")))
        .thenReturn(Map.of());

    List<LiveQuote> results =
        downloader.downloadLiveQuotes(OffsetDateTime.now(MarketConfig.IST_ZONE));

    assertTrue(results.isEmpty());
    verify(liveQuoteRepo, never()).findByTickerIn(any());
    verify(liveQuoteRepo, never()).saveAll(any());
  }

  @Test
  void testDownloadTickerOffsetsStartWindowBy15Minutes() {
    Ticker ticker =
        Ticker.builder().tickerSymbol("NIFTY50").token("99926000").scripSymbol("NIFTY").build();
    OffsetDateTime latestSavedTime =
        OffsetDateTime.of(2026, 11, 6, 15, 15, 0, 0, ZoneOffset.of("+05:30"));

    when(intradayRepo.findLatestPriceTimesForActiveTickers(Timeframe._15M.getValue()))
        .thenReturn(Map.of(ticker, latestSavedTime));
    when(client.fetch15mCandles(eq(MarketConfig.EXCHANGE_NSE), eq("99926000"), any(), any()))
        .thenReturn(List.of());

    downloader.downloadAndPersistIntradayPrices();

    ArgumentCaptor<OffsetDateTime> startWindowCaptor =
        ArgumentCaptor.forClass(OffsetDateTime.class);
    verify(client, times(1))
        .fetch15mCandles(
            eq(MarketConfig.EXCHANGE_NSE), eq("99926000"), startWindowCaptor.capture(), any());
    assertEquals(latestSavedTime.plusMinutes(15), startWindowCaptor.getValue());
  }

  @Test
  void testDownloadPersistsEachTickerIndependentlyWithoutOuterTransaction() throws Exception {
    assertFalse(
        AngelOneDownloader.class.isAnnotationPresent(Transactional.class),
        "AngelOneDownloader class must not be annotated with @Transactional");
    assertFalse(
        AngelOneDownloader.class
            .getMethod("downloadAndPersistIntradayPrices")
            .isAnnotationPresent(Transactional.class),
        "downloadAndPersistIntradayPrices must not have an outer @Transactional annotation");

    Ticker firstTicker =
        Ticker.builder()
            .tickerId(1L)
            .tickerSymbol("NIFTY50")
            .token("99926000")
            .scripSymbol("NIFTY")
            .build();
    Ticker secondTicker =
        Ticker.builder()
            .tickerId(2L)
            .tickerSymbol("BANKNIFTY")
            .token("99926009")
            .scripSymbol("BANKNIFTY")
            .build();

    OffsetDateTime expectedCompletedTime =
        TradingCalendarService.getExpectedLatestCompletedCandleTime(
            ZonedDateTime.now(istZone),
            config.getSessionStartTime(),
            config.getSessionEndTime(),
            15);
    OffsetDateTime latestTime = expectedCompletedTime.minusMinutes(30);
    Map<Ticker, OffsetDateTime> latestTimes = new LinkedHashMap<>();
    latestTimes.put(firstTicker, latestTime);
    latestTimes.put(secondTicker, latestTime);

    when(intradayRepo.findLatestPriceTimesForActiveTickers(Timeframe._15M.getValue()))
        .thenReturn(latestTimes);

    AngelOneCandle firstCandle =
        new AngelOneCandle(
            latestTime.plusMinutes(15),
            new BigDecimal("25000.00"),
            new BigDecimal("25050.00"),
            new BigDecimal("24990.00"),
            new BigDecimal("25040.00"),
            BigDecimal.TEN);
    when(client.fetch15mCandles(eq(MarketConfig.EXCHANGE_NSE), eq("99926000"), any(), any()))
        .thenReturn(List.of(firstCandle));
    when(client.fetch15mCandles(eq(MarketConfig.EXCHANGE_NSE), eq("99926009"), any(), any()))
        .thenThrow(new IllegalStateException("Simulated downstream failure"));

    try {
      downloader.downloadAndPersistIntradayPrices();
    } catch (IllegalStateException expected) {
      // Expected exception on second ticker
    }

    verify(intradayRepo, times(1)).saveAll(any());
  }

  @Test
  void testDownloadLiveQuotesUsesFreshWebSocketCacheWithoutRestCalls() {
    Ticker ticker =
        Ticker.builder()
            .tickerId(1L)
            .tickerSymbol("NIFTY50")
            .token("99926000")
            .scripSymbol("NIFTY")
            .isActive(true)
            .build();
    when(tickerRepo.findByIsActiveTrue()).thenReturn(List.of(ticker));
    when(webSocketClient.isConnected()).thenReturn(true);

    AngelOneQuote cachedQuote =
        new AngelOneQuote(
            new BigDecimal("24501.2500"),
            new BigDecimal("24501.2500"),
            new BigDecimal("24501.2500"),
            new BigDecimal("24501.2500"),
            new BigDecimal("24501.2500"),
            BigDecimal.ZERO,
            "2026-12-30T12:00:00+05:30");
    liveQuoteCache.put(new AngelOneLiveQuoteCacheEntry("99926000", cachedQuote, Instant.now()));

    when(liveQuoteRepo.findByTickerIn(any())).thenReturn(List.of());
    when(liveQuoteRepo.saveAll(any())).thenAnswer(invocation -> invocation.getArgument(0));

    List<LiveQuote> result =
        downloader.downloadLiveQuotes(OffsetDateTime.parse("2026-12-30T12:00:00+05:30"));

    assertEquals(1, result.size());
    assertEquals(new BigDecimal("24501.2500"), result.getFirst().getLtp());
    verify(client, never()).getMarketQuotes(any(), any());
    verify(liveQuoteRepo, times(1)).saveAll(any());
  }
}
