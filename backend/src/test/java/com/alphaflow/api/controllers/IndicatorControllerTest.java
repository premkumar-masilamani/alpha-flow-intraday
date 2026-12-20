package com.alphaflow.api.controllers;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.alphaflow.api.dtos.IndicatorConfigDto;
import com.alphaflow.api.dtos.IndicatorSeriesDto;
import com.alphaflow.api.services.IndicatorService;
import com.alphaflow.api.services.TickerService;
import com.alphaflow.common.enums.Timeframe;
import com.alphaflow.engine.configs.MarketConfig;
import com.alphaflow.persistence.entities.Ticker;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class IndicatorControllerTest {

  @Test
  void testGetConfiguredIndicatorsAndSeries() {
    IndicatorService indicatorService = mock(IndicatorService.class);
    TickerService tickerService = mock(TickerService.class);
    IndicatorController controller = new IndicatorController(indicatorService, tickerService);

    IndicatorConfigDto config =
        IndicatorConfigDto.builder()
            .timeframe("15M")
            .type("SUPERTREND")
            .source("CLOSE")
            .params("multiplier=3,period=7")
            .label("SuperTrend (7, 3)")
            .build();
    when(indicatorService.getConfiguredIndicators()).thenReturn(List.of(config));

    assertEquals(1, controller.getConfiguredIndicators().size());

    Ticker ticker = Ticker.builder().tickerId(1L).tickerSymbol("NIFTY50").build();
    when(tickerService.getTicker("NIFTY50")).thenReturn(ticker);

    LocalDate explicitDate = LocalDate.of(2026, 12, 17);
    List<IndicatorSeriesDto> expected =
        List.of(
            IndicatorSeriesDto.builder()
                .type("SUPERTREND")
                .source("CLOSE")
                .params("multiplier=3,period=7")
                .label("SuperTrend (7, 3)")
                .points(List.of())
                .build());
    when(indicatorService.getIndicatorSeries(ticker, Timeframe._15M, explicitDate, 0, 1000))
        .thenReturn(expected);

    List<IndicatorSeriesDto> result =
        controller.getIndicatorSeries("NIFTY50", Timeframe._15M, 0, 5000, explicitDate);
    assertEquals(1, result.size());

    controller.getIndicatorSeries("NIFTY50", Timeframe._15M, 1, 250, null);
    verify(indicatorService)
        .getIndicatorSeries(
            eq(ticker),
            eq(Timeframe._15M),
            eq(LocalDate.now(MarketConfig.IST_ZONE)),
            eq(1),
            eq(250));
  }
}
