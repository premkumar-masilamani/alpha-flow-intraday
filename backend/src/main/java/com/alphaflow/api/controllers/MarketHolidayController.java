package com.alphaflow.api.controllers;

import com.alphaflow.api.dtos.MarketHolidayDto;
import com.alphaflow.api.dtos.MarketStatusDto;
import com.alphaflow.api.dtos.SpecialTradingSessionDto;
import com.alphaflow.api.services.MarketHolidayService;
import com.alphaflow.engine.configs.MarketConfig;
import java.time.ZonedDateTime;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
@Slf4j
public class MarketHolidayController {

  private final MarketHolidayService marketHolidayService;

  public MarketHolidayController(MarketHolidayService marketHolidayService) {
    this.marketHolidayService = marketHolidayService;
  }

  @GetMapping("/markets/holidays")
  public List<MarketHolidayDto> getHolidays() {
    log.info("Request to get all market holidays");
    return marketHolidayService.getHolidays();
  }

  @GetMapping("/markets/special-sessions")
  public List<SpecialTradingSessionDto> getSpecialSessions() {
    log.info("Request to get all special trading sessions");
    return marketHolidayService.getSpecialSessions();
  }

  @GetMapping("/markets/status")
  public MarketStatusDto getMarketStatus() {
    log.info("Request to get current market status");
    return marketHolidayService.getMarketStatus(ZonedDateTime.now(MarketConfig.IST_ZONE));
  }
}
