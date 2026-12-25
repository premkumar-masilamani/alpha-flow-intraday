package com.alphaflow.api.controllers;

import com.alphaflow.api.dtos.StrategyRunPageDto;
import com.alphaflow.api.dtos.StrategySummaryDto;
import com.alphaflow.api.services.StrategyApiService;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
@Slf4j
public class StrategyController {

  private final StrategyApiService strategyApiService;

  public StrategyController(StrategyApiService strategyApiService) {
    this.strategyApiService = strategyApiService;
  }

  @GetMapping("/strategies")
  public List<StrategySummaryDto> getStrategies(@RequestParam String ticker) {
    log.info("Request to get strategies with runs for ticker {}", ticker);
    return strategyApiService.getStrategiesForTicker(ticker);
  }

  @GetMapping("/strategies/{strategyName}/runs")
  public StrategyRunPageDto getStrategyRuns(
      @PathVariable String strategyName,
      @RequestParam String ticker,
      @RequestParam int page,
      @RequestParam int size) {
    log.info(
        "Request to get runs for strategy {} and ticker {} (page={}, size={})",
        strategyName,
        ticker,
        page,
        size);
    return strategyApiService.getStrategyRuns(strategyName, ticker, page, size);
  }
}
