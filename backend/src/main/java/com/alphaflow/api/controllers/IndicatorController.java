package com.alphaflow.api.controllers;

import com.alphaflow.api.dtos.IndicatorConfigDto;
import com.alphaflow.api.dtos.IndicatorSeriesDto;
import com.alphaflow.api.services.IndicatorService;
import com.alphaflow.api.services.TickerService;
import com.alphaflow.common.enums.Timeframe;
import com.alphaflow.engine.configs.MarketConfig;
import com.alphaflow.persistence.entities.Ticker;
import java.time.LocalDate;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
@Slf4j
public class IndicatorController {

  private final IndicatorService indicatorService;
  private final TickerService tickerService;

  public IndicatorController(IndicatorService indicatorService, TickerService tickerService) {
    this.indicatorService = indicatorService;
    this.tickerService = tickerService;
  }

  @GetMapping("/indicator-definitions")
  public List<IndicatorConfigDto> getConfiguredIndicators() {
    log.info("Request to get configured indicators");
    return indicatorService.getConfiguredIndicators();
  }

  @GetMapping("/tickers/{symbol}/indicators")
  public List<IndicatorSeriesDto> getIndicatorSeries(
      @PathVariable String symbol,
      @RequestParam(defaultValue = "15M") Timeframe timeframe,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "250") int size,
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
          LocalDate endDate) {

    int finalSize = Math.clamp(size, 1, 1000);
    Ticker ticker = tickerService.getTicker(symbol);
    LocalDate resolvedEndDate = endDate != null ? endDate : LocalDate.now(MarketConfig.IST_ZONE);
    return indicatorService.getIndicatorSeries(ticker, timeframe, resolvedEndDate, page, finalSize);
  }
}
