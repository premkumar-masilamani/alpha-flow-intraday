package com.alphaflow.engine.strategies;

import com.alphaflow.engine.strategies.enums.StrategyExecutionMode;
import com.alphaflow.engine.strategies.enums.StrategyTickerScope;
import com.alphaflow.persistence.entities.IntradayPrice;
import com.alphaflow.persistence.entities.LiveQuote;
import com.alphaflow.persistence.entities.Ticker;
import java.time.LocalDate;
import java.util.List;

public interface Strategy {

  String getStrategyName();

  StrategyTickerScope getTickerScope();

  StrategyExecutionMode getExecutionMode();

  void execute(Ticker ticker, LiveQuote liveQuote);

  void backtestSession(Ticker ticker, LocalDate sessionDate, List<IntradayPrice> sessionCandles);
}
