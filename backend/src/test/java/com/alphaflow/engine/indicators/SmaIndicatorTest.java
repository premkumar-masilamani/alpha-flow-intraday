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

class SmaIndicatorTest {

  private static final ZoneOffset IST = ZoneOffset.ofHoursMinutes(5, 30);
  private final SmaIndicator indicator = new SmaIndicator();

  @Test
  void testMetadataAndVolumeSma20() {
    assertEquals(IndicatorType.SMA, indicator.type());
    IndicatorParams params = IndicatorParams.of(Map.of("period", 20));
    assertEquals(20, indicator.requiredLookback(params));

    List<IndicatorPriceBar> bars = new ArrayList<>();
    OffsetDateTime start = OffsetDateTime.of(2026, 12, 17, 9, 15, 0, 0, IST);
    for (int i = 1; i <= 22; i++) {
      bars.add(
          new IndicatorPriceBar(
              start.plusMinutes((i - 1) * 15L),
              BigDecimal.valueOf(100),
              BigDecimal.valueOf(105),
              BigDecimal.valueOf(95),
              BigDecimal.valueOf(100 + i),
              BigDecimal.valueOf(i * 100L)));
    }

    Map<OffsetDateTime, Map<String, BigDecimal>> result =
        indicator.compute(bars, params, PriceSource.VOLUME);

    assertEquals(3, result.size());
    // Mean of 100..2000 = 1050.0000
    assertEquals(
        new BigDecimal("1050.0000"),
        result.get(bars.get(19).time()).get(IndicatorValueKey.VALUE.getValue()));
    // Mean of 200..2100 = 1150.0000
    assertEquals(
        new BigDecimal("1150.0000"),
        result.get(bars.get(20).time()).get(IndicatorValueKey.VALUE.getValue()));
    // Mean of 300..2200 = 1250.0000
    assertEquals(
        new BigDecimal("1250.0000"),
        result.get(bars.get(21).time()).get(IndicatorValueKey.VALUE.getValue()));
  }

  @Test
  void testInsufficientBarsAndInvalidPeriod() {
    IndicatorParams params = IndicatorParams.of(Map.of("period", 20));
    assertTrue(indicator.compute(null, params, PriceSource.VOLUME).isEmpty());
    assertTrue(indicator.compute(List.of(), params, PriceSource.VOLUME).isEmpty());

    IndicatorParams badPeriod = IndicatorParams.of(Map.of("period", 0));
    assertThrows(
        IllegalArgumentException.class,
        () -> indicator.compute(List.of(), badPeriod, PriceSource.VOLUME));
  }
}
