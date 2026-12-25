package com.alphaflow.api.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.alphaflow.api.dtos.StrategyRunPageDto;
import com.alphaflow.api.dtos.StrategySummaryDto;
import com.alphaflow.common.exceptions.ResourceNotFoundException;
import com.alphaflow.engine.strategies.Strategy;
import com.alphaflow.engine.strategies.enums.StrategyTickerScope;
import com.alphaflow.persistence.entities.StrategyRun;
import com.alphaflow.persistence.entities.Ticker;
import com.alphaflow.persistence.enums.TickerType;
import com.alphaflow.persistence.repositories.StrategyRunRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

class StrategyApiServiceTest {

  private StrategyRunRepository strategyRunRepository;
  private TickerService tickerService;
  private Strategy reversalStrategy;
  private Strategy bounceStrategy;
  private Ticker relianceTicker;
  private StrategyApiService service;

  @BeforeEach
  void setUp() {
    strategyRunRepository = mock(StrategyRunRepository.class);
    tickerService = mock(TickerService.class);
    reversalStrategy = mock(Strategy.class);
    bounceStrategy = mock(Strategy.class);

    when(reversalStrategy.getStrategyName()).thenReturn("REVERSAL_4_1_1");
    when(reversalStrategy.getTickerScope()).thenReturn(StrategyTickerScope.BOTH);
    when(reversalStrategy.isReplayEligible()).thenReturn(true);

    when(bounceStrategy.getStrategyName()).thenReturn("INTRADAY_70P_BOUNCE");
    when(bounceStrategy.getTickerScope()).thenReturn(StrategyTickerScope.INDICES);
    when(bounceStrategy.isReplayEligible()).thenReturn(false);

    relianceTicker =
        Ticker.builder()
            .tickerId(10L)
            .tickerSymbol("RELIANCE.NS")
            .tickerName("Reliance Industries")
            .tickerType(TickerType.STOCK)
            .isActive(true)
            .build();

    when(tickerService.getTicker("RELIANCE.NS")).thenReturn(relianceTicker);

    service =
        new StrategyApiService(
            List.of(reversalStrategy, bounceStrategy), strategyRunRepository, tickerService);
  }

  @Test
  void testGetStrategiesForTickerSkipsZeroRunStrategies() {
    LocalDate latestDate = LocalDate.of(2026, 12, 24);
    StrategyRun latestRun =
        StrategyRun.builder()
            .strategyRunId(1L)
            .strategyName("REVERSAL_4_1_1")
            .ticker(relianceTicker)
            .entryDate(latestDate)
            .direction("LONG")
            .entryPrice(new BigDecimal("1200.0000"))
            .status("OPEN")
            .build();

    when(strategyRunRepository.countByStrategyNameAndTicker("REVERSAL_4_1_1", relianceTicker))
        .thenReturn(14L);
    when(strategyRunRepository
            .findFirstByStrategyNameAndTickerOrderByEntryDateDescStrategyRunIdDesc(
                "REVERSAL_4_1_1", relianceTicker))
        .thenReturn(Optional.of(latestRun));
    when(strategyRunRepository.countByStrategyNameAndTicker("INTRADAY_70P_BOUNCE", relianceTicker))
        .thenReturn(0L);

    List<StrategySummaryDto> result = service.getStrategiesForTicker("RELIANCE.NS");

    assertEquals(1, result.size());
    StrategySummaryDto summary = result.getFirst();
    assertEquals("REVERSAL_4_1_1", summary.name());
    assertEquals("BOTH", summary.tickerScope());
    assertTrue(summary.replayEligible());
    assertEquals(14L, summary.runCount());
    assertEquals(latestDate, summary.latestEntryDate());
  }

  @Test
  void testGetStrategiesForTickerRejectsBlankTicker() {
    assertThrows(IllegalArgumentException.class, () -> service.getStrategiesForTicker(null));
    assertThrows(IllegalArgumentException.class, () -> service.getStrategiesForTicker("   "));
  }

  @Test
  void testGetStrategiesForTickerThrowsNotFoundForUnknownTicker() {
    when(tickerService.getTicker("UNKNOWN")).thenThrow(new ResourceNotFoundException("Not found"));

    assertThrows(ResourceNotFoundException.class, () -> service.getStrategiesForTicker("UNKNOWN"));
  }

  @Test
  void testGetStrategyRunsReturnsPaginatedRuns() {
    LocalDate entryDate = LocalDate.of(2026, 12, 22);
    LocalDate exitDate = LocalDate.of(2026, 12, 24);
    BigDecimal entryPrice = new BigDecimal("1250.0000");
    BigDecimal exitPrice = new BigDecimal("1290.0000");
    OffsetDateTime updatedAt = OffsetDateTime.of(2026, 12, 24, 15, 20, 0, 0, ZoneOffset.UTC);
    StrategyRun run =
        StrategyRun.builder()
            .strategyRunId(101L)
            .strategyName("REVERSAL_4_1_1")
            .ticker(relianceTicker)
            .entryDate(entryDate)
            .exitDate(exitDate)
            .direction("LONG")
            .entryPrice(entryPrice)
            .exitPrice(exitPrice)
            .status("CLOSED")
            .notification(true)
            .state(Map.of("matchedDirection", "LONG", "streakCount", 4))
            .updatedAt(updatedAt)
            .build();

    PageRequest pageable = PageRequest.of(0, 50);
    Page<StrategyRun> runPage = new PageImpl<>(List.of(run), pageable, 1);

    when(strategyRunRepository.findByStrategyNameAndTickerOrderByEntryDateDescStrategyRunIdDesc(
            "REVERSAL_4_1_1", relianceTicker, pageable))
        .thenReturn(runPage);

    StrategyRunPageDto result = service.getStrategyRuns("REVERSAL_4_1_1", "RELIANCE.NS", 0, 50);

    assertEquals(1, result.content().size());
    assertEquals(0, result.page());
    assertEquals(50, result.size());
    assertEquals(1L, result.totalElements());
    assertEquals(1, result.totalPages());

    assertEquals(101L, result.content().getFirst().id());
    assertEquals("REVERSAL_4_1_1", result.content().getFirst().strategyName());
    assertEquals("RELIANCE.NS", result.content().getFirst().tickerSymbol());
    assertEquals(entryDate, result.content().getFirst().entryDate());
    assertEquals(exitDate, result.content().getFirst().exitDate());
    assertEquals("LONG", result.content().getFirst().direction());
    assertEquals(entryPrice, result.content().getFirst().entryPrice());
    assertEquals(exitPrice, result.content().getFirst().exitPrice());
    assertEquals("CLOSED", result.content().getFirst().status());
    assertTrue(result.content().getFirst().notification());
    assertEquals("LONG", result.content().getFirst().state().get("matchedDirection"));
    assertEquals(updatedAt, result.content().getFirst().updatedAt());
  }

  @Test
  void testGetStrategyRunsThrowsNotFoundForUnknownStrategy() {
    assertThrows(
        ResourceNotFoundException.class,
        () -> service.getStrategyRuns("UNKNOWN_STRATEGY", "RELIANCE.NS", 0, 50));
  }

  @Test
  void testGetStrategyRunsValidatesParameters() {
    assertThrows(
        IllegalArgumentException.class, () -> service.getStrategyRuns("", "RELIANCE.NS", 0, 50));
    assertThrows(
        IllegalArgumentException.class,
        () -> service.getStrategyRuns("REVERSAL_4_1_1", "  ", 0, 50));
    assertThrows(
        IllegalArgumentException.class,
        () -> service.getStrategyRuns("REVERSAL_4_1_1", "RELIANCE.NS", -1, 50));
    assertThrows(
        IllegalArgumentException.class,
        () -> service.getStrategyRuns("REVERSAL_4_1_1", "RELIANCE.NS", 0, 0));
    assertThrows(
        IllegalArgumentException.class,
        () -> service.getStrategyRuns("REVERSAL_4_1_1", "RELIANCE.NS", 0, 101));
  }
}
