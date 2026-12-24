package com.alphaflow.engine.strategies.enums;

import com.alphaflow.persistence.enums.TickerType;
import java.util.EnumSet;
import java.util.Set;

public enum StrategyTickerScope {
  STOCKS(EnumSet.of(TickerType.STOCK)),
  INDICES(EnumSet.of(TickerType.INDEX)),
  BOTH(EnumSet.of(TickerType.STOCK, TickerType.INDEX));

  private final Set<TickerType> supportedTypes;

  StrategyTickerScope(Set<TickerType> supportedTypes) {
    this.supportedTypes = supportedTypes;
  }

  public boolean supports(TickerType tickerType) {
    return tickerType != null && supportedTypes.contains(tickerType);
  }
}
