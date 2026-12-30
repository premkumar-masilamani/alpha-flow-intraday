package com.alphaflow.persistence.converters;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class RealBigDecimalConverterTest {

  private final RealBigDecimalConverter converter = new RealBigDecimalConverter();

  @Test
  void convertsNullAndNonNullValuesBetweenBigDecimalAndFloat() {
    assertNull(converter.convertToDatabaseColumn(null));
    assertNull(converter.convertToEntityAttribute(null));

    Float floatValue = converter.convertToDatabaseColumn(new BigDecimal("126.0370"));
    assertEquals(126.0370f, floatValue);

    BigDecimal entityValue = converter.convertToEntityAttribute(126.5f);
    assertEquals(0, new BigDecimal("126.5").compareTo(entityValue));
  }
}
