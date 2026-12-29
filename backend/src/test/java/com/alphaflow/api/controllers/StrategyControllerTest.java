package com.alphaflow.api.controllers;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.alphaflow.api.dtos.StrategyRunDto;
import com.alphaflow.api.dtos.StrategyRunPageDto;
import com.alphaflow.api.dtos.StrategySummaryDto;
import com.alphaflow.api.services.StrategyApiService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class StrategyControllerTest {

  @Test
  void testGetStrategies() {
    StrategyApiService service = mock(StrategyApiService.class);
    StrategySummaryDto summary =
        StrategySummaryDto.builder()
            .name("REVERSAL_4_1_1")
            .tickerScope("BOTH")
            .executionMode("BACKTEST_ONLY")
            .backtestEligible(true)
            .runCount(14L)
            .latestEntryDate(LocalDate.of(2026, 12, 24))
            .build();

    when(service.getStrategiesForTicker("RELIANCE.NS")).thenReturn(List.of(summary));

    StrategyController controller = new StrategyController(service);
    List<StrategySummaryDto> response = controller.getStrategies("RELIANCE.NS");

    assertEquals(1, response.size());
    assertEquals("REVERSAL_4_1_1", response.getFirst().name());
  }

  @Test
  void testGetStrategyRuns() {
    StrategyApiService service = mock(StrategyApiService.class);
    StrategyRunDto runDto =
        StrategyRunDto.builder()
            .id(101L)
            .strategyName("REVERSAL_4_1_1")
            .tickerSymbol("RELIANCE.NS")
            .entryDate(LocalDate.of(2026, 12, 24))
            .direction("LONG")
            .entryPrice(new BigDecimal("1250.5000"))
            .notification(true)
            .state(Map.of("matchedDirection", "LONG"))
            .build();
    StrategyRunPageDto pageDto =
        StrategyRunPageDto.builder()
            .content(List.of(runDto))
            .page(0)
            .size(50)
            .totalElements(1L)
            .totalPages(1)
            .build();

    when(service.getStrategyRuns("REVERSAL_4_1_1", "RELIANCE.NS", 0, 50)).thenReturn(pageDto);

    StrategyController controller = new StrategyController(service);
    StrategyRunPageDto response =
        controller.getStrategyRuns("REVERSAL_4_1_1", "RELIANCE.NS", 0, 50);

    assertEquals(1, response.content().size());
    assertEquals(101L, response.content().getFirst().id());
  }
}
