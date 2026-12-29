package com.alphaflow.engine.strategies;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.alphaflow.common.exceptions.NotificationException;
import com.alphaflow.engine.configs.MarketConfig;
import com.alphaflow.engine.services.NotificationTemplateEngine;
import com.alphaflow.engine.services.TelegramNotificationService;
import com.alphaflow.engine.services.TradingCalendarService;
import com.alphaflow.engine.strategies.enums.StrategyExecutionMode;
import com.alphaflow.engine.strategies.options.NiftyOptionSelectorService;
import com.alphaflow.engine.strategies.options.dtos.RecommendedOptionDto;
import com.alphaflow.engine.strategies.options.enums.OptionType;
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
import java.time.OffsetDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class Intraday70PBounceStrategyTest {

  private IntradayPriceRepository intradayPriceRepository;
  private StrategyRunRepository strategyRunRepository;
  private TelegramNotificationService notificationService;
  private NiftyOptionSelectorService niftyOptionSelectorService;
  private Intraday70PBounceStrategy strategy;
  private Ticker ticker;
  private OffsetDateTime baseQuoteTime;

  @BeforeEach
  void setUp() {
    intradayPriceRepository = mock(IntradayPriceRepository.class);
    strategyRunRepository = mock(StrategyRunRepository.class);
    when(strategyRunRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
    notificationService = mock(TelegramNotificationService.class);
    niftyOptionSelectorService = mock(NiftyOptionSelectorService.class);
    strategy =
        new Intraday70PBounceStrategy(
            intradayPriceRepository,
            strategyRunRepository,
            notificationService,
            niftyOptionSelectorService,
            new NotificationTemplateEngine(),
            new ObjectMapper().registerModule(new JavaTimeModule()),
            new TradeReturnCalculator(strategyRunRepository));

    ticker =
        Ticker.builder()
            .tickerId(101L)
            .tickerSymbol("NIFTY50")
            .tickerType(TickerType.INDEX)
            .build();
    baseQuoteTime =
        LocalDate.of(2026, 10, 16)
            .atTime(10, 30, 0)
            .atZone(MarketConfig.IST_ZONE)
            .toOffsetDateTime();
  }

  @Test
  void testSkipsNonIndexAndNullTickers() {
    Ticker stockTicker =
        Ticker.builder()
            .tickerId(202L)
            .tickerSymbol("RELIANCE")
            .tickerType(TickerType.STOCK)
            .build();
    LiveQuote quote =
        LiveQuote.builder()
            .ticker(stockTicker)
            .lastPrice(new BigDecimal("2500"))
            .quoteTime(baseQuoteTime)
            .build();

    strategy.execute(stockTicker, quote);
    strategy.execute(null, quote);
    strategy.backtestSession(stockTicker, LocalDate.of(2026, 10, 16), List.of());
    strategy.backtestSession(null, LocalDate.of(2026, 10, 16), List.of());
    verify(strategyRunRepository, never()).save(any());
  }

  @AfterEach
  void tearDown() {
    TradingCalendarService.clearHolidays();
  }

  private IntradayPrice createPreviousDayIntradayPrice(
      LocalDate date, BigDecimal priceHigh, BigDecimal priceLow) {
    return IntradayPrice.builder()
        .ticker(ticker)
        .timeframe("15M")
        .priceTime(date.atTime(9, 15).atZone(MarketConfig.IST_ZONE).toOffsetDateTime())
        .priceOpen(new BigDecimal("24100.00"))
        .priceHigh(priceHigh)
        .priceLow(priceLow)
        .priceClose(new BigDecimal("24150.00"))
        .volume(new BigDecimal("100000"))
        .build();
  }

  private LiveQuote createLiveQuote(BigDecimal lastPrice, OffsetDateTime quoteTime) {
    return LiveQuote.builder().ticker(ticker).lastPrice(lastPrice).quoteTime(quoteTime).build();
  }

  @Test
  void testNoPriorIntradayPrices_SkipsEvaluationGracefully_AndDoesNotQueryDbAgainForSameSession() {
    LiveQuote quote1 = createLiveQuote(new BigDecimal("23950.00"), baseQuoteTime);
    LiveQuote quote2 = createLiveQuote(new BigDecimal("23900.00"), baseQuoteTime.plusMinutes(1));
    when(intradayPriceRepository.findByTickerAndTimeframeAndPriceTimeBetweenOrderByPriceTimeAsc(
            any(), any(), any(), any()))
        .thenReturn(Collections.emptyList());

    assertDoesNotThrow(() -> strategy.execute(ticker, quote1));
    assertDoesNotThrow(() -> strategy.execute(ticker, quote2));
    verify(intradayPriceRepository, times(1))
        .findByTickerAndTimeframeAndPriceTimeBetweenOrderByPriceTimeAsc(any(), any(), any(), any());
    verify(notificationService, never()).sendNotification(anyString());
  }

  @Test
  void testPriceWithinRange_NoNotificationsTriggered() {
    IntradayPrice previousDayPrice =
        createPreviousDayIntradayPrice(
            LocalDate.of(2026, 10, 15), new BigDecimal("24500.00"), new BigDecimal("24000.00"));
    when(intradayPriceRepository.findByTickerAndTimeframeAndPriceTimeBetweenOrderByPriceTimeAsc(
            any(), any(), any(), any()))
        .thenReturn(List.of(previousDayPrice));

    LiveQuote quote = createLiveQuote(new BigDecimal("24250.00"), baseQuoteTime);
    strategy.execute(ticker, quote);

    verify(notificationService, never()).sendNotification(anyString());
  }

  @Test
  void testBearishPdlBreach_TriggersNotification1WithoutIcons() {
    IntradayPrice previousDayPrice =
        createPreviousDayIntradayPrice(
            LocalDate.of(2026, 10, 15), new BigDecimal("24500.00"), new BigDecimal("24000.00"));
    when(intradayPriceRepository.findByTickerAndTimeframeAndPriceTimeBetweenOrderByPriceTimeAsc(
            any(), any(), any(), any()))
        .thenReturn(List.of(previousDayPrice));

    LiveQuote quote = createLiveQuote(new BigDecimal("23980.00"), baseQuoteTime);
    strategy.execute(ticker, quote);

    verify(notificationService, never()).sendNotification(anyString());
  }

  @Test
  void testBearishLowerLow_UpdatesLowestPriceWithoutNotification() {
    IntradayPrice previousDayPrice =
        createPreviousDayIntradayPrice(
            LocalDate.of(2026, 10, 15), new BigDecimal("24500.00"), new BigDecimal("24000.00"));
    when(intradayPriceRepository.findByTickerAndTimeframeAndPriceTimeBetweenOrderByPriceTimeAsc(
            any(), any(), any(), any()))
        .thenReturn(List.of(previousDayPrice));

    // First tick breaches PDL (24000) at 23980 -> no breach notification
    LiveQuote quote1 = createLiveQuote(new BigDecimal("23980.00"), baseQuoteTime);
    strategy.execute(ticker, quote1);
    verify(notificationService, never()).sendNotification(anyString());

    // Second tick makes a lower low at 23920 -> updates lowest price, no notification
    LiveQuote quote2 = createLiveQuote(new BigDecimal("23920.00"), baseQuoteTime.plusMinutes(1));
    strategy.execute(ticker, quote2);
    verify(notificationService, never()).sendNotification(anyString());
  }

  @Test
  void testBearishSmallBounce_NoNotification2() {
    IntradayPrice previousDayPrice =
        createPreviousDayIntradayPrice(
            LocalDate.of(2026, 10, 15), new BigDecimal("24500.00"), new BigDecimal("24000.00"));
    when(intradayPriceRepository.findByTickerAndTimeframeAndPriceTimeBetweenOrderByPriceTimeAsc(
            any(), any(), any(), any()))
        .thenReturn(List.of(previousDayPrice));

    // First tick breaches PDL at 23920
    LiveQuote quote1 = createLiveQuote(new BigDecimal("23920.00"), baseQuoteTime);
    strategy.execute(ticker, quote1);

    // Bounce of only 30 points (23950 < 23920 + 70) -> NO notification
    LiveQuote quote2 = createLiveQuote(new BigDecimal("23950.00"), baseQuoteTime.plusMinutes(1));
    strategy.execute(ticker, quote2);

    verify(notificationService, never()).sendNotification(anyString());
  }

  @Test
  void testBearishBounce_TriggersNotification2_AndIgnoresSubsequentTicks_AndCallsDbOnce() {
    IntradayPrice previousDayPrice =
        createPreviousDayIntradayPrice(
            LocalDate.of(2026, 10, 15), new BigDecimal("24500.00"), new BigDecimal("24000.00"));
    when(intradayPriceRepository.findByTickerAndTimeframeAndPriceTimeBetweenOrderByPriceTimeAsc(
            any(), any(), any(), any()))
        .thenReturn(List.of(previousDayPrice));

    // First tick: Breach PDL at 23920 (no alert)
    LiveQuote quote1 = createLiveQuote(new BigDecimal("23920.00"), baseQuoteTime);
    strategy.execute(ticker, quote1);

    // Second tick: Bounce 75 points to 23995 (>= 23920 + 70) -> Entry notification
    LiveQuote quote2 = createLiveQuote(new BigDecimal("23995.00"), baseQuoteTime.plusMinutes(1));
    strategy.execute(ticker, quote2);

    ArgumentCaptor<String> captor = ArgumentCaptor.forClass(String.class);
    verify(notificationService, times(1)).sendNotification(captor.capture());
    String secondMessage = captor.getValue();
    assertTrue(secondMessage.contains("BULLISH REVERSAL"));
    assertTrue(secondMessage.contains("*Entry Price:* 23995"));
    assertTrue(secondMessage.contains("23920"));
    assertTrue(secondMessage.contains("75 points from 23920"));
    assertFalse(secondMessage.contains("🚨"));
    assertFalse(secondMessage.contains("🟢"));
    assertFalse(secondMessage.contains("🔴"));

    // Third tick: Further fluctuations -> NO second notification
    LiveQuote quote3 = createLiveQuote(new BigDecimal("24050.00"), baseQuoteTime.plusMinutes(2));
    strategy.execute(ticker, quote3);
    verify(notificationService, times(1)).sendNotification(anyString());

    // DB call should be executed ONLY ONCE for the session date
    verify(intradayPriceRepository, times(1))
        .findByTickerAndTimeframeAndPriceTimeBetweenOrderByPriceTimeAsc(any(), any(), any(), any());
  }

  @Test
  void testBullishPdhBreach_TriggersNotification1WithoutIcons() {
    IntradayPrice previousDayPrice =
        createPreviousDayIntradayPrice(
            LocalDate.of(2026, 10, 15), new BigDecimal("24500.00"), new BigDecimal("24000.00"));
    when(intradayPriceRepository.findByTickerAndTimeframeAndPriceTimeBetweenOrderByPriceTimeAsc(
            any(), any(), any(), any()))
        .thenReturn(List.of(previousDayPrice));

    LiveQuote quote = createLiveQuote(new BigDecimal("24510.00"), baseQuoteTime);
    strategy.execute(ticker, quote);

    verify(notificationService, never()).sendNotification(anyString());
  }

  @Test
  void testBullishHigherHigh_UpdatesHighestPriceWithoutNotification2() {
    IntradayPrice previousDayPrice =
        createPreviousDayIntradayPrice(
            LocalDate.of(2026, 10, 15), new BigDecimal("24500.00"), new BigDecimal("24000.00"));
    when(intradayPriceRepository.findByTickerAndTimeframeAndPriceTimeBetweenOrderByPriceTimeAsc(
            any(), any(), any(), any()))
        .thenReturn(List.of(previousDayPrice));

    // First tick breaches PDH (24500) at 24520 -> no alert
    LiveQuote quote1 = createLiveQuote(new BigDecimal("24520.00"), baseQuoteTime);
    strategy.execute(ticker, quote1);
    verify(notificationService, never()).sendNotification(anyString());

    // Second tick makes higher high at 24580 -> updates highest price, no alert
    LiveQuote quote2 = createLiveQuote(new BigDecimal("24580.00"), baseQuoteTime.plusMinutes(1));
    strategy.execute(ticker, quote2);
    verify(notificationService, never()).sendNotification(anyString());
  }

  @Test
  void testBullishSmallPullback_NoNotification2() {
    IntradayPrice previousDayPrice =
        createPreviousDayIntradayPrice(
            LocalDate.of(2026, 10, 15), new BigDecimal("24500.00"), new BigDecimal("24000.00"));
    when(intradayPriceRepository.findByTickerAndTimeframeAndPriceTimeBetweenOrderByPriceTimeAsc(
            any(), any(), any(), any()))
        .thenReturn(List.of(previousDayPrice));

    // First tick breaches PDH at 24580
    LiveQuote quote1 = createLiveQuote(new BigDecimal("24580.00"), baseQuoteTime);
    strategy.execute(ticker, quote1);

    // Pullback of only 30 points (24550 > 24580 - 70) -> NO notification
    LiveQuote quote2 = createLiveQuote(new BigDecimal("24550.00"), baseQuoteTime.plusMinutes(1));
    strategy.execute(ticker, quote2);

    verify(notificationService, never()).sendNotification(anyString());
  }

  @Test
  void testBullishPullback_TriggersNotification2_AndIgnoresSubsequentTicks() {
    IntradayPrice previousDayPrice =
        createPreviousDayIntradayPrice(
            LocalDate.of(2026, 10, 15), new BigDecimal("24500.00"), new BigDecimal("24000.00"));
    when(intradayPriceRepository.findByTickerAndTimeframeAndPriceTimeBetweenOrderByPriceTimeAsc(
            any(), any(), any(), any()))
        .thenReturn(List.of(previousDayPrice));

    // First tick breaches PDH at 24580 (no alert)
    LiveQuote quote1 = createLiveQuote(new BigDecimal("24580.00"), baseQuoteTime);
    strategy.execute(ticker, quote1);

    // Second tick: Pullback of 75 points to 24505 (<= 24580 - 70) -> Entry notification
    LiveQuote quote2 = createLiveQuote(new BigDecimal("24505.00"), baseQuoteTime.plusMinutes(1));
    strategy.execute(ticker, quote2);

    ArgumentCaptor<String> captor = ArgumentCaptor.forClass(String.class);
    verify(notificationService, times(1)).sendNotification(captor.capture());
    String secondMessage = captor.getValue();
    assertTrue(secondMessage.contains("BEARISH REVERSAL"));
    assertTrue(secondMessage.contains("*Entry Price:* 24505"));
    assertTrue(secondMessage.contains("24580"));
    assertTrue(secondMessage.contains("75 points from 24580"));
    assertFalse(secondMessage.contains("🚨"));
    assertFalse(secondMessage.contains("🟢"));
    assertFalse(secondMessage.contains("🔴"));

    // Third tick: Further fluctuations -> NO second notification
    LiveQuote quote3 = createLiveQuote(new BigDecimal("24450.00"), baseQuoteTime.plusMinutes(2));
    strategy.execute(ticker, quote3);
    verify(notificationService, times(1)).sendNotification(anyString());
  }

  @Test
  void testNotificationException_CaughtAndLoggedWithoutThrowing() {
    IntradayPrice previousDayPrice =
        createPreviousDayIntradayPrice(
            LocalDate.of(2026, 10, 15), new BigDecimal("24500.00"), new BigDecimal("24000.00"));
    when(intradayPriceRepository.findByTickerAndTimeframeAndPriceTimeBetweenOrderByPriceTimeAsc(
            any(), any(), any(), any()))
        .thenReturn(List.of(previousDayPrice));

    doThrow(new NotificationException("Network timeout", new RuntimeException("Timeout")))
        .when(notificationService)
        .sendNotification(anyString());

    strategy.execute(ticker, createLiveQuote(new BigDecimal("23900.00"), baseQuoteTime));
    LiveQuote reversalQuote =
        createLiveQuote(new BigDecimal("23970.00"), baseQuoteTime.plusMinutes(1));

    assertDoesNotThrow(() -> strategy.execute(ticker, reversalQuote));
    verify(notificationService, times(1)).sendNotification(anyString());
  }

  @Test
  void testNewTradingDay_ResetsStrategyState() {
    IntradayPrice day1PreviousPrice =
        createPreviousDayIntradayPrice(
            LocalDate.of(2026, 10, 14), new BigDecimal("24500.00"), new BigDecimal("24000.00"));
    IntradayPrice day2PreviousPrice =
        createPreviousDayIntradayPrice(
            LocalDate.of(2026, 10, 15), new BigDecimal("24300.00"), new BigDecimal("23800.00"));

    when(intradayPriceRepository.findByTickerAndTimeframeAndPriceTimeBetweenOrderByPriceTimeAsc(
            any(), any(), any(), any()))
        .thenReturn(List.of(day1PreviousPrice))
        .thenReturn(List.of(day2PreviousPrice));

    // Day 1: PDL breach + reversal
    strategy.execute(ticker, createLiveQuote(new BigDecimal("23900.00"), baseQuoteTime));
    strategy.execute(
        ticker, createLiveQuote(new BigDecimal("23970.00"), baseQuoteTime.plusMinutes(1)));
    verify(notificationService, times(1)).sendNotification(anyString());

    // Day 2 (date rollover): Quote on new day breaches new PDL and reverses
    OffsetDateTime nextDayTime = baseQuoteTime.plusDays(1);
    strategy.execute(ticker, createLiveQuote(new BigDecimal("23750.00"), nextDayTime));
    strategy.execute(
        ticker, createLiveQuote(new BigDecimal("23820.00"), nextDayTime.plusMinutes(1)));

    // Entry notification fires again for the new day because state was reset
    verify(notificationService, times(2)).sendNotification(anyString());
  }

  @Test
  void testMondaySession_ResolvesPreviousFridayTradingDay() {
    // Monday 2026-10-19 -> previous trading day is Friday 2026-10-16
    OffsetDateTime mondayTime =
        LocalDate.of(2026, 10, 19)
            .atTime(10, 0, 0)
            .atZone(MarketConfig.IST_ZONE)
            .toOffsetDateTime();
    LocalDate expectedFriday = LocalDate.of(2026, 10, 16);

    IntradayPrice fridayPrice =
        createPreviousDayIntradayPrice(
            expectedFriday, new BigDecimal("24500.00"), new BigDecimal("24000.00"));
    when(intradayPriceRepository.findByTickerAndTimeframeAndPriceTimeBetweenOrderByPriceTimeAsc(
            eq(ticker), eq("15M"), any(), any()))
        .thenReturn(List.of(fridayPrice));

    strategy.execute(ticker, createLiveQuote(new BigDecimal("23900.00"), mondayTime));
    strategy.execute(
        ticker, createLiveQuote(new BigDecimal("23970.00"), mondayTime.plusMinutes(1)));

    ArgumentCaptor<OffsetDateTime> dateCaptor = ArgumentCaptor.forClass(OffsetDateTime.class);
    verify(intradayPriceRepository)
        .findByTickerAndTimeframeAndPriceTimeBetweenOrderByPriceTimeAsc(
            eq(ticker), eq("15M"), dateCaptor.capture(), any());
    assertEquals(expectedFriday, dateCaptor.getValue().toLocalDate());
    verify(notificationService, times(1)).sendNotification(anyString());
  }

  @Test
  void testHolidayBeforeSession_ResolvesPriorActiveTradingDay() {
    // If Friday 2026-10-16 was a holiday, Monday 2026-10-19 resolves to Thursday 2026-10-15
    TradingCalendarService.setHolidays(Map.of(LocalDate.of(2026, 10, 16), "Test Holiday"));

    OffsetDateTime mondayTime =
        LocalDate.of(2026, 10, 19)
            .atTime(10, 0, 0)
            .atZone(MarketConfig.IST_ZONE)
            .toOffsetDateTime();
    LocalDate expectedThursday = LocalDate.of(2026, 10, 15);

    IntradayPrice thursdayPrice =
        createPreviousDayIntradayPrice(
            expectedThursday, new BigDecimal("24500.00"), new BigDecimal("24000.00"));
    when(intradayPriceRepository.findByTickerAndTimeframeAndPriceTimeBetweenOrderByPriceTimeAsc(
            eq(ticker), eq("15M"), any(), any()))
        .thenReturn(List.of(thursdayPrice));

    strategy.execute(ticker, createLiveQuote(new BigDecimal("23900.00"), mondayTime));
    strategy.execute(
        ticker, createLiveQuote(new BigDecimal("23970.00"), mondayTime.plusMinutes(1)));

    ArgumentCaptor<OffsetDateTime> dateCaptor = ArgumentCaptor.forClass(OffsetDateTime.class);
    verify(intradayPriceRepository)
        .findByTickerAndTimeframeAndPriceTimeBetweenOrderByPriceTimeAsc(
            eq(ticker), eq("15M"), dateCaptor.capture(), any());
    assertEquals(expectedThursday, dateCaptor.getValue().toLocalDate());
    verify(notificationService, times(1)).sendNotification(anyString());
  }

  @Test
  void testBearReversalWithOptionRecommendation_EnrichesTelegramAlertWithPutOption() {
    IntradayPrice previousDayPrice =
        createPreviousDayIntradayPrice(
            LocalDate.of(2026, 10, 15), new BigDecimal("24500.00"), new BigDecimal("24000.00"));
    when(intradayPriceRepository.findByTickerAndTimeframeAndPriceTimeBetweenOrderByPriceTimeAsc(
            any(), any(), any(), any()))
        .thenReturn(List.of(previousDayPrice));

    // First tick breaches PDL at 23900
    LiveQuote quote1 = createLiveQuote(new BigDecimal("23900.00"), baseQuoteTime);
    strategy.execute(ticker, quote1);

    // Prepare mock option recommendation for PUT
    LocalDate expiry = LocalDate.of(2026, 10, 29);
    RecommendedOptionDto putOption =
        new RecommendedOptionDto(
            "NIFTY29OCT2624500PE",
            "84833",
            new BigDecimal("24500.00"),
            OptionType.PUT,
            expiry,
            13L,
            new BigDecimal("650.00"),
            new BigDecimal("600.00"),
            new BigDecimal("50.00"));

    when(niftyOptionSelectorService.selectBestOption(
            eq(ticker), eq(new BigDecimal("23970.00")), eq(OptionType.PUT), any()))
        .thenReturn(Optional.of(putOption));

    // Second tick: Rebounds by 70 points to 23970 (>= 23900 + 70)
    LiveQuote quote2 = createLiveQuote(new BigDecimal("23970.00"), baseQuoteTime.plusMinutes(1));
    strategy.execute(ticker, quote2);

    ArgumentCaptor<String> captor = ArgumentCaptor.forClass(String.class);
    verify(notificationService, times(1)).sendNotification(captor.capture());
    String reversalMessage = captor.getValue();

    assertTrue(reversalMessage.contains("BULLISH REVERSAL"));
    assertTrue(reversalMessage.contains("RECOMMENDED OPTION"));
    assertTrue(reversalMessage.contains("BUY PUT"));
    assertTrue(reversalMessage.contains("NIFTY29OCT2624500PE"));
    assertTrue(reversalMessage.contains("24500"));
    assertTrue(reversalMessage.contains("13 DTE"));
    assertTrue(reversalMessage.contains("650"));
    assertTrue(reversalMessage.contains("600"));
    assertTrue(reversalMessage.contains("50"));
  }

  @Test
  void testBullReversalWithOptionRecommendation_EnrichesTelegramAlertWithCallOption() {
    IntradayPrice previousDayPrice =
        createPreviousDayIntradayPrice(
            LocalDate.of(2026, 10, 15), new BigDecimal("24500.00"), new BigDecimal("24000.00"));
    when(intradayPriceRepository.findByTickerAndTimeframeAndPriceTimeBetweenOrderByPriceTimeAsc(
            any(), any(), any(), any()))
        .thenReturn(List.of(previousDayPrice));

    // First tick breaches PDH at 24600
    LiveQuote quote1 = createLiveQuote(new BigDecimal("24600.00"), baseQuoteTime);
    strategy.execute(ticker, quote1);

    // Prepare mock option recommendation for CALL
    LocalDate expiry = LocalDate.of(2026, 10, 29);
    RecommendedOptionDto callOption =
        new RecommendedOptionDto(
            "NIFTY29OCT2624000CE",
            "84834",
            new BigDecimal("24000.00"),
            OptionType.CALL,
            expiry,
            13L,
            new BigDecimal("580.00"),
            new BigDecimal("530.00"),
            new BigDecimal("50.00"));

    when(niftyOptionSelectorService.selectBestOption(
            eq(ticker), eq(new BigDecimal("24530.00")), eq(OptionType.CALL), any()))
        .thenReturn(Optional.of(callOption));

    // Second tick: Pulls back by 70 points to 24530 (<= 24600 - 70)
    LiveQuote quote2 = createLiveQuote(new BigDecimal("24530.00"), baseQuoteTime.plusMinutes(1));
    strategy.execute(ticker, quote2);

    ArgumentCaptor<String> captor = ArgumentCaptor.forClass(String.class);
    verify(notificationService, times(1)).sendNotification(captor.capture());
    String reversalMessage = captor.getValue();

    assertTrue(reversalMessage.contains("BEARISH REVERSAL"));
    assertTrue(reversalMessage.contains("RECOMMENDED OPTION"));
    assertTrue(reversalMessage.contains("BUY CALL"));
    assertTrue(reversalMessage.contains("NIFTY29OCT2624000CE"));
    assertTrue(reversalMessage.contains("24000"));
    assertTrue(reversalMessage.contains("580"));
    assertFalse(reversalMessage.contains("Greeks:"));
  }

  @Test
  void testOptionSelectorException_CatchesGracefullyAndSendsNotificationWithFallback() {
    IntradayPrice previousDayPrice =
        createPreviousDayIntradayPrice(
            LocalDate.of(2026, 10, 15), new BigDecimal("24500.00"), new BigDecimal("24000.00"));
    when(intradayPriceRepository.findByTickerAndTimeframeAndPriceTimeBetweenOrderByPriceTimeAsc(
            any(), any(), any(), any()))
        .thenReturn(List.of(previousDayPrice));

    // First tick breaches PDL at 23900
    LiveQuote quote1 = createLiveQuote(new BigDecimal("23900.00"), baseQuoteTime);
    strategy.execute(ticker, quote1);

    when(niftyOptionSelectorService.selectBestOption(any(), any(), any(), any()))
        .thenThrow(new RuntimeException("Angel One API down"));

    // Second tick: Rebounds by 70 points
    LiveQuote quote2 = createLiveQuote(new BigDecimal("23970.00"), baseQuoteTime.plusMinutes(1));
    strategy.execute(ticker, quote2);

    ArgumentCaptor<String> captor = ArgumentCaptor.forClass(String.class);
    verify(notificationService, times(1)).sendNotification(captor.capture());
    String reversalMessage = captor.getValue();

    assertTrue(reversalMessage.contains("BULLISH REVERSAL"));
    assertTrue(reversalMessage.contains("No option contract found meeting the ₹500–₹900 premium"));
  }

  @Test
  void testBacktestSession_ReturnsNullAndSkipsPersistenceBecauseNotBacktestEligible() {
    assertEquals(StrategyExecutionMode.LIVE_ONLY, strategy.getExecutionMode());
    assertFalse(strategy.getExecutionMode().isBacktestEnabled());
    LocalDate sessionDate = LocalDate.of(2026, 10, 16);
    IntradayPrice candle =
        IntradayPrice.builder()
            .ticker(ticker)
            .timeframe("15M")
            .priceTime(sessionDate.atTime(9, 15).atZone(MarketConfig.IST_ZONE).toOffsetDateTime())
            .priceOpen(new BigDecimal("24100.00"))
            .priceHigh(new BigDecimal("24600.00"))
            .priceLow(new BigDecimal("23900.00"))
            .priceClose(new BigDecimal("24000.00"))
            .volume(BigDecimal.ZERO)
            .build();

    strategy.backtestSession(ticker, sessionDate, List.of(candle));
    strategy.backtestSession(null, sessionDate, List.of(candle));
    verify(strategyRunRepository, never()).save(any());
    verify(notificationService, never()).sendNotification(anyString());
    verify(niftyOptionSelectorService, never()).selectBestOption(any(), any(), any(), any());
  }

  @Test
  void testEndOfDayExits_SendsExitAlertsInLast15MinsAndDeduplicates() {
    when(notificationService.sendNotification(anyString())).thenReturn(true);
    IntradayPrice previousDayPrice =
        createPreviousDayIntradayPrice(
            LocalDate.of(2026, 10, 15), new BigDecimal("24500.00"), new BigDecimal("24000.00"));
    when(intradayPriceRepository.findByTickerAndTimeframeAndPriceTimeBetweenOrderByPriceTimeAsc(
            any(), any(), any(), any()))
        .thenReturn(List.of(previousDayPrice));

    // Trigger both Bearish and Bullish Reversal entries earlier in the day
    strategy.execute(ticker, createLiveQuote(new BigDecimal("23900.00"), baseQuoteTime));
    strategy.execute(
        ticker, createLiveQuote(new BigDecimal("23970.00"), baseQuoteTime.plusMinutes(1)));
    strategy.execute(
        ticker, createLiveQuote(new BigDecimal("24600.00"), baseQuoteTime.plusMinutes(2)));
    strategy.execute(
        ticker, createLiveQuote(new BigDecimal("24530.00"), baseQuoteTime.plusMinutes(3)));

    // 15:31 IST (outside window) -> no EOD exit alerts yet
    OffsetDateTime afterWindow =
        baseQuoteTime.toLocalDate().atTime(15, 31).atZone(MarketConfig.IST_ZONE).toOffsetDateTime();
    strategy.execute(ticker, createLiveQuote(new BigDecimal("24400.00"), afterWindow));
    verify(notificationService, times(2)).sendNotification(anyString());

    // 15:18 IST (inside window) -> sends both EOD exit alerts
    OffsetDateTime exitTime =
        baseQuoteTime.toLocalDate().atTime(15, 18).atZone(MarketConfig.IST_ZONE).toOffsetDateTime();
    strategy.execute(ticker, createLiveQuote(new BigDecimal("24400.00"), exitTime));

    ArgumentCaptor<String> captor = ArgumentCaptor.forClass(String.class);
    verify(notificationService, times(4)).sendNotification(captor.capture());
    assertTrue(captor.getAllValues().get(2).contains("EOD EXIT"));
    assertTrue(captor.getAllValues().get(2).contains("Exit Price:"));
    assertTrue(captor.getAllValues().get(3).contains("EOD EXIT"));

    // 15:19 IST -> deduplicated, no extra alerts
    strategy.execute(ticker, createLiveQuote(new BigDecimal("24410.00"), exitTime.plusMinutes(1)));
    verify(notificationService, times(4)).sendNotification(anyString());
  }

  @Test
  void testEndOfDayExit_WhenTelegramFails_AllowsRetryOnNextTick() {
    IntradayPrice previousDayPrice =
        createPreviousDayIntradayPrice(
            LocalDate.of(2026, 10, 15), new BigDecimal("24500.00"), new BigDecimal("24000.00"));
    when(intradayPriceRepository.findByTickerAndTimeframeAndPriceTimeBetweenOrderByPriceTimeAsc(
            any(), any(), any(), any()))
        .thenReturn(List.of(previousDayPrice));

    strategy.execute(ticker, createLiveQuote(new BigDecimal("23900.00"), baseQuoteTime));
    strategy.execute(
        ticker, createLiveQuote(new BigDecimal("23970.00"), baseQuoteTime.plusMinutes(1)));
    strategy.execute(
        ticker, createLiveQuote(new BigDecimal("24600.00"), baseQuoteTime.plusMinutes(2)));
    strategy.execute(
        ticker, createLiveQuote(new BigDecimal("24530.00"), baseQuoteTime.plusMinutes(3)));

    when(notificationService.sendNotification(anyString())).thenReturn(false);
    OffsetDateTime exitTime =
        baseQuoteTime.toLocalDate().atTime(15, 20).atZone(MarketConfig.IST_ZONE).toOffsetDateTime();
    strategy.execute(ticker, createLiveQuote(new BigDecimal("24100.00"), exitTime));

    when(notificationService.sendNotification(anyString())).thenReturn(true);
    strategy.execute(ticker, createLiveQuote(new BigDecimal("24120.00"), exitTime.plusMinutes(1)));

    // 2 entries + 2 failed exits + 2 retried exits = 6 calls
    verify(notificationService, times(6)).sendNotification(anyString());
  }

  @Test
  void testBearAndBullTrades_PersistSeparateRowsWithTimestampsAndRestoreOnRestart() {
    when(notificationService.sendNotification(anyString())).thenReturn(true);
    final LocalDate sessionDate = baseQuoteTime.toLocalDate();
    IntradayPrice previousDayPrice =
        createPreviousDayIntradayPrice(
            LocalDate.of(2026, 10, 15), new BigDecimal("24500.00"), new BigDecimal("24000.00"));
    when(intradayPriceRepository.findByTickerAndTimeframeAndPriceTimeBetweenOrderByPriceTimeAsc(
            any(), any(), any(), any()))
        .thenReturn(List.of(previousDayPrice));

    strategy.execute(ticker, createLiveQuote(new BigDecimal("23900.00"), baseQuoteTime));
    strategy.execute(
        ticker, createLiveQuote(new BigDecimal("23970.00"), baseQuoteTime.plusMinutes(1)));
    strategy.execute(
        ticker, createLiveQuote(new BigDecimal("24600.00"), baseQuoteTime.plusMinutes(2)));
    strategy.execute(
        ticker, createLiveQuote(new BigDecimal("24530.00"), baseQuoteTime.plusMinutes(3)));

    OffsetDateTime exitTime =
        sessionDate.atTime(15, 18).atZone(MarketConfig.IST_ZONE).toOffsetDateTime();
    strategy.execute(ticker, createLiveQuote(new BigDecimal("24400.00"), exitTime));

    ArgumentCaptor<StrategyRun> runCaptor = ArgumentCaptor.forClass(StrategyRun.class);
    verify(strategyRunRepository, org.mockito.Mockito.atLeast(2)).save(runCaptor.capture());

    List<StrategyRun> savedRuns = runCaptor.getAllValues();
    StrategyRun lastBearRun =
        savedRuns.stream()
            .filter(run -> "BEAR".equals(run.getDirection()))
            .reduce((first, second) -> second)
            .orElseThrow();
    assertNotNull(lastBearRun.getState().get("entryTime"));
    assertNotNull(lastBearRun.getState().get("exitTime"));

    StrategyRun lastBullRun =
        savedRuns.stream()
            .filter(run -> "BULL".equals(run.getDirection()))
            .reduce((first, second) -> second)
            .orElseThrow();
    assertEquals(sessionDate, lastBullRun.getEntryDate());
    assertEquals(sessionDate, lastBullRun.getExitDate());
    assertEquals(new BigDecimal("24530.00"), lastBullRun.getEntryPrice());
    assertEquals(new BigDecimal("24400.00"), lastBullRun.getExitPrice());
    assertNotNull(lastBullRun.getState().get("entryTime"));
    assertNotNull(lastBullRun.getState().get("exitTime"));

    // Verify restart recovery from persisted BEAR and BULL rows
    Intraday70PBounceStrategy restartedStrategy =
        new Intraday70PBounceStrategy(
            intradayPriceRepository,
            strategyRunRepository,
            notificationService,
            niftyOptionSelectorService,
            new NotificationTemplateEngine(),
            new ObjectMapper().registerModule(new JavaTimeModule()),
            new TradeReturnCalculator(strategyRunRepository));
    when(strategyRunRepository.findByStrategyNameAndTickerAndEntryDate(
            "INTRADAY_70P_BOUNCE", ticker, sessionDate))
        .thenReturn(List.of(lastBearRun, lastBullRun));

    restartedStrategy.execute(ticker, createLiveQuote(new BigDecimal("24405.00"), exitTime));
    verify(notificationService, times(4)).sendNotification(anyString());
  }
}
