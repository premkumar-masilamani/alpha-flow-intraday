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
  void testCalculateTotalCharges_MatchesStatutoryAndDpBreakdown() {
    BigDecimal chargesWithDp =
        calculator.calculateTotalCharges(
            new BigDecimal("99748.00"), new BigDecimal("99748.00"), true);
    assertEquals(new BigDecimal("237.62"), chargesWithDp);

    BigDecimal chargesWithoutDp =
        calculator.calculateTotalCharges(
            new BigDecimal("99748.00"), new BigDecimal("99748.00"), false);
    assertEquals(new BigDecimal("221.69"), chargesWithoutDp);
  }

  @Test
  void testCalculateFinalAmount_LongShortAndZeroSharesWithCharges() {
    LocalDate exitDate = LocalDate.of(2026, 12, 28);
    when(strategyRunRepository.existsByTickerAndExitDateAndDirection(ticker, exitDate, "LONG"))
        .thenReturn(false);

    // LONG first sell of day: includes DP=15.93 -> charges=239.37 -> 103060.6300
    BigDecimal longFinal =
        calculator.calculateFinalAmount(
            ticker,
            exitDate,
            new BigDecimal("100000.0000"),
            new BigDecimal("3000.00"),
            new BigDecimal("3100.00"),
            "LONG");
    assertEquals(new BigDecimal("103060.6300"), longFinal);

    // LONG second sell of same ticker on same day: skips DP=15.93 -> charges=223.44 -> 103076.5600
    when(strategyRunRepository.existsByTickerAndExitDateAndDirection(ticker, exitDate, "LONG"))
        .thenReturn(true);
    BigDecimal secondLongSameDay =
        calculator.calculateFinalAmount(
            ticker,
            exitDate,
            new BigDecimal("100000.0000"),
            new BigDecimal("3000.00"),
            new BigDecimal("3100.00"),
            "LONG");
    assertEquals(new BigDecimal("103076.5600"), secondLongSameDay);

    // SHORT: no DP charge -> charges=216.10 -> 100000 + 3300 - 216.10 = 103083.9000
    BigDecimal shortFinal =
        calculator.calculateFinalAmount(
            ticker,
            exitDate,
            new BigDecimal("100000.0000"),
            new BigDecimal("3000.00"),
            new BigDecimal("2900.00"),
            "SHORT");
    assertEquals(new BigDecimal("103083.9000"), shortFinal);

    // BEAR loss: no DP charge -> charges=223.94 -> 100000 - 3300 - 223.94 = 96476.0600
    BigDecimal bearLossFinal =
        calculator.calculateFinalAmount(
            ticker,
            exitDate,
            new BigDecimal("100000.0000"),
            new BigDecimal("3000.00"),
            new BigDecimal("3100.00"),
            "BEAR");
    assertEquals(new BigDecimal("96476.0600"), bearLossFinal);

    // Zero shares (price > investedAmount) -> no trade, no charges
    BigDecimal zeroSharesFinal =
        calculator.calculateFinalAmount(
            ticker,
            exitDate,
            new BigDecimal("100.0000"),
            new BigDecimal("3000.00"),
            new BigDecimal("3100.00"),
            "LONG");
    assertEquals(new BigDecimal("100.0000"), zeroSharesFinal);
  }

  @Test
  void testCalculateCagrPct_AnnualizesOverElapsedDaysAndHandlesZeroFinalAmount() {
    LocalDate firstEntry = LocalDate.of(2025, 1, 1);
    LocalDate oneYearLater = LocalDate.of(2026, 1, 1);

    // 1,21,000 over exactly 365 days -> 21.00% total return and 21.00% CAGR
    assertEquals(
        new BigDecimal("21.00"), calculator.calculateTotalReturnPct(new BigDecimal("121000.0000")));
    BigDecimal oneYearCagr =
        calculator.calculateCagrPct(firstEntry, oneYearLater, new BigDecimal("121000.0000"));
    assertEquals(new BigDecimal("21.00"), oneYearCagr);

    // 1,21,000 over 730 days (2 years) -> 10.00% CAGR
    BigDecimal twoYearCagr =
        calculator.calculateCagrPct(
            firstEntry, firstEntry.plusDays(730), new BigDecimal("121000.0000"));
    assertEquals(new BigDecimal("10.00"), twoYearCagr);

    // Non-positive final amount -> -100.00%
    assertEquals(
        new BigDecimal("-100.00"),
        calculator.calculateCagrPct(firstEntry, oneYearLater, BigDecimal.ZERO));

    // Same day -> defaults to 1 day elapsed
    BigDecimal sameDayCagr =
        calculator.calculateCagrPct(firstEntry, firstEntry, new BigDecimal("100000.0000"));
    assertEquals(new BigDecimal("0.00"), sameDayCagr);
  }
}
