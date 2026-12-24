package com.alphaflow.engine.strategies;

import com.alphaflow.engine.strategies.enums.StrategyTickerScope;

public interface IntradayStrategy {

  String getStrategyName();

  StrategyTickerScope getTickerScope();
}
