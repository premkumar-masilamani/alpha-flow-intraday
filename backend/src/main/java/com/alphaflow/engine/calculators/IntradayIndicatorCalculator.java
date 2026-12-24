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
import com.alphaflow.persistence.repositories.IntradayIndicatorRepository;
import com.alphaflow.persistence.repositories.IntradayPriceRepository;
import com.alphaflow.persistence.repositories.TickerRepository;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@Slf4j
public class IntradayIndicatorCalculator {

  private final IndicatorDefinitions indicatorDefinitions;
  private final IndicatorRegistry indicatorRegistry;
  private final IntradayPriceRepository intradayPriceRepository;
  private final IntradayIndicatorRepository intradayIndicatorRepository;
  private final TickerRepository tickerRepository;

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

  @Transactional
  public int calculateForAllActiveTickers() {
    List<Ticker> activeTickers = tickerRepository.findByIsActiveTrue();
    log.info(
        "Starting intraday indicator calculation across {} active tickers...",
        activeTickers.size());
    int totalPersisted = 0;
    for (Ticker ticker : activeTickers) {
      totalPersisted += calculateForTicker(ticker);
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
    List<IntradayPrice> prices =
        intradayPriceRepository.findByTickerAndTimeframeOrderByPriceTimeAsc(ticker, timeframeValue);
    if (prices.isEmpty()) {
      log.debug(
          "No {} candles found for ticker {}; skipping indicator calculation.",
          timeframeValue,
          ticker.getTickerSymbol());
      return 0;
    }

    List<IndicatorPriceBar> bars = prices.stream().map(IndicatorPriceBar::from).toList();
    OffsetDateTime startTime = bars.getFirst().time();
    OffsetDateTime endTime = bars.getLast().time();

    List<Long> definitionIds =
        definitions.stream().map(IndicatorDefinition::getIndicatorDefinitionId).toList();
    List<IntradayIndicator> existingRows =
        intradayIndicatorRepository.findSeriesBetween(
            ticker, definitionIds, timeframeValue, startTime, endTime);

    Map<String, IntradayIndicator> existingByKey = new HashMap<>();
    for (IntradayIndicator row : existingRows) {
      String key =
          row.getIndicatorDefinition().getIndicatorDefinitionId() + "|" + row.getPriceTime();
      existingByKey.put(key, row);
    }

    List<IntradayIndicator> toSave = new ArrayList<>();
    for (IndicatorDefinition definition : definitions) {
      Indicator indicator = indicatorRegistry.get(definition.getIndicatorType());
      IndicatorParams params = IndicatorParams.of(definition.getParams());
      Map<OffsetDateTime, Map<String, BigDecimal>> computed =
          indicator.compute(bars, params, definition.getSource());

      for (Map.Entry<OffsetDateTime, Map<String, BigDecimal>> entry : computed.entrySet()) {
        String key = definition.getIndicatorDefinitionId() + "|" + entry.getKey();
        IntradayIndicator existing = existingByKey.get(key);
        if (existing != null) {
          if (!entry.getValue().equals(existing.getValues())) {
            existing.setValues(entry.getValue());
            toSave.add(existing);
          }
        } else {
          toSave.add(
              IntradayIndicator.builder()
                  .indicatorDefinition(definition)
                  .ticker(ticker)
                  .timeframe(timeframeValue)
                  .priceTime(entry.getKey())
                  .values(entry.getValue())
                  .build());
        }
      }
    }

    if (!toSave.isEmpty()) {
      intradayIndicatorRepository.saveAll(toSave);
      log.info(
          "Persisted {} intraday indicator points for ticker {}",
          toSave.size(),
          ticker.getTickerSymbol());
    } else {
      log.debug("All intraday indicators are up to date for ticker {}.", ticker.getTickerSymbol());
    }
    return toSave.size();
  }
}
