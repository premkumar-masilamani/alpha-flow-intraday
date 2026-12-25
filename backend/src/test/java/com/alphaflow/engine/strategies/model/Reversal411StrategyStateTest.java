package com.alphaflow.engine.strategies.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;

class Reversal411StrategyStateTest {

  @Test
  void noArgsConstructorAndSetters_workAsExpected() {
    Reversal411StrategyState state = new Reversal411StrategyState();
    LocalDate date = LocalDate.of(2026, 12, 24);
    OffsetDateTime timestamp =
        OffsetDateTime.of(2026, 12, 24, 15, 20, 0, 0, ZoneOffset.of("+05:30"));

    state.setSessionDate(date);
    state.setDayOpen(new BigDecimal("100.00"));
    state.setPriorDayColors(List.of("G", "R", "R", "R", "R"));
    state.setStreakCount(4);
    state.setMatchedDirection("LONG");
    state.setMatchedPattern("4R -> 1G -> 1R");
    state.setPreviousEntryDirection("LONG");
    state.setPreviousEntryPattern("4R -> 1G -> 1R");
    state.setPositionAgeDays(2);
    state.setExitSignal("EXIT_LONG_SL");
    state.setNotificationSent(true);
    state.setNotificationTimestamp(timestamp);

    assertEquals(date, state.getSessionDate());
    assertEquals(new BigDecimal("100.00"), state.getDayOpen());
    assertEquals(5, state.getPriorDayColors().size());
    assertEquals(4, state.getStreakCount());
    assertEquals("LONG", state.getMatchedDirection());
    assertEquals("4R -> 1G -> 1R", state.getMatchedPattern());
    assertEquals("LONG", state.getPreviousEntryDirection());
    assertEquals("4R -> 1G -> 1R", state.getPreviousEntryPattern());
    assertEquals(2, state.getPositionAgeDays());
    assertEquals("EXIT_LONG_SL", state.getExitSignal());
    assertTrue(state.isNotificationSent());
    assertEquals(timestamp, state.getNotificationTimestamp());
  }

  @Test
  void customConstructorsAndBuilder_workAsExpected() {
    LocalDate date = LocalDate.of(2026, 12, 24);
    Reversal411StrategyState emptyState = new Reversal411StrategyState(date);
    assertEquals(date, emptyState.getSessionDate());
    assertNull(emptyState.getDayOpen());
    assertEquals("NONE", emptyState.getMatchedDirection());
    assertFalse(emptyState.isNotificationSent());

    Reversal411StrategyState initializedState =
        new Reversal411StrategyState(
            date, new BigDecimal("250.50"), List.of("R", "G", "G", "G", "G"));
    assertEquals(date, initializedState.getSessionDate());
    assertEquals(new BigDecimal("250.50"), initializedState.getDayOpen());
    assertEquals(5, initializedState.getPriorDayColors().size());
    assertEquals("NONE", initializedState.getMatchedDirection());
    assertFalse(initializedState.isNotificationSent());

    Reversal411StrategyState builtState =
        Reversal411StrategyState.builder()
            .sessionDate(date)
            .dayOpen(new BigDecimal("100.00"))
            .priorDayColors(List.of("G", "R"))
            .streakCount(4)
            .matchedDirection("SHORT")
            .matchedPattern("4G -> 1R -> 1G")
            .notificationSent(true)
            .build();
    assertEquals("SHORT", builtState.getMatchedDirection());
    assertTrue(builtState.isNotificationSent());
  }
}
