package com.alphaflow.engine.indicators.dtos;

import com.alphaflow.persistence.enums.IndicatorParamKey;
import java.util.Map;
import java.util.TreeMap;
import lombok.Getter;
import org.apache.commons.lang3.StringUtils;

@Getter
public final class IndicatorParams {

  private final Map<String, Integer> values;

  private IndicatorParams(Map<String, Integer> values) {
    this.values = values;
  }

  public static IndicatorParams of(Map<String, Integer> values) {
    return new IndicatorParams(new TreeMap<>(values));
  }

  public static IndicatorParams parse(String canonical) {
    Map<String, Integer> parsed = new TreeMap<>();
    if (StringUtils.isNotBlank(canonical)) {
      for (String pair : canonical.split(",")) {
        String[] keyValue = pair.split("=", 2);
        if (keyValue.length != 2) {
          throw new IllegalArgumentException(
              "Malformed param pair: '" + pair + "' in '" + canonical + "'");
        }
        parsed.put(keyValue[0].trim(), Integer.valueOf(keyValue[1].trim()));
      }
    }
    return new IndicatorParams(parsed);
  }

  public int getInt(String name) {
    Integer val = values.get(name);
    if (val == null) {
      throw new IllegalArgumentException("Missing required param '" + name + "' in " + canonical());
    }
    return val;
  }

  public int getInt(IndicatorParamKey key) {
    return getInt(key.getValue());
  }

  public String canonical() {
    StringBuilder builder = new StringBuilder();
    for (Map.Entry<String, Integer> entry : values.entrySet()) {
      if (!builder.isEmpty()) {
        builder.append(',');
      }
      builder.append(entry.getKey()).append('=').append(entry.getValue());
    }
    return builder.toString();
  }

  @Override
  public String toString() {
    return canonical();
  }
}
