package com.alphaflow.engine.strategies;

import com.alphaflow.common.enums.Timeframe;
import com.alphaflow.engine.configs.MarketConfig;
import com.alphaflow.engine.services.TradingCalendarService;
import com.alphaflow.persistence.entities.IntradayPrice;
import com.alphaflow.persistence.entities.StrategyRun;
import com.alphaflow.persistence.entities.Ticker;
import com.alphaflow.persistence.repositories.IntradayPriceRepository;
import com.alphaflow.persistence.repositories.StrategyRunRepository;
import com.alphaflow.persistence.repositories.TickerRepository;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
public class StrategyExecutionService {

  private final TickerRepository tickerRepository;
  private final IntradayPriceRepository intradayPriceRepository;
  private final StrategyRunRepository strategyRunRepository;
  private final Intraday70PBounceStrategy intraday70PBounceStrategy;

  public StrategyExecutionService(
      TickerRepository tickerRepository,
      IntradayPriceRepository intradayPriceRepository,
      StrategyRunRepository strategyRunRepository,
      Intraday70PBounceStrategy intraday70PBounceStrategy) {
    this.tickerRepository = tickerRepository;
    this.intradayPriceRepository = intradayPriceRepository;
    this.strategyRunRepository = strategyRunRepository;
    this.intraday70PBounceStrategy = intraday70PBounceStrategy;
  }

  @Transactional
  public void runAllStrategiesOnStartup() {
    log.info("Starting startup execution of all trading strategies across active tickers...");
    List<Ticker> activeTickers = tickerRepository.findByIsActiveTrue();
    for (Ticker ticker : activeTickers) {
      runStrategyForTicker(ticker);
    }
    log.info("Startup strategy execution completed across all active tickers.");
  }

  public void runStrategyForTicker(Ticker ticker) {
    String strategyName = Intraday70PBounceStrategy.STRATEGY_NAME;
    Optional<StrategyRun> existingRun =
        strategyRunRepository.findByStrategyNameAndTicker(strategyName, ticker);

    LocalDate today = LocalDate.now(MarketConfig.IST_ZONE);

    if (existingRun.isPresent()) {
      LocalDate lastRunDate = existingRun.get().getLastRunDate();
      log.info(
          "Resuming strategy {} for ticker {} from last run date {}",
          strategyName,
          ticker.getTickerSymbol(),
          lastRunDate);
      executeHistoricalRange(ticker, strategyName, lastRunDate, today);
    } else {
      Optional<IntradayPrice> oldestPrice =
          intradayPriceRepository.findFirstByTickerAndTimeframeOrderByPriceTimeAsc(
              ticker, Timeframe._15M.getValue());

      if (oldestPrice.isPresent()) {
        LocalDate oldestDate =
            oldestPrice.get().getPriceTime().atZoneSameInstant(MarketConfig.IST_ZONE).toLocalDate();
        log.info(
            "New run for strategy {} and ticker {}: starting historical backfill from oldest date {}",
            strategyName,
            ticker.getTickerSymbol(),
            oldestDate);
        executeHistoricalRange(ticker, strategyName, oldestDate, today);
      } else {
        log.warn(
            "No 15M candles found for ticker {}. Skipping initial backfill.",
            ticker.getTickerSymbol());
      }
    }
  }

  private void executeHistoricalRange(
      Ticker ticker, String strategyName, LocalDate startDate, LocalDate endDate) {
    LocalDate currentDate = startDate;
    LocalDate latestCompletedDate = startDate;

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
          intraday70PBounceStrategy.replaySession(ticker, currentDate, sessionCandles);
          latestCompletedDate = currentDate;
        } else {
          log.debug(
              "No 15M candles for ticker {} on session date {}",
              ticker.getTickerSymbol(),
              currentDate);
        }
      }
      currentDate = currentDate.plusDays(1);
    }

    updateStrategyRun(ticker, strategyName, latestCompletedDate);
  }

  private void updateStrategyRun(Ticker ticker, String strategyName, LocalDate lastRunDate) {
    StrategyRun strategyRun =
        strategyRunRepository
            .findByStrategyNameAndTicker(strategyName, ticker)
            .orElseGet(
                () ->
                    StrategyRun.builder()
                        .strategyName(strategyName)
                        .ticker(ticker)
                        .lastRunDate(lastRunDate)
                        .status("COMPLETED")
                        .updatedAt(OffsetDateTime.now())
                        .build());

    strategyRun.setLastRunDate(lastRunDate);
    strategyRun.setStatus("COMPLETED");
    strategyRun.setUpdatedAt(OffsetDateTime.now());
    strategyRunRepository.save(strategyRun);
  }
}
