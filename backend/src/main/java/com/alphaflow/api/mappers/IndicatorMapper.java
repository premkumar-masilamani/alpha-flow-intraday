package com.alphaflow.api.mappers;

import com.alphaflow.api.dtos.IndicatorConfigDto;
import com.alphaflow.api.dtos.IndicatorPointDto;
import com.alphaflow.api.dtos.IndicatorSeriesDto;
import com.alphaflow.common.enums.Timeframe;
import com.alphaflow.engine.calculators.IndicatorColumnSlot;
import com.alphaflow.engine.indicators.dtos.IndicatorParams;
import com.alphaflow.persistence.entities.IndicatorDefinition;
import com.alphaflow.persistence.entities.IntradayIndicatorValue;
import com.alphaflow.persistence.enums.IndicatorParamKey;
import com.alphaflow.persistence.enums.IndicatorType;
import com.alphaflow.persistence.enums.PriceSource;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public class IndicatorMapper {

  public static IndicatorConfigDto toConfigDto(
      Timeframe timeframe, IndicatorDefinition definition) {
    IndicatorParams params = IndicatorParams.of(definition.getParams());
    return IndicatorConfigDto.builder()
        .timeframe(timeframe.getValue())
        .type(definition.getType().name())
        .source(definition.getSource().name())
        .params(params.canonical())
        .label(label(definition.getType(), definition.getSource(), params))
        .build();
  }

  public static List<IndicatorSeriesDto> toSeries(
      List<IntradayIndicatorValue> rows, List<IndicatorDefinition> definitions) {
    List<IndicatorSeriesDto> seriesList = new ArrayList<>();
    for (IndicatorDefinition definition : definitions) {
      Optional<IndicatorColumnSlot> matchedSlot = IndicatorColumnSlot.match(definition);
      if (matchedSlot.isPresent()) {
        IndicatorColumnSlot slot = matchedSlot.get();
        List<IndicatorPointDto> points = new ArrayList<>();
        for (IntradayIndicatorValue row : rows) {
          Map<String, BigDecimal> values = slot.extract(row);
          if (!values.isEmpty()) {
            points.add(
                IndicatorPointDto.builder().date(row.resolvePriceTime()).values(values).build());
          }
        }
        if (!points.isEmpty()) {
          IndicatorParams params = IndicatorParams.of(definition.getParams());
          seriesList.add(
              IndicatorSeriesDto.builder()
                  .type(definition.getIndicatorType().name())
                  .source(definition.getSource().name())
                  .params(params.canonical())
                  .label(label(definition.getIndicatorType(), definition.getSource(), params))
                  .points(points)
                  .build());
        }
      }
    }
    return seriesList;
  }

  static String label(IndicatorType type, PriceSource source, IndicatorParams params) {
    if (type == IndicatorType.SUPERTREND) {
      return "SuperTrend ("
          + params.getInt(IndicatorParamKey.PERIOD)
          + ", "
          + params.getInt(IndicatorParamKey.MULTIPLIER)
          + ")";
    } else if (type == IndicatorType.SMA) {
      int period = params.getInt(IndicatorParamKey.PERIOD);
      return source == PriceSource.VOLUME ? "Vol (" + period + ")" : "SMA (" + period + ")";
    } else {
      throw new IllegalArgumentException("Unsupported indicator type: " + type);
    }
  }
}
