package com.alphaflow.persistence.converters;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import java.math.BigDecimal;

@Converter
public class RealBigDecimalConverter implements AttributeConverter<BigDecimal, Float> {

  @Override
  public Float convertToDatabaseColumn(BigDecimal attribute) {
    if (attribute == null) {
      return null;
    }
    return attribute.floatValue();
  }

  @Override
  public BigDecimal convertToEntityAttribute(Float dbData) {
    if (dbData == null) {
      return null;
    }
    return BigDecimal.valueOf(dbData);
  }
}
