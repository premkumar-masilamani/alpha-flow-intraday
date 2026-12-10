package com.alphaflow.persistence.entities;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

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

    LocalDate sessionDate = LocalDate.of(2026, 11, 20);
    OffsetDateTime now = OffsetDateTime.now();
    Map<String, Object> stateData =
        Map.of(
            "bearBreachDetected", true,
            "bearLowestPrice", "24750.0000",
            "bearRecommendedOption", "NIFTY26NOV24800PE");

    StrategyRun run =
        StrategyRun.builder()
            .strategyRunId(100L)
            .strategyName("INTRADAY_70P_BOUNCE")
            .ticker(ticker)
            .sessionDate(sessionDate)
            .notificationSent(true)
            .stateData(stateData)
            .updatedAt(now)
            .build();

    assertEquals(100L, run.getStrategyRunId());
    assertEquals("INTRADAY_70P_BOUNCE", run.getStrategyName());
    assertEquals(ticker, run.getTicker());
    assertEquals(sessionDate, run.getSessionDate());
    assertTrue(run.getNotificationSent());
    assertEquals(stateData, run.getStateData());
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
