package com.alphaflow.engine.strategies;

import com.alphaflow.engine.strategies.enums.StrategyTickerScope;
import com.alphaflow.persistence.entities.IntradayPrice;
import com.alphaflow.persistence.entities.LiveQuote;
import com.alphaflow.persistence.entities.Ticker;
import java.time.LocalDate;
import java.util.List;

public interface Strategy {

  String getStrategyName();

  StrategyTickerScope getTickerScope();

  boolean isReplayEligible();

  Object execute(Ticker ticker, LiveQuote liveQuote);

  Object replaySession(Ticker ticker, LocalDate sessionDate, List<IntradayPrice> sessionCandles);
}
