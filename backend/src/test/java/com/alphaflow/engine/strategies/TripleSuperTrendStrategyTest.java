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

import com.alphaflow.common.exceptions.NotificationException;
import com.alphaflow.engine.services.NotificationTemplateEngine;
import com.alphaflow.engine.services.TelegramNotificationService;
import com.alphaflow.engine.strategies.enums.StrategyExecutionMode;
import com.alphaflow.engine.strategies.enums.StrategyTickerScope;
import com.alphaflow.persistence.entities.IndicatorValue;
import com.alphaflow.persistence.entities.IndicatorValueId;
import com.alphaflow.persistence.entities.LiveQuote;
import com.alphaflow.persistence.entities.Price;
import com.alphaflow.persistence.entities.StrategyRun;
import com.alphaflow.persistence.entities.Ticker;
import com.alphaflow.persistence.enums.TickerType;
import com.alphaflow.persistence.repositories.IndicatorValueRepository;
import com.alphaflow.persistence.repositories.PriceRepository;
import com.alphaflow.persistence.repositories.StrategyRunRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class TripleSuperTrendStrategyTest {

  private static final ZoneOffset IST_OFFSET = ZoneOffset.of("+05:30");
  private static final LocalDate DAY_ONE = LocalDate.of(2026, 12, 24);
  private static final LocalDate DAY_TWO = LocalDate.of(2026, 12, 28);

  private PriceRepository priceRepository;
  private IndicatorValueRepository indicatorValueRepository;
  private StrategyRunRepository strategyRunRepository;
  private TelegramNotificationService notificationService;
  private TripleSuperTrendStrategy strategy;
  private Ticker stockTicker;
  private Ticker indexTicker;

  @BeforeEach
  void setUp() {
    priceRepository = mock(PriceRepository.class);
    indicatorValueRepository = mock(IndicatorValueRepository.class);
    strategyRunRepository = mock(StrategyRunRepository.class);
    notificationService = mock(TelegramNotificationService.class);
    NotificationTemplateEngine templateEngine = new NotificationTemplateEngine();

    strategy =
        new TripleSuperTrendStrategy(
            priceRepository,
            indicatorValueRepository,
            strategyRunRepository,
            notificationService,
            templateEngine,
            new TradeReturnCalculator(strategyRunRepository));

    stockTicker =
        Ticker.builder()
            .tickerId((short) 1)
            .tickerSymbol("RELIANCE")
            .tickerName("Reliance Industries Ltd.")
            .tickerType(TickerType.STOCK)
            .isActive(true)
            .build();

    indexTicker =
        Ticker.builder()
            .tickerId((short) 2)
            .tickerSymbol("NIFTY50")
            .tickerName("NIFTY 50")
            .tickerType(TickerType.INDEX)
            .isActive(true)
            .build();

    when(strategyRunRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
    when(notificationService.sendNotification(any())).thenReturn(true);
    when(indicatorValueRepository.findLatestByTickerIdAndEndTime(any(), any(), any()))
        .thenReturn(List.of());
  }

  @Test
  void metadata_returnsExpectedValues() {
    assertEquals("TRIPLE_SUPERTREND", strategy.getStrategyName());
    assertEquals(StrategyTickerScope.BOTH, strategy.getTickerScope());
    assertEquals(StrategyExecutionMode.BOTH, strategy.getExecutionMode());
    assertTrue(strategy.getExecutionMode().isLiveEnabled());
    assertTrue(strategy.getExecutionMode().isBacktestEnabled());
  }

  @Test
  void execute_nullOrUnsupportedTicker_skipsEvaluation() {
    LiveQuote quote = buildQuote(stockTicker, DAY_ONE, LocalTime.of(10, 0), "2550.00");
    Ticker untypedTicker =
        Ticker.builder().tickerId((short) 99).tickerSymbol("UNTYPED").tickerType(null).build();
    strategy.execute(null, quote);
    strategy.execute(untypedTicker, quote);
    verifyNoInteractions(
        priceRepository, indicatorValueRepository, strategyRunRepository, notificationService);
  }

  @Test
  void backtestSession_nullOrEmptyCandles_skipsEvaluation() {
    Ticker untypedTicker =
        Ticker.builder().tickerId((short) 99).tickerSymbol("UNTYPED").tickerType(null).build();
    strategy.backtestSession(null, DAY_ONE, List.of());
    strategy.backtestSession(untypedTicker, DAY_ONE, List.of());
    strategy.backtestSession(stockTicker, DAY_ONE, List.of());
    verifyNoInteractions(priceRepository, indicatorValueRepository, strategyRunRepository);
  }

  @Test
  void backtestSession_multiBarBearCascadeAndOvernightTp_closesAtSt3() {
    Price bar1 =
        buildCandle(stockTicker, DAY_ONE, LocalTime.of(10, 0), "2580", "2600", "2575", "2595");
    Price bar2 =
        buildCandle(stockTicker, DAY_ONE, LocalTime.of(10, 15), "2595", "2596", "2565", "2568");
    Price bar3 =
        buildCandle(stockTicker, DAY_ONE, LocalTime.of(10, 30), "2568", "2570", "2540", "2544");
    Price day2Bar1 =
        buildCandle(stockTicker, DAY_TWO, LocalTime.of(9, 15), "2540", "2545", "2525", "2530");
    Price day2Bar2 =
        buildCandle(stockTicker, DAY_TWO, LocalTime.of(9, 30), "2530", "2532", "2515", "2522");

    IndicatorValue ind1 =
        buildIndicator(
            stockTicker,
            bar1.getPriceTime(),
            "2572",
            (short) 1,
            "2550",
            (short) 1,
            "2518",
            (short) 1);
    IndicatorValue ind2 =
        buildIndicator(
            stockTicker,
            bar2.getPriceTime(),
            "2600",
            (short) -1,
            "2552",
            (short) 1,
            "2518",
            (short) 1);
    IndicatorValue ind3 =
        buildIndicator(
            stockTicker,
            bar3.getPriceTime(),
            "2586",
            (short) -1,
            "2590",
            (short) -1,
            "2518",
            (short) 1);
    IndicatorValue day2Ind1 =
        buildIndicator(
            stockTicker,
            day2Bar1.getPriceTime(),
            "2580",
            (short) -1,
            "2585",
            (short) -1,
            "2518",
            (short) 1);
    IndicatorValue day2Ind2 =
        buildIndicator(
            stockTicker,
            day2Bar2.getPriceTime(),
            "2575",
            (short) -1,
            "2580",
            (short) -1,
            "2518",
            (short) 1);

    when(indicatorValueRepository.findSeriesBetween(eq((short) 1), any(), any()))
        .thenReturn(List.of(ind1, ind2, ind3))
        .thenReturn(List.of(day2Ind1, day2Ind2));

    strategy.backtestSession(stockTicker, DAY_ONE, List.of(bar1, bar2, bar3));

    ArgumentCaptor<StrategyRun> savedCaptor = ArgumentCaptor.forClass(StrategyRun.class);
    verify(strategyRunRepository, times(1)).save(savedCaptor.capture());
    StrategyRun openedRun = savedCaptor.getValue();
    assertEquals("SHORT", openedRun.getDirection());
    assertEquals(new BigDecimal("2544.00"), openedRun.getEntryPrice());
    assertFalse(openedRun.getNotification());
    assertEquals(new BigDecimal("26.00"), openedRun.getState().get("targetDistancePts"));

    when(strategyRunRepository
            .findFirstByStrategyNameAndTickerAndExitDateIsNullOrderByEntryDateDesc(
                "TRIPLE_SUPERTREND", stockTicker))
        .thenReturn(Optional.of(openedRun));

    strategy.backtestSession(stockTicker, DAY_TWO, List.of(day2Bar1, day2Bar2));

    verify(strategyRunRepository, times(2)).save(savedCaptor.capture());
    StrategyRun closedRun = savedCaptor.getValue();
    assertEquals(DAY_TWO, closedRun.getExitDate());
    assertEquals(new BigDecimal("2518.00"), closedRun.getExitPrice());
    assertEquals("TP", closedRun.getState().get("exitType"));
    assertEquals("ST3_MAGNET_TOUCH", closedRun.getState().get("exitReason"));
    assertEquals(new BigDecimal("29.00"), closedRun.getState().get("maxFavorableExcursionPts"));
    verifyNoInteractions(notificationService);
  }

  @Test
  void backtestSession_singleBarBullDoubleBreakAndGapAboveSt3_closesTpAtOpen() {
    Price bar1 =
        buildCandle(indexTicker, DAY_ONE, LocalTime.of(10, 0), "24100", "24110", "24050", "24060");
    Price bar2 =
        buildCandle(indexTicker, DAY_ONE, LocalTime.of(10, 15), "24060", "24180", "24055", "24170");
    Price bar3 =
        buildCandle(indexTicker, DAY_ONE, LocalTime.of(10, 30), "24250", "24280", "24240", "24270");

    IndicatorValue ind1 =
        buildIndicator(
            indexTicker,
            bar1.getPriceTime(),
            "24120",
            (short) -1,
            "24160",
            (short) -1,
            "24220",
            (short) -1);
    IndicatorValue ind2 =
        buildIndicator(
            indexTicker,
            bar2.getPriceTime(),
            "24090",
            (short) 1,
            "24080",
            (short) 1,
            "24220",
            (short) -1);
    IndicatorValue ind3 =
        buildIndicator(
            indexTicker,
            bar3.getPriceTime(),
            "24110",
            (short) 1,
            "24100",
            (short) 1,
            "24220",
            (short) -1);

    when(indicatorValueRepository.findSeriesBetween(eq((short) 2), any(), any()))
        .thenReturn(List.of(ind1, ind2, ind3));

    strategy.backtestSession(indexTicker, DAY_ONE, List.of(bar1, bar2, bar3));

    ArgumentCaptor<StrategyRun> savedCaptor = ArgumentCaptor.forClass(StrategyRun.class);
    verify(strategyRunRepository, times(1)).save(savedCaptor.capture());
    StrategyRun openedRun = savedCaptor.getValue();
    assertEquals("LONG", openedRun.getDirection());
    assertEquals(new BigDecimal("24170.00"), openedRun.getEntryPrice());
    assertEquals(new BigDecimal("50.00"), openedRun.getState().get("targetDistancePts"));

    // Reset state by replaying with open run in DB on day 2
    when(strategyRunRepository
            .findFirstByStrategyNameAndTickerAndExitDateIsNullOrderByEntryDateDesc(
                "TRIPLE_SUPERTREND", indexTicker))
        .thenReturn(Optional.of(openedRun));

    TripleSuperTrendStrategy restartedStrategy =
        new TripleSuperTrendStrategy(
            priceRepository,
            indicatorValueRepository,
            strategyRunRepository,
            notificationService,
            new NotificationTemplateEngine(),
            new TradeReturnCalculator(strategyRunRepository));

    Price day2GapBar =
        buildCandle(indexTicker, DAY_TWO, LocalTime.of(9, 15), "24250", "24290", "24240", "24280");
    IndicatorValue day2GapInd =
        buildIndicator(
            indexTicker,
            day2GapBar.getPriceTime(),
            "24110",
            (short) 1,
            "24100",
            (short) 1,
            "24220",
            (short) -1);
    when(indicatorValueRepository.findSeriesBetween(eq((short) 2), any(), any()))
        .thenReturn(List.of(day2GapInd));

    restartedStrategy.backtestSession(indexTicker, DAY_TWO, List.of(day2GapBar));

    verify(strategyRunRepository, times(2)).save(savedCaptor.capture());
    StrategyRun closedRun = savedCaptor.getValue();
    assertEquals(new BigDecimal("24250.00"), closedRun.getExitPrice());
    assertEquals("TP", closedRun.getState().get("exitType"));
  }

  @Test
  void backtestSession_shortSt2FlipAndLongSt2Flip_closeSlAtClose() {
    Price bar1 = buildCandle(stockTicker, DAY_ONE, LocalTime.of(10, 0), "100", "105", "99", "104");
    Price bar2 = buildCandle(stockTicker, DAY_ONE, LocalTime.of(10, 15), "104", "105", "95", "96");
    Price bar3 = buildCandle(stockTicker, DAY_ONE, LocalTime.of(10, 30), "96", "104", "95", "103");
    Price bar4 =
        buildCandle(stockTicker, DAY_ONE, LocalTime.of(10, 45), "103", "104", "100", "101");

    IndicatorValue ind1 =
        buildIndicator(
            stockTicker, bar1.getPriceTime(), "100", (short) 1, "98", (short) 1, "85", (short) 1);
    IndicatorValue ind2 =
        buildIndicator(
            stockTicker,
            bar2.getPriceTime(),
            "106",
            (short) -1,
            "107",
            (short) -1,
            "85",
            (short) 1);
    IndicatorValue ind3 =
        buildIndicator(
            stockTicker, bar3.getPriceTime(), "94", (short) 1, "93", (short) 1, "85", (short) 1);
    IndicatorValue ind4 =
        buildIndicator(
            stockTicker, bar4.getPriceTime(), "94", (short) 1, "93", (short) 1, "85", (short) 1);

    when(indicatorValueRepository.findSeriesBetween(eq((short) 1), any(), any()))
        .thenReturn(List.of(ind1, ind2, ind3, ind4));

    strategy.backtestSession(stockTicker, DAY_ONE, List.of(bar1, bar2, bar3, bar4));

    ArgumentCaptor<StrategyRun> savedCaptor = ArgumentCaptor.forClass(StrategyRun.class);
    verify(strategyRunRepository, times(1)).save(savedCaptor.capture());
    StrategyRun shortRun = savedCaptor.getValue();
    assertEquals("SHORT", shortRun.getDirection());

    // Simulate open run present during bar3 SL exit
    when(strategyRunRepository
            .findFirstByStrategyNameAndTickerAndExitDateIsNullOrderByEntryDateDesc(
                "TRIPLE_SUPERTREND", stockTicker))
        .thenReturn(Optional.of(shortRun));

    TripleSuperTrendStrategy slStrategy =
        new TripleSuperTrendStrategy(
            priceRepository,
            indicatorValueRepository,
            strategyRunRepository,
            notificationService,
            new NotificationTemplateEngine(),
            new TradeReturnCalculator(strategyRunRepository));
    when(indicatorValueRepository.findSeriesBetween(eq((short) 1), any(), any()))
        .thenReturn(List.of(ind3));
    slStrategy.backtestSession(stockTicker, DAY_ONE, List.of(bar3));

    verify(strategyRunRepository, times(2)).save(savedCaptor.capture());
    assertEquals("SL", savedCaptor.getValue().getState().get("exitType"));
    assertEquals(new BigDecimal("103.00"), savedCaptor.getValue().getExitPrice());
  }

  @Test
  void backtestSession_longSt2Flip_closesSlAndResetsToArmedBear() {
    Price bar1 = buildCandle(stockTicker, DAY_ONE, LocalTime.of(10, 0), "100", "101", "95", "96");
    Price bar2 = buildCandle(stockTicker, DAY_ONE, LocalTime.of(10, 15), "96", "103", "95", "102");
    Price bar3 = buildCandle(stockTicker, DAY_ONE, LocalTime.of(10, 30), "102", "104", "99", "100");
    Price bar4 = buildCandle(stockTicker, DAY_ONE, LocalTime.of(10, 45), "100", "101", "94", "95");

    IndicatorValue ind1 =
        buildIndicator(
            stockTicker,
            bar1.getPriceTime(),
            "102",
            (short) -1,
            "105",
            (short) -1,
            "120",
            (short) -1);
    IndicatorValue ind2 =
        buildIndicator(
            stockTicker, bar2.getPriceTime(), "94", (short) 1, "93", (short) 1, "120", (short) -1);
    IndicatorValue ind3 =
        buildIndicator(
            stockTicker, bar3.getPriceTime(), "95", (short) 1, "94", (short) 1, "120", (short) -1);
    IndicatorValue ind4 =
        buildIndicator(
            stockTicker,
            bar4.getPriceTime(),
            "102",
            (short) -1,
            "103",
            (short) -1,
            "120",
            (short) -1);

    when(indicatorValueRepository.findSeriesBetween(eq((short) 1), any(), any()))
        .thenReturn(List.of(ind1, ind2, ind3, ind4));

    strategy.backtestSession(stockTicker, DAY_ONE, List.of(bar1, bar2, bar3, bar4));

    ArgumentCaptor<StrategyRun> savedCaptor = ArgumentCaptor.forClass(StrategyRun.class);
    verify(strategyRunRepository, times(1)).save(savedCaptor.capture());
    StrategyRun openedLong = savedCaptor.getValue();
    assertEquals("LONG", openedLong.getDirection());

    when(strategyRunRepository
            .findFirstByStrategyNameAndTickerAndExitDateIsNullOrderByEntryDateDesc(
                "TRIPLE_SUPERTREND", stockTicker))
        .thenReturn(Optional.of(openedLong));

    TripleSuperTrendStrategy longSlStrategy =
        new TripleSuperTrendStrategy(
            priceRepository,
            indicatorValueRepository,
            strategyRunRepository,
            notificationService,
            new NotificationTemplateEngine(),
            new TradeReturnCalculator(strategyRunRepository));
    when(indicatorValueRepository.findSeriesBetween(eq((short) 1), any(), any()))
        .thenReturn(List.of(ind4));
    longSlStrategy.backtestSession(stockTicker, DAY_ONE, List.of(bar4));

    verify(strategyRunRepository, times(2)).save(savedCaptor.capture());
    assertEquals("SL", savedCaptor.getValue().getState().get("exitType"));
    assertEquals(new BigDecimal("95.00"), savedCaptor.getValue().getExitPrice());
  }

  @Test
  void backtestSession_postExitBullishAlignmentAndConfirm1Reset() {
    Price bar1 = buildCandle(stockTicker, DAY_ONE, LocalTime.of(10, 0), "100", "105", "99", "104");
    Price bar2 = buildCandle(stockTicker, DAY_ONE, LocalTime.of(10, 15), "104", "105", "98", "99");
    Price bar3 = buildCandle(stockTicker, DAY_ONE, LocalTime.of(10, 30), "99", "106", "98", "105");
    Price bar4 = buildCandle(stockTicker, DAY_ONE, LocalTime.of(10, 45), "105", "106", "95", "96");
    Price bar5 = buildCandle(stockTicker, DAY_ONE, LocalTime.of(11, 0), "96", "108", "95", "107");

    IndicatorValue ind1 =
        buildIndicator(
            stockTicker, bar1.getPriceTime(), "100", (short) 1, "98", (short) 1, "85", (short) 1);
    IndicatorValue ind2 =
        buildIndicator(
            stockTicker, bar2.getPriceTime(), "105", (short) -1, "98", (short) 1, "85", (short) 1);
    IndicatorValue ind3 =
        buildIndicator(
            stockTicker, bar3.getPriceTime(), "100", (short) 1, "98", (short) 1, "85", (short) 1);
    IndicatorValue ind4 =
        buildIndicator(
            stockTicker,
            bar4.getPriceTime(),
            "105",
            (short) -1,
            "107",
            (short) -1,
            "85",
            (short) 1);
    IndicatorValue ind5 =
        buildIndicator(
            stockTicker, bar5.getPriceTime(), "95", (short) 1, "93", (short) 1, "85", (short) 1);

    when(indicatorValueRepository.findSeriesBetween(eq((short) 1), any(), any()))
        .thenReturn(List.of(ind1, ind2, ind3, ind4, ind5));

    strategy.backtestSession(stockTicker, DAY_ONE, List.of(bar1, bar2, bar3, bar4, bar5));
    verify(strategyRunRepository, times(1)).save(any());
  }

  @Test
  void backtestSession_entryBarTouchesSt3_skipsEntryAndSetsNeutral() {
    Price bullBar =
        buildCandle(stockTicker, DAY_ONE, LocalTime.of(10, 0), "100", "105", "99", "104");
    Price shortTouchBar =
        buildCandle(stockTicker, DAY_ONE, LocalTime.of(10, 15), "104", "105", "84", "90");
    Price bearBar = buildCandle(stockTicker, DAY_ONE, LocalTime.of(10, 30), "90", "92", "85", "86");
    Price longTouchBar =
        buildCandle(stockTicker, DAY_ONE, LocalTime.of(10, 45), "86", "125", "85", "110");

    IndicatorValue ind1 =
        buildIndicator(
            stockTicker,
            bullBar.getPriceTime(),
            "100",
            (short) 1,
            "98",
            (short) 1,
            "85",
            (short) 1);
    IndicatorValue ind2 =
        buildIndicator(
            stockTicker,
            shortTouchBar.getPriceTime(),
            "105",
            (short) -1,
            "107",
            (short) -1,
            "85",
            (short) 1);
    IndicatorValue ind3 =
        buildIndicator(
            stockTicker,
            bearBar.getPriceTime(),
            "95",
            (short) -1,
            "98",
            (short) -1,
            "120",
            (short) -1);
    IndicatorValue ind4 =
        buildIndicator(
            stockTicker,
            longTouchBar.getPriceTime(),
            "84",
            (short) 1,
            "82",
            (short) 1,
            "120",
            (short) -1);

    when(indicatorValueRepository.findSeriesBetween(eq((short) 1), any(), any()))
        .thenReturn(List.of(ind1, ind2, ind3, ind4));

    strategy.backtestSession(
        stockTicker, DAY_ONE, List.of(bullBar, shortTouchBar, bearBar, longTouchBar));
    verify(strategyRunRepository, never()).save(any());
  }

  @Test
  void backtestSession_sameDayDuplicateDirectionSkippedOppositeAllowed() {
    Price bar1 = buildCandle(stockTicker, DAY_ONE, LocalTime.of(10, 0), "100", "105", "99", "104");
    Price bar2 = buildCandle(stockTicker, DAY_ONE, LocalTime.of(10, 15), "104", "105", "95", "96");
    Price bar3 = buildCandle(stockTicker, DAY_ONE, LocalTime.of(10, 30), "96", "97", "80", "82");
    Price bar4 = buildCandle(stockTicker, DAY_ONE, LocalTime.of(10, 45), "82", "90", "81", "89");

    IndicatorValue ind1 =
        buildIndicator(
            stockTicker, bar1.getPriceTime(), "100", (short) 1, "98", (short) 1, "85", (short) 1);
    IndicatorValue ind2 =
        buildIndicator(
            stockTicker,
            bar2.getPriceTime(),
            "105",
            (short) -1,
            "107",
            (short) -1,
            "85",
            (short) 1);
    IndicatorValue ind3 =
        buildIndicator(
            stockTicker,
            bar3.getPriceTime(),
            "98",
            (short) -1,
            "100",
            (short) -1,
            "120",
            (short) -1);
    IndicatorValue ind4 =
        buildIndicator(
            stockTicker, bar4.getPriceTime(), "80", (short) 1, "79", (short) 1, "120", (short) -1);

    when(strategyRunRepository.findByStrategyNameAndTickerAndEntryDateAndDirection(
            "TRIPLE_SUPERTREND", stockTicker, DAY_ONE, "SHORT"))
        .thenReturn(Optional.of(StrategyRun.builder().strategyRunId(1).direction("SHORT").build()));
    when(strategyRunRepository.findByStrategyNameAndTickerAndEntryDateAndDirection(
            "TRIPLE_SUPERTREND", stockTicker, DAY_ONE, "LONG"))
        .thenReturn(Optional.empty());
    when(indicatorValueRepository.findSeriesBetween(eq((short) 1), any(), any()))
        .thenReturn(List.of(ind1, ind2, ind3, ind4));

    strategy.backtestSession(stockTicker, DAY_ONE, List.of(bar1, bar2, bar3, bar4));

    ArgumentCaptor<StrategyRun> savedCaptor = ArgumentCaptor.forClass(StrategyRun.class);
    verify(strategyRunRepository, times(1)).save(savedCaptor.capture());
    assertEquals("LONG", savedCaptor.getValue().getDirection());
  }

  @Test
  void backtestSession_missingOrIncompleteIndicators_skipsBarSafely() {
    Price bar1 = buildCandle(stockTicker, DAY_ONE, LocalTime.of(10, 0), "100", "105", "99", "104");
    Price bar2 = buildCandle(stockTicker, DAY_ONE, LocalTime.of(10, 15), "104", "105", "99", "100");
    Price bar3 = buildCandle(stockTicker, DAY_ONE, LocalTime.of(10, 30), "100", "102", "98", "99");

    IndicatorValue missingSt1Val =
        IndicatorValue.builder()
            .id(new IndicatorValueId((short) 1, bar2.getPriceTime()))
            .supertrendClose211Val(null)
            .supertrendClose211Dir((short) 1)
            .supertrendClose142Val(new BigDecimal("98"))
            .supertrendClose142Dir((short) 1)
            .supertrendClose73Val(new BigDecimal("90"))
            .supertrendClose73Dir((short) 1)
            .build();
    IndicatorValue missingSt1Dir =
        IndicatorValue.builder()
            .id(new IndicatorValueId((short) 1, bar3.getPriceTime()))
            .supertrendClose211Val(new BigDecimal("100"))
            .supertrendClose211Dir(null)
            .build();

    when(indicatorValueRepository.findSeriesBetween(eq((short) 1), any(), any()))
        .thenReturn(List.of(missingSt1Val, missingSt1Dir));

    strategy.backtestSession(stockTicker, DAY_ONE, List.of(bar1, bar2, bar3));
    verify(strategyRunRepository, never()).save(any());
  }

  @Test
  void backtestSession_warmUpAndClosedTradeRestore_skipsProcessedBars() {
    OffsetDateTime bar1Time = OffsetDateTime.of(DAY_ONE, LocalTime.of(9, 15), IST_OFFSET);
    OffsetDateTime bar2Time = OffsetDateTime.of(DAY_ONE, LocalTime.of(9, 30), IST_OFFSET);
    OffsetDateTime bar3Time = OffsetDateTime.of(DAY_ONE, LocalTime.of(9, 45), IST_OFFSET);
    OffsetDateTime bar4Time = OffsetDateTime.of(DAY_ONE, LocalTime.of(10, 0), IST_OFFSET);

    IndicatorValue warmBull =
        buildIndicator(stockTicker, bar1Time, "100", (short) 1, "98", (short) 1, "85", (short) 1);
    IndicatorValue warmConfirm =
        buildIndicator(stockTicker, bar2Time, "105", (short) -1, "98", (short) 1, "85", (short) 1);
    IndicatorValue warmBear =
        buildIndicator(
            stockTicker, bar3Time, "105", (short) -1, "107", (short) -1, "115", (short) -1);
    IndicatorValue warmBullConfirm =
        buildIndicator(
            stockTicker, bar4Time, "98", (short) 1, "107", (short) -1, "115", (short) -1);
    IndicatorValue warmIncomplete =
        IndicatorValue.builder()
            .id(new IndicatorValueId((short) 1, bar1Time.minusMinutes(15)))
            .build();

    Map<String, Object> closedState = new LinkedHashMap<>();
    closedState.put("exitTime", bar4Time.toString());
    StrategyRun closedRun =
        StrategyRun.builder()
            .strategyRunId(5)
            .strategyName("TRIPLE_SUPERTREND")
            .ticker(stockTicker)
            .entryDate(DAY_ONE)
            .exitDate(DAY_ONE)
            .direction("SHORT")
            .entryPrice(new BigDecimal("100.00"))
            .exitPrice(new BigDecimal("95.00"))
            .state(closedState)
            .build();

    when(strategyRunRepository
            .findFirstByStrategyNameAndTickerAndExitDateIsNotNullOrderByExitDateDescStrategyRunIdDesc(
                "TRIPLE_SUPERTREND", stockTicker))
        .thenReturn(Optional.of(closedRun));
    when(indicatorValueRepository.findLatestByTickerIdAndEndTime(eq((short) 1), any(), any()))
        .thenReturn(List.of(warmBullConfirm, warmBear, warmConfirm, warmBull, warmIncomplete));

    Price alreadyProcessedBar =
        buildCandle(stockTicker, DAY_ONE, LocalTime.of(10, 0), "100", "105", "95", "96");
    when(indicatorValueRepository.findSeriesBetween(eq((short) 1), any(), any()))
        .thenReturn(List.of(warmBullConfirm));

    strategy.backtestSession(stockTicker, DAY_ONE, List.of(alreadyProcessedBar));
    verify(strategyRunRepository, never()).save(any());
  }

  @Test
  void backtestSession_warmUpNeutralAndMultiBarBullCascade_opensLong() {
    OffsetDateTime warmTime = OffsetDateTime.of(DAY_ONE, LocalTime.of(9, 15), IST_OFFSET);
    IndicatorValue warmNeutral =
        buildIndicator(stockTicker, warmTime, "99", (short) 1, "98", (short) 1, "120", (short) -1);
    when(indicatorValueRepository.findLatestByTickerIdAndEndTime(eq((short) 1), any(), any()))
        .thenReturn(List.of(warmNeutral));

    Price bar0 = buildCandle(stockTicker, DAY_ONE, LocalTime.of(9, 45), "100", "102", "98", "100");
    Price bar1 = buildCandle(stockTicker, DAY_ONE, LocalTime.of(10, 0), "100", "101", "95", "96");
    Price bar2 = buildCandle(stockTicker, DAY_ONE, LocalTime.of(10, 15), "96", "101", "95", "100");
    Price bar3 = buildCandle(stockTicker, DAY_ONE, LocalTime.of(10, 30), "100", "106", "99", "105");

    IndicatorValue ind0 =
        buildIndicator(
            stockTicker, bar0.getPriceTime(), "99", (short) 1, "98", (short) 1, "120", (short) -1);
    IndicatorValue ind1 =
        buildIndicator(
            stockTicker,
            bar1.getPriceTime(),
            "102",
            (short) -1,
            "105",
            (short) -1,
            "120",
            (short) -1);
    IndicatorValue ind2 =
        buildIndicator(
            stockTicker,
            bar2.getPriceTime(),
            "95",
            (short) 1,
            "105",
            (short) -1,
            "120",
            (short) -1);
    IndicatorValue ind3 =
        buildIndicator(
            stockTicker, bar3.getPriceTime(), "96", (short) 1, "94", (short) 1, "120", (short) -1);

    when(indicatorValueRepository.findSeriesBetween(eq((short) 1), any(), any()))
        .thenReturn(List.of(ind0, ind1, ind2, ind3));

    strategy.backtestSession(stockTicker, DAY_ONE, List.of(bar0, bar1, bar2, bar3));

    ArgumentCaptor<StrategyRun> savedCaptor = ArgumentCaptor.forClass(StrategyRun.class);
    verify(strategyRunRepository, times(1)).save(savedCaptor.capture());
    assertEquals("LONG", savedCaptor.getValue().getDirection());
    assertEquals(new BigDecimal("105.00"), savedCaptor.getValue().getEntryPrice());
  }

  @Test
  void backtestSession_restoreOpenRunWithNullOptionalFields_handlesNullSafely() {
    OffsetDateTime entryTime = OffsetDateTime.of(DAY_ONE, LocalTime.of(10, 15), IST_OFFSET);
    Map<String, Object> sparseState = new LinkedHashMap<>();
    sparseState.put("entryTime", entryTime.toString());
    StrategyRun sparseOpenRun =
        StrategyRun.builder()
            .strategyRunId(9)
            .strategyName("TRIPLE_SUPERTREND")
            .ticker(stockTicker)
            .entryDate(DAY_ONE)
            .direction("SHORT")
            .entryPrice(new BigDecimal("100.00"))
            .investedAmount(new BigDecimal("100000.00"))
            .state(sparseState)
            .build();

    when(strategyRunRepository
            .findFirstByStrategyNameAndTickerAndExitDateIsNullOrderByEntryDateDesc(
                "TRIPLE_SUPERTREND", stockTicker))
        .thenReturn(Optional.of(sparseOpenRun));

    Price nextBar =
        buildCandle(stockTicker, DAY_ONE, LocalTime.of(10, 30), "99", "100", "85", "88");
    IndicatorValue nextInd =
        buildIndicator(
            stockTicker,
            nextBar.getPriceTime(),
            "102",
            (short) -1,
            "105",
            (short) -1,
            "90",
            (short) 1);
    when(indicatorValueRepository.findSeriesBetween(eq((short) 1), any(), any()))
        .thenReturn(List.of(nextInd));

    strategy.backtestSession(stockTicker, DAY_ONE, List.of(nextBar));

    ArgumentCaptor<StrategyRun> savedCaptor = ArgumentCaptor.forClass(StrategyRun.class);
    verify(strategyRunRepository, times(1)).save(savedCaptor.capture());
    assertEquals(new BigDecimal("90.00"), savedCaptor.getValue().getExitPrice());
    assertEquals("TP", savedCaptor.getValue().getState().get("exitType"));
  }

  @Test
  void execute_liveEntryAndExits_sendNotificationsAndHandleDuplicates() {
    Price bar1 =
        buildCandle(stockTicker, DAY_ONE, LocalTime.of(10, 0), "2580", "2600", "2575", "2595");
    Price bar2 =
        buildCandle(stockTicker, DAY_ONE, LocalTime.of(10, 15), "2595", "2596", "2540", "2544");
    Price bar3 =
        buildCandle(stockTicker, DAY_ONE, LocalTime.of(10, 30), "2544", "2545", "2510", "2520");

    IndicatorValue ind1 =
        buildIndicator(
            stockTicker,
            bar1.getPriceTime(),
            "2572",
            (short) 1,
            "2550",
            (short) 1,
            "2518",
            (short) 1);
    IndicatorValue ind2 =
        buildIndicator(
            stockTicker,
            bar2.getPriceTime(),
            "2586",
            (short) -1,
            "2590",
            (short) -1,
            "2518",
            (short) 1);
    IndicatorValue ind3 =
        buildIndicator(
            stockTicker,
            bar3.getPriceTime(),
            "2580",
            (short) -1,
            "2585",
            (short) -1,
            "2518",
            (short) 1);

    when(priceRepository.findFirstByTickerOrderByPriceTimeDesc(stockTicker))
        .thenReturn(Optional.of(bar1))
        .thenReturn(Optional.of(bar1))
        .thenReturn(Optional.of(bar2))
        .thenReturn(Optional.of(bar3));
    when(indicatorValueRepository.findByTickerIdAndPriceTimeIn(eq((short) 1), any()))
        .thenReturn(List.of(ind1))
        .thenReturn(List.of(ind2))
        .thenReturn(List.of(ind3));

    // Bucket 10:15 -> evaluates bar1 (ARMED_BULL)
    strategy.execute(stockTicker, buildQuote(stockTicker, DAY_ONE, LocalTime.of(10, 16), "2595"));
    // Same bucket 10:17 -> skipped
    strategy.execute(stockTicker, buildQuote(stockTicker, DAY_ONE, LocalTime.of(10, 17), "2596"));
    // Bucket 10:30 -> bar1 already evaluated
    strategy.execute(stockTicker, buildQuote(stockTicker, DAY_ONE, LocalTime.of(10, 31), "2544"));
    // Bucket 10:45 -> evaluates bar2 (SHORT entry + Telegram alert)
    strategy.execute(stockTicker, buildQuote(stockTicker, DAY_ONE, LocalTime.of(10, 46), "2544"));

    ArgumentCaptor<StrategyRun> savedCaptor = ArgumentCaptor.forClass(StrategyRun.class);
    verify(strategyRunRepository, times(1)).save(savedCaptor.capture());
    StrategyRun openedRun = savedCaptor.getValue();
    assertTrue(openedRun.getNotification());
    verify(notificationService, times(1)).sendNotification(any());

    // Bucket 11:00 -> evaluates bar3 (TP exit + Telegram alert)
    when(strategyRunRepository
            .findFirstByStrategyNameAndTickerAndExitDateIsNullOrderByEntryDateDesc(
                "TRIPLE_SUPERTREND", stockTicker))
        .thenReturn(Optional.of(openedRun));
    strategy.execute(stockTicker, buildQuote(stockTicker, DAY_ONE, LocalTime.of(11, 1), "2520"));

    verify(notificationService, times(2)).sendNotification(any());
    verify(strategyRunRepository, times(2)).save(savedCaptor.capture());
    assertEquals("TP", savedCaptor.getValue().getState().get("exitType"));
  }

  @Test
  void execute_liveSlNotificationFailure_stillSavesClosedTrade() {
    Price bar1 = buildCandle(stockTicker, DAY_ONE, LocalTime.of(10, 0), "100", "105", "99", "104");
    Price bar2 = buildCandle(stockTicker, DAY_ONE, LocalTime.of(10, 15), "104", "105", "95", "96");
    Price bar3 = buildCandle(stockTicker, DAY_ONE, LocalTime.of(10, 30), "96", "106", "95", "105");

    IndicatorValue ind1 =
        buildIndicator(
            stockTicker, bar1.getPriceTime(), "100", (short) 1, "98", (short) 1, "85", (short) 1);
    IndicatorValue ind2 =
        buildIndicator(
            stockTicker,
            bar2.getPriceTime(),
            "106",
            (short) -1,
            "107",
            (short) -1,
            "85",
            (short) 1);
    IndicatorValue ind3 =
        buildIndicator(
            stockTicker, bar3.getPriceTime(), "94", (short) 1, "93", (short) 1, "85", (short) 1);

    when(priceRepository.findFirstByTickerOrderByPriceTimeDesc(stockTicker))
        .thenReturn(Optional.of(bar1))
        .thenReturn(Optional.of(bar2))
        .thenReturn(Optional.of(bar3));
    when(indicatorValueRepository.findByTickerIdAndPriceTimeIn(eq((short) 1), any()))
        .thenReturn(List.of(ind1))
        .thenReturn(List.of(ind2))
        .thenReturn(List.of(ind3));
    doThrow(new NotificationException("Telegram timeout"))
        .when(notificationService)
        .sendNotification(any());

    strategy.execute(stockTicker, buildQuote(stockTicker, DAY_ONE, LocalTime.of(10, 16), "104"));
    strategy.execute(stockTicker, buildQuote(stockTicker, DAY_ONE, LocalTime.of(10, 31), "96"));

    ArgumentCaptor<StrategyRun> savedCaptor = ArgumentCaptor.forClass(StrategyRun.class);
    verify(strategyRunRepository, times(1)).save(savedCaptor.capture());
    assertFalse(savedCaptor.getValue().getNotification());

    when(strategyRunRepository
            .findFirstByStrategyNameAndTickerAndExitDateIsNullOrderByEntryDateDesc(
                "TRIPLE_SUPERTREND", stockTicker))
        .thenReturn(Optional.of(savedCaptor.getValue()));
    strategy.execute(stockTicker, buildQuote(stockTicker, DAY_ONE, LocalTime.of(10, 46), "105"));

    verify(strategyRunRepository, times(2)).save(savedCaptor.capture());
    assertEquals("SL", savedCaptor.getValue().getState().get("exitType"));
  }

  @Test
  void execute_noFinalizedCandleOrMissingIndicator_skipsSafely() {
    when(priceRepository.findFirstByTickerOrderByPriceTimeDesc(stockTicker))
        .thenReturn(Optional.empty());
    strategy.execute(stockTicker, buildQuote(stockTicker, DAY_ONE, LocalTime.of(10, 16), "100"));
    verify(strategyRunRepository, never()).save(any());

    Price bar1 = buildCandle(stockTicker, DAY_ONE, LocalTime.of(10, 15), "100", "105", "99", "104");
    when(priceRepository.findFirstByTickerOrderByPriceTimeDesc(stockTicker))
        .thenReturn(Optional.of(bar1));
    when(indicatorValueRepository.findByTickerIdAndPriceTimeIn(eq((short) 1), any()))
        .thenReturn(List.of());
    strategy.execute(stockTicker, buildQuote(stockTicker, DAY_ONE, LocalTime.of(10, 31), "104"));
    verify(strategyRunRepository, never()).save(any());
  }

  private LiveQuote buildQuote(Ticker ticker, LocalDate date, LocalTime time, String ltp) {
    return LiveQuote.builder()
        .ticker(ticker)
        .ltp(new BigDecimal(ltp))
        .quoteTime(OffsetDateTime.of(date, time, IST_OFFSET))
        .build();
  }

  private Price buildCandle(
      Ticker ticker,
      LocalDate date,
      LocalTime time,
      String open,
      String high,
      String low,
      String close) {
    return Price.builder()
        .ticker(ticker)
        .priceTime(OffsetDateTime.of(date, time, IST_OFFSET))
        .priceOpen(new BigDecimal(open))
        .priceHigh(new BigDecimal(high))
        .priceLow(new BigDecimal(low))
        .priceClose(new BigDecimal(close))
        .volume(1000)
        .build();
  }

  private IndicatorValue buildIndicator(
      Ticker ticker,
      OffsetDateTime priceTime,
      String st1Val,
      short st1Dir,
      String st2Val,
      short st2Dir,
      String st3Val,
      short st3Dir) {
    return IndicatorValue.builder()
        .id(new IndicatorValueId(ticker.getTickerId(), priceTime))
        .ticker(ticker)
        .supertrendClose211Val(new BigDecimal(st1Val))
        .supertrendClose211Dir(st1Dir)
        .supertrendClose142Val(new BigDecimal(st2Val))
        .supertrendClose142Dir(st2Dir)
        .supertrendClose73Val(new BigDecimal(st3Val))
        .supertrendClose73Dir(st3Dir)
        .build();
  }
}
