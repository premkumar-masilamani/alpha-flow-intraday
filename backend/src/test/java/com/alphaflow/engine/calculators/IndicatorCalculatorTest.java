package com.alphaflow.engine.calculators;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.alphaflow.engine.calculators.cache.IndicatorDefinitions;
import com.alphaflow.engine.indicators.SmaIndicator;
import com.alphaflow.engine.indicators.SuperTrendIndicator;
import com.alphaflow.engine.indicators.utils.IndicatorRegistry;
import com.alphaflow.persistence.entities.IndicatorDefinition;
import com.alphaflow.persistence.entities.IndicatorValue;
import com.alphaflow.persistence.entities.IndicatorValueId;
import com.alphaflow.persistence.entities.Price;
import com.alphaflow.persistence.entities.Ticker;
import com.alphaflow.persistence.enums.IndicatorType;
import com.alphaflow.persistence.enums.PriceSource;
import com.alphaflow.persistence.projections.IndicatorColumnMaxTimeProjection;
import com.alphaflow.persistence.projections.OhlcvProjection;
import com.alphaflow.persistence.repositories.IndicatorValueRepository;
import com.alphaflow.persistence.repositories.PriceRepository;
import com.alphaflow.persistence.repositories.TickerRepository;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class IndicatorCalculatorTest {

  private static final ZoneOffset IST = ZoneOffset.ofHoursMinutes(5, 30);

  @Test
  void testCalculateForTickerPersistsMergedRowsIncrementally() {
    PriceRepository priceRepository = mock(PriceRepository.class);
    IndicatorValueRepository valueRepository = mock(IndicatorValueRepository.class);

    Ticker ticker = Ticker.builder().tickerId((short) 1).tickerSymbol("NIFTY50").build();
    List<OhlcvProjection> rawBars = buildBars(25);

    OffsetDateTime latestPriceTime = rawBars.getLast().priceTime();
    when(priceRepository.findFirstByTickerOrderByPriceTimeDesc(ticker))
        .thenReturn(Optional.of(Price.builder().priceTime(latestPriceTime).build()));

    OffsetDateTime lastComputedTime = rawBars.get(21).priceTime();
    when(valueRepository.findColumnMaxTimes((short) 1))
        .thenReturn(
            new IndicatorColumnMaxTimeProjection(
                lastComputedTime,
                lastComputedTime,
                lastComputedTime,
                lastComputedTime,
                lastComputedTime));
    when(priceRepository.findOhlcvSeries(ticker)).thenReturn(rawBars);

    IndicatorCalculator calculator = buildCalculator(priceRepository, valueRepository);

    int savedCount = calculator.calculateForTicker(ticker);
    assertEquals(3, savedCount);

    @SuppressWarnings("unchecked")
    ArgumentCaptor<List<IndicatorValue>> captor = ArgumentCaptor.forClass(List.class);
    verify(valueRepository).saveAll(captor.capture());
    assertEquals(3, captor.getValue().size());
    assertEquals(rawBars.get(22).priceTime(), captor.getValue().getFirst().getId().getPriceTime());
  }

  @Test
  void testCalculateForTickerBackfillsNullColumnsOnExistingRows() {
    PriceRepository priceRepository = mock(PriceRepository.class);
    IndicatorValueRepository valueRepository = mock(IndicatorValueRepository.class);

    Ticker ticker = Ticker.builder().tickerId((short) 1).tickerSymbol("NIFTY50").build();
    List<OhlcvProjection> rawBars = buildBars(25);
    OffsetDateTime latestPriceTime = rawBars.getLast().priceTime();

    when(priceRepository.findFirstByTickerOrderByPriceTimeDesc(ticker))
        .thenReturn(Optional.of(Price.builder().priceTime(latestPriceTime).build()));
    when(valueRepository.findColumnMaxTimes((short) 1))
        .thenReturn(
            new IndicatorColumnMaxTimeProjection(
                latestPriceTime, latestPriceTime, latestPriceTime, latestPriceTime, null));
    when(priceRepository.findOhlcvSeries(ticker)).thenReturn(rawBars);

    IndicatorValue existingRow =
        IndicatorValue.builder()
            .id(new IndicatorValueId((short) 1, rawBars.get(24).priceTime()))
            .ticker(ticker)
            .build();
    when(valueRepository.findByTickerIdAndPriceTimeIn(eq((short) 1), any()))
        .thenReturn(List.of(existingRow));

    IndicatorCalculator calculator = buildCalculator(priceRepository, valueRepository);
    int updatedCount = calculator.calculateForTicker(ticker);

    assertEquals(1, updatedCount);
    verify(valueRepository).saveAll(anyList());
  }

  @Test
  void testCalculateForTickerSkipsWhenUpToDate() {
    PriceRepository priceRepository = mock(PriceRepository.class);
    IndicatorValueRepository valueRepository = mock(IndicatorValueRepository.class);

    Ticker ticker = Ticker.builder().tickerId((short) 1).tickerSymbol("NIFTY50").build();
    OffsetDateTime latestTime = OffsetDateTime.of(2026, 12, 17, 15, 15, 0, 0, IST);
    when(priceRepository.findFirstByTickerOrderByPriceTimeDesc(ticker))
        .thenReturn(Optional.of(Price.builder().priceTime(latestTime).build()));
    when(valueRepository.findColumnMaxTimes((short) 1))
        .thenReturn(
            new IndicatorColumnMaxTimeProjection(
                latestTime, latestTime, latestTime, latestTime, latestTime));

    IndicatorCalculator calculator = buildCalculator(priceRepository, valueRepository);

    assertEquals(0, calculator.calculateForTicker(ticker));
    verify(priceRepository, never()).findOhlcvSeries(ticker);
    verify(valueRepository, never()).saveAll(anyList());
  }

  @Test
  void testCalculateForTickerHandlesEmptyDefinitionsOrPricesAndUnknownDefinitions() {
    IndicatorDefinitions definitions = mock(IndicatorDefinitions.class);
    IndicatorRegistry registry =
        new IndicatorRegistry(List.of(new SuperTrendIndicator(), new SmaIndicator()));
    PriceRepository priceRepository = mock(PriceRepository.class);
    IndicatorValueRepository valueRepository = mock(IndicatorValueRepository.class);
    TickerRepository tickerRepository = mock(TickerRepository.class);
    IndicatorCalculator calculator =
        new IndicatorCalculator(
            definitions, registry, priceRepository, valueRepository, tickerRepository);

    Ticker ticker = Ticker.builder().tickerId((short) 1).tickerSymbol("NIFTY50").build();
    when(definitions.getDefinitions()).thenReturn(List.of());
    assertEquals(0, calculator.calculateForTicker(ticker));

    IndicatorDefinition unknownDef =
        IndicatorDefinition.builder()
            .indicatorDefinitionId((short) 99)
            .indicatorType(IndicatorType.SMA)
            .source(PriceSource.CLOSE)
            .params(Map.of("period", 99))
            .build();
    when(definitions.getDefinitions()).thenReturn(List.of(unknownDef));
    when(priceRepository.findFirstByTickerOrderByPriceTimeDesc(ticker))
        .thenReturn(Optional.empty());
    assertEquals(0, calculator.calculateForTicker(ticker));

    OffsetDateTime latestTime = OffsetDateTime.of(2026, 12, 17, 15, 15, 0, 0, IST);
    when(priceRepository.findFirstByTickerOrderByPriceTimeDesc(ticker))
        .thenReturn(Optional.of(Price.builder().priceTime(latestTime).build()));
    when(valueRepository.findColumnMaxTimes((short) 1)).thenReturn(null);
    assertEquals(0, calculator.calculateForTicker(ticker));
    verify(valueRepository, never()).saveAll(anyList());

    when(tickerRepository.findByIsActiveTrue()).thenReturn(List.of(ticker));
    assertEquals(0, calculator.calculateForAllActiveTickers());
  }

  private static IndicatorCalculator buildCalculator(
      PriceRepository priceRepository, IndicatorValueRepository valueRepository) {
    IndicatorDefinitions definitions = mock(IndicatorDefinitions.class);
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
                    .params(Map.of("period", 14, "multiplier", 2))
                    .build(),
                IndicatorDefinition.builder()
                    .indicatorDefinitionId((short) 3)
                    .indicatorType(IndicatorType.SUPERTREND)
                    .source(PriceSource.CLOSE)
                    .params(Map.of("period", 21, "multiplier", 1))
                    .build(),
                IndicatorDefinition.builder()
                    .indicatorDefinitionId((short) 4)
                    .indicatorType(IndicatorType.SMA)
                    .source(PriceSource.VOLUME)
                    .params(Map.of("period", 20))
                    .build()));
    IndicatorRegistry registry =
        new IndicatorRegistry(List.of(new SuperTrendIndicator(), new SmaIndicator()));
    TickerRepository tickerRepository = mock(TickerRepository.class);
    return new IndicatorCalculator(
        definitions, registry, priceRepository, valueRepository, tickerRepository);
  }

  private static List<OhlcvProjection> buildBars(int count) {
    List<OhlcvProjection> rawBars = new ArrayList<>();
    OffsetDateTime start = OffsetDateTime.of(2026, 12, 17, 9, 15, 0, 0, IST);
    for (int i = 0; i < count; i++) {
      BigDecimal base = BigDecimal.valueOf(24000 + i * 10L);
      rawBars.add(
          new OhlcvProjection(
              start.plusMinutes(i * 15L),
              base,
              base.add(BigDecimal.TEN),
              base.subtract(BigDecimal.TEN),
              base.add(BigDecimal.valueOf(5)),
              1000 + i * 10));
    }
    return rawBars;
  }
}
