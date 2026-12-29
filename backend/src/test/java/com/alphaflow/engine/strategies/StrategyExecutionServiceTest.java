package com.alphaflow.engine.strategies;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.alphaflow.common.enums.Timeframe;
import com.alphaflow.engine.configs.MarketConfig;
import com.alphaflow.engine.services.TradingCalendarService;
import com.alphaflow.engine.strategies.enums.StrategyExecutionMode;
import com.alphaflow.engine.strategies.enums.StrategyTickerScope;
import com.alphaflow.persistence.entities.IntradayPrice;
import com.alphaflow.persistence.entities.LiveQuote;
import com.alphaflow.persistence.entities.StrategyRun;
import com.alphaflow.persistence.entities.Ticker;
import com.alphaflow.persistence.enums.TickerType;
import com.alphaflow.persistence.repositories.IntradayPriceRepository;
import com.alphaflow.persistence.repositories.LiveQuoteRepository;
import com.alphaflow.persistence.repositories.StrategyRunRepository;
import com.alphaflow.persistence.repositories.TickerRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class StrategyExecutionServiceTest {

  private static final String STRATEGY_NAME = "INTRADAY_70P_BOUNCE";

  private TickerRepository tickerRepository;
  private IntradayPriceRepository intradayPriceRepository;
  private StrategyRunRepository strategyRunRepository;
  private LiveQuoteRepository liveQuoteRepository;
  private Strategy strategy;
  private StrategyExecutionService service;
  private Ticker activeTicker;

  @BeforeEach
  void setUp() {
    TradingCalendarService.clearHolidays();
    TradingCalendarService.setTradingDayOverride(true);
    tickerRepository = mock(TickerRepository.class);
    intradayPriceRepository = mock(IntradayPriceRepository.class);
    strategyRunRepository = mock(StrategyRunRepository.class);
    liveQuoteRepository = mock(LiveQuoteRepository.class);
    strategy = mock(Strategy.class);
    when(strategy.getStrategyName()).thenReturn(STRATEGY_NAME);
    when(strategy.getTickerScope()).thenReturn(StrategyTickerScope.INDICES);
    when(strategy.getExecutionMode()).thenReturn(StrategyExecutionMode.BOTH);

    service =
        new StrategyExecutionService(
            tickerRepository,
            intradayPriceRepository,
            strategyRunRepository,
            liveQuoteRepository,
            List.of(strategy));

    activeTicker =
        Ticker.builder()
            .tickerId(1L)
            .tickerSymbol("NIFTY50")
            .token("99926000")
            .scripSymbol("NIFTY")
            .tickerType(TickerType.INDEX)
            .isActive(true)
            .build();
  }

  @AfterEach
  void tearDown() {
    TradingCalendarService.clearHolidays();
  }

  @Test
  void testRunStrategyForTicker_SkipsNonBacktestEligibleStrategy() {
    when(strategy.getExecutionMode()).thenReturn(StrategyExecutionMode.LIVE_ONLY);

    service.runStrategyForTicker(strategy, activeTicker);

    verify(strategyRunRepository, never())
        .findFirstByStrategyNameAndTickerOrderByEntryDateDescStrategyRunIdDesc(any(), any());
    verify(strategy, never()).backtestSession(any(), any(), any());
  }

  @Test
  void testRunStrategyForTicker_SkipsUnsupportedTickerScope() {
    Ticker stockTicker =
        Ticker.builder()
            .tickerId(2L)
            .tickerSymbol("RELIANCE")
            .tickerType(TickerType.STOCK)
            .isActive(true)
            .build();

    service.runStrategyForTicker(strategy, stockTicker);

    verify(strategyRunRepository, never())
        .findFirstByStrategyNameAndTickerOrderByEntryDateDescStrategyRunIdDesc(any(), any());
    verify(strategy, never()).backtestSession(any(), any(), any());
  }

  @Test
  void testRunAllStrategiesOnStartup_NoExistingRun_BackfillsFromOldestDate() {
    when(tickerRepository.findByIsActiveTrue()).thenReturn(List.of(activeTicker));
    when(strategyRunRepository
            .findFirstByStrategyNameAndTickerOrderByEntryDateDescStrategyRunIdDesc(
                eq(STRATEGY_NAME), eq(activeTicker)))
        .thenReturn(Optional.empty());

    LocalDate oldestDate = LocalDate.now(MarketConfig.IST_ZONE).minusDays(2);
    OffsetDateTime oldestTime =
        oldestDate.atTime(9, 15).atZone(MarketConfig.IST_ZONE).toOffsetDateTime();

    IntradayPrice oldestPrice =
        IntradayPrice.builder()
            .ticker(activeTicker)
            .timeframe(Timeframe._15M.getValue())
            .priceTime(oldestTime)
            .priceOpen(new BigDecimal("24000"))
            .priceHigh(new BigDecimal("24100"))
            .priceLow(new BigDecimal("23900"))
            .priceClose(new BigDecimal("24050"))
            .volume(new BigDecimal("1000"))
            .build();

    when(intradayPriceRepository.findFirstByTickerAndTimeframeOrderByPriceTimeAsc(
            eq(activeTicker), eq(Timeframe._15M.getValue())))
        .thenReturn(Optional.of(oldestPrice));

    when(intradayPriceRepository.findByTickerAndTimeframeAndPriceTimeBetweenOrderByPriceTimeAsc(
            eq(activeTicker), eq(Timeframe._15M.getValue()), any(), any()))
        .thenReturn(List.of(oldestPrice));

    assertDoesNotThrow(() -> service.runAllStrategiesOnStartup());

    verify(strategy, times(1)).backtestSession(eq(activeTicker), eq(oldestDate), any());
  }

  @Test
  void testRunAllStrategiesOnStartup_ClosedRun_ResumesFromExitDate() {
    LocalDate entryDate = LocalDate.now(MarketConfig.IST_ZONE).minusDays(3);
    LocalDate exitDate = LocalDate.now(MarketConfig.IST_ZONE).minusDays(1);
    StrategyRun existingRun =
        StrategyRun.builder()
            .strategyRunId(10L)
            .strategyName(STRATEGY_NAME)
            .ticker(activeTicker)
            .entryDate(entryDate)
            .exitDate(exitDate)
            .direction("LONG")
            .entryPrice(new BigDecimal("24000"))
            .exitPrice(new BigDecimal("24150"))
            .build();

    when(tickerRepository.findByIsActiveTrue()).thenReturn(List.of(activeTicker));
    when(strategyRunRepository
            .findFirstByStrategyNameAndTickerOrderByEntryDateDescStrategyRunIdDesc(
                eq(STRATEGY_NAME), eq(activeTicker)))
        .thenReturn(Optional.of(existingRun));

    IntradayPrice candle =
        IntradayPrice.builder()
            .ticker(activeTicker)
            .timeframe(Timeframe._15M.getValue())
            .priceTime(exitDate.atTime(9, 15).atZone(MarketConfig.IST_ZONE).toOffsetDateTime())
            .priceOpen(new BigDecimal("24000"))
            .priceHigh(new BigDecimal("24100"))
            .priceLow(new BigDecimal("23900"))
            .priceClose(new BigDecimal("24050"))
            .volume(new BigDecimal("1000"))
            .build();

    when(intradayPriceRepository.findByTickerAndTimeframeAndPriceTimeBetweenOrderByPriceTimeAsc(
            eq(activeTicker), eq(Timeframe._15M.getValue()), any(), any()))
        .thenReturn(List.of(candle));

    assertDoesNotThrow(() -> service.runAllStrategiesOnStartup());

    verify(intradayPriceRepository, never())
        .findFirstByTickerAndTimeframeOrderByPriceTimeAsc(any(), any());
    verify(strategy, times(1)).backtestSession(eq(activeTicker), eq(exitDate), any());
  }

  @Test
  void testRunAllStrategiesOnStartup_OpenRun_ResumesFromEntryDate() {
    LocalDate entryDate = LocalDate.now(MarketConfig.IST_ZONE).minusDays(1);
    StrategyRun existingRun =
        StrategyRun.builder()
            .strategyRunId(11L)
            .strategyName(STRATEGY_NAME)
            .ticker(activeTicker)
            .entryDate(entryDate)
            .direction("LONG")
            .entryPrice(new BigDecimal("24000"))
            .build();

    when(tickerRepository.findByIsActiveTrue()).thenReturn(List.of(activeTicker));
    when(strategyRunRepository
            .findFirstByStrategyNameAndTickerOrderByEntryDateDescStrategyRunIdDesc(
                eq(STRATEGY_NAME), eq(activeTicker)))
        .thenReturn(Optional.of(existingRun));

    IntradayPrice candle =
        IntradayPrice.builder()
            .ticker(activeTicker)
            .timeframe(Timeframe._15M.getValue())
            .priceTime(entryDate.atTime(9, 15).atZone(MarketConfig.IST_ZONE).toOffsetDateTime())
            .priceOpen(new BigDecimal("24000"))
            .priceHigh(new BigDecimal("24100"))
            .priceLow(new BigDecimal("23900"))
            .priceClose(new BigDecimal("24050"))
            .volume(new BigDecimal("1000"))
            .build();

    when(intradayPriceRepository.findByTickerAndTimeframeAndPriceTimeBetweenOrderByPriceTimeAsc(
            eq(activeTicker), eq(Timeframe._15M.getValue()), any(), any()))
        .thenReturn(List.of(candle));

    assertDoesNotThrow(() -> service.runAllStrategiesOnStartup());

    verify(strategy, times(1)).backtestSession(eq(activeTicker), eq(entryDate), any());
  }

  @Test
  void testRunAllStrategiesOnStartup_NoCandles_HandlesGracefully() {
    when(tickerRepository.findByIsActiveTrue()).thenReturn(List.of(activeTicker));
    when(strategyRunRepository
            .findFirstByStrategyNameAndTickerOrderByEntryDateDescStrategyRunIdDesc(
                eq(STRATEGY_NAME), eq(activeTicker)))
        .thenReturn(Optional.empty());
    when(intradayPriceRepository.findFirstByTickerAndTimeframeOrderByPriceTimeAsc(
            eq(activeTicker), eq(Timeframe._15M.getValue())))
        .thenReturn(Optional.empty());

    assertDoesNotThrow(() -> service.runAllStrategiesOnStartup());

    verify(strategy, never()).backtestSession(any(), any(), any());
  }

  @Test
  void testExecuteLiveStrategiesEvaluatesActiveQuotes() {
    LiveQuote liveQuote =
        LiveQuote.builder()
            .liveQuoteId(10L)
            .ticker(activeTicker)
            .lastPrice(new BigDecimal("25000.00"))
            .quoteTime(OffsetDateTime.now())
            .build();
    when(tickerRepository.findByIsActiveTrue()).thenReturn(List.of(activeTicker));
    when(liveQuoteRepository.findByTickerIn(List.of(activeTicker))).thenReturn(List.of(liveQuote));

    service.executeLiveStrategies();

    verify(strategy, times(1)).execute(activeTicker, liveQuote);
  }

  @Test
  void testExecuteLiveStrategiesSkipsNonLiveStrategies() {
    when(strategy.getExecutionMode()).thenReturn(StrategyExecutionMode.BACKTEST_ONLY);
    LiveQuote liveQuote =
        LiveQuote.builder()
            .liveQuoteId(10L)
            .ticker(activeTicker)
            .lastPrice(new BigDecimal("25000.00"))
            .quoteTime(OffsetDateTime.now())
            .build();
    when(tickerRepository.findByIsActiveTrue()).thenReturn(List.of(activeTicker));
    when(liveQuoteRepository.findByTickerIn(List.of(activeTicker))).thenReturn(List.of(liveQuote));

    service.executeLiveStrategies();

    verify(strategy, never()).execute(any(), any());
  }

  @Test
  void testExecuteLiveStrategiesSkipsDisabledStrategyForBothLiveAndBacktest() {
    when(strategy.getExecutionMode()).thenReturn(StrategyExecutionMode.NONE);
    LiveQuote liveQuote =
        LiveQuote.builder()
            .liveQuoteId(10L)
            .ticker(activeTicker)
            .lastPrice(new BigDecimal("25000.00"))
            .quoteTime(OffsetDateTime.now())
            .build();
    when(tickerRepository.findByIsActiveTrue()).thenReturn(List.of(activeTicker));
    when(liveQuoteRepository.findByTickerIn(List.of(activeTicker))).thenReturn(List.of(liveQuote));

    service.executeLiveStrategies();
    service.runStrategyForTicker(strategy, activeTicker);

    verify(strategy, never()).execute(any(), any());
    verify(strategy, never()).backtestSession(any(), any(), any());
  }

  @Test
  void testExecuteLiveStrategiesSkipsWhenNoActiveTickers() {
    when(tickerRepository.findByIsActiveTrue()).thenReturn(List.of());

    service.executeLiveStrategies();

    verify(liveQuoteRepository, never()).findByTickerIn(any());
    verify(strategy, never()).execute(any(), any());
  }
}
