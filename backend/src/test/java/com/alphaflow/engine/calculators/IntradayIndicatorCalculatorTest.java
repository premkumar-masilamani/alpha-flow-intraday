package com.alphaflow.engine.calculators;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.alphaflow.common.enums.Timeframe;
import com.alphaflow.engine.calculators.cache.IndicatorDefinitions;
import com.alphaflow.engine.indicators.SuperTrendIndicator;
import com.alphaflow.engine.indicators.utils.IndicatorRegistry;
import com.alphaflow.persistence.entities.IndicatorDefinition;
import com.alphaflow.persistence.entities.IntradayPrice;
import com.alphaflow.persistence.entities.Ticker;
import com.alphaflow.persistence.enums.IndicatorType;
import com.alphaflow.persistence.enums.PriceSource;
import com.alphaflow.persistence.projections.DefinitionLatestPriceTimeProjection;
import com.alphaflow.persistence.projections.IntradayOhlcvProjection;
import com.alphaflow.persistence.repositories.IntradayIndicatorRepository;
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

class IntradayIndicatorCalculatorTest {

  private static final ZoneOffset IST = ZoneOffset.ofHoursMinutes(5, 30);

  @Test
  void testCalculateForTickerPersistsOnlyNewPointsIncrementally() {
    IntradayPriceRepository priceRepository = mock(IntradayPriceRepository.class);
    IntradayIndicatorRepository indicatorRepository = mock(IntradayIndicatorRepository.class);

    Ticker ticker = Ticker.builder().tickerId(1L).tickerSymbol("NIFTY50").build();
    List<IntradayOhlcvProjection> rawBars = new ArrayList<>();
    OffsetDateTime start = OffsetDateTime.of(2026, 12, 17, 9, 15, 0, 0, IST);
    for (int i = 0; i < 10; i++) {
      BigDecimal base = BigDecimal.valueOf(24000 + i * 10L);
      rawBars.add(
          new IntradayOhlcvProjection(
              start.plusMinutes(i * 15L),
              base,
              base.add(BigDecimal.TEN),
              base.subtract(BigDecimal.TEN),
              base.add(BigDecimal.valueOf(5)),
              BigDecimal.valueOf(100)));
    }

    OffsetDateTime latestPriceTime = rawBars.getLast().priceTime();
    IntradayPrice latestPrice = IntradayPrice.builder().priceTime(latestPriceTime).build();
    when(priceRepository.findFirstByTickerAndTimeframeOrderByPriceTimeDesc(
            ticker, Timeframe._15M.getValue()))
        .thenReturn(Optional.of(latestPrice));

    OffsetDateTime lastComputedTime = rawBars.get(6).priceTime();
    when(indicatorRepository.findLatestPriceTimesByDefinition(
            eq(ticker), anyList(), eq(Timeframe._15M.getValue())))
        .thenReturn(List.of(new DefinitionLatestPriceTimeProjection(1L, lastComputedTime)));
    when(priceRepository.findOhlcvSeries(ticker, Timeframe._15M.getValue())).thenReturn(rawBars);

    IndicatorDefinitionRepositoryHolder holder = new IndicatorDefinitionRepositoryHolder();
    IndicatorRegistry registry = new IndicatorRegistry(List.of(new SuperTrendIndicator()));
    TickerRepository tickerRepository = mock(TickerRepository.class);
    IntradayIndicatorCalculator calculator =
        new IntradayIndicatorCalculator(
            holder.definitions, registry, priceRepository, indicatorRepository, tickerRepository);

    int savedCount = calculator.calculateForTicker(ticker);
    assertEquals(3, savedCount);
    verify(indicatorRepository).saveAll(anyList());
  }

  @Test
  void testCalculateForTickerSkipsWhenUpToDate() {
    IndicatorDefinitionRepositoryHolder holder = new IndicatorDefinitionRepositoryHolder();
    IntradayPriceRepository priceRepository = mock(IntradayPriceRepository.class);
    IntradayIndicatorRepository indicatorRepository = mock(IntradayIndicatorRepository.class);

    Ticker ticker = Ticker.builder().tickerId(1L).tickerSymbol("NIFTY50").build();
    OffsetDateTime latestTime = OffsetDateTime.of(2026, 12, 17, 15, 15, 0, 0, IST);
    when(priceRepository.findFirstByTickerAndTimeframeOrderByPriceTimeDesc(
            ticker, Timeframe._15M.getValue()))
        .thenReturn(Optional.of(IntradayPrice.builder().priceTime(latestTime).build()));
    when(indicatorRepository.findLatestPriceTimesByDefinition(
            eq(ticker), anyList(), eq(Timeframe._15M.getValue())))
        .thenReturn(List.of(new DefinitionLatestPriceTimeProjection(1L, latestTime)));

    IndicatorRegistry registry = new IndicatorRegistry(List.of(new SuperTrendIndicator()));
    TickerRepository tickerRepository = mock(TickerRepository.class);
    IntradayIndicatorCalculator calculator =
        new IntradayIndicatorCalculator(
            holder.definitions, registry, priceRepository, indicatorRepository, tickerRepository);

    assertEquals(0, calculator.calculateForTicker(ticker));
    verify(priceRepository, never()).findOhlcvSeries(ticker, Timeframe._15M.getValue());
    verify(indicatorRepository, never()).saveAll(anyList());
  }

  @Test
  void testCalculateForTickerHandlesEmptyDefinitionsOrPrices() {
    IndicatorDefinitions definitions = mock(IndicatorDefinitions.class);
    IndicatorRegistry registry = new IndicatorRegistry(List.of(new SuperTrendIndicator()));
    IntradayPriceRepository priceRepository = mock(IntradayPriceRepository.class);
    IntradayIndicatorRepository indicatorRepository = mock(IntradayIndicatorRepository.class);
    TickerRepository tickerRepository = mock(TickerRepository.class);
    IntradayIndicatorCalculator calculator =
        new IntradayIndicatorCalculator(
            definitions, registry, priceRepository, indicatorRepository, tickerRepository);

    Ticker ticker = Ticker.builder().tickerId(1L).tickerSymbol("NIFTY50").build();
    when(definitions.getDefinitions()).thenReturn(List.of());
    assertEquals(0, calculator.calculateForTicker(ticker));

    IndicatorDefinition def =
        IndicatorDefinition.builder()
            .indicatorDefinitionId(1L)
            .indicatorType(IndicatorType.SUPERTREND)
            .source(PriceSource.CLOSE)
            .params(Map.of("period", 7, "multiplier", 3))
            .build();
    when(definitions.getDefinitions()).thenReturn(List.of(def));
    when(priceRepository.findFirstByTickerAndTimeframeOrderByPriceTimeDesc(
            ticker, Timeframe._15M.getValue()))
        .thenReturn(Optional.empty());
    assertEquals(0, calculator.calculateForTicker(ticker));
    verify(indicatorRepository, never()).saveAll(anyList());

    when(tickerRepository.findByIsActiveTrue()).thenReturn(List.of(ticker));
    assertEquals(0, calculator.calculateForAllActiveTickers());
  }

  private static final class IndicatorDefinitionRepositoryHolder {
    private final IndicatorDefinition def =
        IndicatorDefinition.builder()
            .indicatorDefinitionId(1L)
            .indicatorType(IndicatorType.SUPERTREND)
            .source(PriceSource.CLOSE)
            .params(Map.of("period", 7, "multiplier", 3))
            .build();
    private final IndicatorDefinitions definitions = mock(IndicatorDefinitions.class);

    private IndicatorDefinitionRepositoryHolder() {
      when(definitions.getDefinitions()).thenReturn(List.of(def));
    }
  }
}
