package com.alphaflow.common.mappers;

import com.alphaflow.api.dtos.OhlcvDto;
import com.alphaflow.persistence.entities.Price;
import java.math.BigDecimal;

public class OhlcvMapper {

  public static OhlcvDto toDto(Price price) {
    if (price == null) {
      return null;
    }
    return OhlcvDto.builder()
        .priceDate(price.getPriceTime())
        .priceOpen(price.getPriceOpen())
        .priceHigh(price.getPriceHigh())
        .priceLow(price.getPriceLow())
        .priceClose(price.getPriceClose())
        .volume(BigDecimal.valueOf(price.getVolume()))
        .build();
  }
}
