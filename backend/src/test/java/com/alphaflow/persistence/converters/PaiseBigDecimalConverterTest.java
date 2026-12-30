package com.alphaflow.persistence.converters;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class PaiseBigDecimalConverterTest {

  private final PaiseBigDecimalConverter converter = new PaiseBigDecimalConverter();

  @Test
  void returnsNullWhenInputIsNull() {
    assertNull(converter.convertToDatabaseColumn(null));
    assertNull(converter.convertToEntityAttribute(null));
  }

  @Test
  void convertsBetweenBigDecimalRupeesAndIntegerPaise() {
    Integer paise = converter.convertToDatabaseColumn(new BigDecimal("25040.55"));
    assertEquals(2504055, paise);

    BigDecimal rupees = converter.convertToEntityAttribute(2504055);
    assertEquals(0, new BigDecimal("25040.55").compareTo(rupees));
  }

  @Test
  void roundsHalfUpWhenMoreThanTwoDecimalPlacesProvided() {
    assertEquals(2504056, converter.convertToDatabaseColumn(new BigDecimal("25040.555")));
    assertEquals(2504055, converter.convertToDatabaseColumn(new BigDecimal("25040.554")));
  }

  @Test
  void throwsArithmeticExceptionWhenPaiseOverflowsIntegerRange() {
    BigDecimal overflowPrice = new BigDecimal("21474836.48");
    assertThrows(
        ArithmeticException.class,
        () -> {
          Integer paise = converter.convertToDatabaseColumn(overflowPrice);
          assertNull(paise);
        });
  }
}
