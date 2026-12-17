package com.alphaflow.engine.downloaders;

import com.alphaflow.common.enums.Timeframe;
import com.alphaflow.engine.calculators.IntradayIndicatorCalculator;
import com.alphaflow.engine.configs.AngelOneConfig;
import com.alphaflow.engine.configs.MarketConfig;
import com.alphaflow.engine.downloaders.angelone.AngelOneClient;
import com.alphaflow.engine.downloaders.angelone.dtos.AngelOneCandle;
import com.alphaflow.engine.downloaders.angelone.dtos.AngelOneQuote;
import com.alphaflow.engine.services.TradingCalendarService;
import com.alphaflow.engine.utils.SchedulerUtils;
import com.alphaflow.persistence.entities.IntradayPrice;
import com.alphaflow.persistence.entities.LiveQuote;
import com.alphaflow.persistence.entities.Ticker;
import com.alphaflow.persistence.repositories.IntradayPriceRepository;
import com.alphaflow.persistence.repositories.LiveQuoteRepository;
import com.alphaflow.persistence.repositories.TickerRepository;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Component
@Slf4j
public class AngelOneDownloader {

  private final AngelOneConfig config;
  private final AngelOneClient client;
  private final IntradayPriceRepository intradayPriceRepository;
  private final TickerRepository tickerRepository;
  private final LiveQuoteRepository liveQuoteRepository;
  private final IntradayIndicatorCalculator intradayIndicatorCalculator;

  public AngelOneDownloader(
      AngelOneConfig config,
      AngelOneClient client,
      IntradayPriceRepository intradayPriceRepository,
      TickerRepository tickerRepository,
      LiveQuoteRepository liveQuoteRepository) {
    this(config, client, intradayPriceRepository, tickerRepository, liveQuoteRepository, null);
  }

  @Autowired
  public AngelOneDownloader(
      AngelOneConfig config,
      AngelOneClient client,
      IntradayPriceRepository intradayPriceRepository,
      TickerRepository tickerRepository,
      LiveQuoteRepository liveQuoteRepository,
      IntradayIndicatorCalculator intradayIndicatorCalculator) {
    this.config = config;
    this.client = client;
    this.intradayPriceRepository = intradayPriceRepository;
    this.tickerRepository = tickerRepository;
    this.liveQuoteRepository = liveQuoteRepository;
    this.intradayIndicatorCalculator = intradayIndicatorCalculator;
  }

  @Transactional(propagation = Propagation.REQUIRES_NEW)
  public synchronized int downloadAndPersistIntradayPrices() {
    log.info("Starting Angel One 15-minute intraday data download process...");

    Map<Ticker, OffsetDateTime> latestSavedTimes =
        intradayPriceRepository.findLatestPriceTimesForActiveTickers(Timeframe._15M.getValue());

    log.info("Found {} active Angel One tickers to sync.", latestSavedTimes.size());

    int totalNewlyIngestedRows = 0;
    List<Ticker> tickers = new ArrayList<>(latestSavedTimes.keySet());
    for (Ticker ticker : tickers) {
      ZoneId marketZone = MarketConfig.IST_ZONE;
      OffsetDateTime expectedCompletedTime =
          TradingCalendarService.getExpectedLatestCompletedCandleTime(
              ZonedDateTime.now(marketZone),
              config.getSessionStartTime(),
              config.getSessionEndTime(),
              15);

      OffsetDateTime latestSavedTime = latestSavedTimes.get(ticker);
      if (latestSavedTime == null || latestSavedTime.isBefore(expectedCompletedTime)) {
        int ingestedRows =
            downloadAndPersistForTicker(ticker, latestSavedTime, expectedCompletedTime);
        totalNewlyIngestedRows += ingestedRows;
      } else {
        log.info(
            "{}: up to date (latest saved: {}, expected: {}). Skipping.",
            ticker.getTickerSymbol(),
            latestSavedTime,
            expectedCompletedTime);
      }
    }

    log.info(
        "All Angel One 15-minute downloads completed! Total newly ingested rows: {}",
        totalNewlyIngestedRows);
    return totalNewlyIngestedRows;
  }

  private int downloadAndPersistForTicker(
      Ticker ticker, OffsetDateTime latestSavedTime, OffsetDateTime expectedCompletedTime) {
    OffsetDateTime chunkStart;
    if (latestSavedTime != null) {
      chunkStart = latestSavedTime;
    } else {
      chunkStart =
          config
              .getBackfillStartDate()
              .atTime(config.getSessionStartTime())
              .atZone(MarketConfig.IST_ZONE)
              .toOffsetDateTime();
    }

    OffsetDateTime effectiveMinTime =
        (latestSavedTime != null) ? latestSavedTime : OffsetDateTime.MIN;

    String exchange = MarketConfig.EXCHANGE_NSE;
    String token =
        (ticker.getToken() != null && !ticker.getToken().isBlank())
            ? ticker.getToken()
            : AngelOneClient.resolveToken(ticker.getTickerSymbol());
    int totalIngestedForTicker = 0;

    List<AngelOneCandle> candles =
        client.fetch15mCandles(exchange, token, chunkStart, expectedCompletedTime);

    if (!candles.isEmpty()) {
      Map<OffsetDateTime, IntradayPrice> toSaveMap = new LinkedHashMap<>();
      for (AngelOneCandle candle : candles) {
        if (candle.timestamp().isAfter(effectiveMinTime)
            && !candle.timestamp().isAfter(expectedCompletedTime)) {
          toSaveMap.putIfAbsent(
              candle.timestamp(),
              IntradayPrice.builder()
                  .ticker(ticker)
                  .timeframe(Timeframe._15M.getValue())
                  .priceTime(candle.timestamp())
                  .priceOpen(candle.open())
                  .priceHigh(candle.high())
                  .priceLow(candle.low())
                  .priceClose(candle.close())
                  .volume(candle.volume())
                  .build());
        }
      }

      List<IntradayPrice> toSave = new ArrayList<>(toSaveMap.values());
      if (!toSave.isEmpty()) {
        intradayPriceRepository.saveAll(toSave);
        totalIngestedForTicker = toSave.size();
        log.info(
            "Successfully synced {} new 15-minute candles for {}",
            toSave.size(),
            ticker.getTickerSymbol());
        if (intradayIndicatorCalculator != null) {
          intradayIndicatorCalculator.calculateForTicker(ticker);
        }
      } else {
        log.info(
            "No new 15-minute data points to save for ticker {} from {} to {}.",
            ticker.getTickerSymbol(),
            chunkStart,
            expectedCompletedTime);
      }
    } else {
      log.info(
          "No candle data returned for {} from {} to {}.",
          ticker.getTickerSymbol(),
          chunkStart,
          expectedCompletedTime);
    }

    return totalIngestedForTicker;
  }

  public List<LiveQuote> downloadLiveQuotes(OffsetDateTime currentTimestamp) {
    log.info("Starting Angel One live quote download process...");
    List<Ticker> activeTickers = tickerRepository.findByIsActiveTrue();
    List<LiveQuote> savedQuotes = new ArrayList<>();
    for (Ticker ticker : activeTickers) {
      Optional<LiveQuote> liveQuoteOptional =
          downloadAndPersistLiveQuoteForTicker(ticker, currentTimestamp);
      if (liveQuoteOptional.isPresent()) {
        savedQuotes.add(liveQuoteOptional.get());
      } else {
        log.warn("Skipping live quote update: no quote returned for {}", ticker.getTickerSymbol());
      }
    }
    log.info("Angel One live quote download completed. Persisted {} quotes.", savedQuotes.size());
    return savedQuotes;
  }

  public Optional<LiveQuote> downloadAndPersistLiveQuoteForTicker(
      Ticker ticker, OffsetDateTime currentTimestamp) {
    String symbolToken =
        (ticker.getToken() != null && !ticker.getToken().isBlank())
            ? ticker.getToken()
            : AngelOneClient.resolveToken(ticker.getTickerSymbol());
    Map<String, AngelOneQuote> marketQuotes =
        client.getMarketQuotes(MarketConfig.EXCHANGE_NSE, List.of(symbolToken));
    AngelOneQuote marketQuote = marketQuotes.get(symbolToken);
    if (marketQuote != null) {
      OffsetDateTime quoteTime =
          SchedulerUtils.parseQuoteTimestamp(marketQuote.timestamp(), currentTimestamp);
      Optional<LiveQuote> existingQuoteOptional = liveQuoteRepository.findByTicker(ticker);
      LiveQuote liveQuote;
      if (existingQuoteOptional.isPresent()) {
        liveQuote = existingQuoteOptional.get();
        liveQuote.setTicker(ticker);
        liveQuote.setLtp(marketQuote.lastPrice());
        liveQuote.setOpen(marketQuote.open());
        liveQuote.setHigh(marketQuote.high());
        liveQuote.setLow(marketQuote.low());
        liveQuote.setClose(marketQuote.close());
        liveQuote.setChangePercent(marketQuote.changePercent());
        liveQuote.setQuoteTime(quoteTime);
      } else {
        liveQuote =
            LiveQuote.builder()
                .ticker(ticker)
                .ltp(marketQuote.lastPrice())
                .open(marketQuote.open())
                .high(marketQuote.high())
                .low(marketQuote.low())
                .close(marketQuote.close())
                .changePercent(marketQuote.changePercent())
                .quoteTime(quoteTime)
                .build();
      }
      LiveQuote savedQuote = liveQuoteRepository.save(liveQuote);
      savedQuote.setTicker(ticker);
      return Optional.of(savedQuote);
    } else {
      return Optional.empty();
    }
  }
}
