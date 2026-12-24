package com.alphaflow.engine.configs;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.alphaflow.engine.calculators.IntradayIndicatorCalculator;
import com.alphaflow.engine.configs.enums.IntradayPipelineStepName;
import com.alphaflow.engine.downloaders.AngelOneDownloader;
import com.alphaflow.engine.strategies.StrategyExecutionService;
import com.alphaflow.persistence.entities.LiveQuote;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.batch.core.ExitStatus;
import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.JobExecution;
import org.springframework.batch.core.job.parameters.JobParameters;
import org.springframework.batch.core.job.parameters.JobParametersBuilder;
import org.springframework.batch.core.launch.JobOperator;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.core.repository.support.ResourcelessJobRepository;
import org.springframework.batch.infrastructure.support.transaction.ResourcelessTransactionManager;

class BatchConfigurationTest {

  private BatchConfiguration batchConfiguration;
  private JobRepository jobRepository;
  private ResourcelessTransactionManager transactionManager;
  private JobOperator jobOperator;
  private PipelineConfig pipelineConfig;
  private AngelOneDownloader angelOneDownloader;
  private IntradayIndicatorCalculator intradayIndicatorCalculator;
  private StrategyExecutionService strategyExecutionService;

  @BeforeEach
  void setUp() throws Exception {
    batchConfiguration = new BatchConfiguration();
    jobRepository = batchConfiguration.jobRepository();
    transactionManager = batchConfiguration.batchTransactionManager();
    jobOperator = batchConfiguration.jobOperator(jobRepository);

    PipelineSteps candleSteps = new PipelineSteps();
    candleSteps.setSteps(
        List.of(
            IntradayPipelineStepName.ANGEL_ONE_INTRADAY_DOWNLOAD,
            IntradayPipelineStepName.INTRADAY_INDICATOR_CALCULATION));

    PipelineSteps quoteSteps = new PipelineSteps();
    quoteSteps.setSteps(
        List.of(
            IntradayPipelineStepName.ANGEL_ONE_LIVE_QUOTE_DOWNLOAD,
            IntradayPipelineStepName.INTRADAY_STRATEGY_EVALUATION));

    pipelineConfig = new PipelineConfig();
    pipelineConfig.setIntradayCandles(candleSteps);
    pipelineConfig.setLiveQuotes(quoteSteps);

    angelOneDownloader = mock(AngelOneDownloader.class);
    intradayIndicatorCalculator = mock(IntradayIndicatorCalculator.class);
    strategyExecutionService = mock(StrategyExecutionService.class);
  }

  @Test
  void testResourcelessBeansCreated() {
    assertInstanceOf(ResourcelessJobRepository.class, jobRepository);
    assertInstanceOf(ResourcelessTransactionManager.class, transactionManager);
  }

  @Test
  void testIntradayCandleJobExecutesBothStepsInOrder() throws Exception {
    when(angelOneDownloader.downloadAndPersistIntradayPrices()).thenReturn(5);
    when(intradayIndicatorCalculator.calculateForAllActiveTickers()).thenReturn(10);

    Job job =
        batchConfiguration.intradayCandleJob(
            jobRepository,
            transactionManager,
            pipelineConfig,
            angelOneDownloader,
            intradayIndicatorCalculator);

    JobExecution execution = jobOperator.start(job, uniqueJobParameters());

    assertEquals(ExitStatus.COMPLETED, execution.getExitStatus());
    verify(angelOneDownloader, times(1)).downloadAndPersistIntradayPrices();
    verify(intradayIndicatorCalculator, times(1)).calculateForAllActiveTickers();
  }

  @Test
  void testLiveQuoteJobExecutesBothStepsInOrder() throws Exception {
    when(angelOneDownloader.downloadLiveQuotes(any())).thenReturn(List.of(new LiveQuote()));

    Job job =
        batchConfiguration.liveQuoteJob(
            jobRepository,
            transactionManager,
            pipelineConfig,
            angelOneDownloader,
            strategyExecutionService);

    JobExecution execution = jobOperator.start(job, uniqueJobParameters());

    assertEquals(ExitStatus.COMPLETED, execution.getExitStatus());
    verify(angelOneDownloader, times(1)).downloadLiveQuotes(any());
    verify(strategyExecutionService, times(1)).executeLiveStrategies();
  }

  @Test
  void testLiveQuoteJobTransitionsFailSafelyWhenQuoteDownloadFails() throws Exception {
    doThrow(new RuntimeException("Angel One API timeout"))
        .when(angelOneDownloader)
        .downloadLiveQuotes(any());

    Job job =
        batchConfiguration.liveQuoteJob(
            jobRepository,
            transactionManager,
            pipelineConfig,
            angelOneDownloader,
            strategyExecutionService);

    JobExecution execution = jobOperator.start(job, uniqueJobParameters());

    assertEquals(ExitStatus.COMPLETED, execution.getExitStatus());
    verify(angelOneDownloader, times(1)).downloadLiveQuotes(any());
    verify(strategyExecutionService, times(1)).executeLiveStrategies();
  }

  @Test
  void testSingleStepJobBuildsAndExecutes() throws Exception {
    PipelineSteps singleCandleStep = new PipelineSteps();
    singleCandleStep.setSteps(List.of(IntradayPipelineStepName.ANGEL_ONE_INTRADAY_DOWNLOAD));
    pipelineConfig.setIntradayCandles(singleCandleStep);

    Job job =
        batchConfiguration.intradayCandleJob(
            jobRepository,
            transactionManager,
            pipelineConfig,
            angelOneDownloader,
            intradayIndicatorCalculator);

    JobExecution execution = jobOperator.start(job, uniqueJobParameters());

    assertEquals(ExitStatus.COMPLETED, execution.getExitStatus());
    verify(angelOneDownloader, times(1)).downloadAndPersistIntradayPrices();
    verify(intradayIndicatorCalculator, times(0)).calculateForAllActiveTickers();
  }

  private JobParameters uniqueJobParameters() {
    return new JobParametersBuilder().addLong("timestamp", System.nanoTime()).toJobParameters();
  }
}
