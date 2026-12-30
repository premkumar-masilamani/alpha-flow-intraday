package com.alphaflow.api.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.alphaflow.api.dtos.IndicatorConfigDto;
import com.alphaflow.api.dtos.IndicatorSeriesDto;
import com.alphaflow.engine.calculators.IndicatorCalculator;
import com.alphaflow.engine.calculators.cache.IndicatorDefinitions;
import com.alphaflow.persistence.entities.IndicatorDefinition;
import com.alphaflow.persistence.entities.IndicatorValue;
import com.alphaflow.persistence.entities.IndicatorValueId;
import com.alphaflow.persistence.entities.Price;
import com.alphaflow.persistence.entities.Ticker;
import com.alphaflow.persistence.enums.IndicatorType;
import com.alphaflow.persistence.enums.PriceSource;
import com.alphaflow.persistence.repositories.IndicatorValueRepository;
import com.alphaflow.persistence.repositories.PriceRepository;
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
    PriceRepository priceRepo = mock(PriceRepository.class);
    IndicatorValueRepository valueRepo = mock(IndicatorValueRepository.class);
    IndicatorCalculator calculator = mock(IndicatorCalculator.class);

    when(definitions.getDefinitions())
        .thenReturn(
            List.of(
                IndicatorDefinition.builder()
                    .indicatorDefinitionId((short) 1)
                    .indicatorType(IndicatorType.SUPERTREND)
                    .source(PriceSource.CLOSE)
                    .params(Map.of("period", 7, "multiplier", 3))
                    .build(),
                IndicatorDefinition.builder()
                    .indicatorDefinitionId((short) 2)
                    .indicatorType(IndicatorType.SUPERTREND)
                    .source(PriceSource.CLOSE)
                    .params(Map.of("period", 21, "multiplier", 1))
                    .build()));

    IndicatorService service = new IndicatorService(definitions, priceRepo, valueRepo, calculator);
    List<IndicatorConfigDto> configs = service.getConfiguredIndicators();

    assertEquals(2, configs.size());
    assertEquals("SuperTrend (7, 3)", configs.get(0).label());
    assertEquals("multiplier=3,period=7", configs.get(0).params());
    assertEquals("SuperTrend (21, 1)", configs.get(1).label());
  }

  @Test
  void testGetIndicatorSeriesComputesOnEmptyRowsAndHandlesEdgeCases() {
    IndicatorDefinitions definitions = mock(IndicatorDefinitions.class);
    PriceRepository priceRepo = mock(PriceRepository.class);
    IndicatorValueRepository valueRepo = mock(IndicatorValueRepository.class);
    IndicatorCalculator calculator = mock(IndicatorCalculator.class);

    IndicatorService service = new IndicatorService(definitions, priceRepo, valueRepo, calculator);
    Ticker ticker = Ticker.builder().tickerId((short) 1).tickerSymbol("NIFTY50").build();
    LocalDate endDate = LocalDate.of(2026, 12, 17);

    when(definitions.getDefinitions()).thenReturn(List.of());
    assertTrue(service.getIndicatorSeries(ticker, endDate, 0, 250).isEmpty());

    IndicatorDefinition def =
        IndicatorDefinition.builder()
            .indicatorDefinitionId((short) 1)
            .indicatorType(IndicatorType.SUPERTREND)
            .source(PriceSource.CLOSE)
            .params(Map.of("period", 7, "multiplier", 3))
            .build();
    when(definitions.getDefinitions()).thenReturn(List.of(def));
    when(priceRepo.findLatestByTickerAndEndDate(eq(ticker), any(), any())).thenReturn(List.of());
    assertTrue(service.getIndicatorSeries(ticker, endDate, 0, 250).isEmpty());

    OffsetDateTime t1 = OffsetDateTime.of(2026, 12, 17, 9, 15, 0, 0, IST);
    OffsetDateTime t2 = OffsetDateTime.of(2026, 12, 17, 9, 30, 0, 0, IST);
    List<Price> prices =
        List.of(Price.builder().priceTime(t2).build(), Price.builder().priceTime(t1).build());
    when(priceRepo.findLatestByTickerAndEndDate(eq(ticker), any(), any())).thenReturn(prices);

    IndicatorValue row =
        IndicatorValue.builder()
            .id(new IndicatorValueId((short) 1, t2))
            .ticker(ticker)
            .supertrendClose73Val(BigDecimal.valueOf(24000))
            .supertrendClose73Dir((short) 1)
            .build();
    when(valueRepo.findSeriesBetween((short) 1, t1, t2))
        .thenReturn(List.of())
        .thenReturn(List.of(row));

    List<IndicatorSeriesDto> series = service.getIndicatorSeries(ticker, endDate, 0, 250);
    verify(calculator).calculateForTicker(ticker);
    assertEquals(1, series.size());
    assertEquals("SuperTrend (7, 3)", series.getFirst().label());
    assertEquals(1, series.getFirst().points().size());
  }
}
