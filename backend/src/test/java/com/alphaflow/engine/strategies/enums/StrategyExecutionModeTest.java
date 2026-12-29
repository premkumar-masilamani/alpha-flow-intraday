package com.alphaflow.engine.strategies.enums;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class StrategyExecutionModeTest {

  @Test
  void testExecutionModeCapabilities() {
    assertTrue(StrategyExecutionMode.LIVE_ONLY.isLiveEnabled());
    assertFalse(StrategyExecutionMode.LIVE_ONLY.isBacktestEnabled());

    assertFalse(StrategyExecutionMode.BACKTEST_ONLY.isLiveEnabled());
    assertTrue(StrategyExecutionMode.BACKTEST_ONLY.isBacktestEnabled());

    assertTrue(StrategyExecutionMode.BOTH.isLiveEnabled());
    assertTrue(StrategyExecutionMode.BOTH.isBacktestEnabled());

    assertFalse(StrategyExecutionMode.NONE.isLiveEnabled());
    assertFalse(StrategyExecutionMode.NONE.isBacktestEnabled());
  }
}
