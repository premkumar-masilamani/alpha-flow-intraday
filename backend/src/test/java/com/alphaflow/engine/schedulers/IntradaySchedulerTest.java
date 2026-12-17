package com.alphaflow.engine.schedulers;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.alphaflow.engine.configs.AngelOneConfig;
import com.alphaflow.engine.downloaders.AngelOneDownloader;
import com.alphaflow.engine.downloaders.angelone.AngelOneScripMasterManager;
import com.alphaflow.engine.services.TradingCalendarService;
import com.alphaflow.engine.strategies.Intraday70PBounceStrategy;
import com.alphaflow.engine.strategies.StrategyExecutionService;
import com.alphaflow.persistence.entities.LiveQuote;
import com.alphaflow.persistence.entities.Ticker;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class IntradaySchedulerTest {

  private AngelOneConfig config;
  private AngelOneDownloader downloader;
  private Intraday70PBounceStrategy strategy;
  private AngelOneScripMasterManager scripMasterManager;
  private StrategyExecutionService strategyExecutionService;
  private IntradayScheduler scheduler;
  private Ticker niftyTicker;
  private LiveQuote liveQuote;

  @BeforeEach
  void setUp() {
    TradingCalendarService.clearHolidays();
    TradingCalendarService.setTradingDayOverride(true);
    config = new AngelOneConfig();
    config.setSessionStartTime(LocalTime.MIN);
    config.setSessionEndTime(LocalTime.MAX);

    downloader = mock(AngelOneDownloader.class);
    strategy = mock(Intraday70PBounceStrategy.class);
    scripMasterManager = mock(AngelOneScripMasterManager.class);
    strategyExecutionService = mock(StrategyExecutionService.class);
    scheduler =
        new IntradayScheduler(
            config, downloader, strategy, scripMasterManager, strategyExecutionService);

    niftyTicker =
        Ticker.builder()
            .tickerId(1L)
            .tickerSymbol("NIFTY50")
            .token("99926000")
            .scripSymbol("NIFTY")
            .isActive(true)
            .build();

    liveQuote =
        LiveQuote.builder()
            .liveQuoteId(100L)
            .ticker(niftyTicker)
            .lastPrice(new BigDecimal("25000.00"))
            .quoteTime(OffsetDateTime.now())
            .build();
  }

  @AfterEach
  void tearDown() {
    TradingCalendarService.clearHolidays();
  }

  @Test
  void testRunScheduledCandleSync() {
    when(downloader.downloadAndPersistIntradayPrices()).thenReturn(2);

    scheduler.runScheduledCandleSync();

    verify(downloader, times(1)).downloadAndPersistIntradayPrices();
    verify(downloader, never()).downloadLiveQuotes(any());
  }

  @Test
  void testRunScheduledScripMasterPreWarm() {
    scheduler.runScheduledScripMasterCache();
    verify(scripMasterManager, times(1)).cacheScripMaster();
  }

  @Test
  void testRunScheduledLiveQuoteUpdateAndRunOnStartup() {
    scheduler.runScheduledLiveQuoteUpdate();
    scheduler.runOnStartup();
    verify(scripMasterManager, times(1)).cacheScripMaster();
    verify(downloader, times(1)).downloadAndPersistIntradayPrices();
    verify(strategyExecutionService, times(1)).runAllStrategiesOnStartup();
  }

  @Test
  void testSyncIntradayCandlesExceptionHandled() {
    doThrow(new RuntimeException("Simulated candle sync failure"))
        .when(downloader)
        .downloadAndPersistIntradayPrices();

    scheduler.syncIntradayCandles();
    verify(downloader, times(1)).downloadAndPersistIntradayPrices();
  }

  @Test
  void testSyncIntradayCandlesConcurrentSkipped() throws Exception {
    CountDownLatch startLatch = new CountDownLatch(1);
    CountDownLatch finishLatch = new CountDownLatch(1);

    doAnswer(
            invocation -> {
              startLatch.countDown();
              finishLatch.await(5, TimeUnit.SECONDS);
              return 0;
            })
        .when(downloader)
        .downloadAndPersistIntradayPrices();

    Thread thread = new Thread(() -> scheduler.syncIntradayCandles());
    thread.start();

    startLatch.await(2, TimeUnit.SECONDS);
    // Second invocation skipped because first is still running
    scheduler.syncIntradayCandles();

    finishLatch.countDown();
    thread.join(2000);

    verify(downloader, times(1)).downloadAndPersistIntradayPrices();
  }

  @Test
  void testLiveQuoteUpdateExecutesDuringMarketHours() {
    when(downloader.downloadLiveQuotes(any(OffsetDateTime.class))).thenReturn(List.of(liveQuote));

    scheduler.runLiveQuoteUpdate();

    verify(downloader, never()).downloadAndPersistIntradayPrices();
    verify(downloader, times(1)).downloadLiveQuotes(any(OffsetDateTime.class));
    verify(strategy, times(1)).execute(niftyTicker, liveQuote);
  }

  @Test
  void testMarketSessionClosedSkipsLiveQuoteUpdate() {
    TradingCalendarService.setTradingDayOverride(false);
    TradingCalendarService.setHolidays(Map.of(LocalDate.now(), "Test Holiday"));

    scheduler.runLiveQuoteUpdate();

    verify(downloader, never()).downloadAndPersistIntradayPrices();
    verify(downloader, never()).downloadLiveQuotes(any());
    verify(strategy, never()).execute(any(), any());
  }

  @Test
  void testEmptyLiveQuotesSkipsStrategyExecution() {
    when(downloader.downloadLiveQuotes(any(OffsetDateTime.class))).thenReturn(List.of());

    scheduler.runLiveQuoteUpdate();

    verify(downloader, times(1)).downloadLiveQuotes(any(OffsetDateTime.class));
    verify(strategy, never()).execute(any(), any());
  }

  @Test
  void testRunLiveQuoteUpdateHandlesExceptionAndResetsRunningFlag() {
    doThrow(new RuntimeException("Simulated live quote failure"))
        .when(downloader)
        .downloadLiveQuotes(any(OffsetDateTime.class));

    scheduler.runLiveQuoteUpdate();

    verify(downloader, times(1)).downloadLiveQuotes(any(OffsetDateTime.class));
    verify(strategy, never()).execute(any(), any());
  }

  @Test
  void testRunLiveQuoteUpdateConcurrentExecutionSkipped() throws InterruptedException {
    CountDownLatch startLatch = new CountDownLatch(1);
    CountDownLatch finishLatch = new CountDownLatch(1);

    doAnswer(
            invocation -> {
              startLatch.countDown();
              finishLatch.await(5, TimeUnit.SECONDS);
              return List.of();
            })
        .when(downloader)
        .downloadLiveQuotes(any(OffsetDateTime.class));

    Thread backgroundThread = new Thread(() -> scheduler.runLiveQuoteUpdate());
    backgroundThread.start();

    startLatch.await(2, TimeUnit.SECONDS);

    // Second call skips because backgroundThread is still running
    scheduler.runLiveQuoteUpdate();

    finishLatch.countDown();
    backgroundThread.join(2000);

    verify(downloader, times(1)).downloadLiveQuotes(any(OffsetDateTime.class));
  }
}
