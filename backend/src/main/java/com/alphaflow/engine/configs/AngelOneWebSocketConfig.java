package com.alphaflow.engine.configs;

import jakarta.annotation.PostConstruct;
import lombok.Data;
import org.apache.commons.lang3.StringUtils;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@ConfigurationProperties(prefix = "alphaflow.angelone.websocket")
@Data
public class AngelOneWebSocketConfig {

  private String url;
  private Long heartbeatSeconds;
  private Long staleThresholdSeconds;

  @PostConstruct
  public void validate() {
    if (StringUtils.isBlank(url) || url.contains("${")) {
      throw new IllegalStateException(
          "Missing or unexpanded configuration: alphaflow.angelone.websocket.url");
    }
    if (heartbeatSeconds == null || heartbeatSeconds <= 0) {
      throw new IllegalStateException(
          "Configuration alphaflow.angelone.websocket.heartbeat-seconds must be positive.");
    }
    if (staleThresholdSeconds == null || staleThresholdSeconds <= 0) {
      throw new IllegalStateException(
          "Configuration alphaflow.angelone.websocket.stale-threshold-seconds must be positive.");
    }
  }
}
