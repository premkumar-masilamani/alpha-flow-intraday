package com.alphaflow.engine.strategies;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.alphaflow.persistence.entities.StrategyRun;
import com.alphaflow.persistence.entities.Ticker;
import com.alphaflow.persistence.repositories.StrategyRunRepository;
import java.math.BigDecimal;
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
    // Invest 1,00,000 at 3000 -> floor(100000/3000) = 33 shares.
    // LONG exit at 3100 -> profit = 33 * 100 = 3300 -> 103300.0000 (+3.30%)
    BigDecimal longFinal =
        calculator.calculateFinalAmount(
            new BigDecimal("100000.0000"),
            new BigDecimal("3000.00"),
            new BigDecimal("3100.00"),
            "LONG");
    assertEquals(new BigDecimal("103300.0000"), longFinal);
    assertEquals(new BigDecimal("3.30"), calculator.calculateReturnPctFromInitial(longFinal));

    // SHORT exit at 2900 -> profit = 33 * 100 = 3300 -> 103300.0000
    BigDecimal shortFinal =
        calculator.calculateFinalAmount(
            new BigDecimal("100000.0000"),
            new BigDecimal("3000.00"),
            new BigDecimal("2900.00"),
            "SHORT");
    assertEquals(new BigDecimal("103300.0000"), shortFinal);

    // BEAR exit at 3100 -> loss = 33 * (-100) = -3300 -> 96700.0000 (-3.30%)
    BigDecimal bearLossFinal =
        calculator.calculateFinalAmount(
            new BigDecimal("100000.0000"),
            new BigDecimal("3000.00"),
            new BigDecimal("3100.00"),
            "BEAR");
    assertEquals(new BigDecimal("96700.0000"), bearLossFinal);
    assertEquals(new BigDecimal("-3.30"), calculator.calculateReturnPctFromInitial(bearLossFinal));
  }
}
