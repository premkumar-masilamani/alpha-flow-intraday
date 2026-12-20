package com.alphaflow.engine.indicators;

import com.alphaflow.engine.indicators.dtos.IndicatorParams;
import com.alphaflow.engine.indicators.dtos.IndicatorPriceBar;
import com.alphaflow.persistence.enums.IndicatorType;
import com.alphaflow.persistence.enums.PriceSource;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

public interface Indicator {

  IndicatorType type();

  Map<OffsetDateTime, Map<String, BigDecimal>> compute(
      List<IndicatorPriceBar> bars, IndicatorParams params, PriceSource source);

  int requiredLookback(IndicatorParams params);
}
