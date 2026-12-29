package com.alphaflow.engine.strategies;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.alphaflow.common.enums.Timeframe;
import com.alphaflow.common.exceptions.NotificationException;
import com.alphaflow.engine.configs.MarketConfig;
import com.alphaflow.engine.services.NotificationTemplateEngine;
import com.alphaflow.engine.services.TelegramNotificationService;
import com.alphaflow.engine.services.TradingCalendarService;
import com.alphaflow.engine.strategies.enums.StrategyExecutionMode;
import com.alphaflow.engine.strategies.enums.StrategyTickerScope;
import com.alphaflow.persistence.entities.IntradayPrice;
import com.alphaflow.persistence.entities.LiveQuote;
import com.alphaflow.persistence.entities.StrategyRun;
import com.alphaflow.persistence.entities.Ticker;
import com.alphaflow.persistence.enums.TickerType;
import com.alphaflow.persistence.repositories.IntradayPriceRepository;
import com.alphaflow.persistence.repositories.StrategyRunRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class Reversal411StrategyTest {

  private static final ZoneOffset IST_OFFSET = ZoneOffset.of("+05:30");

  private IntradayPriceRepository intradayPriceRepository;
  private StrategyRunRepository strategyRunRepository;
  private TelegramNotificationService notificationService;
  private NotificationTemplateEngine templateEngine;
  private ObjectMapper objectMapper;
  private Reversal411Strategy strategy;
  private Ticker stockTicker;
  private Ticker indexTicker;

  @BeforeEach
  void setUp() {
    intradayPriceRepository = mock(IntradayPriceRepository.class);
    strategyRunRepository = mock(StrategyRunRepository.class);
    notificationService = mock(TelegramNotificationService.class);
    templateEngine = new NotificationTemplateEngine();
    objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());

    strategy =
        new Reversal411Strategy(
            intradayPriceRepository,
            strategyRunRepository,
            notificationService,
            templateEngine,
            objectMapper,
            new TradeReturnCalculator(strategyRunRepository));

    stockTicker =
        Ticker.builder()
            .tickerId(1L)
            .tickerSymbol("RELIANCE")
            .tickerName("Reliance Industries Ltd.")
            .tickerType(TickerType.STOCK)
            .isActive(true)
            .build();

    indexTicker =
        Ticker.builder()
            .tickerId(2L)
            .tickerSymbol("NIFTY50")
            .tickerName("NIFTY 50")
            .tickerType(TickerType.INDEX)
            .isActive(true)
            .build();

    when(strategyRunRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
    when(notificationService.sendNotification(any())).thenReturn(true);
  }

  @AfterEach
  void tearDown() {
    TradingCalendarService.clearHolidays();
  }

  @Test
  void metadata_returnsExpectedValues() {
    assertEquals("REVERSAL_4_1_1", strategy.getStrategyName());
    assertEquals(StrategyTickerScope.BOTH, strategy.getTickerScope());
    assertEquals(StrategyExecutionMode.BACKTEST_ONLY, strategy.getExecutionMode());
    assertTrue(strategy.getExecutionMode().isBacktestEnabled());
  }

  @Test
  void execute_nullOrUnsupportedTicker_skipsEvaluation() {
    LiveQuote quote =
        buildQuote(stockTicker, LocalDate.of(2026, 12, 24), LocalTime.of(15, 20), "98.50");
    Ticker untypedTicker =
        Ticker.builder().tickerId(99L).tickerSymbol("UNTYPED").tickerType(null).build();
    strategy.execute(null, quote);
    strategy.execute(untypedTicker, quote);
    verifyNoInteractions(intradayPriceRepository, strategyRunRepository, notificationService);
  }

  @Test
  void execute_outsideWindow_exitsEarly() {
    LiveQuote earlyQuote =
        buildQuote(stockTicker, LocalDate.of(2026, 12, 24), LocalTime.of(14, 45), "98.50");
    LiveQuote lateQuote =
        buildQuote(stockTicker, LocalDate.of(2026, 12, 24), LocalTime.of(15, 31), "98.50");

    strategy.execute(stockTicker, earlyQuote);
    strategy.execute(stockTicker, lateQuote);

    verifyNoInteractions(intradayPriceRepository, strategyRunRepository, notificationService);
  }

  @Test
  void execute_longReversal6R1G1R_sendsAlertAndPersists() {
    LocalDate today = LocalDate.of(2026, 12, 24);
    mockPriorDaysAndTodayOpen(
        stockTicker, today, List.of("G", "R", "R", "R", "R", "R", "R", "G", "R", "R"), "100.00");

    LiveQuote quote = buildQuote(stockTicker, today, LocalTime.of(15, 16), "98.50");
    strategy.execute(stockTicker, quote);

    ArgumentCaptor<String> messageCaptor = ArgumentCaptor.forClass(String.class);
    verify(notificationService, times(1)).sendNotification(messageCaptor.capture());
    String sentMessage = messageCaptor.getValue();
    assertTrue(sentMessage.contains("LONG REVERSAL"));
    assertTrue(sentMessage.contains("6R"));
    assertTrue(sentMessage.contains("RELIANCE"));
    assertTrue(sentMessage.contains("98\\.50"));

    ArgumentCaptor<StrategyRun> runCaptor = ArgumentCaptor.forClass(StrategyRun.class);
    verify(strategyRunRepository, times(1)).save(runCaptor.capture());
    assertTrue(runCaptor.getValue().getNotification());
    assertEquals("LONG", runCaptor.getValue().getDirection());
    assertEquals("6R -> 1G -> 1R", runCaptor.getValue().getState().get("matchedPattern"));
    assertEquals(
        List.of("G", "R", "R", "R", "R", "R", "R"),
        runCaptor.getValue().getState().get("priorDayColors"));
  }

  @Test
  void execute_shortReversal4G1R1G_sendsAlertAndPersists() {
    LocalDate today = LocalDate.of(2026, 12, 24);
    mockPriorDaysAndTodayOpen(
        indexTicker, today, List.of("R", "G", "G", "G", "G", "R", "R", "G", "R", "G"), "100.00");

    LiveQuote quote = buildQuote(indexTicker, today, LocalTime.of(15, 16), "101.50");
    strategy.execute(indexTicker, quote);

    ArgumentCaptor<String> messageCaptor = ArgumentCaptor.forClass(String.class);
    verify(notificationService, times(1)).sendNotification(messageCaptor.capture());
    String sentMessage = messageCaptor.getValue();
    assertTrue(sentMessage.contains("SHORT REVERSAL"));
    assertTrue(sentMessage.contains("4G"));
    assertTrue(sentMessage.contains("NIFTY50"));

    ArgumentCaptor<StrategyRun> runCaptor = ArgumentCaptor.forClass(StrategyRun.class);
    verify(strategyRunRepository, times(1)).save(runCaptor.capture());
    assertTrue(runCaptor.getValue().getNotification());
    assertEquals("SHORT", runCaptor.getValue().getDirection());
    assertEquals("4G -> 1R -> 1G", runCaptor.getValue().getState().get("matchedPattern"));
  }

  @Test
  void execute_alreadyNotified_skipsDuplicateAlert() {
    LocalDate today = LocalDate.of(2026, 12, 24);
    mockPriorDaysAndTodayOpen(
        stockTicker, today, List.of("G", "R", "R", "R", "R", "G", "R", "G", "R", "G"), "100.00");

    strategy.execute(stockTicker, buildQuote(stockTicker, today, LocalTime.of(15, 16), "98.50"));
    strategy.execute(stockTicker, buildQuote(stockTicker, today, LocalTime.of(15, 17), "98.00"));

    verify(notificationService, times(1)).sendNotification(any());
    verify(intradayPriceRepository, times(1))
        .findLatestByTickerAndTimeframeAndEndDate(
            eq(stockTicker), eq(Timeframe._15M.getValue()), any(), any());
  }

  @Test
  void execute_existingPersistedNotification_skipsAlertOnRestart() {
    LocalDate today = LocalDate.of(2026, 12, 24);
    Map<String, Object> existingStateMap =
        Map.of(
            "sessionDate",
            today.toString(),
            "dayOpen",
            100.00,
            "priorDayColors",
            List.of("G", "R", "R", "R", "R"),
            "streakCount",
            4,
            "matchedDirection",
            "LONG",
            "matchedPattern",
            "4R -> 1G -> 1R",
            "notificationSent",
            true);

    StrategyRun existingRun =
        StrategyRun.builder()
            .strategyName("REVERSAL_4_1_1")
            .ticker(stockTicker)
            .entryDate(today)
            .direction("LONG")
            .entryPrice(new BigDecimal("98.00"))
            .notification(true)
            .state(existingStateMap)
            .build();

    when(strategyRunRepository.findByStrategyNameAndTickerAndEntryDate(
            "REVERSAL_4_1_1", stockTicker, today))
        .thenReturn(List.of(existingRun));

    strategy.execute(stockTicker, buildQuote(stockTicker, today, LocalTime.of(15, 20), "98.00"));

    verifyNoInteractions(notificationService);
    verify(strategyRunRepository, never()).save(any());

    // When existing exit run has notification=true, it also skips alert on restart
    LocalDate exitDay = today.plusDays(2);
    StrategyRun existingExitRun =
        StrategyRun.builder()
            .strategyName("REVERSAL_4_1_1")
            .ticker(stockTicker)
            .entryDate(today)
            .exitDate(exitDay)
            .direction("LONG")
            .entryPrice(new BigDecimal("98.00"))
            .exitPrice(new BigDecimal("102.00"))
            .notification(true)
            .state(existingStateMap)
            .build();
    when(strategyRunRepository.findByStrategyNameAndTickerAndEntryDate(
            "REVERSAL_4_1_1", stockTicker, exitDay))
        .thenReturn(List.of());
    when(strategyRunRepository.findFirstByStrategyNameAndTickerAndExitDate(
            "REVERSAL_4_1_1", stockTicker, exitDay))
        .thenReturn(Optional.of(existingExitRun));
    strategy.execute(stockTicker, buildQuote(stockTicker, exitDay, LocalTime.of(15, 20), "102.00"));
    verifyNoInteractions(notificationService);

    // When existing run has notification=false, it falls back to buildInitialSessionState
    LocalDate nextDay = today.plusDays(1);
    StrategyRun unnotifiedRun =
        StrategyRun.builder()
            .strategyName("REVERSAL_4_1_1")
            .ticker(stockTicker)
            .entryDate(nextDay)
            .direction("LONG")
            .entryPrice(new BigDecimal("98.00"))
            .notification(false)
            .state(Map.of())
            .build();
    when(strategyRunRepository.findByStrategyNameAndTickerAndEntryDate(
            "REVERSAL_4_1_1", stockTicker, nextDay))
        .thenReturn(List.of(unnotifiedRun));
    when(intradayPriceRepository.findLatestByTickerAndTimeframeAndEndDate(
            eq(stockTicker), eq(Timeframe._15M.getValue()), any(), any()))
        .thenReturn(Collections.emptyList());
    strategy.execute(stockTicker, buildQuote(stockTicker, nextDay, LocalTime.of(15, 20), "98.00"));
  }

  @Test
  void execute_streakUnderFour_noAlert() {
    LocalDate today = LocalDate.of(2026, 12, 24);
    mockPriorDaysAndTodayOpen(
        stockTicker, today, List.of("G", "R", "R", "R", "G", "R", "R", "R", "G", "G"), "100.00");

    strategy.execute(stockTicker, buildQuote(stockTicker, today, LocalTime.of(15, 20), "98.50"));

    verifyNoInteractions(notificationService);
    verify(strategyRunRepository, never()).save(any());
  }

  @Test
  void execute_insufficientPriorDays_noAlert() {
    LocalDate today = LocalDate.of(2026, 12, 24);
    mockPriorDaysAndTodayOpen(stockTicker, today, List.of("G", "R", "R", "R"), "100.00");

    strategy.execute(stockTicker, buildQuote(stockTicker, today, LocalTime.of(15, 20), "98.50"));

    verifyNoInteractions(notificationService);
    verify(strategyRunRepository, never()).save(any());
  }

  @Test
  void execute_missingTodayCandles_noAlert() {
    LocalDate today = LocalDate.of(2026, 12, 24);
    when(strategyRunRepository.findByStrategyNameAndTickerAndEntryDate(
            "REVERSAL_4_1_1", stockTicker, today))
        .thenReturn(List.of());
    when(intradayPriceRepository.findLatestByTickerAndTimeframeAndEndDate(
            eq(stockTicker), eq(Timeframe._15M.getValue()), any(), any()))
        .thenReturn(Collections.emptyList());

    strategy.execute(stockTicker, buildQuote(stockTicker, today, LocalTime.of(15, 20), "98.50"));

    verifyNoInteractions(notificationService);
  }

  @Test
  void execute_dojiToday_noAlert() {
    LocalDate today = LocalDate.of(2026, 12, 24);
    mockPriorDaysAndTodayOpen(
        stockTicker, today, List.of("G", "R", "R", "R", "R", "G", "R", "G", "R", "G"), "100.00");

    strategy.execute(stockTicker, buildQuote(stockTicker, today, LocalTime.of(15, 20), "100.00"));

    verifyNoInteractions(notificationService);
    verify(strategyRunRepository, never()).save(any());
  }

  @Test
  void execute_telegramThrows_keepsNotificationFalseAndAllowsRetry() {
    LocalDate today = LocalDate.of(2026, 12, 24);
    mockPriorDaysAndTodayOpen(
        stockTicker, today, List.of("G", "R", "R", "R", "R", "G", "R", "G", "R", "G"), "100.00");

    doThrow(new NotificationException("Telegram timeout"))
        .when(notificationService)
        .sendNotification(any());

    strategy.execute(stockTicker, buildQuote(stockTicker, today, LocalTime.of(15, 20), "98.50"));

    ArgumentCaptor<StrategyRun> runCaptor = ArgumentCaptor.forClass(StrategyRun.class);
    verify(strategyRunRepository, times(1)).save(runCaptor.capture());
    assertFalse(runCaptor.getValue().getNotification());
  }

  @Test
  void execute_newSessionRollsOverState() {
    LocalDate dayOne = LocalDate.of(2026, 12, 23);
    LocalDate dayTwo = LocalDate.of(2026, 12, 24);

    mockPriorDaysAndTodayOpen(stockTicker, dayOne, List.of("G", "R", "R", "R", "R"), "100.00");
    strategy.execute(stockTicker, buildQuote(stockTicker, dayOne, LocalTime.of(15, 20), "98.50"));

    mockPriorDaysAndTodayOpen(stockTicker, dayTwo, List.of("R", "G", "G", "G", "G"), "100.00");
    strategy.execute(stockTicker, buildQuote(stockTicker, dayTwo, LocalTime.of(15, 20), "101.50"));

    verify(notificationService, times(2)).sendNotification(any());
  }

  @Test
  void backtestSession_backfillsStateWithoutTelegram() {
    LocalDate sessionDate = LocalDate.of(2026, 12, 24);
    mockPriorDaysAndTodayOpen(
        stockTicker, sessionDate, List.of("G", "R", "R", "R", "R", "R"), "100.00");

    List<IntradayPrice> sessionCandles =
        List.of(
            buildCandle(stockTicker, sessionDate, LocalTime.of(9, 15), "100.00", "99.50"),
            buildCandle(stockTicker, sessionDate, LocalTime.of(15, 15), "99.50", "98.25"));

    strategy.backtestSession(stockTicker, sessionDate, sessionCandles);

    LocalDate nextSessionDate = sessionDate.plusDays(1);
    List<IntradayPrice> nextSessionCandles =
        List.of(buildCandle(stockTicker, nextSessionDate, LocalTime.of(9, 15), "98.00", "99.00"));
    strategy.backtestSession(stockTicker, nextSessionDate, nextSessionCandles);

    verifyNoInteractions(notificationService);
    verify(intradayPriceRepository, times(1))
        .findLatestByTickerAndTimeframeAndEndDate(
            eq(stockTicker), eq(Timeframe._15M.getValue()), any(), any());
    ArgumentCaptor<StrategyRun> runCaptor = ArgumentCaptor.forClass(StrategyRun.class);
    verify(strategyRunRepository, times(1)).save(runCaptor.capture());
    assertFalse(runCaptor.getValue().getNotification());
    assertEquals("LONG", runCaptor.getValue().getDirection());
    assertEquals("5R -> 1G -> 1R", runCaptor.getValue().getState().get("matchedPattern"));
  }

  @Test
  void backtestSession_nullOrEmptyOrInsufficient_handlesGracefully() {
    LocalDate sessionDate = LocalDate.of(2026, 12, 24);
    strategy.backtestSession(null, sessionDate, Collections.emptyList());
    strategy.backtestSession(stockTicker, sessionDate, null);
    strategy.backtestSession(stockTicker, sessionDate, Collections.emptyList());

    when(intradayPriceRepository.findLatestByTickerAndTimeframeAndEndDate(
            eq(stockTicker), eq(Timeframe._15M.getValue()), any(), any()))
        .thenReturn(Collections.emptyList());
    strategy.backtestSession(
        stockTicker,
        sessionDate,
        List.of(buildCandle(stockTicker, sessionDate, LocalTime.of(9, 15), "100.00", "99.00")));

    // Second backtest when stateMap already has an entry with null priorDayColors
    LocalDate nextDate = sessionDate.plusDays(1);
    strategy.execute(stockTicker, buildQuote(stockTicker, nextDate, LocalTime.of(15, 20), "99.00"));
    strategy.backtestSession(
        stockTicker,
        nextDate,
        List.of(buildCandle(stockTicker, nextDate, LocalTime.of(9, 15), "99.00", "98.00")));

    verifyNoInteractions(notificationService);
  }

  @Test
  void execute_priorDaysWithoutTodayCandles_noAlert() {
    LocalDate today = LocalDate.of(2026, 12, 24);
    when(strategyRunRepository.findByStrategyNameAndTickerAndEntryDate(
            "REVERSAL_4_1_1", stockTicker, today))
        .thenReturn(List.of());
    List<IntradayPrice> onlyPriorDayCandles =
        List.of(
            buildCandle(stockTicker, today.minusDays(1), LocalTime.of(15, 15), "100.00", "99.00"));
    when(intradayPriceRepository.findLatestByTickerAndTimeframeAndEndDate(
            eq(stockTicker), eq(Timeframe._15M.getValue()), any(), any()))
        .thenReturn(onlyPriorDayCandles);

    strategy.execute(stockTicker, buildQuote(stockTicker, today, LocalTime.of(15, 20), "98.50"));
    verifyNoInteractions(notificationService);
  }

  @Test
  void execute_moreThanTenPriorDaysAndNonMatchingPrevDay_coversAllPatternBranches() {
    LocalDate dayOne = LocalDate.of(2026, 12, 23);
    mockPriorDaysAndTodayOpen(
        stockTicker,
        dayOne,
        List.of("R", "R", "R", "R", "R", "G", "R", "G", "R", "G", "R"),
        "100.00");
    strategy.execute(stockTicker, buildQuote(stockTicker, dayOne, LocalTime.of(15, 20), "98.50"));

    LocalDate dayTwo = LocalDate.of(2026, 12, 24);
    mockPriorDaysAndTodayOpen(stockTicker, dayTwo, List.of("G", "G", "G", "G", "G"), "100.00");
    strategy.execute(stockTicker, buildQuote(stockTicker, dayTwo, LocalTime.of(15, 20), "101.50"));

    LocalDate dayThree = LocalDate.of(2026, 12, 25);
    mockPriorDaysAndTodayOpen(stockTicker, dayThree, List.of("R", "G", "G", "G", "R"), "100.00");
    strategy.execute(
        stockTicker, buildQuote(stockTicker, dayThree, LocalTime.of(15, 20), "101.50"));

    verifyNoInteractions(notificationService);
  }

  @Test
  void execute_day7LongStopLossExit_whenDay7Red_sendsExitAlertAndDeduplicates() {
    LocalDate day6 = LocalDate.of(2026, 12, 23);
    final LocalDate day7 = LocalDate.of(2026, 12, 24);
    mockPriorDaysAndTodayOpen(stockTicker, day7, List.of("R", "G", "R", "R", "R", "R"), "98.00");
    mockPreviousRun(stockTicker, day6, "LONG", "4R -> 1G -> 1R");

    strategy.execute(stockTicker, buildQuote(stockTicker, day7, LocalTime.of(15, 18), "97.00"));
    strategy.execute(stockTicker, buildQuote(stockTicker, day7, LocalTime.of(15, 19), "96.50"));

    ArgumentCaptor<String> messageCaptor = ArgumentCaptor.forClass(String.class);
    verify(notificationService, times(1)).sendNotification(messageCaptor.capture());
    String sentMessage = messageCaptor.getValue();
    assertTrue(sentMessage.contains("STOP LOSS EXIT"));
    assertTrue(sentMessage.contains("LONG REVERSAL"));
    assertTrue(sentMessage.contains("4R"));

    ArgumentCaptor<StrategyRun> runCaptor = ArgumentCaptor.forClass(StrategyRun.class);
    verify(strategyRunRepository, times(1)).save(runCaptor.capture());
    assertTrue(runCaptor.getValue().getNotification());
    assertEquals("LONG", runCaptor.getValue().getState().get("exitDirection"));
    assertEquals("SL", runCaptor.getValue().getState().get("exitType"));
  }

  @Test
  void execute_day7ShortStopLossExit_whenDay7Green_sendsExitAlert() {
    LocalDate day6 = LocalDate.of(2026, 12, 23);
    final LocalDate day7 = LocalDate.of(2026, 12, 24);
    mockPriorDaysAndTodayOpen(indexTicker, day7, List.of("G", "R", "G", "G", "G", "G"), "101.00");
    mockPreviousRun(indexTicker, day6, "SHORT", "4G -> 1R -> 1G");

    strategy.execute(indexTicker, buildQuote(indexTicker, day7, LocalTime.of(15, 18), "102.50"));

    ArgumentCaptor<String> messageCaptor = ArgumentCaptor.forClass(String.class);
    verify(notificationService, times(1)).sendNotification(messageCaptor.capture());
    String sentMessage = messageCaptor.getValue();
    assertTrue(sentMessage.contains("STOP LOSS EXIT"));
    assertTrue(sentMessage.contains("SHORT REVERSAL"));

    ArgumentCaptor<StrategyRun> runCaptor = ArgumentCaptor.forClass(StrategyRun.class);
    verify(strategyRunRepository, times(1)).save(runCaptor.capture());
    assertTrue(runCaptor.getValue().getNotification());
    assertEquals("SHORT", runCaptor.getValue().getState().get("exitDirection"));
    assertEquals("SL", runCaptor.getValue().getState().get("exitType"));
  }

  @Test
  void execute_day7NonExitConditions_noStopLossAlert() {
    LocalDate day6 = LocalDate.of(2026, 12, 23);
    final LocalDate day7 = LocalDate.of(2026, 12, 24);
    mockPriorDaysAndTodayOpen(stockTicker, day7, List.of("R", "G", "R", "R", "R", "R"), "98.00");
    mockPreviousRun(stockTicker, day6, "LONG", "4R -> 1G -> 1R");
    // Day 7 is Green -> no SL exit for LONG
    strategy.execute(stockTicker, buildQuote(stockTicker, day7, LocalTime.of(15, 18), "99.00"));

    LocalDate day8 = LocalDate.of(2026, 12, 28);
    mockPriorDaysAndTodayOpen(indexTicker, day8, List.of("G", "R", "G", "G", "G", "G"), "101.00");
    mockPreviousRun(indexTicker, LocalDate.of(2026, 12, 25), "SHORT", "4G -> 1R -> 1G");
    // Day 7 is Red -> no SL exit for SHORT
    strategy.execute(indexTicker, buildQuote(indexTicker, day8, LocalTime.of(15, 18), "100.00"));

    LocalDate day9 = LocalDate.of(2026, 12, 29);
    mockPriorDaysAndTodayOpen(stockTicker, day9, List.of("R", "R", "G", "R", "R"), "100.00");
    mockPreviousRun(stockTicker, day8, "NONE", null);
    strategy.execute(stockTicker, buildQuote(stockTicker, day9, LocalTime.of(15, 18), "99.00"));

    verifyNoInteractions(notificationService);
  }

  @Test
  void execute_day7ExitTelegramThrows_keepsNotificationFalse() {
    LocalDate day6 = LocalDate.of(2026, 12, 23);
    final LocalDate day7 = LocalDate.of(2026, 12, 24);
    mockPriorDaysAndTodayOpen(stockTicker, day7, List.of("R", "G", "R", "R", "R", "R"), "98.00");
    mockPreviousRun(stockTicker, day6, "LONG", "4R -> 1G -> 1R");

    doThrow(new NotificationException("Telegram down"))
        .when(notificationService)
        .sendNotification(any());

    strategy.execute(stockTicker, buildQuote(stockTicker, day7, LocalTime.of(15, 18), "97.00"));

    ArgumentCaptor<StrategyRun> runCaptor = ArgumentCaptor.forClass(StrategyRun.class);
    verify(strategyRunRepository, times(1)).save(runCaptor.capture());
    assertFalse(runCaptor.getValue().getNotification());
    assertEquals("LONG", runCaptor.getValue().getState().get("exitDirection"));
    assertEquals("SL", runCaptor.getValue().getState().get("exitType"));
  }

  @Test
  void backtestSession_day7StopLossExit_recordsExitWithoutTelegram() {
    LocalDate day6 = LocalDate.of(2026, 12, 23);
    final LocalDate day7 = LocalDate.of(2026, 12, 24);
    mockPriorDaysAndTodayOpen(stockTicker, day6, List.of("G", "R", "R", "R", "R"), "100.00");

    // Day 6: LONG entry
    strategy.backtestSession(
        stockTicker,
        day6,
        List.of(buildCandle(stockTicker, day6, LocalTime.of(9, 15), "100.00", "99.00")));
    StrategyRun stockOpenRun =
        StrategyRun.builder()
            .strategyName("REVERSAL_4_1_1")
            .ticker(stockTicker)
            .entryDate(day6)
            .direction("LONG")
            .entryPrice(new BigDecimal("99.00"))
            .notification(false)
            .state(new java.util.HashMap<>())
            .build();
    when(strategyRunRepository
            .findFirstByStrategyNameAndTickerAndExitDateIsNullOrderByEntryDateDesc(
                "REVERSAL_4_1_1", stockTicker))
        .thenReturn(Optional.of(stockOpenRun));

    // Day 7: Red -> EXIT_LONG_SL
    strategy.backtestSession(
        stockTicker,
        day7,
        List.of(buildCandle(stockTicker, day7, LocalTime.of(9, 15), "99.00", "97.50")));
    // Day 8 after SL exit should NOT carry position forward
    LocalDate stockDay8 = day7.plusDays(1);
    strategy.backtestSession(
        stockTicker,
        stockDay8,
        List.of(buildCandle(stockTicker, stockDay8, LocalTime.of(9, 15), "97.50", "97.00")));

    // Index ticker: Day 6 SHORT entry -> Day 7 Green EXIT_SHORT_SL
    mockPriorDaysAndTodayOpen(indexTicker, day6, List.of("R", "G", "G", "G", "G"), "100.00");
    strategy.backtestSession(
        indexTicker,
        day6,
        List.of(buildCandle(indexTicker, day6, LocalTime.of(9, 15), "100.00", "101.00")));
    StrategyRun indexOpenRun =
        StrategyRun.builder()
            .strategyName("REVERSAL_4_1_1")
            .ticker(indexTicker)
            .entryDate(day6)
            .direction("SHORT")
            .entryPrice(new BigDecimal("101.00"))
            .notification(false)
            .state(new java.util.HashMap<>())
            .build();
    when(strategyRunRepository
            .findFirstByStrategyNameAndTickerAndExitDateIsNullOrderByEntryDateDesc(
                "REVERSAL_4_1_1", indexTicker))
        .thenReturn(Optional.of(indexOpenRun));
    strategy.backtestSession(
        indexTicker,
        day7,
        List.of(buildCandle(indexTicker, day7, LocalTime.of(9, 15), "101.00", "102.50")));
    // Day 8 after non-entry Day 7 covers NONE prevDirection in rolling backtest
    LocalDate day8 = day7.plusDays(1);
    strategy.backtestSession(
        indexTicker,
        day8,
        List.of(buildCandle(indexTicker, day8, LocalTime.of(9, 15), "102.50", "102.00")));

    verifyNoInteractions(notificationService);
    ArgumentCaptor<StrategyRun> runCaptor = ArgumentCaptor.forClass(StrategyRun.class);
    verify(strategyRunRepository, times(4)).save(runCaptor.capture());
    assertEquals("LONG", runCaptor.getAllValues().get(0).getDirection());
    assertEquals("LONG", runCaptor.getAllValues().get(1).getState().get("exitDirection"));
    assertEquals("SL", runCaptor.getAllValues().get(1).getState().get("exitType"));
    assertEquals(day7, runCaptor.getAllValues().get(1).getExitDate());
    assertEquals("SHORT", runCaptor.getAllValues().get(2).getDirection());
    assertEquals("SHORT", runCaptor.getAllValues().get(3).getState().get("exitDirection"));
    assertEquals("SL", runCaptor.getAllValues().get(3).getState().get("exitType"));
    assertEquals(day7, runCaptor.getAllValues().get(3).getExitDate());
  }

  @Test
  void execute_day8TrailingTakeProfitLongAndShort_sendsTpAlertAndCloses() {
    LocalDate day6 = LocalDate.of(2026, 12, 22);
    LocalDate day8 = LocalDate.of(2026, 12, 24);

    // Day 6 entered LONG (2 trading days before Day 8 -> positionAgeDays=2 -> TP exit)
    mockPriorDaysAndTodayOpen(stockTicker, day8, List.of("G", "R", "G", "R", "R", "R"), "105.00");
    mockPreviousRun(stockTicker, day6, "LONG", "4R -> 1G -> 1R");

    strategy.execute(stockTicker, buildQuote(stockTicker, day8, LocalTime.of(15, 20), "104.00"));

    ArgumentCaptor<String> longMsg = ArgumentCaptor.forClass(String.class);
    verify(notificationService, times(1)).sendNotification(longMsg.capture());
    assertTrue(longMsg.getValue().contains("TRAILING TP EXIT"));
    assertTrue(longMsg.getValue().contains("LONG REVERSAL"));
    assertTrue(longMsg.getValue().contains("Exit Price:"));

    // Day 6 entered SHORT -> Day 8 Green triggers EXIT_SHORT_TP
    mockPriorDaysAndTodayOpen(indexTicker, day8, List.of("R", "G", "R", "G", "G", "G"), "95.00");
    mockPreviousRun(indexTicker, day6, "SHORT", "4G -> 1R -> 1G");

    strategy.execute(indexTicker, buildQuote(indexTicker, day8, LocalTime.of(15, 20), "96.00"));

    ArgumentCaptor<String> shortMsg = ArgumentCaptor.forClass(String.class);
    verify(notificationService, times(2)).sendNotification(shortMsg.capture());
    assertTrue(shortMsg.getAllValues().get(1).contains("TRAILING TP EXIT"));
    assertTrue(shortMsg.getAllValues().get(1).contains("SHORT REVERSAL"));

    ArgumentCaptor<StrategyRun> runCaptor = ArgumentCaptor.forClass(StrategyRun.class);
    verify(strategyRunRepository, times(2)).save(runCaptor.capture());
    assertEquals("LONG", runCaptor.getAllValues().get(0).getState().get("exitDirection"));
    assertEquals("TP", runCaptor.getAllValues().get(0).getState().get("exitType"));
    assertEquals("SHORT", runCaptor.getAllValues().get(1).getState().get("exitDirection"));
    assertEquals("TP", runCaptor.getAllValues().get(1).getState().get("exitType"));
  }

  @Test
  void backtestSession_day8TrailingTakeProfit_carriesAndExitsWithoutTelegram() {
    LocalDate day6 = LocalDate.of(2026, 12, 22);
    mockPriorDaysAndTodayOpen(stockTicker, day6, List.of("G", "R", "R", "R", "R"), "100.00");
    // Day 6: LONG entry
    strategy.backtestSession(
        stockTicker,
        day6,
        List.of(buildCandle(stockTicker, day6, LocalTime.of(9, 15), "100.00", "99.00")));
    StrategyRun openRun =
        StrategyRun.builder()
            .strategyName("REVERSAL_4_1_1")
            .ticker(stockTicker)
            .entryDate(day6)
            .direction("LONG")
            .entryPrice(new BigDecimal("99.00"))
            .notification(false)
            .state(new java.util.HashMap<>())
            .build();
    when(strategyRunRepository
            .findFirstByStrategyNameAndTickerAndExitDateIsNullOrderByEntryDateDesc(
                "REVERSAL_4_1_1", stockTicker))
        .thenReturn(Optional.of(openRun));

    // Day 7: Green -> stays open (no intermediate row saved)
    LocalDate day7 = LocalDate.of(2026, 12, 23);
    strategy.backtestSession(
        stockTicker,
        day7,
        List.of(buildCandle(stockTicker, day7, LocalTime.of(9, 15), "99.00", "103.00")));
    // Day 8: Red -> EXIT_LONG_TP updates the same row
    LocalDate day8 = LocalDate.of(2026, 12, 24);
    strategy.backtestSession(
        stockTicker,
        day8,
        List.of(buildCandle(stockTicker, day8, LocalTime.of(9, 15), "103.00", "102.00")));

    verifyNoInteractions(notificationService);
    ArgumentCaptor<StrategyRun> runCaptor = ArgumentCaptor.forClass(StrategyRun.class);
    verify(strategyRunRepository, times(2)).save(runCaptor.capture());
    assertEquals("LONG", runCaptor.getAllValues().get(0).getDirection());
    assertEquals(day6, runCaptor.getAllValues().get(1).getEntryDate());
    assertEquals(day8, runCaptor.getAllValues().get(1).getExitDate());
    assertEquals("LONG", runCaptor.getAllValues().get(1).getState().get("exitDirection"));
    assertEquals("TP", runCaptor.getAllValues().get(1).getState().get("exitType"));
  }

  @Test
  void backtestSession_duplicateEntryAlreadyPersisted_skipsSave() {
    LocalDate day6 = LocalDate.of(2026, 12, 22);
    mockPriorDaysAndTodayOpen(stockTicker, day6, List.of("G", "R", "R", "R", "R"), "100.00");
    StrategyRun existingEntry =
        StrategyRun.builder()
            .strategyName("REVERSAL_4_1_1")
            .ticker(stockTicker)
            .entryDate(day6)
            .direction("LONG")
            .entryPrice(new BigDecimal("99.00"))
            .build();
    when(strategyRunRepository.findByStrategyNameAndTickerAndEntryDateAndDirection(
            "REVERSAL_4_1_1", stockTicker, day6, "LONG"))
        .thenReturn(Optional.of(existingEntry));

    strategy.backtestSession(
        stockTicker,
        day6,
        List.of(buildCandle(stockTicker, day6, LocalTime.of(9, 15), "100.00", "99.00")));

    verify(strategyRunRepository, never()).save(any());
  }

  private void mockPreviousRun(
      Ticker ticker, LocalDate previousDate, String matchedDirection, String matchedPattern) {
    if ("NONE".equals(matchedDirection)) {
      when(strategyRunRepository
              .findFirstByStrategyNameAndTickerAndExitDateIsNullOrderByEntryDateDesc(
                  "REVERSAL_4_1_1", ticker))
          .thenReturn(Optional.empty());
      return;
    }
    StrategyRun previousRun =
        StrategyRun.builder()
            .strategyName("REVERSAL_4_1_1")
            .ticker(ticker)
            .entryDate(previousDate)
            .direction(matchedDirection)
            .entryPrice(new BigDecimal("100.00"))
            .notification(false)
            .state(Map.of("matchedPattern", matchedPattern != null ? matchedPattern : ""))
            .build();
    when(strategyRunRepository
            .findFirstByStrategyNameAndTickerAndExitDateIsNullOrderByEntryDateDesc(
                "REVERSAL_4_1_1", ticker))
        .thenReturn(Optional.of(previousRun));
  }

  private void mockPriorDaysAndTodayOpen(
      Ticker ticker, LocalDate today, List<String> priorColorsMostRecentFirst, String todayOpen) {
    when(strategyRunRepository.findByStrategyNameAndTickerAndEntryDate(
            "REVERSAL_4_1_1", ticker, today))
        .thenReturn(List.of());

    List<IntradayPrice> candlesDesc = new ArrayList<>();
    candlesDesc.add(buildCandle(ticker, today, LocalTime.of(9, 15), todayOpen, todayOpen));

    LocalDate cursor = today.minusDays(1);
    for (String color : priorColorsMostRecentFirst) {
      String open;
      String close;
      if ("R".equals(color)) {
        open = "100.00";
        close = "99.00";
      } else if ("G".equals(color)) {
        open = "100.00";
        close = "101.00";
      } else {
        open = "100.00";
        close = "100.00";
      }
      candlesDesc.add(buildCandle(ticker, cursor, LocalTime.of(15, 15), open, close));
      candlesDesc.add(buildCandle(ticker, cursor, LocalTime.of(9, 15), open, open));
      cursor = cursor.minusDays(1);
    }

    when(intradayPriceRepository.findLatestByTickerAndTimeframeAndEndDate(
            eq(ticker), eq(Timeframe._15M.getValue()), any(), any()))
        .thenReturn(candlesDesc);
  }

  private LiveQuote buildQuote(
      Ticker ticker, LocalDate date, LocalTime time, String lastTradedPrice) {
    return LiveQuote.builder()
        .ticker(ticker)
        .quoteTime(OffsetDateTime.of(date, time, IST_OFFSET))
        .ltp(new BigDecimal(lastTradedPrice))
        .build();
  }

  private IntradayPrice buildCandle(
      Ticker ticker, LocalDate date, LocalTime time, String open, String close) {
    return IntradayPrice.builder()
        .ticker(ticker)
        .timeframe(Timeframe._15M.getValue())
        .priceTime(date.atTime(time).atZone(MarketConfig.IST_ZONE).toOffsetDateTime())
        .priceOpen(new BigDecimal(open))
        .priceHigh(new BigDecimal(open).max(new BigDecimal(close)))
        .priceLow(new BigDecimal(open).min(new BigDecimal(close)))
        .priceClose(new BigDecimal(close))
        .volume(new BigDecimal("1000"))
        .build();
  }
}
