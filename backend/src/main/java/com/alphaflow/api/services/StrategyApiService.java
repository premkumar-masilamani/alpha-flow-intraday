package com.alphaflow.api.services;

import com.alphaflow.api.dtos.StrategyRunDto;
import com.alphaflow.api.dtos.StrategyRunPageDto;
import com.alphaflow.api.dtos.StrategySummaryDto;
import com.alphaflow.common.exceptions.ResourceNotFoundException;
import com.alphaflow.engine.strategies.Strategy;
import com.alphaflow.engine.strategies.TradeReturnCalculator;
import com.alphaflow.persistence.entities.StrategyRun;
import com.alphaflow.persistence.entities.Ticker;
import com.alphaflow.persistence.projections.StrategySummaryProjection;
import com.alphaflow.persistence.repositories.StrategyRunRepository;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@Transactional(readOnly = true)
public class StrategyApiService {

  private static final int MAX_PAGE_SIZE = 100;

  private final List<Strategy> strategies;
  private final StrategyRunRepository strategyRunRepository;
  private final TickerService tickerService;
  private final TradeReturnCalculator tradeReturnCalculator;

  public StrategyApiService(
      List<Strategy> strategies,
      StrategyRunRepository strategyRunRepository,
      TickerService tickerService,
      TradeReturnCalculator tradeReturnCalculator) {
    this.strategies = strategies;
    this.strategyRunRepository = strategyRunRepository;
    this.tickerService = tickerService;
    this.tradeReturnCalculator = tradeReturnCalculator;
  }

  public List<StrategySummaryDto> getStrategiesForTicker(String tickerSymbol) {
    if (StringUtils.isBlank(tickerSymbol)) {
      throw new IllegalArgumentException("Ticker symbol must not be blank");
    }
    Ticker ticker = tickerService.getTicker(tickerSymbol);
    Map<String, StrategySummaryProjection> summaryByStrategy =
        strategyRunRepository.findStrategySummariesByTickerId(ticker.getTickerId()).stream()
            .collect(
                Collectors.toMap(StrategySummaryProjection::getStrategyName, Function.identity()));
    List<StrategySummaryDto> summaries = new ArrayList<>();

    for (Strategy strategy : strategies) {
      String strategyName = strategy.getStrategyName();
      StrategySummaryProjection summary = summaryByStrategy.get(strategyName);
      if (summary != null && summary.getRunCount() > 0) {
        BigDecimal latestFinalAmount = summary.getLatestFinalAmount();
        BigDecimal totalReturnPct =
            latestFinalAmount != null
                ? tradeReturnCalculator.calculateTotalReturnPct(latestFinalAmount)
                : null;
        BigDecimal cagrPct =
            (latestFinalAmount != null && summary.getLatestExitDate() != null)
                ? tradeReturnCalculator.calculateCagrPct(
                    summary.getFirstEntryDate(), summary.getLatestExitDate(), latestFinalAmount)
                : null;
        summaries.add(
            StrategySummaryDto.builder()
                .name(strategyName)
                .tickerScope(strategy.getTickerScope().name())
                .replayEligible(strategy.isReplayEligible())
                .runCount(summary.getRunCount())
                .firstEntryDate(summary.getFirstEntryDate())
                .latestEntryDate(summary.getLatestEntryDate())
                .latestExitDate(summary.getLatestExitDate())
                .latestFinalAmount(latestFinalAmount)
                .totalReturnPct(totalReturnPct)
                .cagrPct(cagrPct)
                .build());
      }
    }

    log.debug(
        "Found {} strategies with runs for ticker {}", summaries.size(), ticker.getTickerSymbol());
    return summaries;
  }

  public StrategyRunPageDto getStrategyRuns(
      String strategyName, String tickerSymbol, int page, int size) {
    validateRunQueryParams(strategyName, tickerSymbol, page, size);

    Strategy matchedStrategy =
        strategies.stream()
            .filter(strategy -> strategy.getStrategyName().equals(strategyName))
            .findFirst()
            .orElseThrow(
                () -> new ResourceNotFoundException("Strategy not found: " + strategyName));

    Ticker ticker = tickerService.getTicker(tickerSymbol);
    Page<StrategyRun> runsPage =
        strategyRunRepository.findByStrategyNameAndTickerOrderByEntryDateDescStrategyRunIdDesc(
            matchedStrategy.getStrategyName(), ticker, PageRequest.of(page, size));

    List<StrategyRunDto> runDtos =
        runsPage.getContent().stream().map(strategyRun -> toDto(strategyRun, ticker)).toList();

    log.info(
        "Fetched {} runs for strategy {} and ticker {} (page={}, size={})",
        runDtos.size(),
        matchedStrategy.getStrategyName(),
        ticker.getTickerSymbol(),
        page,
        size);

    return StrategyRunPageDto.builder()
        .content(runDtos)
        .page(runsPage.getNumber())
        .size(runsPage.getSize())
        .totalElements(runsPage.getTotalElements())
        .totalPages(runsPage.getTotalPages())
        .build();
  }

  private void validateRunQueryParams(
      String strategyName, String tickerSymbol, int page, int size) {
    if (StringUtils.isBlank(strategyName)) {
      throw new IllegalArgumentException("Strategy name must not be blank");
    }
    if (StringUtils.isBlank(tickerSymbol)) {
      throw new IllegalArgumentException("Ticker symbol must not be blank");
    }
    if (page < 0) {
      throw new IllegalArgumentException("Page index must be non-negative");
    }
    if (size < 1 || size > MAX_PAGE_SIZE) {
      throw new IllegalArgumentException("Page size must be between 1 and " + MAX_PAGE_SIZE);
    }
  }

  private StrategyRunDto toDto(StrategyRun strategyRun, Ticker ticker) {
    return StrategyRunDto.builder()
        .id(strategyRun.getStrategyRunId())
        .strategyName(strategyRun.getStrategyName())
        .tickerSymbol(ticker.getTickerSymbol())
        .entryDate(strategyRun.getEntryDate())
        .exitDate(strategyRun.getExitDate())
        .direction(strategyRun.getDirection())
        .entryPrice(strategyRun.getEntryPrice())
        .exitPrice(strategyRun.getExitPrice())
        .investedAmount(strategyRun.getInvestedAmount())
        .finalAmount(strategyRun.getFinalAmount())
        .notification(strategyRun.getNotification())
        .state(strategyRun.getState())
        .build();
  }
}
