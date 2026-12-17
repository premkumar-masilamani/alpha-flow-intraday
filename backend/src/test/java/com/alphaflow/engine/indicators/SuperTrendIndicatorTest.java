package com.alphaflow.engine.indicators;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.alphaflow.engine.indicators.dtos.IndicatorParams;
import com.alphaflow.engine.indicators.dtos.IndicatorPriceBar;
import com.alphaflow.persistence.enums.IndicatorType;
import com.alphaflow.persistence.enums.IndicatorValueKey;
import com.alphaflow.persistence.enums.PriceSource;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class SuperTrendIndicatorTest {

  private static final ZoneOffset IST = ZoneOffset.ofHoursMinutes(5, 30);
  private final SuperTrendIndicator indicator = new SuperTrendIndicator();

  @Test
  void testMetadataAndLookback() {
    assertEquals(IndicatorType.SUPERTREND, indicator.type());
    IndicatorParams params = IndicatorParams.of(Map.of("period", 7, "multiplier", 3));
    assertEquals(7, indicator.requiredLookback(params));
  }

  @Test
  void testComputeWithTrendFlipAndBandClamping() {
    List<IndicatorPriceBar> bars = new ArrayList<>();
    OffsetDateTime start = OffsetDateTime.of(2026, 12, 17, 9, 15, 0, 0, IST);

    // Uptrend bars (1..10)
    for (int i = 0; i < 10; i++) {
      BigDecimal base = BigDecimal.valueOf(100 + i * 5L);
      bars.add(
          new IndicatorPriceBar(
              start.plusMinutes(i * 15L),
              base,
              base.add(BigDecimal.valueOf(4)),
              base.subtract(BigDecimal.valueOf(2)),
              base.add(BigDecimal.valueOf(3)),
              BigDecimal.valueOf(1000)));
    }

    // Sharp selloff bars (10..15) to flip bearish
    for (int i = 10; i < 16; i++) {
      BigDecimal base = BigDecimal.valueOf(145 - (i - 9) * 12L);
      bars.add(
          new IndicatorPriceBar(
              start.plusMinutes(i * 15L),
              base.add(BigDecimal.valueOf(3)),
              base.add(BigDecimal.valueOf(4)),
              base.subtract(BigDecimal.valueOf(4)),
              base.subtract(BigDecimal.valueOf(3)),
              BigDecimal.valueOf(1200)));
    }

    // Rebound bars (16..22) to flip back bullish
    for (int i = 16; i < 23; i++) {
      BigDecimal base = BigDecimal.valueOf(75 + (i - 15) * 15L);
      bars.add(
          new IndicatorPriceBar(
              start.plusMinutes(i * 15L),
              base,
              base.add(BigDecimal.valueOf(5)),
              base.subtract(BigDecimal.valueOf(2)),
              base.add(BigDecimal.valueOf(4)),
              BigDecimal.valueOf(1500)));
    }

    IndicatorParams params73 = IndicatorParams.of(Map.of("period", 7, "multiplier", 3));
    Map<OffsetDateTime, Map<String, BigDecimal>> result =
        indicator.compute(bars, params73, PriceSource.CLOSE);

    assertEquals(bars.size() - 6, result.size());

    List<BigDecimal> directions =
        result.values().stream()
            .map(map -> map.get(IndicatorValueKey.DIRECTION.getValue()))
            .toList();
    assertTrue(directions.contains(BigDecimal.ONE));
    assertTrue(directions.contains(BigDecimal.valueOf(-1)));

    // Verify (14,2) and (21,1) also compute cleanly on the same bars
    assertEquals(
        bars.size() - 13,
        indicator
            .compute(
                bars, IndicatorParams.of(Map.of("period", 14, "multiplier", 2)), PriceSource.CLOSE)
            .size());
    assertEquals(
        bars.size() - 20,
        indicator
            .compute(
                bars, IndicatorParams.of(Map.of("period", 21, "multiplier", 1)), PriceSource.CLOSE)
            .size());
  }

  @Test
  void testInsufficientBarsAndInvalidParams() {
    IndicatorParams params = IndicatorParams.of(Map.of("period", 7, "multiplier", 3));
    assertTrue(indicator.compute(null, params, PriceSource.CLOSE).isEmpty());
    assertTrue(indicator.compute(List.of(), params, PriceSource.CLOSE).isEmpty());

    IndicatorParams badPeriod = IndicatorParams.of(Map.of("period", 0, "multiplier", 3));
    assertThrows(
        IllegalArgumentException.class,
        () -> indicator.compute(List.of(), badPeriod, PriceSource.CLOSE));

    IndicatorParams badMultiplier = IndicatorParams.of(Map.of("period", 7, "multiplier", 0));
    assertThrows(
        IllegalArgumentException.class,
        () -> indicator.compute(List.of(), badMultiplier, PriceSource.CLOSE));
  }
}
