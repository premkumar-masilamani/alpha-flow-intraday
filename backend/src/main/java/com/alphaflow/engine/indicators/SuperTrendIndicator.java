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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

@Component
@Slf4j
public class SuperTrendIndicator implements Indicator {

  private static final BigDecimal BULLISH = BigDecimal.ONE;
  private static final BigDecimal BEARISH = BigDecimal.valueOf(-1);

  @Override
  public IndicatorType type() {
    return IndicatorType.SUPERTREND;
  }

  @Override
  public int requiredLookback(IndicatorParams params) {
    return params.getInt(IndicatorParamKey.PERIOD);
  }

  @Override
  public Map<OffsetDateTime, Map<String, BigDecimal>> compute(
      List<IndicatorPriceBar> bars, IndicatorParams params, PriceSource source) {
    int period = params.getInt(IndicatorParamKey.PERIOD);
    int multiplierInt = params.getInt(IndicatorParamKey.MULTIPLIER);
    if (period <= 0 || multiplierInt <= 0) {
      log.error("Invalid SuperTrend parameters: period={}, multiplier={}", period, multiplierInt);
      throw new IllegalArgumentException(
          "SuperTrend period and multiplier must be positive: period="
              + period
              + ", multiplier="
              + multiplierInt);
    }
    if (bars == null || bars.size() < period) {
      log.debug(
          "Insufficient bars ({}) to compute SuperTrend with period={}",
          bars != null ? bars.size() : 0,
          period);
      return Map.of();
    }

    log.debug(
        "Computing SuperTrend for {} bars, period={}, multiplier={}, source={}",
        bars.size(),
        period,
        multiplierInt,
        source);

    List<BigDecimal> atrSeries = IndicatorMath.calculateWilderAtrSeries(bars, period);
    if (atrSeries.isEmpty()) {
      log.debug("Empty Wilder ATR series; skipping SuperTrend calculation.");
      return Map.of();
    }

    BigDecimal multiplier = BigDecimal.valueOf(multiplierInt);
    Map<OffsetDateTime, Map<String, BigDecimal>> points = new LinkedHashMap<>();

    BigDecimal prevFinalUpper = null;
    BigDecimal prevFinalLower = null;
    int prevTrend = 1;

    for (int i = period - 1; i < bars.size(); i++) {
      IndicatorPriceBar bar = bars.get(i);
      BigDecimal atr = atrSeries.get(i);
      BigDecimal hl2 = IndicatorMath.divide(bar.high().add(bar.low()), IndicatorMath.TWO);
      BigDecimal bandOffset = atr.multiply(multiplier);
      BigDecimal basicUpper = hl2.add(bandOffset);
      BigDecimal basicLower = hl2.subtract(bandOffset);

      BigDecimal finalUpper;
      BigDecimal finalLower;
      int trend;

      if (i == period - 1) {
        finalUpper = basicUpper;
        finalLower = basicLower;
        trend = bar.close().compareTo(hl2) >= 0 ? 1 : -1;
      } else {
        BigDecimal prevClose = bars.get(i - 1).close();
        finalUpper =
            (basicUpper.compareTo(prevFinalUpper) < 0 || prevClose.compareTo(prevFinalUpper) > 0)
                ? basicUpper
                : prevFinalUpper;
        finalLower =
            (basicLower.compareTo(prevFinalLower) > 0 || prevClose.compareTo(prevFinalLower) < 0)
                ? basicLower
                : prevFinalLower;

        if (prevTrend == 1) {
          trend = bar.close().compareTo(finalLower) < 0 ? -1 : 1;
        } else {
          trend = bar.close().compareTo(finalUpper) > 0 ? 1 : -1;
        }
      }

      BigDecimal supertrendValue = trend == 1 ? finalLower : finalUpper;
      BigDecimal directionValue = trend == 1 ? BULLISH : BEARISH;

      points.put(
          bar.time(),
          Map.of(
              IndicatorValueKey.VALUE.getValue(),
              IndicatorMath.publish(supertrendValue),
              IndicatorValueKey.DIRECTION.getValue(),
              directionValue));

      prevFinalUpper = finalUpper;
      prevFinalLower = finalLower;
      prevTrend = trend;
    }

    return points;
  }
}
