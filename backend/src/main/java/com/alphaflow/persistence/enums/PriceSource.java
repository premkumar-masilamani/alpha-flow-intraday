package com.alphaflow.persistence.enums;

import java.util.Locale;
import org.apache.commons.lang3.StringUtils;

public enum PriceSource {
  CLOSE,
  VOLUME;

  public static PriceSource from(String text) {
    if (StringUtils.isBlank(text)) {
      return null;
    }
    String normalized = text.trim().toUpperCase(Locale.ROOT);
    for (PriceSource source : values()) {
      if (source.name().equals(normalized)) {
        return source;
      }
    }
    throw new IllegalArgumentException("Unknown price source: " + text);
  }
}
