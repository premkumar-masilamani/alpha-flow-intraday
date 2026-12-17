package com.alphaflow.persistence.enums;

import lombok.Getter;
import org.apache.commons.lang3.StringUtils;

@Getter
public enum IndicatorValueKey {
  VALUE("value"),
  DIRECTION("direction");

  private final String value;

  IndicatorValueKey(String value) {
    this.value = value;
  }

  public static IndicatorValueKey from(String text) {
    if (StringUtils.isBlank(text)) {
      return null;
    }
    String trimmed = text.trim();
    for (IndicatorValueKey key : values()) {
      if (key.name().equalsIgnoreCase(trimmed) || key.value.equalsIgnoreCase(trimmed)) {
        return key;
      }
    }
    throw new IllegalArgumentException("Unknown indicator value key: " + text);
  }
}
