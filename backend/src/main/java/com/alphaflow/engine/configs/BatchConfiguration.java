package com.alphaflow.engine.configs;

import com.alphaflow.engine.calculators.IntradayIndicatorCalculator;
import com.alphaflow.engine.configs.enums.IntradayPipelineStepName;
import com.alphaflow.engine.downloaders.AngelOneDownloader;
import com.alphaflow.engine.strategies.StrategyExecutionService;
import com.alphaflow.persistence.entities.LiveQuote;
import java.time.OffsetDateTime;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.springframework.batch.core.configuration.support.MapJobRegistry;
import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.builder.FlowBuilder;
import org.springframework.batch.core.job.builder.FlowJobBuilder;
import org.springframework.batch.core.job.builder.JobBuilder;
import org.springframework.batch.core.launch.JobOperator;
import org.springframework.batch.core.launch.support.TaskExecutorJobOperator;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.core.repository.support.ResourcelessJobRepository;
import org.springframework.batch.core.step.Step;
import org.springframework.batch.core.step.builder.StepBuilder;
import org.springframework.batch.infrastructure.repeat.RepeatStatus;
import org.springframework.batch.infrastructure.support.transaction.ResourcelessTransactionManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@Slf4j
public class BatchConfiguration {

  @Bean
  public JobRepository jobRepository() {
    return new ResourcelessJobRepository();
  }

  @Bean
  public ResourcelessTransactionManager batchTransactionManager() {
    return new ResourcelessTransactionManager();
  }

  @Bean
  public JobOperator jobOperator(JobRepository jobRepository) throws Exception {
    TaskExecutorJobOperator operator = new TaskExecutorJobOperator();
    operator.setJobRepository(jobRepository);
    operator.setJobRegistry(new MapJobRegistry());
    operator.afterPropertiesSet();
    return operator;
  }

  @Bean
  public Job intradayCandleJob(
      JobRepository jobRepository,
      ResourcelessTransactionManager batchTransactionManager,
      PipelineConfig pipelineConfig,
      AngelOneDownloader angelOneDownloader,
      IntradayIndicatorCalculator intradayIndicatorCalculator) {
    Map<IntradayPipelineStepName, Step> stepMap =
        buildStepMap(
            jobRepository,
            batchTransactionManager,
            angelOneDownloader,
            intradayIndicatorCalculator,
            null);
    return buildFailSafeJob(
        "intradayCandleJob",
        jobRepository,
        pipelineConfig.getIntradayCandles().getSteps(),
        stepMap);
  }

  @Bean
  public Job liveQuoteJob(
      JobRepository jobRepository,
      ResourcelessTransactionManager batchTransactionManager,
      PipelineConfig pipelineConfig,
      AngelOneDownloader angelOneDownloader,
      StrategyExecutionService strategyExecutionService) {
    Map<IntradayPipelineStepName, Step> stepMap =
        buildStepMap(
            jobRepository,
            batchTransactionManager,
            angelOneDownloader,
            null,
            strategyExecutionService);
    return buildFailSafeJob(
        "liveQuoteJob", jobRepository, pipelineConfig.getLiveQuotes().getSteps(), stepMap);
  }

  private Map<IntradayPipelineStepName, Step> buildStepMap(
      JobRepository jobRepository,
      ResourcelessTransactionManager batchTransactionManager,
      AngelOneDownloader angelOneDownloader,
      IntradayIndicatorCalculator intradayIndicatorCalculator,
      StrategyExecutionService strategyExecutionService) {
    return Map.of(
        IntradayPipelineStepName.ANGEL_ONE_INTRADAY_DOWNLOAD,
        buildIntradayDownloadStep(jobRepository, batchTransactionManager, angelOneDownloader),
        IntradayPipelineStepName.INTRADAY_INDICATOR_CALCULATION,
        buildIndicatorCalculationStep(
            jobRepository, batchTransactionManager, intradayIndicatorCalculator),
        IntradayPipelineStepName.ANGEL_ONE_LIVE_QUOTE_DOWNLOAD,
        buildLiveQuoteDownloadStep(jobRepository, batchTransactionManager, angelOneDownloader),
        IntradayPipelineStepName.INTRADAY_STRATEGY_EVALUATION,
        buildStrategyEvaluationStep(
            jobRepository, batchTransactionManager, strategyExecutionService));
  }

  private Step buildIntradayDownloadStep(
      JobRepository jobRepository,
      ResourcelessTransactionManager batchTransactionManager,
      AngelOneDownloader angelOneDownloader) {
    return new StepBuilder(
            IntradayPipelineStepName.ANGEL_ONE_INTRADAY_DOWNLOAD.name(), jobRepository)
        .tasklet(
            (contribution, chunkContext) -> {
              int newlyIngested = angelOneDownloader.downloadAndPersistIntradayPrices();
              log.info(
                  "Step {} completed. Newly ingested candles: {}",
                  IntradayPipelineStepName.ANGEL_ONE_INTRADAY_DOWNLOAD,
                  newlyIngested);
              return RepeatStatus.FINISHED;
            },
            batchTransactionManager)
        .build();
  }

  private Step buildIndicatorCalculationStep(
      JobRepository jobRepository,
      ResourcelessTransactionManager batchTransactionManager,
      IntradayIndicatorCalculator intradayIndicatorCalculator) {
    return new StepBuilder(
            IntradayPipelineStepName.INTRADAY_INDICATOR_CALCULATION.name(), jobRepository)
        .tasklet(
            (contribution, chunkContext) -> {
              int persisted = intradayIndicatorCalculator.calculateForAllActiveTickers();
              log.info(
                  "Step {} completed. Persisted indicator points: {}",
                  IntradayPipelineStepName.INTRADAY_INDICATOR_CALCULATION,
                  persisted);
              return RepeatStatus.FINISHED;
            },
            batchTransactionManager)
        .build();
  }

  private Step buildLiveQuoteDownloadStep(
      JobRepository jobRepository,
      ResourcelessTransactionManager batchTransactionManager,
      AngelOneDownloader angelOneDownloader) {
    return new StepBuilder(
            IntradayPipelineStepName.ANGEL_ONE_LIVE_QUOTE_DOWNLOAD.name(), jobRepository)
        .tasklet(
            (contribution, chunkContext) -> {
              OffsetDateTime marketTime =
                  ZonedDateTime.now(MarketConfig.IST_ZONE).toOffsetDateTime();
              List<LiveQuote> quotes = angelOneDownloader.downloadLiveQuotes(marketTime);
              log.info(
                  "Step {} completed. Persisted live quotes: {}",
                  IntradayPipelineStepName.ANGEL_ONE_LIVE_QUOTE_DOWNLOAD,
                  quotes.size());
              return RepeatStatus.FINISHED;
            },
            batchTransactionManager)
        .build();
  }

  private Step buildStrategyEvaluationStep(
      JobRepository jobRepository,
      ResourcelessTransactionManager batchTransactionManager,
      StrategyExecutionService strategyExecutionService) {
    return new StepBuilder(
            IntradayPipelineStepName.INTRADAY_STRATEGY_EVALUATION.name(), jobRepository)
        .tasklet(
            (contribution, chunkContext) -> {
              strategyExecutionService.executeLiveStrategies();
              return RepeatStatus.FINISHED;
            },
            batchTransactionManager)
        .build();
  }

  private Job buildFailSafeJob(
      String jobName,
      JobRepository jobRepository,
      List<IntradayPipelineStepName> stepNames,
      Map<IntradayPipelineStepName, Step> stepMap) {
    List<Step> steps = stepNames.stream().map(stepMap::get).toList();
    FlowBuilder<FlowJobBuilder> flowBuilder =
        new JobBuilder(jobName, jobRepository).flow(steps.getFirst());
    for (int i = 1; i < steps.size(); i++) {
      flowBuilder = flowBuilder.on("*").to(steps.get(i));
    }
    return flowBuilder.end().build();
  }
}
