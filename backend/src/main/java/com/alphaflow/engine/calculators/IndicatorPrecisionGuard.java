package com.alphaflow.engine.calculators;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import lombok.extern.slf4j.Slf4j;

@Slf4j
public class IndicatorPrecisionGuard {

  static final BigDecimal TRUNCATION_TOLERANCE = new BigDecimal("0.01");

  public static void checkPrecision(
      String tickerSymbol, OffsetDateTime priceTime, String columnName, BigDecimal originalValue) {
    if (originalValue != null) {
      float floatValue = originalValue.floatValue();
      if (Float.isFinite(floatValue)) {
        BigDecimal convertedValue = BigDecimal.valueOf(floatValue);
        BigDecimal difference = originalValue.subtract(convertedValue).abs();
        if (difference.compareTo(TRUNCATION_TOLERANCE) > 0) {
          log.warn(
              "Indicator precision truncation: ticker={}, time={}, column={}, original={}, float={}, diff={}",
              tickerSymbol,
              priceTime,
              columnName,
              originalValue,
              floatValue,
              difference);
        }
      } else {
        log.warn(
            "Non-finite REAL conversion: ticker={}, time={}, column={}, original={}",
            tickerSymbol,
            priceTime,
            columnName,
            originalValue);
      }
    }
  }
}
