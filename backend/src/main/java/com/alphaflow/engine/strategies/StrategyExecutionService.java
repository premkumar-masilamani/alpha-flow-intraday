package com.alphaflow.engine.strategies;

import com.alphaflow.common.enums.Timeframe;
import com.alphaflow.engine.configs.MarketConfig;
import com.alphaflow.engine.services.TradingCalendarService;
import com.alphaflow.persistence.entities.IntradayPrice;
import com.alphaflow.persistence.entities.LiveQuote;
import com.alphaflow.persistence.entities.StrategyRun;
import com.alphaflow.persistence.entities.Ticker;
import com.alphaflow.persistence.repositories.IntradayPriceRepository;
import com.alphaflow.persistence.repositories.LiveQuoteRepository;
import com.alphaflow.persistence.repositories.StrategyRunRepository;
import com.alphaflow.persistence.repositories.TickerRepository;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
public class StrategyExecutionService {

  private final TickerRepository tickerRepository;
  private final IntradayPriceRepository intradayPriceRepository;
  private final StrategyRunRepository strategyRunRepository;
  private final LiveQuoteRepository liveQuoteRepository;
  private final List<Strategy> strategies;

  @Autowired @Lazy private StrategyExecutionService self;

  public StrategyExecutionService(
      TickerRepository tickerRepository,
      IntradayPriceRepository intradayPriceRepository,
      StrategyRunRepository strategyRunRepository,
      LiveQuoteRepository liveQuoteRepository,
      List<Strategy> strategies) {
    this.tickerRepository = tickerRepository;
    this.intradayPriceRepository = intradayPriceRepository;
    this.strategyRunRepository = strategyRunRepository;
    this.liveQuoteRepository = liveQuoteRepository;
    this.strategies = strategies;
  }

  @Transactional
  public void executeLiveStrategies() {
    List<Ticker> activeTickers = tickerRepository.findByIsActiveTrue();
    if (!activeTickers.isEmpty()) {
      List<LiveQuote> liveQuotes = liveQuoteRepository.findByTickerIn(activeTickers);
      for (LiveQuote liveQuote : liveQuotes) {
        for (Strategy strategy : strategies) {
          if (strategy.getExecutionMode().isLiveEnabled()) {
            strategy.execute(liveQuote.getTicker(), liveQuote);
          } else {
            log.debug(
                "Skipping live execution for strategy {} and ticker {} (executionMode={}).",
                strategy.getStrategyName(),
                liveQuote.getTicker().getTickerSymbol(),
                strategy.getExecutionMode());
          }
        }
      }
      log.info(
          "Evaluated {} strategies across {} live quotes.", strategies.size(), liveQuotes.size());
    } else {
      log.debug("No active tickers found for live strategy evaluation.");
    }
  }

  public void runAllStrategiesOnStartup() {
    log.info("Starting startup execution of all trading strategies across active tickers...");
    StrategyExecutionService proxy = (self != null) ? self : this;
    List<Ticker> activeTickers = tickerRepository.findByIsActiveTrue();
    for (Strategy strategy : strategies) {
      for (Ticker ticker : activeTickers) {
        proxy.runStrategyForTicker(strategy, ticker);
      }
    }
    log.info("Startup strategy execution completed across all active tickers.");
  }

  @Transactional
  public void runStrategyForTicker(Strategy strategy, Ticker ticker) {
    if (strategy.getExecutionMode().isBacktestEnabled()
        && strategy.getTickerScope().supports(ticker.getTickerType())) {
      String strategyName = strategy.getStrategyName();
      Optional<StrategyRun> existingRun =
          strategyRunRepository
              .findFirstByStrategyNameAndTickerOrderByEntryDateDescStrategyRunIdDesc(
                  strategyName, ticker);

      LocalDate today = LocalDate.now(MarketConfig.IST_ZONE);

      if (existingRun.isPresent()) {
        StrategyRun latestRun = existingRun.get();
        LocalDate resumeDate =
            latestRun.getExitDate() != null ? latestRun.getExitDate() : latestRun.getEntryDate();
        log.info(
            "Resuming strategy {} for ticker {} from last trade date {}",
            strategyName,
            ticker.getTickerSymbol(),
            resumeDate);
        executeHistoricalRange(strategy, ticker, resumeDate, today);
      } else {
        Optional<IntradayPrice> oldestPrice =
            intradayPriceRepository.findFirstByTickerAndTimeframeOrderByPriceTimeAsc(
                ticker, Timeframe._15M.getValue());

        if (oldestPrice.isPresent()) {
          LocalDate oldestDate =
              oldestPrice
                  .get()
                  .getPriceTime()
                  .atZoneSameInstant(MarketConfig.IST_ZONE)
                  .toLocalDate();
          log.info(
              "New run for strategy {} and ticker {}: starting historical backfill from oldest date {}",
              strategyName,
              ticker.getTickerSymbol(),
              oldestDate);
          executeHistoricalRange(strategy, ticker, oldestDate, today);
        } else {
          log.warn(
              "No 15M candles found for ticker {}. Skipping initial backfill.",
              ticker.getTickerSymbol());
        }
      }
    } else {
      log.debug(
          "Skipping backtest for strategy {} and ticker {} (executionMode={}, scope={}, type={}).",
          strategy.getStrategyName(),
          ticker.getTickerSymbol(),
          strategy.getExecutionMode(),
          strategy.getTickerScope(),
          ticker.getTickerType());
    }
  }

  private void executeHistoricalRange(
      Strategy strategy, Ticker ticker, LocalDate startDate, LocalDate endDate) {
    LocalDate currentDate = startDate;
    int backtestedSessions = 0;

    while (!currentDate.isAfter(endDate)) {
      if (TradingCalendarService.isTradingDay(currentDate)) {
        OffsetDateTime startOfDay =
            currentDate.atStartOfDay(MarketConfig.IST_ZONE).toOffsetDateTime();
        OffsetDateTime endOfDay =
            currentDate.atTime(LocalTime.MAX).atZone(MarketConfig.IST_ZONE).toOffsetDateTime();

        List<IntradayPrice> sessionCandles =
            intradayPriceRepository.findByTickerAndTimeframeAndPriceTimeBetweenOrderByPriceTimeAsc(
                ticker, Timeframe._15M.getValue(), startOfDay, endOfDay);

        if (!sessionCandles.isEmpty()) {
          strategy.backtestSession(ticker, currentDate, sessionCandles);
          backtestedSessions++;
        } else {
          log.debug(
              "No 15M candles for ticker {} on session date {}",
              ticker.getTickerSymbol(),
              currentDate);
        }
      }
      currentDate = currentDate.plusDays(1);
    }
    log.info(
        "Completed historical backtest for strategy {} and ticker {} ({} sessions from {} to {}).",
        strategy.getStrategyName(),
        ticker.getTickerSymbol(),
        backtestedSessions,
        startDate,
        endDate);
  }
}
