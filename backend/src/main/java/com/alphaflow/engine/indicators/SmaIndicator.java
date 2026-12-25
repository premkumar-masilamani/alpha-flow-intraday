package com.alphaflow.engine.indicators;

import com.alphaflow.engine.indicators.dtos.IndicatorParams;
import com.alphaflow.engine.indicators.dtos.IndicatorPriceBar;
import com.alphaflow.engine.indicators.utils.IndicatorMath;
import com.alphaflow.persistence.enums.IndicatorParamKey;
import com.alphaflow.persistence.enums.IndicatorType;
import com.alphaflow.persistence.enums.IndicatorValueKey;
import com.alphaflow.persistence.enums.PriceSource;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

@Component
@Slf4j
public class SmaIndicator implements Indicator {

  @Override
  public IndicatorType type() {
    return IndicatorType.SMA;
  }

  @Override
  public int requiredLookback(IndicatorParams params) {
    return params.getInt(IndicatorParamKey.PERIOD);
  }

  @Override
  public Map<OffsetDateTime, Map<String, BigDecimal>> compute(
      List<IndicatorPriceBar> bars, IndicatorParams params, PriceSource source) {
    int period = params.getInt(IndicatorParamKey.PERIOD);
    if (period < 1) {
      log.error("Invalid SMA period: {}", period);
      throw new IllegalArgumentException("SMA period must be >= 1. Provided: " + period);
    }
    if (bars == null || bars.size() < period) {
      log.debug(
          "Insufficient bars ({}) to compute SMA with period={}",
          bars != null ? bars.size() : 0,
          period);
      return Map.of();
    }

    log.debug(
        "Computing SMA indicator for {} bars, period={}, source={}", bars.size(), period, source);

    Map<OffsetDateTime, Map<String, BigDecimal>> values = new LinkedHashMap<>();
    Deque<BigDecimal> window = new ArrayDeque<>(period);
    BigDecimal sum = BigDecimal.ZERO;

    for (IndicatorPriceBar bar : bars) {
      BigDecimal value = bar.valueFor(source);
      window.addLast(value);
      sum = sum.add(value);

      if (window.size() > period) {
        sum = sum.subtract(window.removeFirst());
      }

      if (window.size() == period) {
        BigDecimal sma = IndicatorMath.divide(sum, BigDecimal.valueOf(period));
        values.put(
            bar.time(), Map.of(IndicatorValueKey.VALUE.getValue(), IndicatorMath.publish(sma)));
      }
    }

    return values;
  }
}
