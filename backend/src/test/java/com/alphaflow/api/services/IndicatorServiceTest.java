package com.alphaflow.api.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.alphaflow.api.dtos.IndicatorConfigDto;
import com.alphaflow.api.dtos.IndicatorSeriesDto;
import com.alphaflow.common.enums.Timeframe;
import com.alphaflow.engine.calculators.IntradayIndicatorCalculator;
import com.alphaflow.engine.calculators.cache.IndicatorDefinitions;
import com.alphaflow.persistence.entities.IndicatorDefinition;
import com.alphaflow.persistence.entities.IntradayIndicator;
import com.alphaflow.persistence.entities.IntradayPrice;
import com.alphaflow.persistence.entities.Ticker;
import com.alphaflow.persistence.enums.IndicatorType;
import com.alphaflow.persistence.enums.PriceSource;
import com.alphaflow.persistence.repositories.IntradayIndicatorRepository;
import com.alphaflow.persistence.repositories.IntradayPriceRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class IndicatorServiceTest {

  private static final ZoneOffset IST = ZoneOffset.ofHoursMinutes(5, 30);

  @Test
  void testGetConfiguredIndicators() {
    IndicatorDefinitions definitions = mock(IndicatorDefinitions.class);
    IntradayPriceRepository priceRepo = mock(IntradayPriceRepository.class);
    IntradayIndicatorRepository indicatorRepo = mock(IntradayIndicatorRepository.class);
    IntradayIndicatorCalculator calculator = mock(IntradayIndicatorCalculator.class);

    when(definitions.getDefinitions())
        .thenReturn(
            List.of(
                IndicatorDefinition.builder()
                    .indicatorDefinitionId(1L)
                    .indicatorType(IndicatorType.SUPERTREND)
                    .source(PriceSource.CLOSE)
                    .params(Map.of("period", 7, "multiplier", 3))
                    .build(),
                IndicatorDefinition.builder()
                    .indicatorDefinitionId(2L)
                    .indicatorType(IndicatorType.SUPERTREND)
                    .source(PriceSource.CLOSE)
                    .params(Map.of("period", 21, "multiplier", 1))
                    .build()));

    IndicatorService service =
        new IndicatorService(definitions, priceRepo, indicatorRepo, calculator);
    List<IndicatorConfigDto> configs = service.getConfiguredIndicators();

    assertEquals(2, configs.size());
    assertEquals("SuperTrend (7, 3)", configs.get(0).label());
    assertEquals("multiplier=3,period=7", configs.get(0).params());
    assertEquals("SuperTrend (21, 1)", configs.get(1).label());
  }

  @Test
  void testGetIndicatorSeriesComputesOnEmptyRowsAndHandlesEdgeCases() {
    IndicatorDefinitions definitions = mock(IndicatorDefinitions.class);
    IntradayPriceRepository priceRepo = mock(IntradayPriceRepository.class);
    IntradayIndicatorRepository indicatorRepo = mock(IntradayIndicatorRepository.class);
    IntradayIndicatorCalculator calculator = mock(IntradayIndicatorCalculator.class);

    IndicatorService service =
        new IndicatorService(definitions, priceRepo, indicatorRepo, calculator);
    Ticker ticker = Ticker.builder().tickerId(1L).tickerSymbol("NIFTY50").build();
    LocalDate endDate = LocalDate.of(2026, 12, 17);

    assertThrows(
        IllegalArgumentException.class,
        () -> service.getIndicatorSeries(ticker, null, endDate, 0, 250));

    when(definitions.getDefinitions()).thenReturn(List.of());
    assertTrue(service.getIndicatorSeries(ticker, Timeframe._15M, endDate, 0, 250).isEmpty());

    IndicatorDefinition def =
        IndicatorDefinition.builder()
            .indicatorDefinitionId(1L)
            .indicatorType(IndicatorType.SUPERTREND)
            .source(PriceSource.CLOSE)
            .params(Map.of("period", 7, "multiplier", 3))
            .build();
    when(definitions.getDefinitions()).thenReturn(List.of(def));
    when(priceRepo.findLatestByTickerAndTimeframeAndEndDate(eq(ticker), eq("15M"), any(), any()))
        .thenReturn(List.of());
    assertTrue(service.getIndicatorSeries(ticker, Timeframe._15M, endDate, 0, 250).isEmpty());

    OffsetDateTime t1 = OffsetDateTime.of(2026, 12, 17, 9, 15, 0, 0, IST);
    OffsetDateTime t2 = OffsetDateTime.of(2026, 12, 17, 9, 30, 0, 0, IST);
    List<IntradayPrice> prices =
        List.of(
            IntradayPrice.builder().priceTime(t2).build(),
            IntradayPrice.builder().priceTime(t1).build());
    when(priceRepo.findLatestByTickerAndTimeframeAndEndDate(eq(ticker), eq("15M"), any(), any()))
        .thenReturn(prices);

    IntradayIndicator row =
        IntradayIndicator.builder()
            .indicatorDefinition(def)
            .ticker(ticker)
            .timeframe("15M")
            .priceTime(t2)
            .values(Map.of("value", BigDecimal.valueOf(24000), "direction", BigDecimal.ONE))
            .build();
    when(indicatorRepo.findSeriesBetween(eq(ticker), anyList(), eq("15M"), eq(t1), eq(t2)))
        .thenReturn(List.of())
        .thenReturn(List.of(row));

    List<IndicatorSeriesDto> series =
        service.getIndicatorSeries(ticker, Timeframe._15M, endDate, 0, 250);
    verify(calculator).calculateForTicker(ticker);
    assertEquals(1, series.size());
    assertEquals("SuperTrend (7, 3)", series.getFirst().label());
    assertEquals(1, series.getFirst().points().size());
  }
}
