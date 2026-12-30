package com.alphaflow.persistence.converters;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import java.math.BigDecimal;
import java.math.RoundingMode;

@Converter
public class PaiseBigDecimalConverter implements AttributeConverter<BigDecimal, Integer> {

  private static final BigDecimal PAISE_MULTIPLIER = BigDecimal.valueOf(100);
  private static final int RUPEE_SCALE = 2;

  @Override
  public Integer convertToDatabaseColumn(BigDecimal attribute) {
    if (attribute == null) {
      return null;
    }
    return attribute.multiply(PAISE_MULTIPLIER).setScale(0, RoundingMode.HALF_UP).intValueExact();
  }

  @Override
  public BigDecimal convertToEntityAttribute(Integer dbData) {
    if (dbData == null) {
      return null;
    }
    return BigDecimal.valueOf(dbData.longValue(), RUPEE_SCALE);
  }
}
