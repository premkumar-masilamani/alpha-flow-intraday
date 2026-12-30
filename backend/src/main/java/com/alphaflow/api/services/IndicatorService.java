package com.alphaflow.api.services;

import com.alphaflow.api.dtos.IndicatorConfigDto;
import com.alphaflow.api.dtos.IndicatorSeriesDto;
import com.alphaflow.api.mappers.IndicatorMapper;
import com.alphaflow.engine.calculators.IndicatorCalculator;
import com.alphaflow.engine.calculators.cache.IndicatorDefinitions;
import com.alphaflow.engine.configs.MarketConfig;
import com.alphaflow.persistence.entities.IndicatorDefinition;
import com.alphaflow.persistence.entities.IndicatorValue;
import com.alphaflow.persistence.entities.Price;
import com.alphaflow.persistence.entities.Ticker;
import com.alphaflow.persistence.repositories.IndicatorValueRepository;
import com.alphaflow.persistence.repositories.PriceRepository;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Slf4j
public class IndicatorService {

  private final IndicatorDefinitions indicatorDefinitions;
  private final PriceRepository priceRepository;
  private final IndicatorValueRepository indicatorValueRepository;
  private final IndicatorCalculator indicatorCalculator;

  public IndicatorService(
      IndicatorDefinitions indicatorDefinitions,
      PriceRepository priceRepository,
      IndicatorValueRepository indicatorValueRepository,
      IndicatorCalculator indicatorCalculator) {
    this.indicatorDefinitions = indicatorDefinitions;
    this.priceRepository = priceRepository;
    this.indicatorValueRepository = indicatorValueRepository;
    this.indicatorCalculator = indicatorCalculator;
  }

  public List<IndicatorConfigDto> getConfiguredIndicators() {
    List<IndicatorConfigDto> configs = new ArrayList<>();
    for (IndicatorDefinition definition : indicatorDefinitions.getDefinitions()) {
      configs.add(IndicatorMapper.toConfigDto(definition));
    }
    return configs;
  }

  @Transactional
  public List<IndicatorSeriesDto> getIndicatorSeries(
      Ticker ticker, LocalDate endDate, int page, int size) {
    log.debug(
        "Fetching indicators for ticker: {} up to {} (page={}, size={})",
        ticker.getTickerSymbol(),
        endDate,
        page,
        size);

    List<IndicatorDefinition> definitions = indicatorDefinitions.getDefinitions();
    if (definitions.isEmpty()) {
      log.warn(
          "No indicator definitions cached; returning empty series for {}.",
          ticker.getTickerSymbol());
      return List.of();
    }

    OffsetDateTime endDateTime =
        endDate.atTime(LocalTime.MAX).atZone(MarketConfig.IST_ZONE).toOffsetDateTime();
    List<Price> prices =
        priceRepository.findLatestByTickerAndEndDate(
            ticker, endDateTime, PageRequest.of(page, size));
    if (prices.isEmpty()) {
      log.debug("No prices found for {} up to {}.", ticker.getTickerSymbol(), endDate);
      return List.of();
    }

    OffsetDateTime startTime = prices.getLast().getPriceTime();
    OffsetDateTime endTime = prices.getFirst().getPriceTime();

    List<IndicatorValue> rows =
        indicatorValueRepository.findSeriesBetween(ticker.getTickerId(), startTime, endTime);

    if (rows.isEmpty()) {
      log.info(
          "No persisted indicators found for {}; computing on demand.", ticker.getTickerSymbol());
      indicatorCalculator.calculateForTicker(ticker);
      rows = indicatorValueRepository.findSeriesBetween(ticker.getTickerId(), startTime, endTime);
    }

    return IndicatorMapper.toSeries(rows, definitions);
  }
}
