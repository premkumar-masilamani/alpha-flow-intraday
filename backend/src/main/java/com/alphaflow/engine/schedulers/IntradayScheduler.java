package com.alphaflow.engine.schedulers;

import com.alphaflow.engine.configs.AngelOneConfig;
import com.alphaflow.engine.configs.MarketConfig;
import com.alphaflow.engine.downloaders.AngelOneDownloader;
import com.alphaflow.engine.downloaders.angelone.AngelOneScripMasterManager;
import com.alphaflow.engine.services.TradingCalendarService;
import com.alphaflow.engine.strategies.Intraday70PBounceStrategy;
import com.alphaflow.engine.strategies.StrategyExecutionService;
import com.alphaflow.engine.utils.SchedulerUtils;
import com.alphaflow.persistence.entities.LiveQuote;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@Slf4j
public class IntradayScheduler {

  private final AngelOneConfig angelOneConfig;
  private final AngelOneDownloader angelOneDownloader;
  private final Intraday70PBounceStrategy intraday70PBounceStrategy;
  private final AngelOneScripMasterManager angelOneScripMasterManager;
  private final StrategyExecutionService strategyExecutionService;
  private final AtomicBoolean candleSyncRunning = new AtomicBoolean(false);
  private final AtomicBoolean liveQuoteRunning = new AtomicBoolean(false);

  public IntradayScheduler(
      AngelOneConfig angelOneConfig,
      AngelOneDownloader angelOneDownloader,
      Intraday70PBounceStrategy intraday70PBounceStrategy,
      AngelOneScripMasterManager angelOneScripMasterManager,
      StrategyExecutionService strategyExecutionService) {
    this.angelOneConfig = angelOneConfig;
    this.angelOneDownloader = angelOneDownloader;
    this.intraday70PBounceStrategy = intraday70PBounceStrategy;
    this.angelOneScripMasterManager = angelOneScripMasterManager;
    this.strategyExecutionService = strategyExecutionService;
  }

  @Scheduled(cron = "0 0 9 * * MON-FRI", zone = MarketConfig.TIMEZONE_KOLKATA)
  public void runScheduledScripMasterCache() {
    log.info("Starting Mon-Fri 9 AM scheduler - AngelOne Scrip Master Cache");
    angelOneScripMasterManager.cacheScripMaster();
  }

  @Scheduled(cron = "30 0,15,30,45 9-15 * * MON-FRI", zone = MarketConfig.TIMEZONE_KOLKATA)
  public void runScheduledCandleSync() {
    log.info("Starting 15-minute scheduler - intraday candle data sync");
    syncIntradayCandles();
  }

  @Scheduled(cron = "0 * 9-15 * * MON-FRI", zone = MarketConfig.TIMEZONE_KOLKATA)
  public void runScheduledLiveQuoteUpdate() {
    log.info("Starting 1-minute scheduler - intraday live quote");
    runLiveQuoteUpdate();
  }

  @Async
  @EventListener(ApplicationReadyEvent.class)
  public void runOnStartup() {
    log.info("Starting initial Angel One intraday sync upon startup...");
    angelOneScripMasterManager.cacheScripMaster();
    syncIntradayCandles();
    strategyExecutionService.runAllStrategiesOnStartup();
    runLiveQuoteUpdate();
  }

  public void syncIntradayCandles() {
    if (candleSyncRunning.compareAndSet(false, true)) {
      long start = System.currentTimeMillis();
      try {
        log.info("Syncing Angel One 15-minute intraday candles...");
        int newlyIngestedCandles = angelOneDownloader.downloadAndPersistIntradayPrices();
        log.info(
            "Angel One 15-minute candle sync completed in {}. Newly ingested candles: {}",
            SchedulerUtils.formatDuration(System.currentTimeMillis() - start),
            newlyIngestedCandles);
      } catch (Exception exception) {
        log.error(
            "Error occurred during Angel One 15-minute candle sync after {}",
            SchedulerUtils.formatDuration(System.currentTimeMillis() - start),
            exception);
      } finally {
        candleSyncRunning.set(false);
      }
    } else {
      log.warn("Angel One 15-minute candle sync skipped: a previous run is still in progress.");
    }
  }

  public void runLiveQuoteUpdate() {
    ZonedDateTime currentMarketTime = ZonedDateTime.now(MarketConfig.IST_ZONE);
    if (TradingCalendarService.isMarketSessionOpen(
        currentMarketTime,
        angelOneConfig.getSessionStartTime(),
        angelOneConfig.getSessionEndTime())) {
      if (liveQuoteRunning.compareAndSet(false, true)) {
        log.info("Starting scheduled Angel One 1-minute live quote update...");
        long cycleStart = System.currentTimeMillis();
        try {
          log.info("Step 1/2: Fetching and persisting live quotes...");
          long start = System.currentTimeMillis();
          List<LiveQuote> liveQuotes =
              angelOneDownloader.downloadLiveQuotes(currentMarketTime.toOffsetDateTime());
          log.info(
              "Step 1/2 completed in {}. Persisted quotes: {}",
              SchedulerUtils.formatDuration(System.currentTimeMillis() - start),
              liveQuotes.size());

          log.info("Step 2/2: Evaluating intraday trading strategies...");
          start = System.currentTimeMillis();
          for (LiveQuote liveQuote : liveQuotes) {
            intraday70PBounceStrategy.execute(liveQuote.getTicker(), liveQuote);
          }
          log.info(
              "Step 2/2 completed in {}.",
              SchedulerUtils.formatDuration(System.currentTimeMillis() - start));

          log.info(
              "Scheduled 1-minute live quote update completed successfully in {}.",
              SchedulerUtils.formatDuration(System.currentTimeMillis() - cycleStart));
        } catch (Exception exception) {
          log.error(
              "Error occurred during scheduled 1-minute live quote update after {}",
              SchedulerUtils.formatDuration(System.currentTimeMillis() - cycleStart),
              exception);
        } finally {
          liveQuoteRunning.set(false);
        }
      } else {
        log.warn("Live quote update skipped: a previous run is still in progress.");
      }
    } else {
      log.debug(
          "Skipping live quote update: Indian market session is closed at {}.", currentMarketTime);
    }
  }
}
