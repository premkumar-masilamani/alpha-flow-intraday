package com.alphaflow.engine.strategies.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.alphaflow.engine.strategies.enums.TripleSuperTrendRegime;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class TripleSuperTrendStrategyStateTest {

  private static final ZoneOffset IST_OFFSET = ZoneOffset.of("+05:30");

  @Test
  void defaultConstructor_initializesNeutralRegime() {
    TripleSuperTrendStrategyState state = new TripleSuperTrendStrategyState();
    assertEquals(TripleSuperTrendRegime.NEUTRAL, state.getRegime());
    assertNull(state.getLastEvaluatedBarTime());
    assertNull(state.getLastCheckedBucketTime());
    assertNull(state.getEntryPrice());
  }

  @Test
  void builderAndGetters_storeAndReturnAllFields() {
    OffsetDateTime barTime = OffsetDateTime.of(2026, 12, 24, 10, 15, 0, 0, IST_OFFSET);
    OffsetDateTime bucketTime = OffsetDateTime.of(2026, 12, 24, 10, 30, 0, 0, IST_OFFSET);
    LocalDate entryDate = LocalDate.of(2026, 12, 24);

    TripleSuperTrendStrategyState state =
        TripleSuperTrendStrategyState.builder()
            .regime(TripleSuperTrendRegime.OPEN_SHORT)
            .lastEvaluatedBarTime(barTime)
            .lastCheckedBucketTime(bucketTime)
            .confirm1Time(barTime)
            .confirm1Close(new BigDecimal("2568.00"))
            .entryTime(barTime)
            .entryDate(entryDate)
            .entryPrice(new BigDecimal("2544.00"))
            .st1AtEntry(new BigDecimal("2586.10"))
            .st2AtEntry(new BigDecimal("2590.40"))
            .st3AtEntry(new BigDecimal("2518.25"))
            .maxFavorableExcursionPts(new BigDecimal("25.75"))
            .build();

    assertEquals(TripleSuperTrendRegime.OPEN_SHORT, state.getRegime());
    assertEquals(barTime, state.getLastEvaluatedBarTime());
    assertEquals(bucketTime, state.getLastCheckedBucketTime());
    assertEquals(barTime, state.getConfirm1Time());
    assertEquals(new BigDecimal("2568.00"), state.getConfirm1Close());
    assertEquals(barTime, state.getEntryTime());
    assertEquals(entryDate, state.getEntryDate());
    assertEquals(new BigDecimal("2544.00"), state.getEntryPrice());
    assertEquals(new BigDecimal("2586.10"), state.getSt1AtEntry());
    assertEquals(new BigDecimal("2590.40"), state.getSt2AtEntry());
    assertEquals(new BigDecimal("2518.25"), state.getSt3AtEntry());
    assertEquals(new BigDecimal("25.75"), state.getMaxFavorableExcursionPts());
  }
}
