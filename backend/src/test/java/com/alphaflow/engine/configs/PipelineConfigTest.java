package com.alphaflow.engine.configs;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.alphaflow.engine.calculators.IndicatorCalculator;
import com.alphaflow.engine.downloaders.AngelOneDownloader;
import com.alphaflow.engine.pipeline.PipelineJob;
import com.alphaflow.engine.strategies.StrategyExecutionService;
import com.alphaflow.persistence.entities.LiveQuote;
import java.util.List;
import java.util.NavigableMap;
import java.util.TreeMap;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.batch.core.ExitStatus;
import org.springframework.batch.core.configuration.support.MapJobRegistry;
import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.JobExecution;
import org.springframework.batch.core.job.parameters.JobParameters;
import org.springframework.batch.core.job.parameters.JobParametersBuilder;
import org.springframework.batch.core.launch.JobOperator;
import org.springframework.batch.core.launch.support.TaskExecutorJobOperator;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.core.repository.support.ResourcelessJobRepository;
import org.springframework.batch.core.step.Step;

class PipelineConfigTest {

  private AngelOneDownloader angelOneDownloader;
  private IndicatorCalculator indicatorCalculator;
  private StrategyExecutionService strategyExecutionService;
  private PipelineConfig pipelineConfig;
  private JobRepository jobRepository;
  private JobOperator jobOperator;

  @BeforeEach
  void setUp() throws Exception {
    angelOneDownloader = mock(AngelOneDownloader.class);
    indicatorCalculator = mock(IndicatorCalculator.class);
    strategyExecutionService = mock(StrategyExecutionService.class);
    pipelineConfig =
        new PipelineConfig(angelOneDownloader, indicatorCalculator, strategyExecutionService);
    jobRepository = new ResourcelessJobRepository();
    TaskExecutorJobOperator operator = new TaskExecutorJobOperator();
    operator.setJobRepository(jobRepository);
    operator.setJobRegistry(new MapJobRegistry());
    operator.afterPropertiesSet();
    jobOperator = operator;
  }

  @Test
  void testResourcelessJobRepositoryCreated() {
    assertInstanceOf(ResourcelessJobRepository.class, jobRepository);
  }

  @Test
  void testCandlePipelineJobExecutesInOrder() throws Exception {
    when(angelOneDownloader.downloadAndPersistPrices()).thenReturn(3);
    when(indicatorCalculator.calculateForAllActiveTickers()).thenReturn(6);

    Step step1 = pipelineConfig.angelOneDownloadStep(jobRepository);
    Step step2 = pipelineConfig.indicatorCalculationStep(jobRepository);
    Job job = pipelineConfig.candlePipelineJob(jobRepository, step1, step2);

    JobExecution execution = jobOperator.start(job, uniqueJobParameters());

    assertEquals(ExitStatus.COMPLETED, execution.getExitStatus());
    verify(angelOneDownloader, times(1)).downloadAndPersistPrices();
    verify(indicatorCalculator, times(1)).calculateForAllActiveTickers();
  }

  @Test
  void testLiveQuotePipelineJobExecutesInOrder() throws Exception {
    when(angelOneDownloader.downloadLiveQuotes(any())).thenReturn(List.of(new LiveQuote()));

    Step step1 = pipelineConfig.angelOneLiveQuoteDownloadStep(jobRepository);
    Step step2 = pipelineConfig.strategyEvaluationStep(jobRepository);
    Job job = pipelineConfig.liveQuotePipelineJob(jobRepository, step1, step2);

    JobExecution execution = jobOperator.start(job, uniqueJobParameters());

    assertEquals(ExitStatus.COMPLETED, execution.getExitStatus());
    verify(angelOneDownloader, times(1)).downloadLiveQuotes(any());
    verify(strategyExecutionService, times(1)).executeLiveStrategies();
  }

  @Test
  void testLiveQuotePipelineTransitionsFailSafelyOnDownloadFailure() throws Exception {
    doThrow(new RuntimeException("Angel One API timeout"))
        .when(angelOneDownloader)
        .downloadLiveQuotes(any());

    Step step1 = pipelineConfig.angelOneLiveQuoteDownloadStep(jobRepository);
    Step step2 = pipelineConfig.strategyEvaluationStep(jobRepository);
    Job job = pipelineConfig.liveQuotePipelineJob(jobRepository, step1, step2);

    JobExecution execution = jobOperator.start(job, uniqueJobParameters());

    assertEquals(ExitStatus.COMPLETED, execution.getExitStatus());
    verify(angelOneDownloader, times(1)).downloadLiveQuotes(any());
    verify(strategyExecutionService, times(1)).executeLiveStrategies();
  }

  @Test
  void testBuildStepSkipsWhenShouldRunReturnsFalse() throws Exception {
    PipelineJob skippedJob =
        new PipelineJob() {
          @Override
          public boolean shouldRun() {
            return false;
          }

          @Override
          public void execute() {
            throw new AssertionError("Should not execute");
          }
        };

    Step skippedStep = pipelineConfig.buildStep("SKIPPED_STEP", skippedJob, jobRepository);
    NavigableMap<Integer, Step> steps = new TreeMap<>();
    steps.put(1, skippedStep);
    Job job = pipelineConfig.buildJob("skippedJob", steps, jobRepository);

    JobExecution execution = jobOperator.start(job, uniqueJobParameters());

    assertEquals(ExitStatus.COMPLETED, execution.getExitStatus());
    verify(angelOneDownloader, never()).downloadAndPersistPrices();
  }

  @Test
  void testBuildJobThrowsWhenStepsMapIsNullOrEmpty() {
    assertThrows(
        IllegalArgumentException.class,
        () -> pipelineConfig.buildJob("nullJob", null, jobRepository));

    NavigableMap<Integer, Step> emptyMap = new TreeMap<>();
    assertThrows(
        IllegalArgumentException.class,
        () -> pipelineConfig.buildJob("emptyJob", emptyMap, jobRepository));
  }

  private JobParameters uniqueJobParameters() {
    return new JobParametersBuilder().addLong("timestamp", System.nanoTime()).toJobParameters();
  }
}
