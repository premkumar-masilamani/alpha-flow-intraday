package com.alphaflow.engine.indicators.dtos;

import com.alphaflow.persistence.entities.Price;
import com.alphaflow.persistence.enums.PriceSource;
import java.math.BigDecimal;
import java.time.OffsetDateTime;

public record IndicatorPriceBar(
    OffsetDateTime time,
    BigDecimal open,
    BigDecimal high,
    BigDecimal low,
    BigDecimal close,
    BigDecimal volume) {

  public static IndicatorPriceBar from(Price price) {
    return new IndicatorPriceBar(
        price.getPriceTime(),
        price.getPriceOpen(),
        price.getPriceHigh(),
        price.getPriceLow(),
        price.getPriceClose(),
        BigDecimal.valueOf(price.getVolume()));
  }

  public BigDecimal valueFor(PriceSource source) {
    if (source == PriceSource.CLOSE) {
      return close;
    } else if (source == PriceSource.VOLUME) {
      return volume;
    } else {
      throw new IllegalArgumentException("Unsupported price source: " + source);
    }
  }
}
