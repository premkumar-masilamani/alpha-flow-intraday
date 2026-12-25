package com.alphaflow.persistence.entities;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Map;
import org.junit.jupiter.api.Test;

class StrategyRunTest {

  @Test
  void testStrategyRunBuilderAndGetters() {
    Ticker ticker =
        Ticker.builder()
            .tickerId(1L)
            .tickerSymbol("NIFTY50")
            .token("99926000")
            .scripSymbol("NIFTY")
            .isActive(true)
            .build();

    LocalDate entryDate = LocalDate.of(2026, 11, 20);
    LocalDate exitDate = LocalDate.of(2026, 11, 20);
    BigDecimal entryPrice = new BigDecimal("24750.0000");
    BigDecimal exitPrice = new BigDecimal("24820.0000");
    OffsetDateTime now = OffsetDateTime.now();
    Map<String, Object> state =
        Map.of(
            "breachTime", "2026-11-20T10:00:00+05:30",
            "extremePrice", "24700.0000",
            "recommendedOption", "NIFTY26NOV24800PE");

    StrategyRun run =
        StrategyRun.builder()
            .strategyRunId(100L)
            .strategyName("INTRADAY_70P_BOUNCE")
            .ticker(ticker)
            .entryDate(entryDate)
            .exitDate(exitDate)
            .direction("BEAR")
            .entryPrice(entryPrice)
            .exitPrice(exitPrice)
            .status("CLOSED")
            .notification(true)
            .state(state)
            .updatedAt(now)
            .build();

    assertEquals(100L, run.getStrategyRunId());
    assertEquals("INTRADAY_70P_BOUNCE", run.getStrategyName());
    assertEquals(ticker, run.getTicker());
    assertEquals(entryDate, run.getEntryDate());
    assertEquals(exitDate, run.getExitDate());
    assertEquals("BEAR", run.getDirection());
    assertEquals(entryPrice, run.getEntryPrice());
    assertEquals(exitPrice, run.getExitPrice());
    assertEquals("CLOSED", run.getStatus());
    assertTrue(run.getNotification());
    assertEquals(state, run.getState());
    assertEquals(now, run.getUpdatedAt());
    assertNotNull(run.toString());
  }

  @Test
  void testStrategyRunEqualsAndHashCode() {
    StrategyRun run1 = StrategyRun.builder().strategyRunId(1L).build();
    StrategyRun run2 = StrategyRun.builder().strategyRunId(1L).build();
    StrategyRun run3 = StrategyRun.builder().strategyRunId(2L).build();

    assertEquals(run1, run2);
    assertEquals(run1.hashCode(), run2.hashCode());
    assertNotEquals(run1, run3);
  }
}
