package com.alphaflow.engine.schedulers;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.alphaflow.engine.configs.AngelOneConfig;
import com.alphaflow.engine.downloaders.angelone.AngelOneScripMasterManager;
import com.alphaflow.engine.downloaders.angelone.AngelOneWebSocketClient;
import com.alphaflow.engine.services.TradingCalendarService;
import com.alphaflow.engine.strategies.StrategyExecutionService;
import com.alphaflow.persistence.entities.SpecialTradingSession;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.JobExecution;
import org.springframework.batch.core.job.parameters.JobParameters;
import org.springframework.batch.core.launch.JobOperator;

class IntradaySchedulerTest {

  private AngelOneConfig config;
  private AngelOneScripMasterManager scripMasterManager;
  private AngelOneWebSocketClient webSocketClient;
  private StrategyExecutionService strategyExecutionService;
  private JobOperator jobOperator;
  private Job intradayCandleJob;
  private Job liveQuoteJob;
  private IntradayScheduler scheduler;

  @BeforeEach
  void setUp() {
    TradingCalendarService.clearHolidays();
    TradingCalendarService.setTradingDayOverride(true);
    config = new AngelOneConfig();
    config.setSessionStartTime(LocalTime.MIN);
    config.setSessionEndTime(LocalTime.MAX);

    scripMasterManager = mock(AngelOneScripMasterManager.class);
    webSocketClient = mock(AngelOneWebSocketClient.class);
    strategyExecutionService = mock(StrategyExecutionService.class);
    jobOperator = mock(JobOperator.class);
    intradayCandleJob = mock(Job.class);
    liveQuoteJob = mock(Job.class);
    scheduler =
        new IntradayScheduler(
            config,
            scripMasterManager,
            webSocketClient,
            strategyExecutionService,
            jobOperator,
            intradayCandleJob,
            liveQuoteJob);
  }

  @AfterEach
  void tearDown() {
    TradingCalendarService.clearHolidays();
  }

  @Test
  void testRunScheduledCandleSync() throws Exception {
    scheduler.runScheduledCandleSync();

    verify(jobOperator, times(1)).start(eq(intradayCandleJob), any(JobParameters.class));
    verify(jobOperator, never()).start(eq(liveQuoteJob), any(JobParameters.class));
  }

  @Test
  void testRunScheduledCandleSyncSkippedWhenMarketClosed() throws Exception {
    TradingCalendarService.setTradingDayOverride(false);
    scheduler.runScheduledCandleSync();

    verify(jobOperator, never()).start(any(Job.class), any(JobParameters.class));
  }

  @Test
  void testLiveQuoteUpdateExecutesDuringSpecialSession() throws Exception {
    TradingCalendarService.setTradingDayOverride(null);
    TradingCalendarService.setSpecialSessions(
        List.of(
            SpecialTradingSession.builder()
                .country("IN")
                .sessionDate(LocalDate.now())
                .sessionName("Diwali Muhurat Trading")
                .sessionStartTime(LocalTime.MIN)
                .sessionEndTime(LocalTime.MAX)
                .build()));

    scheduler.runLiveQuoteUpdate();

    verify(jobOperator, times(1)).start(eq(liveQuoteJob), any(JobParameters.class));
  }

  @Test
  void testRunScheduledScripMasterSync() {
    scheduler.runScheduledScripMasterSync();
    verify(scripMasterManager, times(1)).syncScripMaster();
  }

  @Test
  void testRunScheduledLiveQuoteUpdateAndRunOnStartup() throws Exception {
    scheduler.runScheduledLiveQuoteUpdate();
    scheduler.runOnStartup();

    verify(scripMasterManager, times(1)).syncScripMaster();
    verify(jobOperator, times(1)).start(eq(intradayCandleJob), any(JobParameters.class));
    verify(strategyExecutionService, times(1)).runAllStrategiesOnStartup();
    verify(jobOperator, times(2)).start(eq(liveQuoteJob), any(JobParameters.class));
  }

  @Test
  void testSyncIntradayCandlesExceptionHandled() throws Exception {
    doThrow(new RuntimeException("Simulated candle sync failure"))
        .when(jobOperator)
        .start(eq(intradayCandleJob), any(JobParameters.class));

    scheduler.syncIntradayCandles();
    verify(jobOperator, times(1)).start(eq(intradayCandleJob), any(JobParameters.class));
  }

  @Test
  void testSyncIntradayCandlesConcurrentSkipped() throws Exception {
    CountDownLatch startLatch = new CountDownLatch(1);
    CountDownLatch finishLatch = new CountDownLatch(1);

    doAnswer(
            invocation -> {
              startLatch.countDown();
              finishLatch.await(5, TimeUnit.SECONDS);
              return mock(JobExecution.class);
            })
        .when(jobOperator)
        .start(eq(intradayCandleJob), any(JobParameters.class));

    Thread thread = new Thread(scheduler::syncIntradayCandles);
    thread.start();

    startLatch.await(2, TimeUnit.SECONDS);
    scheduler.syncIntradayCandles();

    finishLatch.countDown();
    thread.join(2000);

    verify(jobOperator, times(1)).start(eq(intradayCandleJob), any(JobParameters.class));
  }

  @Test
  void testLiveQuoteUpdateExecutesDuringMarketHours() throws Exception {
    scheduler.runLiveQuoteUpdate();

    verify(jobOperator, never()).start(eq(intradayCandleJob), any(JobParameters.class));
    verify(jobOperator, times(1)).start(eq(liveQuoteJob), any(JobParameters.class));
  }

  @Test
  void testMarketSessionClosedSkipsLiveQuoteUpdate() throws Exception {
    TradingCalendarService.setTradingDayOverride(false);
    TradingCalendarService.setHolidays(Map.of(LocalDate.now(), "Test Holiday"));

    scheduler.runLiveQuoteUpdate();

    verify(webSocketClient, times(1)).disconnect();
    verify(jobOperator, never()).start(any(Job.class), any(JobParameters.class));
  }

  @Test
  void testRunLiveQuoteUpdateHandlesExceptionAndResetsRunningFlag() throws Exception {
    doThrow(new RuntimeException("Simulated live quote failure"))
        .when(jobOperator)
        .start(eq(liveQuoteJob), any(JobParameters.class));

    scheduler.runLiveQuoteUpdate();

    verify(jobOperator, times(1)).start(eq(liveQuoteJob), any(JobParameters.class));
  }

  @Test
  void testRunLiveQuoteUpdateConcurrentExecutionSkipped() throws Exception {
    CountDownLatch startLatch = new CountDownLatch(1);
    CountDownLatch finishLatch = new CountDownLatch(1);

    doAnswer(
            invocation -> {
              startLatch.countDown();
              finishLatch.await(5, TimeUnit.SECONDS);
              return mock(JobExecution.class);
            })
        .when(jobOperator)
        .start(eq(liveQuoteJob), any(JobParameters.class));

    Thread backgroundThread = new Thread(scheduler::runLiveQuoteUpdate);
    backgroundThread.start();

    startLatch.await(2, TimeUnit.SECONDS);
    scheduler.runLiveQuoteUpdate();

    finishLatch.countDown();
    backgroundThread.join(2000);

    verify(jobOperator, times(1)).start(eq(liveQuoteJob), any(JobParameters.class));
  }
}
