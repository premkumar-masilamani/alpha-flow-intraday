package com.alphaflow.engine.calculators;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.alphaflow.persistence.entities.IndicatorDefinition;
import com.alphaflow.persistence.entities.IntradayIndicatorValue;
import com.alphaflow.persistence.entities.IntradayIndicatorValueId;
import com.alphaflow.persistence.enums.IndicatorType;
import com.alphaflow.persistence.enums.PriceSource;
import com.alphaflow.persistence.projections.IndicatorColumnMaxTimeProjection;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Map;
import org.junit.jupiter.api.Test;

class IndicatorColumnSlotTest {

  private static final ZoneOffset IST = ZoneOffset.ofHoursMinutes(5, 30);

  @Test
  void matchesAllConfiguredSlotsAndRejectsUnknownDefinitions() {
    assertEquals(
        IndicatorColumnSlot.SUPERTREND_CLOSE_7_3,
        IndicatorColumnSlot.match(
                def(
                    IndicatorType.SUPERTREND,
                    PriceSource.CLOSE,
                    Map.of("period", 7, "multiplier", 3)))
            .orElseThrow());
    assertEquals(
        IndicatorColumnSlot.SUPERTREND_CLOSE_14_2,
        IndicatorColumnSlot.match(
                def(
                    IndicatorType.SUPERTREND,
                    PriceSource.CLOSE,
                    Map.of("period", 14, "multiplier", 2)))
            .orElseThrow());
    assertEquals(
        IndicatorColumnSlot.SUPERTREND_CLOSE_21_1,
        IndicatorColumnSlot.match(
                def(
                    IndicatorType.SUPERTREND,
                    PriceSource.CLOSE,
                    Map.of("period", 21, "multiplier", 1)))
            .orElseThrow());
    assertEquals(
        IndicatorColumnSlot.SMA_VOLUME_20,
        IndicatorColumnSlot.match(def(IndicatorType.SMA, PriceSource.VOLUME, Map.of("period", 20)))
            .orElseThrow());

    assertTrue(
        IndicatorColumnSlot.match(def(IndicatorType.SMA, PriceSource.CLOSE, Map.of("period", 20)))
            .isEmpty());
    assertTrue(
        IndicatorColumnSlot.match(
                def(
                    IndicatorType.SUPERTREND,
                    PriceSource.CLOSE,
                    Map.of("period", 10, "multiplier", 3)))
            .isEmpty());
    assertTrue(
        IndicatorColumnSlot.match(
                def(
                    IndicatorType.SUPERTREND,
                    PriceSource.CLOSE,
                    Map.of("period", 7, "multiplier", 2)))
            .isEmpty());
  }

  @Test
  void appliesAndExtractsValuesAcrossAllSlotsAndMaxTimes() {
    OffsetDateTime t1 = OffsetDateTime.of(2026, 12, 30, 9, 15, 0, 0, IST);
    OffsetDateTime t2 = OffsetDateTime.of(2026, 12, 30, 9, 30, 0, 0, IST);
    OffsetDateTime t3 = OffsetDateTime.of(2026, 12, 30, 9, 45, 0, 0, IST);
    OffsetDateTime t4 = OffsetDateTime.of(2026, 12, 30, 10, 0, 0, 0, IST);

    assertNull(IndicatorColumnSlot.SUPERTREND_CLOSE_7_3.maxTime(null));
    IndicatorColumnMaxTimeProjection projection =
        new IndicatorColumnMaxTimeProjection(t4, t1, t2, t3, t4);
    assertEquals(t1, IndicatorColumnSlot.SUPERTREND_CLOSE_7_3.maxTime(projection));
    assertEquals(t2, IndicatorColumnSlot.SUPERTREND_CLOSE_14_2.maxTime(projection));
    assertEquals(t3, IndicatorColumnSlot.SUPERTREND_CLOSE_21_1.maxTime(projection));
    assertEquals(t4, IndicatorColumnSlot.SMA_VOLUME_20.maxTime(projection));

    IntradayIndicatorValue row =
        IntradayIndicatorValue.builder().id(new IntradayIndicatorValueId(1L, t1)).build();
    assertTrue(IndicatorColumnSlot.SUPERTREND_CLOSE_7_3.extract(row).isEmpty());
    assertTrue(IndicatorColumnSlot.SMA_VOLUME_20.extract(row).isEmpty());

    row.setSupertrendClose73Val(BigDecimal.TEN);
    assertTrue(IndicatorColumnSlot.SUPERTREND_CLOSE_7_3.extract(row).isEmpty());

    IndicatorColumnSlot.SUPERTREND_CLOSE_7_3.apply(
        row, Map.of("v", new BigDecimal("100.5"), "d", BigDecimal.ONE), "TCS", t1);
    IndicatorColumnSlot.SUPERTREND_CLOSE_14_2.apply(
        row, Map.of("v", new BigDecimal("200.5"), "d", BigDecimal.valueOf(-1)), "TCS", t1);
    IndicatorColumnSlot.SUPERTREND_CLOSE_21_1.apply(
        row, Map.of("v", new BigDecimal("300.5")), "TCS", t1);
    row.setSupertrendClose211Dir((short) 1);
    IndicatorColumnSlot.SMA_VOLUME_20.apply(row, Map.of("v", new BigDecimal("5000")), "TCS", t1);

    assertEquals(
        new BigDecimal("100.5"), IndicatorColumnSlot.SUPERTREND_CLOSE_7_3.extract(row).get("v"));
    assertEquals(
        BigDecimal.valueOf(-1), IndicatorColumnSlot.SUPERTREND_CLOSE_14_2.extract(row).get("d"));
    assertEquals(
        new BigDecimal("300.5"), IndicatorColumnSlot.SUPERTREND_CLOSE_21_1.extract(row).get("v"));
    assertEquals(new BigDecimal("5000"), IndicatorColumnSlot.SMA_VOLUME_20.extract(row).get("v"));
    assertTrue(row.isNew());
  }

  private static IndicatorDefinition def(
      IndicatorType type, PriceSource source, Map<String, Integer> params) {
    return IndicatorDefinition.builder().indicatorType(type).source(source).params(params).build();
  }
}
