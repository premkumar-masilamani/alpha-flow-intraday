package com.alphaflow.api.services;

import com.alphaflow.api.dtos.IndicatorConfigDto;
import com.alphaflow.api.dtos.IndicatorSeriesDto;
import com.alphaflow.api.mappers.IndicatorMapper;
import com.alphaflow.common.enums.Timeframe;
import com.alphaflow.engine.calculators.IntradayIndicatorCalculator;
import com.alphaflow.engine.calculators.cache.IndicatorDefinitions;
import com.alphaflow.engine.configs.MarketConfig;
import com.alphaflow.persistence.entities.IndicatorDefinition;
import com.alphaflow.persistence.entities.IntradayIndicator;
import com.alphaflow.persistence.entities.IntradayPrice;
import com.alphaflow.persistence.entities.Ticker;
import com.alphaflow.persistence.repositories.IntradayIndicatorRepository;
import com.alphaflow.persistence.repositories.IntradayPriceRepository;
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
  private final IntradayPriceRepository intradayPriceRepository;
  private final IntradayIndicatorRepository intradayIndicatorRepository;
  private final IntradayIndicatorCalculator intradayIndicatorCalculator;

  public IndicatorService(
      IndicatorDefinitions indicatorDefinitions,
      IntradayPriceRepository intradayPriceRepository,
      IntradayIndicatorRepository intradayIndicatorRepository,
      IntradayIndicatorCalculator intradayIndicatorCalculator) {
    this.indicatorDefinitions = indicatorDefinitions;
    this.intradayPriceRepository = intradayPriceRepository;
    this.intradayIndicatorRepository = intradayIndicatorRepository;
    this.intradayIndicatorCalculator = intradayIndicatorCalculator;
  }

  public List<IndicatorConfigDto> getConfiguredIndicators() {
    List<IndicatorConfigDto> configs = new ArrayList<>();
    for (IndicatorDefinition definition : indicatorDefinitions.getDefinitions()) {
      configs.add(IndicatorMapper.toConfigDto(Timeframe._15M, definition));
    }
    return configs;
  }

  @Transactional
  public List<IndicatorSeriesDto> getIndicatorSeries(
      Ticker ticker, Timeframe timeframe, LocalDate endDate, int page, int size) {
    if (timeframe == Timeframe._15M) {
      log.debug(
          "Fetching {} indicators for ticker: {} up to {} (page={}, size={})",
          timeframe,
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
      List<IntradayPrice> prices =
          intradayPriceRepository.findLatestByTickerAndTimeframeAndEndDate(
              ticker, timeframe.getValue(), endDateTime, PageRequest.of(page, size));
      if (prices.isEmpty()) {
        log.debug(
            "No {} prices found for {} up to {}.", timeframe, ticker.getTickerSymbol(), endDate);
        return List.of();
      }

      OffsetDateTime startTime = prices.getLast().getPriceTime();
      OffsetDateTime endTime = prices.getFirst().getPriceTime();
      List<Long> indicatorIds =
          definitions.stream().map(IndicatorDefinition::getIndicatorDefinitionId).toList();

      List<IntradayIndicator> rows =
          intradayIndicatorRepository.findSeriesBetween(
              ticker, indicatorIds, timeframe.getValue(), startTime, endTime);

      if (rows.isEmpty()) {
        log.info(
            "No persisted {} indicators found for {}; computing on demand.",
            timeframe,
            ticker.getTickerSymbol());
        intradayIndicatorCalculator.calculateForTicker(ticker);
        rows =
            intradayIndicatorRepository.findSeriesBetween(
                ticker, indicatorIds, timeframe.getValue(), startTime, endTime);
      }

      return IndicatorMapper.toSeries(rows);
    } else {
      log.error("Unsupported timeframe for fetching indicator series: {}", timeframe);
      throw new IllegalArgumentException("Unsupported timeframe: " + timeframe);
    }
  }
}
