package com.alphaflow.engine.configs;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.alphaflow.engine.configs.enums.IntradayPipelineStepName;
import java.util.List;
import org.junit.jupiter.api.Test;

class PipelineConfigTest {

  @Test
  void testValidatePassesWithValidSteps() {
    PipelineSteps candleSteps = new PipelineSteps();
    candleSteps.setSteps(
        List.of(
            IntradayPipelineStepName.ANGEL_ONE_INTRADAY_DOWNLOAD,
            IntradayPipelineStepName.INTRADAY_INDICATOR_CALCULATION));

    PipelineSteps quoteSteps = new PipelineSteps();
    quoteSteps.setSteps(
        List.of(
            IntradayPipelineStepName.ANGEL_ONE_LIVE_QUOTE_DOWNLOAD,
            IntradayPipelineStepName.INTRADAY_STRATEGY_EVALUATION));

    PipelineConfig config = new PipelineConfig();
    config.setIntradayCandles(candleSteps);
    config.setLiveQuotes(quoteSteps);

    assertDoesNotThrow(config::validate);
  }

  @Test
  void testValidateThrowsWhenPipelineStepsObjectIsNull() {
    PipelineSteps quoteSteps = new PipelineSteps();
    quoteSteps.setSteps(List.of(IntradayPipelineStepName.ANGEL_ONE_LIVE_QUOTE_DOWNLOAD));

    PipelineConfig config = new PipelineConfig();
    config.setIntradayCandles(null);
    config.setLiveQuotes(quoteSteps);

    assertThrows(IllegalArgumentException.class, config::validate);
  }

  @Test
  void testValidateThrowsWhenStepsListIsNull() {
    PipelineSteps candleSteps = new PipelineSteps();
    candleSteps.setSteps(null);

    PipelineSteps quoteSteps = new PipelineSteps();
    quoteSteps.setSteps(List.of(IntradayPipelineStepName.ANGEL_ONE_LIVE_QUOTE_DOWNLOAD));

    PipelineConfig config = new PipelineConfig();
    config.setIntradayCandles(candleSteps);
    config.setLiveQuotes(quoteSteps);

    assertThrows(IllegalArgumentException.class, config::validate);
  }

  @Test
  void testValidateThrowsWhenStepsListIsEmpty() {
    PipelineSteps candleSteps = new PipelineSteps();
    candleSteps.setSteps(List.of(IntradayPipelineStepName.ANGEL_ONE_INTRADAY_DOWNLOAD));

    PipelineSteps quoteSteps = new PipelineSteps();
    quoteSteps.setSteps(List.of());

    PipelineConfig config = new PipelineConfig();
    config.setIntradayCandles(candleSteps);
    config.setLiveQuotes(quoteSteps);

    assertThrows(IllegalArgumentException.class, config::validate);
  }
}
