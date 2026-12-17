package com.alphaflow.api.mappers;

import com.alphaflow.api.dtos.IndicatorConfigDto;
import com.alphaflow.api.dtos.IndicatorPointDto;
import com.alphaflow.api.dtos.IndicatorSeriesDto;
import com.alphaflow.common.enums.Timeframe;
import com.alphaflow.engine.indicators.dtos.IndicatorParams;
import com.alphaflow.persistence.entities.IndicatorDefinition;
import com.alphaflow.persistence.entities.IntradayIndicator;
import com.alphaflow.persistence.enums.IndicatorParamKey;
import com.alphaflow.persistence.enums.IndicatorType;
import com.alphaflow.persistence.enums.PriceSource;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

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

  public static List<IndicatorSeriesDto> toSeries(List<IntradayIndicator> rows) {
    Map<String, List<IntradayIndicator>> byCombo = new LinkedHashMap<>();
    for (IntradayIndicator row : rows) {
      byCombo.computeIfAbsent(comboKey(row), key -> new ArrayList<>()).add(row);
    }

    List<IndicatorSeriesDto> seriesList = new ArrayList<>();
    for (List<IntradayIndicator> combo : byCombo.values()) {
      IntradayIndicator first = combo.getFirst();
      IndicatorDefinition definition = first.getIndicatorDefinition();
      IndicatorParams params = IndicatorParams.of(definition.getParams());
      List<IndicatorPointDto> points = new ArrayList<>(combo.size());
      for (IntradayIndicator row : combo) {
        points.add(
            IndicatorPointDto.builder().date(row.getPriceTime()).values(row.getValues()).build());
      }
      seriesList.add(
          IndicatorSeriesDto.builder()
              .type(definition.getIndicatorType().name())
              .source(definition.getSource().name())
              .params(params.canonical())
              .label(label(definition.getIndicatorType(), definition.getSource(), params))
              .points(points)
              .build());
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

  private static String comboKey(IntradayIndicator row) {
    IndicatorDefinition definition = row.getIndicatorDefinition();
    return definition.getIndicatorType().name()
        + "|"
        + definition.getSource().name()
        + "|"
        + IndicatorParams.of(definition.getParams()).canonical();
  }
}
