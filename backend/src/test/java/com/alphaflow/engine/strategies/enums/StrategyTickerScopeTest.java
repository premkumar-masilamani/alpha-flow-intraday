package com.alphaflow.engine.strategies.enums;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.alphaflow.persistence.enums.TickerType;
import org.junit.jupiter.api.Test;

class StrategyTickerScopeTest {

  @Test
  void testSupportsByScope() {
    assertTrue(StrategyTickerScope.STOCKS.supports(TickerType.STOCK));
    assertFalse(StrategyTickerScope.STOCKS.supports(TickerType.INDEX));
    assertFalse(StrategyTickerScope.STOCKS.supports(null));

    assertFalse(StrategyTickerScope.INDICES.supports(TickerType.STOCK));
    assertTrue(StrategyTickerScope.INDICES.supports(TickerType.INDEX));
    assertFalse(StrategyTickerScope.INDICES.supports(null));

    assertTrue(StrategyTickerScope.BOTH.supports(TickerType.STOCK));
    assertTrue(StrategyTickerScope.BOTH.supports(TickerType.INDEX));
    assertFalse(StrategyTickerScope.BOTH.supports(null));
  }
}
