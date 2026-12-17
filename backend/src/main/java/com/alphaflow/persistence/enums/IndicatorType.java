package com.alphaflow.persistence.enums;

import java.util.Locale;
import org.apache.commons.lang3.StringUtils;

public enum IndicatorType {
  SMA,
  SUPERTREND;

  public static IndicatorType from(String text) {
    if (StringUtils.isBlank(text)) {
      return null;
    }
    String normalized = text.trim().toUpperCase(Locale.ROOT);
    for (IndicatorType type : values()) {
      if (type.name().equals(normalized)) {
        return type;
      }
    }
    throw new IllegalArgumentException("Unknown indicator type: " + text);
  }
}
