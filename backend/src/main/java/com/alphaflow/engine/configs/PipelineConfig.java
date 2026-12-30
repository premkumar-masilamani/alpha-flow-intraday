package com.alphaflow.engine.configs;

import com.alphaflow.engine.calculators.IndicatorCalculator;
import com.alphaflow.engine.downloaders.AngelOneDownloader;
import com.alphaflow.engine.pipeline.PipelineJob;
import com.alphaflow.engine.strategies.StrategyExecutionService;
import com.alphaflow.engine.utils.SchedulerUtils;
import java.time.ZonedDateTime;
import java.util.NavigableMap;
import java.util.TreeMap;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.builder.FlowBuilder;
import org.springframework.batch.core.job.builder.FlowJobBuilder;
import org.springframework.batch.core.job.builder.JobBuilder;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.core.step.Step;
import org.springframework.batch.core.step.builder.StepBuilder;
import org.springframework.batch.infrastructure.repeat.RepeatStatus;
import org.springframework.batch.infrastructure.support.transaction.ResourcelessTransactionManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Configures and assembles in-memory Spring Batch pipeline jobs and steps for candle, indicator,
 * live quote, and strategy evaluation flows.
 */
@Configuration
@Slf4j
@Getter
public class PipelineConfig {

  public static final String CANDLE_PIPELINE_JOB = "candlePipelineJob";
  public static final String LIVE_QUOTE_PIPELINE_JOB = "liveQuotePipelineJob";

  public static final String STEP_ANGEL_ONE_DOWNLOAD = "ANGEL_ONE_DOWNLOAD";
  public static final String STEP_INDICATOR_CALCULATION = "INDICATOR_CALCULATION";
  public static final String STEP_ANGEL_ONE_LIVE_QUOTE_DOWNLOAD = "ANGEL_ONE_LIVE_QUOTE_DOWNLOAD";
  public static final String STEP_STRATEGY_EVALUATION = "STRATEGY_EVALUATION";

  private final AngelOneDownloader angelOneDownloader;
  private final IndicatorCalculator indicatorCalculator;
  private final StrategyExecutionService strategyExecutionService;
  private final ResourcelessTransactionManager batchTransactionManager =
      new ResourcelessTransactionManager();

  public PipelineConfig(
      AngelOneDownloader angelOneDownloader,
      IndicatorCalculator indicatorCalculator,
      StrategyExecutionService strategyExecutionService) {
    this.angelOneDownloader = angelOneDownloader;
    this.indicatorCalculator = indicatorCalculator;
    this.strategyExecutionService = strategyExecutionService;
  }

  @Bean
  public Step angelOneDownloadStep(JobRepository jobRepository) {
    return buildStep(
        STEP_ANGEL_ONE_DOWNLOAD, angelOneDownloader::downloadAndPersistPrices, jobRepository);
  }

  @Bean
  public Step indicatorCalculationStep(JobRepository jobRepository) {
    return buildStep(
        STEP_INDICATOR_CALCULATION,
        indicatorCalculator::calculateForAllActiveTickers,
        jobRepository);
  }

  @Bean
  public Step angelOneLiveQuoteDownloadStep(JobRepository jobRepository) {
    return buildStep(
        STEP_ANGEL_ONE_LIVE_QUOTE_DOWNLOAD,
        () ->
            angelOneDownloader.downloadLiveQuotes(
                ZonedDateTime.now(MarketConfig.IST_ZONE).toOffsetDateTime()),
        jobRepository);
  }

  @Bean
  public Step strategyEvaluationStep(JobRepository jobRepository) {
    return buildStep(
        STEP_STRATEGY_EVALUATION, strategyExecutionService::executeLiveStrategies, jobRepository);
  }

  @Bean(name = CANDLE_PIPELINE_JOB)
  public Job candlePipelineJob(
      JobRepository jobRepository, Step angelOneDownloadStep, Step indicatorCalculationStep) {
    NavigableMap<Integer, Step> steps = new TreeMap<>();
    steps.put(1, angelOneDownloadStep);
    steps.put(2, indicatorCalculationStep);
    return buildJob(CANDLE_PIPELINE_JOB, steps, jobRepository);
  }

  @Bean(name = LIVE_QUOTE_PIPELINE_JOB)
  public Job liveQuotePipelineJob(
      JobRepository jobRepository,
      Step angelOneLiveQuoteDownloadStep,
      Step strategyEvaluationStep) {
    NavigableMap<Integer, Step> steps = new TreeMap<>();
    steps.put(1, angelOneLiveQuoteDownloadStep);
    steps.put(2, strategyEvaluationStep);
    return buildJob(LIVE_QUOTE_PIPELINE_JOB, steps, jobRepository);
  }

  /**
   * Chains a NavigableMap of steps ordered explicitly by their sequence key with fail-safe
   * .on("*").to(...) transitions.
   */
  public Job buildJob(
      String jobName, NavigableMap<Integer, Step> stepsByOrder, JobRepository jobRepository) {
    if (stepsByOrder != null && !stepsByOrder.isEmpty()) {
      Step firstStep = stepsByOrder.pollFirstEntry().getValue();
      FlowBuilder<FlowJobBuilder> flowBuilder =
          new JobBuilder(jobName, jobRepository).flow(firstStep);
      for (Step step : stepsByOrder.values()) {
        flowBuilder = flowBuilder.on("*").to(step);
      }
      return flowBuilder.end().build();
    } else {
      throw new IllegalArgumentException("Pipeline steps map must not be null or empty");
    }
  }

  /**
   * Builds an in-memory tasklet step that checks if the pipeline job should run before executing.
   */
  public Step buildStep(String stepName, PipelineJob job, JobRepository jobRepository) {
    return new StepBuilder(stepName, jobRepository)
        .tasklet(
            (contribution, chunkContext) -> {
              long startTime = System.currentTimeMillis();
              log.info("Checking if pipeline step {} should run...", stepName);
              if (job.shouldRun()) {
                log.info("Starting pipeline step {}...", stepName);
                try {
                  job.execute();
                  log.info(
                      "Pipeline step {} COMPLETED in {}.",
                      stepName,
                      SchedulerUtils.formatDuration(System.currentTimeMillis() - startTime));
                } catch (Exception exception) {
                  log.error(
                      "Pipeline step {} FAILED after {}.",
                      stepName,
                      SchedulerUtils.formatDuration(System.currentTimeMillis() - startTime),
                      exception);
                  throw exception;
                }
              } else {
                log.info("Pipeline step {} skipped.", stepName);
              }
              return RepeatStatus.FINISHED;
            },
            batchTransactionManager)
        .build();
  }
}
