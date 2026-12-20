package com.alphaflow.persistence.enums;

import java.util.Locale;
import org.apache.commons.lang3.StringUtils;

public enum TickerType {
  STOCK,
  INDEX;

  public static TickerType from(String text) {
    if (StringUtils.isBlank(text)) {
      return null;
    }
    String normalized = text.trim().toUpperCase(Locale.ROOT);
    for (TickerType type : values()) {
      if (type.name().equals(normalized)) {
        return type;
      }
    }
    throw new IllegalArgumentException("Unknown ticker type: " + text);
  }
}
