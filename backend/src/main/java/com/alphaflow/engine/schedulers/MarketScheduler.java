package com.alphaflow.engine.schedulers;

import com.alphaflow.engine.configs.AngelOneConfig;
import com.alphaflow.engine.configs.MarketConfig;
import com.alphaflow.engine.configs.PipelineConfig;
import com.alphaflow.engine.downloaders.angelone.AngelOneScripMasterManager;
import com.alphaflow.engine.downloaders.angelone.AngelOneWebSocketClient;
import com.alphaflow.engine.services.TradingCalendarService;
import com.alphaflow.engine.strategies.StrategyExecutionService;
import com.alphaflow.engine.utils.SchedulerUtils;
import java.time.ZonedDateTime;
import java.util.concurrent.atomic.AtomicBoolean;
import lombok.extern.slf4j.Slf4j;
import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.parameters.JobParameters;
import org.springframework.batch.core.job.parameters.JobParametersBuilder;
import org.springframework.batch.core.launch.JobOperator;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@Slf4j
public class MarketScheduler {

  private final AngelOneConfig angelOneConfig;
  private final AngelOneScripMasterManager angelOneScripMasterManager;
  private final AngelOneWebSocketClient angelOneWebSocketClient;
  private final StrategyExecutionService strategyExecutionService;
  private final JobOperator jobOperator;
  private final Job candleJob;
  private final Job liveQuoteJob;
  private final AtomicBoolean candleSyncRunning = new AtomicBoolean(false);
  private final AtomicBoolean liveQuoteRunning = new AtomicBoolean(false);

  public MarketScheduler(
      AngelOneConfig angelOneConfig,
      AngelOneScripMasterManager angelOneScripMasterManager,
      AngelOneWebSocketClient angelOneWebSocketClient,
      StrategyExecutionService strategyExecutionService,
      JobOperator jobOperator,
      @Qualifier(PipelineConfig.CANDLE_PIPELINE_JOB) Job candleJob,
      @Qualifier(PipelineConfig.LIVE_QUOTE_PIPELINE_JOB) Job liveQuoteJob) {
    this.angelOneConfig = angelOneConfig;
    this.angelOneScripMasterManager = angelOneScripMasterManager;
    this.angelOneWebSocketClient = angelOneWebSocketClient;
    this.strategyExecutionService = strategyExecutionService;
    this.jobOperator = jobOperator;
    this.candleJob = candleJob;
    this.liveQuoteJob = liveQuoteJob;
  }

  @Scheduled(cron = "0 0 9 * * *", zone = MarketConfig.TIMEZONE_KOLKATA)
  public void runScheduledScripMasterSync() {
    log.info("Starting daily 9 AM scheduler - AngelOne Scrip Master Sync");
    angelOneScripMasterManager.syncScripMaster();
  }

  @Scheduled(cron = "30 0,15,30,45 * * * *", zone = MarketConfig.TIMEZONE_KOLKATA)
  public void runScheduledCandleSync() {
    ZonedDateTime checkTime = ZonedDateTime.now(MarketConfig.IST_ZONE).minusMinutes(1);
    if (TradingCalendarService.isMarketSessionOpen(
        checkTime, angelOneConfig.getSessionStartTime(), angelOneConfig.getSessionEndTime())) {
      log.info("Starting 15-minute scheduler - candle data sync");
      syncCandles();
    } else {
      log.debug("Skipping scheduled candle sync: Indian market session is closed.");
    }
  }

  @Scheduled(cron = "0 * * * * *", zone = MarketConfig.TIMEZONE_KOLKATA)
  public void runScheduledLiveQuoteUpdate() {
    runLiveQuoteUpdate();
  }

  @Async
  @EventListener(ApplicationReadyEvent.class)
  public void runOnStartup() {
    log.info("Starting initial Angel One sync upon startup...");
    angelOneScripMasterManager.syncScripMaster();
    syncCandles();
    strategyExecutionService.runAllStrategiesOnStartup();
    runLiveQuoteUpdate();
  }

  public void syncCandles() {
    if (candleSyncRunning.compareAndSet(false, true)) {
      long start = System.currentTimeMillis();
      try {
        log.info("Launching candleJob...");
        jobOperator.start(candleJob, createUniqueJobParameters());
        log.info(
            "candleJob completed in {}.",
            SchedulerUtils.formatDuration(System.currentTimeMillis() - start));
      } catch (Exception exception) {
        log.error(
            "Error occurred during candleJob after {}",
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
        long cycleStart = System.currentTimeMillis();
        try {
          log.info("Launching liveQuoteJob...");
          jobOperator.start(liveQuoteJob, createUniqueJobParameters());
          log.info(
              "liveQuoteJob completed in {}.",
              SchedulerUtils.formatDuration(System.currentTimeMillis() - cycleStart));
        } catch (Exception exception) {
          log.error(
              "Error occurred during liveQuoteJob after {}",
              SchedulerUtils.formatDuration(System.currentTimeMillis() - cycleStart),
              exception);
        } finally {
          liveQuoteRunning.set(false);
        }
      } else {
        log.warn("Live quote update skipped: a previous run is still in progress.");
      }
    } else {
      angelOneWebSocketClient.disconnect();
      log.debug(
          "Skipping live quote update: Indian market session is closed at {}.", currentMarketTime);
    }
  }

  private JobParameters createUniqueJobParameters() {
    return new JobParametersBuilder()
        .addLong("timestamp", System.currentTimeMillis())
        .toJobParameters();
  }
}
