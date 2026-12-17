package com.alphaflow.engine.indicators.utils;

import com.alphaflow.engine.indicators.dtos.IndicatorPriceBar;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

public final class IndicatorMath {

  public static final int INTERNAL_SCALE = 12;

  public static final int PUBLISHED_SCALE = 4;

  public static final RoundingMode ROUNDING = RoundingMode.HALF_UP;

  public static final BigDecimal TWO = BigDecimal.valueOf(2);

  public static BigDecimal publish(BigDecimal value) {
    return value.setScale(PUBLISHED_SCALE, ROUNDING);
  }

  public static BigDecimal divide(BigDecimal numerator, BigDecimal denominator) {
    return numerator.divide(denominator, INTERNAL_SCALE, ROUNDING);
  }

  public static BigDecimal calculateTrueRange(
      IndicatorPriceBar currentBar, IndicatorPriceBar previousBar) {
    BigDecimal highLowRange = currentBar.high().subtract(currentBar.low()).abs();
    if (previousBar != null) {
      BigDecimal highPrevClose = currentBar.high().subtract(previousBar.close()).abs();
      BigDecimal lowPrevClose = currentBar.low().subtract(previousBar.close()).abs();
      return highLowRange.max(highPrevClose).max(lowPrevClose);
    } else {
      return highLowRange;
    }
  }

  public static List<BigDecimal> calculateWilderAtrSeries(
      List<IndicatorPriceBar> bars, int period) {
    if (bars != null && period > 0 && bars.size() >= period) {
      List<BigDecimal> atrSeries = new ArrayList<>(bars.size());
      BigDecimal initialTrueRangeSum = BigDecimal.ZERO;
      BigDecimal periodDecimal = BigDecimal.valueOf(period);
      BigDecimal smoothingFactor = BigDecimal.valueOf(period - 1L);
      BigDecimal currentAtr = BigDecimal.ZERO;

      for (int i = 0; i < bars.size(); i++) {
        IndicatorPriceBar currentBar = bars.get(i);
        IndicatorPriceBar previousBar = (i > 0) ? bars.get(i - 1) : null;
        BigDecimal trueRange = calculateTrueRange(currentBar, previousBar);

        if (i < period - 1) {
          initialTrueRangeSum = initialTrueRangeSum.add(trueRange);
          atrSeries.add(null);
        } else if (i == period - 1) {
          initialTrueRangeSum = initialTrueRangeSum.add(trueRange);
          currentAtr = divide(initialTrueRangeSum, periodDecimal);
          atrSeries.add(currentAtr);
        } else {
          currentAtr = divide(currentAtr.multiply(smoothingFactor).add(trueRange), periodDecimal);
          atrSeries.add(currentAtr);
        }
      }
      return atrSeries;
    } else {
      return List.of();
    }
  }
}
