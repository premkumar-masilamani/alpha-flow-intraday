package com.alphaflow.persistence.enums;

import lombok.Getter;
import org.apache.commons.lang3.StringUtils;

@Getter
public enum IndicatorParamKey {
  PERIOD("period"),
  MULTIPLIER("multiplier");

  private final String value;

  IndicatorParamKey(String value) {
    this.value = value;
  }

  public static IndicatorParamKey from(String text) {
    if (StringUtils.isBlank(text)) {
      return null;
    }
    String trimmed = text.trim();
    for (IndicatorParamKey key : values()) {
      if (key.name().equalsIgnoreCase(trimmed) || key.value.equalsIgnoreCase(trimmed)) {
        return key;
      }
    }
    throw new IllegalArgumentException("Unknown indicator param key: " + text);
  }
}
