package com.alphaflow.engine.calculators;

import com.alphaflow.engine.indicators.dtos.IndicatorParams;
import com.alphaflow.persistence.entities.IndicatorDefinition;
import com.alphaflow.persistence.entities.IntradayIndicatorValue;
import com.alphaflow.persistence.enums.IndicatorParamKey;
import com.alphaflow.persistence.enums.IndicatorType;
import com.alphaflow.persistence.enums.IndicatorValueKey;
import com.alphaflow.persistence.enums.PriceSource;
import com.alphaflow.persistence.projections.IndicatorColumnMaxTimeProjection;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.Map;
import java.util.Optional;
import lombok.Getter;

@Getter
public enum IndicatorColumnSlot {
  SUPERTREND_CLOSE_7_3(
      "supertrend_close_7_3_val", IndicatorType.SUPERTREND, PriceSource.CLOSE, 7, 3),
  SUPERTREND_CLOSE_14_2(
      "supertrend_close_14_2_val", IndicatorType.SUPERTREND, PriceSource.CLOSE, 14, 2),
  SUPERTREND_CLOSE_21_1(
      "supertrend_close_21_1_val", IndicatorType.SUPERTREND, PriceSource.CLOSE, 21, 1),
  SMA_VOLUME_20("sma_volume_20", IndicatorType.SMA, PriceSource.VOLUME, 20, null);

  private final String columnName;
  private final IndicatorType indicatorType;
  private final PriceSource source;
  private final int period;
  private final Integer multiplier;

  IndicatorColumnSlot(
      String columnName,
      IndicatorType indicatorType,
      PriceSource source,
      int period,
      Integer multiplier) {
    this.columnName = columnName;
    this.indicatorType = indicatorType;
    this.source = source;
    this.period = period;
    this.multiplier = multiplier;
  }

  public static Optional<IndicatorColumnSlot> match(IndicatorDefinition definition) {
    IndicatorParams params = IndicatorParams.of(definition.getParams());
    for (IndicatorColumnSlot slot : values()) {
      if (slot.matches(definition.getIndicatorType(), definition.getSource(), params)) {
        return Optional.of(slot);
      }
    }
    return Optional.empty();
  }

  private boolean matches(IndicatorType type, PriceSource priceSource, IndicatorParams params) {
    if (this.indicatorType != type || this.source != priceSource) {
      return false;
    }
    if (params.getInt(IndicatorParamKey.PERIOD) != this.period) {
      return false;
    }
    if (this.multiplier == null) {
      return true;
    }
    return params.getInt(IndicatorParamKey.MULTIPLIER) == this.multiplier;
  }

  public OffsetDateTime maxTime(IndicatorColumnMaxTimeProjection maxTimes) {
    if (maxTimes == null) {
      return null;
    }
    return switch (this) {
      case SUPERTREND_CLOSE_7_3 -> maxTimes.st73MaxTime();
      case SUPERTREND_CLOSE_14_2 -> maxTimes.st142MaxTime();
      case SUPERTREND_CLOSE_21_1 -> maxTimes.st211MaxTime();
      case SMA_VOLUME_20 -> maxTimes.smaVol20MaxTime();
    };
  }

  public void apply(
      IntradayIndicatorValue row,
      Map<String, BigDecimal> values,
      String tickerSymbol,
      OffsetDateTime priceTime) {
    BigDecimal value = values.get(IndicatorValueKey.VALUE.getValue());
    IndicatorPrecisionGuard.checkPrecision(tickerSymbol, priceTime, this.columnName, value);
    BigDecimal directionValue = values.get(IndicatorValueKey.DIRECTION.getValue());
    Short direction = directionValue != null ? directionValue.shortValue() : null;

    switch (this) {
      case SUPERTREND_CLOSE_7_3 -> {
        row.setSupertrendClose73Val(value);
        row.setSupertrendClose73Dir(direction);
      }
      case SUPERTREND_CLOSE_14_2 -> {
        row.setSupertrendClose142Val(value);
        row.setSupertrendClose142Dir(direction);
      }
      case SUPERTREND_CLOSE_21_1 -> {
        row.setSupertrendClose211Val(value);
        row.setSupertrendClose211Dir(direction);
      }
      default -> row.setSmaVolume20(value);
    }
  }

  public Map<String, BigDecimal> extract(IntradayIndicatorValue row) {
    return switch (this) {
      case SUPERTREND_CLOSE_7_3 ->
          buildSuperTrendMap(row.getSupertrendClose73Val(), row.getSupertrendClose73Dir());
      case SUPERTREND_CLOSE_14_2 ->
          buildSuperTrendMap(row.getSupertrendClose142Val(), row.getSupertrendClose142Dir());
      case SUPERTREND_CLOSE_21_1 ->
          buildSuperTrendMap(row.getSupertrendClose211Val(), row.getSupertrendClose211Dir());
      case SMA_VOLUME_20 -> buildSmaMap(row.getSmaVolume20());
    };
  }

  private static Map<String, BigDecimal> buildSuperTrendMap(BigDecimal value, Short direction) {
    if (value == null || direction == null) {
      return Map.of();
    }
    return Map.of(
        IndicatorValueKey.VALUE.getValue(),
        value,
        IndicatorValueKey.DIRECTION.getValue(),
        BigDecimal.valueOf(direction));
  }

  private static Map<String, BigDecimal> buildSmaMap(BigDecimal value) {
    if (value == null) {
      return Map.of();
    }
    return Map.of(IndicatorValueKey.VALUE.getValue(), value);
  }
}
