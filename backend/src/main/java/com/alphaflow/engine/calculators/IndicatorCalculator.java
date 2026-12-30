package com.alphaflow.engine.calculators;

import com.alphaflow.engine.calculators.cache.IndicatorDefinitions;
import com.alphaflow.engine.indicators.Indicator;
import com.alphaflow.engine.indicators.dtos.IndicatorParams;
import com.alphaflow.engine.indicators.dtos.IndicatorPriceBar;
import com.alphaflow.engine.indicators.utils.IndicatorRegistry;
import com.alphaflow.persistence.entities.IndicatorDefinition;
import com.alphaflow.persistence.entities.IndicatorValue;
import com.alphaflow.persistence.entities.IndicatorValueId;
import com.alphaflow.persistence.entities.Price;
import com.alphaflow.persistence.entities.Ticker;
import com.alphaflow.persistence.projections.IndicatorColumnMaxTimeProjection;
import com.alphaflow.persistence.projections.OhlcvProjection;
import com.alphaflow.persistence.repositories.IndicatorValueRepository;
import com.alphaflow.persistence.repositories.PriceRepository;
import com.alphaflow.persistence.repositories.TickerRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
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
public class IndicatorCalculator {

  private static final int SAVE_BATCH_SIZE = 1000;

  private final IndicatorDefinitions indicatorDefinitions;
  private final IndicatorRegistry indicatorRegistry;
  private final PriceRepository priceRepository;
  private final IndicatorValueRepository indicatorValueRepository;
  private final TickerRepository tickerRepository;

  @PersistenceContext private EntityManager entityManager;

  @Autowired @Lazy private IndicatorCalculator self;

  public IndicatorCalculator(
      IndicatorDefinitions indicatorDefinitions,
      IndicatorRegistry indicatorRegistry,
      PriceRepository priceRepository,
      IndicatorValueRepository indicatorValueRepository,
      TickerRepository tickerRepository) {
    this.indicatorDefinitions = indicatorDefinitions;
    this.indicatorRegistry = indicatorRegistry;
    this.priceRepository = priceRepository;
    this.indicatorValueRepository = indicatorValueRepository;
    this.tickerRepository = tickerRepository;
  }

  public int calculateForAllActiveTickers() {
    List<Ticker> activeTickers = tickerRepository.findByIsActiveTrue();
    log.info("Starting indicator calculation across {} active tickers...", activeTickers.size());
    IndicatorCalculator proxy = (self != null) ? self : this;
    int totalPersisted = 0;
    for (int i = 0; i < activeTickers.size(); i++) {
      Ticker ticker = activeTickers.get(i);
      log.info(
          "Processing indicators for ticker {}/{}: {}",
          i + 1,
          activeTickers.size(),
          ticker.getTickerSymbol());
      totalPersisted += proxy.calculateForTicker(ticker);
    }
    log.info(
        "Completed indicator calculation for {} active tickers. Persisted rows: {}",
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

    Optional<Price> latestPrice = priceRepository.findFirstByTickerOrderByPriceTimeDesc(ticker);
    if (latestPrice.isEmpty()) {
      log.debug(
          "No candles found for ticker {}; skipping indicator calculation.",
          ticker.getTickerSymbol());
      return 0;
    }

    OffsetDateTime latestPriceTime = latestPrice.get().getPriceTime();
    IndicatorColumnMaxTimeProjection maxTimes =
        indicatorValueRepository.findColumnMaxTimes(ticker.getTickerId());
    OffsetDateTime overallMaxTime = maxTimes != null ? maxTimes.overallMaxTime() : null;
    boolean hasNewCandles = overallMaxTime == null || overallMaxTime.isBefore(latestPriceTime);

    Map<IndicatorColumnSlot, IndicatorDefinition> slotsToCompute =
        findSlotsToCompute(definitions, maxTimes, overallMaxTime, hasNewCandles);
    if (slotsToCompute.isEmpty()) {
      log.info(
          "Ticker {}: all {} indicators are up to date.",
          ticker.getTickerSymbol(),
          definitions.size());
      return 0;
    }

    List<IndicatorPriceBar> bars = loadPriceBars(ticker);
    Map<IndicatorColumnSlot, Map<OffsetDateTime, Map<String, BigDecimal>>> computedBySlot =
        computeInMemory(bars, slotsToCompute);

    int insertedCount = hasNewCandles ? insertNewRows(ticker, overallMaxTime, computedBySlot) : 0;
    int backfilledCount =
        overallMaxTime != null
            ? backfillNullColumns(ticker, maxTimes, overallMaxTime, computedBySlot)
            : 0;

    int totalPersisted = insertedCount + backfilledCount;
    if (totalPersisted > 0) {
      log.info(
          "Ticker {}: persisted {} new indicator rows and backfilled {} existing rows.",
          ticker.getTickerSymbol(),
          insertedCount,
          backfilledCount);
    }
    return totalPersisted;
  }

  private Map<IndicatorColumnSlot, IndicatorDefinition> findSlotsToCompute(
      List<IndicatorDefinition> definitions,
      IndicatorColumnMaxTimeProjection maxTimes,
      OffsetDateTime overallMaxTime,
      boolean hasNewCandles) {
    Map<IndicatorColumnSlot, IndicatorDefinition> slotsToCompute =
        new EnumMap<>(IndicatorColumnSlot.class);
    for (IndicatorDefinition definition : definitions) {
      Optional<IndicatorColumnSlot> matchedSlot = IndicatorColumnSlot.match(definition);
      if (matchedSlot.isPresent()) {
        IndicatorColumnSlot slot = matchedSlot.get();
        OffsetDateTime columnMaxTime = slot.maxTime(maxTimes);
        boolean needsBackfill =
            overallMaxTime != null
                && (columnMaxTime == null || columnMaxTime.isBefore(overallMaxTime));
        if (hasNewCandles || needsBackfill) {
          slotsToCompute.put(slot, definition);
        }
      } else {
        log.warn(
            "No wide column mapped for indicator definition {} {}; skipping.",
            definition.getIndicatorType(),
            definition.getParams());
      }
    }
    return slotsToCompute;
  }

  private List<IndicatorPriceBar> loadPriceBars(Ticker ticker) {
    List<OhlcvProjection> rawBars = priceRepository.findOhlcvSeries(ticker);
    return rawBars.stream()
        .map(row ->
            new IndicatorPriceBar(
                row.priceTime(),
                row.priceOpen(),
                row.priceHigh(),
                row.priceLow(),
                row.priceClose(),
                BigDecimal.valueOf(row.volume())))
        .toList();
  }

  private Map<IndicatorColumnSlot, Map<OffsetDateTime, Map<String, BigDecimal>>> computeInMemory(
      List<IndicatorPriceBar> bars, Map<IndicatorColumnSlot, IndicatorDefinition> slotsToCompute) {
    Map<IndicatorColumnSlot, Map<OffsetDateTime, Map<String, BigDecimal>>> computedBySlot =
        new EnumMap<>(IndicatorColumnSlot.class);
    for (Map.Entry<IndicatorColumnSlot, IndicatorDefinition> entry : slotsToCompute.entrySet()) {
      IndicatorDefinition definition = entry.getValue();
      Indicator indicator = indicatorRegistry.get(definition.getIndicatorType());
      IndicatorParams params = IndicatorParams.of(definition.getParams());
      computedBySlot.put(entry.getKey(), indicator.compute(bars, params, definition.getSource()));
    }
    return computedBySlot;
  }

  private int insertNewRows(
      Ticker ticker,
      OffsetDateTime overallMaxTime,
      Map<IndicatorColumnSlot, Map<OffsetDateTime, Map<String, BigDecimal>>> computedBySlot) {
    Map<OffsetDateTime, IndicatorValue> newRowsByTime = new LinkedHashMap<>();
    for (Map.Entry<IndicatorColumnSlot, Map<OffsetDateTime, Map<String, BigDecimal>>> slotEntry :
        computedBySlot.entrySet()) {
      IndicatorColumnSlot slot = slotEntry.getKey();
      for (Map.Entry<OffsetDateTime, Map<String, BigDecimal>> pointEntry :
          slotEntry.getValue().entrySet()) {
        OffsetDateTime priceTime = pointEntry.getKey();
        if (overallMaxTime == null || priceTime.isAfter(overallMaxTime)) {
          IndicatorValue row =
              newRowsByTime.computeIfAbsent(
                  priceTime,
                  time ->
                      IndicatorValue.builder()
                          .id(new IndicatorValueId(ticker.getTickerId(), time))
                          .ticker(ticker)
                          .build());
          slot.apply(row, pointEntry.getValue(), ticker.getTickerSymbol(), priceTime);
        }
      }
    }
    return flushInBatches(new ArrayList<>(newRowsByTime.values()));
  }

  private int backfillNullColumns(
      Ticker ticker,
      IndicatorColumnMaxTimeProjection maxTimes,
      OffsetDateTime overallMaxTime,
      Map<IndicatorColumnSlot, Map<OffsetDateTime, Map<String, BigDecimal>>> computedBySlot) {
    Map<OffsetDateTime, Map<IndicatorColumnSlot, Map<String, BigDecimal>>> updatesByTime =
        new LinkedHashMap<>();
    for (Map.Entry<IndicatorColumnSlot, Map<OffsetDateTime, Map<String, BigDecimal>>> slotEntry :
        computedBySlot.entrySet()) {
      IndicatorColumnSlot slot = slotEntry.getKey();
      OffsetDateTime columnMaxTime = slot.maxTime(maxTimes);
      if (columnMaxTime == null || columnMaxTime.isBefore(overallMaxTime)) {
        for (Map.Entry<OffsetDateTime, Map<String, BigDecimal>> pointEntry :
            slotEntry.getValue().entrySet()) {
          OffsetDateTime priceTime = pointEntry.getKey();
          boolean withinExistingRange = !priceTime.isAfter(overallMaxTime);
          boolean afterColumnMax = columnMaxTime == null || priceTime.isAfter(columnMaxTime);
          if (withinExistingRange && afterColumnMax) {
            updatesByTime
                .computeIfAbsent(priceTime, time -> new EnumMap<>(IndicatorColumnSlot.class))
                .put(slot, pointEntry.getValue());
          }
        }
      }
    }

    if (updatesByTime.isEmpty()) {
      return 0;
    }

    List<OffsetDateTime> timestamps = new ArrayList<>(updatesByTime.keySet());
    int updatedCount = 0;
    for (int start = 0; start < timestamps.size(); start += SAVE_BATCH_SIZE) {
      int end = Math.min(start + SAVE_BATCH_SIZE, timestamps.size());
      List<OffsetDateTime> chunkTimes = timestamps.subList(start, end);
      List<IndicatorValue> existingRows =
          indicatorValueRepository.findByTickerIdAndPriceTimeIn(ticker.getTickerId(), chunkTimes);
      for (IndicatorValue existingRow : existingRows) {
        OffsetDateTime priceTime = existingRow.resolvePriceTime();
        Map<IndicatorColumnSlot, Map<String, BigDecimal>> slotUpdates =
            updatesByTime.get(priceTime);
        for (Map.Entry<IndicatorColumnSlot, Map<String, BigDecimal>> slotUpdate :
            slotUpdates.entrySet()) {
          slotUpdate
              .getKey()
              .apply(existingRow, slotUpdate.getValue(), ticker.getTickerSymbol(), priceTime);
        }
      }
      updatedCount += flushBatch(existingRows);
    }
    return updatedCount;
  }

  private int flushInBatches(List<IndicatorValue> rows) {
    int totalPersisted = 0;
    for (int start = 0; start < rows.size(); start += SAVE_BATCH_SIZE) {
      int end = Math.min(start + SAVE_BATCH_SIZE, rows.size());
      totalPersisted += flushBatch(rows.subList(start, end));
    }
    return totalPersisted;
  }

  private int flushBatch(List<IndicatorValue> batch) {
    final int count = batch.size();
    if (count > 0) {
      indicatorValueRepository.saveAll(batch);
      if (entityManager != null) {
        entityManager.flush();
        entityManager.clear();
      }
    }
    return count;
  }
}
