package com.alphaflow.persistence.entities;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Map;
import org.junit.jupiter.api.Test;

class StrategyStateTest {

  @Test
  void testStrategyStateBuilderAndGetters() {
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

    StrategyState state =
        StrategyState.builder()
            .strategyStateId(50L)
            .strategyName("INTRADAY_70P_BOUNCE")
            .ticker(ticker)
            .sessionDate(sessionDate)
            .notificationSent(true)
            .stateData(stateData)
            .createdAt(now)
            .updatedAt(now)
            .build();

    assertEquals(50L, state.getStrategyStateId());
    assertEquals("INTRADAY_70P_BOUNCE", state.getStrategyName());
    assertEquals(ticker, state.getTicker());
    assertEquals(sessionDate, state.getSessionDate());
    assertTrue(state.getNotificationSent());
    assertEquals(stateData, state.getStateData());
    assertEquals(now, state.getCreatedAt());
    assertEquals(now, state.getUpdatedAt());
    assertNotNull(state.toString());
  }

  @Test
  void testStrategyStateEqualsAndHashCode() {
    StrategyState state1 = StrategyState.builder().strategyStateId(1L).build();
    StrategyState state2 = StrategyState.builder().strategyStateId(1L).build();
    StrategyState state3 = StrategyState.builder().strategyStateId(2L).build();

    assertEquals(state1, state2);
    assertEquals(state1.hashCode(), state2.hashCode());
    org.junit.jupiter.api.Assertions.assertNotEquals(state1, state3);
  }
}
