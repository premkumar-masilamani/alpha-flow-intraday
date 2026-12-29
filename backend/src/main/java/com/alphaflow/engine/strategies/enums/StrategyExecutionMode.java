package com.alphaflow.engine.strategies.enums;

public enum StrategyExecutionMode {
  LIVE_ONLY(true, false),
  BACKTEST_ONLY(false, true),
  BOTH(true, true),
  NONE(false, false);

  private final boolean liveEnabled;
  private final boolean backtestEnabled;

  StrategyExecutionMode(boolean liveEnabled, boolean backtestEnabled) {
    this.liveEnabled = liveEnabled;
    this.backtestEnabled = backtestEnabled;
  }

  public boolean isLiveEnabled() {
    return liveEnabled;
  }

  public boolean isBacktestEnabled() {
    return backtestEnabled;
  }
}
