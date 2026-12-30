package com.alphaflow.engine.calculators;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.alphaflow.common.enums.Timeframe;
import com.alphaflow.engine.calculators.cache.IndicatorDefinitions;
import com.alphaflow.engine.indicators.SmaIndicator;
import com.alphaflow.engine.indicators.SuperTrendIndicator;
import com.alphaflow.engine.indicators.utils.IndicatorRegistry;
import com.alphaflow.persistence.entities.IndicatorDefinition;
import com.alphaflow.persistence.entities.IntradayIndicatorValue;
import com.alphaflow.persistence.entities.IntradayIndicatorValueId;
import com.alphaflow.persistence.entities.IntradayPrice;
import com.alphaflow.persistence.entities.Ticker;
import com.alphaflow.persistence.enums.IndicatorType;
import com.alphaflow.persistence.enums.PriceSource;
import com.alphaflow.persistence.projections.IndicatorColumnMaxTimeProjection;
import com.alphaflow.persistence.projections.IntradayOhlcvProjection;
import com.alphaflow.persistence.repositories.IntradayIndicatorValueRepository;
import com.alphaflow.persistence.repositories.IntradayPriceRepository;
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

class IntradayIndicatorCalculatorTest {

  private static final ZoneOffset IST = ZoneOffset.ofHoursMinutes(5, 30);

  @Test
  void testCalculateForTickerPersistsMergedRowsIncrementally() {
    IntradayPriceRepository priceRepository = mock(IntradayPriceRepository.class);
    IntradayIndicatorValueRepository valueRepository = mock(IntradayIndicatorValueRepository.class);

    Ticker ticker = Ticker.builder().tickerId(1L).tickerSymbol("NIFTY50").build();
    List<IntradayOhlcvProjection> rawBars = buildBars(25);

    OffsetDateTime latestPriceTime = rawBars.getLast().priceTime();
    when(priceRepository.findFirstByTickerAndTimeframeOrderByPriceTimeDesc(
            ticker, Timeframe._15M.getValue()))
        .thenReturn(Optional.of(IntradayPrice.builder().priceTime(latestPriceTime).build()));

    OffsetDateTime lastComputedTime = rawBars.get(21).priceTime();
    when(valueRepository.findColumnMaxTimes(1L))
        .thenReturn(
            new IndicatorColumnMaxTimeProjection(
                lastComputedTime,
                lastComputedTime,
                lastComputedTime,
                lastComputedTime,
                lastComputedTime));
    when(priceRepository.findOhlcvSeries(ticker, Timeframe._15M.getValue())).thenReturn(rawBars);

    IntradayIndicatorCalculator calculator = buildCalculator(priceRepository, valueRepository);

    int savedCount = calculator.calculateForTicker(ticker);
    assertEquals(3, savedCount);

    @SuppressWarnings("unchecked")
    ArgumentCaptor<List<IntradayIndicatorValue>> captor = ArgumentCaptor.forClass(List.class);
    verify(valueRepository).saveAll(captor.capture());
    assertEquals(3, captor.getValue().size());
    assertEquals(rawBars.get(22).priceTime(), captor.getValue().getFirst().getId().getPriceTime());
  }

  @Test
  void testCalculateForTickerBackfillsNullColumnsOnExistingRows() {
    IntradayPriceRepository priceRepository = mock(IntradayPriceRepository.class);
    IntradayIndicatorValueRepository valueRepository = mock(IntradayIndicatorValueRepository.class);

    Ticker ticker = Ticker.builder().tickerId(1L).tickerSymbol("NIFTY50").build();
    List<IntradayOhlcvProjection> rawBars = buildBars(25);
    OffsetDateTime latestPriceTime = rawBars.getLast().priceTime();

    when(priceRepository.findFirstByTickerAndTimeframeOrderByPriceTimeDesc(
            ticker, Timeframe._15M.getValue()))
        .thenReturn(Optional.of(IntradayPrice.builder().priceTime(latestPriceTime).build()));
    when(valueRepository.findColumnMaxTimes(1L))
        .thenReturn(
            new IndicatorColumnMaxTimeProjection(
                latestPriceTime, latestPriceTime, latestPriceTime, latestPriceTime, null));
    when(priceRepository.findOhlcvSeries(ticker, Timeframe._15M.getValue())).thenReturn(rawBars);

    IntradayIndicatorValue existingRow =
        IntradayIndicatorValue.builder()
            .id(new IntradayIndicatorValueId(1L, rawBars.get(24).priceTime()))
            .ticker(ticker)
            .build();
    when(valueRepository.findByTickerIdAndPriceTimeIn(eq(1L), any()))
        .thenReturn(List.of(existingRow));

    IntradayIndicatorCalculator calculator = buildCalculator(priceRepository, valueRepository);
    int updatedCount = calculator.calculateForTicker(ticker);

    assertEquals(1, updatedCount);
    verify(valueRepository).saveAll(anyList());
  }

  @Test
  void testCalculateForTickerSkipsWhenUpToDate() {
    IntradayPriceRepository priceRepository = mock(IntradayPriceRepository.class);
    IntradayIndicatorValueRepository valueRepository = mock(IntradayIndicatorValueRepository.class);

    Ticker ticker = Ticker.builder().tickerId(1L).tickerSymbol("NIFTY50").build();
    OffsetDateTime latestTime = OffsetDateTime.of(2026, 12, 17, 15, 15, 0, 0, IST);
    when(priceRepository.findFirstByTickerAndTimeframeOrderByPriceTimeDesc(
            ticker, Timeframe._15M.getValue()))
        .thenReturn(Optional.of(IntradayPrice.builder().priceTime(latestTime).build()));
    when(valueRepository.findColumnMaxTimes(1L))
        .thenReturn(
            new IndicatorColumnMaxTimeProjection(
                latestTime, latestTime, latestTime, latestTime, latestTime));

    IntradayIndicatorCalculator calculator = buildCalculator(priceRepository, valueRepository);

    assertEquals(0, calculator.calculateForTicker(ticker));
    verify(priceRepository, never()).findOhlcvSeries(ticker, Timeframe._15M.getValue());
    verify(valueRepository, never()).saveAll(anyList());
  }

  @Test
  void testCalculateForTickerHandlesEmptyDefinitionsOrPricesAndUnknownDefinitions() {
    IndicatorDefinitions definitions = mock(IndicatorDefinitions.class);
    IndicatorRegistry registry =
        new IndicatorRegistry(List.of(new SuperTrendIndicator(), new SmaIndicator()));
    IntradayPriceRepository priceRepository = mock(IntradayPriceRepository.class);
    IntradayIndicatorValueRepository valueRepository = mock(IntradayIndicatorValueRepository.class);
    TickerRepository tickerRepository = mock(TickerRepository.class);
    IntradayIndicatorCalculator calculator =
        new IntradayIndicatorCalculator(
            definitions, registry, priceRepository, valueRepository, tickerRepository);

    Ticker ticker = Ticker.builder().tickerId(1L).tickerSymbol("NIFTY50").build();
    when(definitions.getDefinitions()).thenReturn(List.of());
    assertEquals(0, calculator.calculateForTicker(ticker));

    IndicatorDefinition unknownDef =
        IndicatorDefinition.builder()
            .indicatorDefinitionId(99L)
            .indicatorType(IndicatorType.SMA)
            .source(PriceSource.CLOSE)
            .params(Map.of("period", 99))
            .build();
    when(definitions.getDefinitions()).thenReturn(List.of(unknownDef));
    when(priceRepository.findFirstByTickerAndTimeframeOrderByPriceTimeDesc(
            ticker, Timeframe._15M.getValue()))
        .thenReturn(Optional.empty());
    assertEquals(0, calculator.calculateForTicker(ticker));

    OffsetDateTime latestTime = OffsetDateTime.of(2026, 12, 17, 15, 15, 0, 0, IST);
    when(priceRepository.findFirstByTickerAndTimeframeOrderByPriceTimeDesc(
            ticker, Timeframe._15M.getValue()))
        .thenReturn(Optional.of(IntradayPrice.builder().priceTime(latestTime).build()));
    when(valueRepository.findColumnMaxTimes(1L)).thenReturn(null);
    assertEquals(0, calculator.calculateForTicker(ticker));
    verify(valueRepository, never()).saveAll(anyList());

    when(tickerRepository.findByIsActiveTrue()).thenReturn(List.of(ticker));
    assertEquals(0, calculator.calculateForAllActiveTickers());
  }

  private static IntradayIndicatorCalculator buildCalculator(
      IntradayPriceRepository priceRepository, IntradayIndicatorValueRepository valueRepository) {
    IndicatorDefinitions definitions = mock(IndicatorDefinitions.class);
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
                    .params(Map.of("period", 14, "multiplier", 2))
                    .build(),
                IndicatorDefinition.builder()
                    .indicatorDefinitionId(3L)
                    .indicatorType(IndicatorType.SUPERTREND)
                    .source(PriceSource.CLOSE)
                    .params(Map.of("period", 21, "multiplier", 1))
                    .build(),
                IndicatorDefinition.builder()
                    .indicatorDefinitionId(4L)
                    .indicatorType(IndicatorType.SMA)
                    .source(PriceSource.VOLUME)
                    .params(Map.of("period", 20))
                    .build()));
    IndicatorRegistry registry =
        new IndicatorRegistry(List.of(new SuperTrendIndicator(), new SmaIndicator()));
    TickerRepository tickerRepository = mock(TickerRepository.class);
    return new IntradayIndicatorCalculator(
        definitions, registry, priceRepository, valueRepository, tickerRepository);
  }

  private static List<IntradayOhlcvProjection> buildBars(int count) {
    List<IntradayOhlcvProjection> rawBars = new ArrayList<>();
    OffsetDateTime start = OffsetDateTime.of(2026, 12, 17, 9, 15, 0, 0, IST);
    for (int i = 0; i < count; i++) {
      BigDecimal base = BigDecimal.valueOf(24000 + i * 10L);
      rawBars.add(
          new IntradayOhlcvProjection(
              start.plusMinutes(i * 15L),
              base,
              base.add(BigDecimal.TEN),
              base.subtract(BigDecimal.TEN),
              base.add(BigDecimal.valueOf(5)),
              BigDecimal.valueOf(1000 + i * 10L)));
    }
    return rawBars;
  }
}
