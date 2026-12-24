package com.alphaflow.engine.configs;

import jakarta.annotation.PostConstruct;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@ConfigurationProperties(prefix = "alphaflow.pipeline")
@Data
public class PipelineConfig {

  private PipelineSteps intradayCandles;
  private PipelineSteps liveQuotes;

  @PostConstruct
  public void validate() {
    validatePipelineSteps("alphaflow.pipeline.intraday-candles.steps", intradayCandles);
    validatePipelineSteps("alphaflow.pipeline.live-quotes.steps", liveQuotes);
  }

  private void validatePipelineSteps(String propertyName, PipelineSteps pipelineSteps) {
    if (pipelineSteps == null
        || pipelineSteps.getSteps() == null
        || pipelineSteps.getSteps().isEmpty()) {
      throw new IllegalArgumentException(
          "Pipeline configuration property '" + propertyName + "' must not be null or empty.");
    }
  }
}
