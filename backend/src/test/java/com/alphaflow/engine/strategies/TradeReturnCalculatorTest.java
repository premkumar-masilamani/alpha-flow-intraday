package com.alphaflow.engine.strategies;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.alphaflow.persistence.entities.StrategyRun;
import com.alphaflow.persistence.entities.Ticker;
import com.alphaflow.persistence.repositories.StrategyRunRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class TradeReturnCalculatorTest {

  private StrategyRunRepository strategyRunRepository;
  private TradeReturnCalculator calculator;
  private Ticker ticker;

  @BeforeEach
  void setUp() {
    strategyRunRepository = mock(StrategyRunRepository.class);
    calculator = new TradeReturnCalculator(strategyRunRepository);
    ticker = Ticker.builder().tickerId(1L).tickerSymbol("RELIANCE").build();
  }

  @Test
  void testResolveEntryCapital_DefaultsToOneLakhWhenNoPriorClosedTrade() {
    when(strategyRunRepository
            .findFirstByStrategyNameAndTickerAndExitDateIsNotNullOrderByExitDateDescStrategyRunIdDesc(
                "REVERSAL_4_1_1", ticker))
        .thenReturn(Optional.empty());

    BigDecimal capital = calculator.resolveEntryCapital("REVERSAL_4_1_1", ticker);
    assertEquals(new BigDecimal("100000.0000"), capital);
  }

  @Test
  void testResolveEntryCapital_DefaultsToOneLakhWhenPriorFinalAmountNull() {
    StrategyRun closedWithoutAmount = StrategyRun.builder().strategyRunId(5L).build();
    when(strategyRunRepository
            .findFirstByStrategyNameAndTickerAndExitDateIsNotNullOrderByExitDateDescStrategyRunIdDesc(
                "REVERSAL_4_1_1", ticker))
        .thenReturn(Optional.of(closedWithoutAmount));

    BigDecimal capital = calculator.resolveEntryCapital("REVERSAL_4_1_1", ticker);
    assertEquals(new BigDecimal("100000.0000"), capital);
  }

  @Test
  void testResolveEntryCapital_CompoundsFromPriorClosedTradeFinalAmount() {
    StrategyRun priorClosed =
        StrategyRun.builder().strategyRunId(5L).finalAmount(new BigDecimal("112500.0000")).build();
    when(strategyRunRepository
            .findFirstByStrategyNameAndTickerAndExitDateIsNotNullOrderByExitDateDescStrategyRunIdDesc(
                "REVERSAL_4_1_1", ticker))
        .thenReturn(Optional.of(priorClosed));

    BigDecimal capital = calculator.resolveEntryCapital("REVERSAL_4_1_1", ticker);
    assertEquals(new BigDecimal("112500.0000"), capital);
  }

  @Test
  void testCalculateFinalAmount_LongAndShortWholeShares() {
    BigDecimal longFinal =
        calculator.calculateFinalAmount(
            new BigDecimal("100000.0000"),
            new BigDecimal("3000.00"),
            new BigDecimal("3100.00"),
            "LONG");
    assertEquals(new BigDecimal("103300.0000"), longFinal);

    BigDecimal shortFinal =
        calculator.calculateFinalAmount(
            new BigDecimal("100000.0000"),
            new BigDecimal("3000.00"),
            new BigDecimal("2900.00"),
            "SHORT");
    assertEquals(new BigDecimal("103300.0000"), shortFinal);

    BigDecimal bearLossFinal =
        calculator.calculateFinalAmount(
            new BigDecimal("100000.0000"),
            new BigDecimal("3000.00"),
            new BigDecimal("3100.00"),
            "BEAR");
    assertEquals(new BigDecimal("96700.0000"), bearLossFinal);
  }

  @Test
  void testCalculateCagrPct_AnnualizesOverElapsedDaysAndHandlesZeroFinalAmount() {
    LocalDate firstEntry = LocalDate.of(2025, 1, 1);
    LocalDate oneYearLater = LocalDate.of(2026, 1, 1);
    when(strategyRunRepository.findFirstByStrategyNameAndTickerOrderByEntryDateAscStrategyRunIdAsc(
            "REVERSAL_4_1_1", ticker))
        .thenReturn(Optional.of(StrategyRun.builder().entryDate(firstEntry).build()));

    // 1,21,000 over exactly 365 days -> 21.00% CAGR
    BigDecimal oneYearCagr =
        calculator.calculateCagrPct(
            "REVERSAL_4_1_1", ticker, oneYearLater, new BigDecimal("121000.0000"));
    assertEquals(new BigDecimal("21.00"), oneYearCagr);

    // 1,21,000 over 730 days (2 years) -> 10.00% CAGR
    BigDecimal twoYearCagr =
        calculator.calculateCagrPct(
            "REVERSAL_4_1_1", ticker, firstEntry.plusDays(730), new BigDecimal("121000.0000"));
    assertEquals(new BigDecimal("10.00"), twoYearCagr);

    // Non-positive final amount -> -100.00%
    assertEquals(
        new BigDecimal("-100.00"),
        calculator.calculateCagrPct("REVERSAL_4_1_1", ticker, oneYearLater, BigDecimal.ZERO));

    // No prior entry -> defaults to 1 day elapsed
    when(strategyRunRepository.findFirstByStrategyNameAndTickerOrderByEntryDateAscStrategyRunIdAsc(
            "INTRADAY_70P_BOUNCE", ticker))
        .thenReturn(Optional.empty());
    BigDecimal sameDayCagr =
        calculator.calculateCagrPct(
            "INTRADAY_70P_BOUNCE", ticker, firstEntry, new BigDecimal("100000.0000"));
    assertEquals(new BigDecimal("0.00"), sameDayCagr);
  }
}
