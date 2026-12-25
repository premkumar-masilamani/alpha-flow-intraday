package com.alphaflow.engine.calculators;

import com.alphaflow.common.enums.Timeframe;
import com.alphaflow.engine.calculators.cache.IndicatorDefinitions;
import com.alphaflow.engine.indicators.Indicator;
import com.alphaflow.engine.indicators.dtos.IndicatorParams;
import com.alphaflow.engine.indicators.dtos.IndicatorPriceBar;
import com.alphaflow.engine.indicators.utils.IndicatorRegistry;
import com.alphaflow.persistence.entities.IndicatorDefinition;
import com.alphaflow.persistence.entities.IntradayIndicator;
import com.alphaflow.persistence.entities.IntradayPrice;
import com.alphaflow.persistence.entities.Ticker;
import com.alphaflow.persistence.projections.DefinitionLatestPriceTimeProjection;
import com.alphaflow.persistence.projections.IntradayOhlcvProjection;
import com.alphaflow.persistence.repositories.IntradayIndicatorRepository;
import com.alphaflow.persistence.repositories.IntradayPriceRepository;
import com.alphaflow.persistence.repositories.TickerRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@Slf4j
public class IntradayIndicatorCalculator {

  private static final int SAVE_BATCH_SIZE = 1000;

  private final IndicatorDefinitions indicatorDefinitions;
  private final IndicatorRegistry indicatorRegistry;
  private final IntradayPriceRepository intradayPriceRepository;
  private final IntradayIndicatorRepository intradayIndicatorRepository;
  private final TickerRepository tickerRepository;

  @PersistenceContext private EntityManager entityManager;

  @Autowired @Lazy private IntradayIndicatorCalculator self;

  public IntradayIndicatorCalculator(
      IndicatorDefinitions indicatorDefinitions,
      IndicatorRegistry indicatorRegistry,
      IntradayPriceRepository intradayPriceRepository,
      IntradayIndicatorRepository intradayIndicatorRepository,
      TickerRepository tickerRepository) {
    this.indicatorDefinitions = indicatorDefinitions;
    this.indicatorRegistry = indicatorRegistry;
    this.intradayPriceRepository = intradayPriceRepository;
    this.intradayIndicatorRepository = intradayIndicatorRepository;
    this.tickerRepository = tickerRepository;
  }

  public int calculateForAllActiveTickers() {
    List<Ticker> activeTickers = tickerRepository.findByIsActiveTrue();
    log.info(
        "Starting intraday indicator calculation across {} active tickers...",
        activeTickers.size());
    IntradayIndicatorCalculator proxy = (self != null) ? self : this;
    int totalPersisted = 0;
    for (int i = 0; i < activeTickers.size(); i++) {
      Ticker ticker = activeTickers.get(i);
      log.info(
          "Processing intraday indicators for ticker {}/{}: {}",
          i + 1,
          activeTickers.size(),
          ticker.getTickerSymbol());
      totalPersisted += proxy.calculateForTicker(ticker);
    }
    log.info(
        "Completed intraday indicator calculation for {} active tickers. Persisted points: {}",
        activeTickers.size(),
        totalPersisted);
    return totalPersisted;
  }

  @Transactional
  public int calculateForTicker(Ticker ticker) {
    List<IndicatorDefinition> definitions = indicatorDefinitions.getDefinitions();
    if (definitions.isEmpty()) {
      log.warn(
          "No indicator definitions cached; skipping indicator calculation for ticker {}.",
          ticker.getTickerSymbol());
      return 0;
    }

    String timeframeValue = Timeframe._15M.getValue();
    Optional<IntradayPrice> latestPrice =
        intradayPriceRepository.findFirstByTickerAndTimeframeOrderByPriceTimeDesc(
            ticker, timeframeValue);
    if (latestPrice.isEmpty()) {
      log.debug(
          "No {} candles found for ticker {}; skipping indicator calculation.",
          timeframeValue,
          ticker.getTickerSymbol());
      return 0;
    }

    OffsetDateTime latestPriceTime = latestPrice.get().getPriceTime();
    List<Long> definitionIds =
        definitions.stream().map(IndicatorDefinition::getIndicatorDefinitionId).toList();
    Map<Long, OffsetDateTime> lastComputedByDefId = new HashMap<>();
    for (DefinitionLatestPriceTimeProjection row :
        intradayIndicatorRepository.findLatestPriceTimesByDefinition(
            ticker, definitionIds, timeframeValue)) {
      lastComputedByDefId.put(row.indicatorDefinitionId(), row.latestPriceTime());
    }

    List<IndicatorDefinition> definitionsToCompute =
        definitions.stream()
            .filter(definition -> {
              OffsetDateTime lastComputed =
                  lastComputedByDefId.get(definition.getIndicatorDefinitionId());
              return lastComputed == null || lastComputed.isBefore(latestPriceTime);
            })
            .toList();

    if (definitionsToCompute.isEmpty()) {
      log.info(
          "Ticker {}: all {} intraday indicators are up to date.",
          ticker.getTickerSymbol(),
          definitions.size());
      return 0;
    }

    List<IntradayOhlcvProjection> rawBars =
        intradayPriceRepository.findOhlcvSeries(ticker, timeframeValue);
    List<IndicatorPriceBar> bars =
        rawBars.stream()
            .map(row ->
                new IndicatorPriceBar(
                    row.priceTime(),
                    row.priceOpen(),
                    row.priceHigh(),
                    row.priceLow(),
                    row.priceClose(),
                    row.volume()))
            .toList();

    int totalPersisted = 0;
    List<IntradayIndicator> batch = new ArrayList<>(SAVE_BATCH_SIZE);
    for (IndicatorDefinition definition : definitionsToCompute) {
      int definitionPersisted = 0;
      OffsetDateTime lastComputed = lastComputedByDefId.get(definition.getIndicatorDefinitionId());
      Indicator indicator = indicatorRegistry.get(definition.getIndicatorType());
      IndicatorParams params = IndicatorParams.of(definition.getParams());
      Map<OffsetDateTime, Map<String, BigDecimal>> computed =
          indicator.compute(bars, params, definition.getSource());

      for (Map.Entry<OffsetDateTime, Map<String, BigDecimal>> entry : computed.entrySet()) {
        if (lastComputed == null || entry.getKey().isAfter(lastComputed)) {
          batch.add(
              IntradayIndicator.builder()
                  .indicatorDefinition(definition)
                  .ticker(ticker)
                  .timeframe(timeframeValue)
                  .priceTime(entry.getKey())
                  .values(entry.getValue())
                  .build());
          if (batch.size() >= SAVE_BATCH_SIZE) {
            definitionPersisted += flushBatch(batch);
          }
        }
      }
      if (!batch.isEmpty()) {
        definitionPersisted += flushBatch(batch);
      }
      totalPersisted += definitionPersisted;
      log.info(
          "Ticker {} | Indicator {} {}: calculated {} points.",
          ticker.getTickerSymbol(),
          definition.getIndicatorType(),
          definition.getParams(),
          definitionPersisted);
    }

    if (totalPersisted > 0) {
      log.info(
          "Persisted {} total intraday indicator points for ticker {}",
          totalPersisted,
          ticker.getTickerSymbol());
    }
    return totalPersisted;
  }

  private int flushBatch(List<IntradayIndicator> batch) {
    final int count = batch.size();
    intradayIndicatorRepository.saveAll(batch);
    if (entityManager != null) {
      entityManager.flush();
      entityManager.clear();
    }
    batch.clear();
    return count;
  }
}
