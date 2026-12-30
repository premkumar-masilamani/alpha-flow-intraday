package com.alphaflow.engine.downloaders;

import com.alphaflow.common.enums.Timeframe;
import com.alphaflow.engine.configs.AngelOneConfig;
import com.alphaflow.engine.configs.AngelOneWebSocketConfig;
import com.alphaflow.engine.configs.MarketConfig;
import com.alphaflow.engine.downloaders.angelone.AngelOneClient;
import com.alphaflow.engine.downloaders.angelone.AngelOneLiveQuoteCache;
import com.alphaflow.engine.downloaders.angelone.AngelOneWebSocketClient;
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
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

@Component
@Slf4j
public class AngelOneDownloader {

  private static final int MAX_QUOTE_BATCH_SIZE = 50;

  private final AngelOneConfig config;
  private final AngelOneWebSocketConfig webSocketConfig;
  private final AngelOneClient client;
  private final AngelOneWebSocketClient webSocketClient;
  private final AngelOneLiveQuoteCache liveQuoteCache;
  private final IntradayPriceRepository intradayPriceRepository;
  private final TickerRepository tickerRepository;
  private final LiveQuoteRepository liveQuoteRepository;

  public AngelOneDownloader(
      AngelOneConfig config,
      AngelOneWebSocketConfig webSocketConfig,
      AngelOneClient client,
      AngelOneWebSocketClient webSocketClient,
      AngelOneLiveQuoteCache liveQuoteCache,
      IntradayPriceRepository intradayPriceRepository,
      TickerRepository tickerRepository,
      LiveQuoteRepository liveQuoteRepository) {
    this.config = config;
    this.webSocketConfig = webSocketConfig;
    this.client = client;
    this.webSocketClient = webSocketClient;
    this.liveQuoteCache = liveQuoteCache;
    this.intradayPriceRepository = intradayPriceRepository;
    this.tickerRepository = tickerRepository;
    this.liveQuoteRepository = liveQuoteRepository;
  }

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
      chunkStart = latestSavedTime.plusMinutes(15);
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
    if (!activeTickers.isEmpty()) {
      Map<Ticker, String> tickerTokens = resolveTickerTokens(activeTickers);
      Map<String, AngelOneQuote> quotesByToken = collectLiveQuotes(tickerTokens.values());
      if (!quotesByToken.isEmpty()) {
        List<LiveQuote> quotesToSave =
            mergeLiveQuotes(activeTickers, tickerTokens, quotesByToken, currentTimestamp);
        List<LiveQuote> savedQuotes = liveQuoteRepository.saveAll(quotesToSave);
        log.info(
            "Angel One live quote download completed. Persisted {} quotes.", savedQuotes.size());
        return savedQuotes;
      } else {
        log.warn("Skipping live quote update: no quotes returned for active tickers.");
        return List.of();
      }
    } else {
      log.info("No active tickers found for live quote download.");
      return List.of();
    }
  }

  private Map<Ticker, String> resolveTickerTokens(List<Ticker> activeTickers) {
    Map<Ticker, String> tickerTokens = new LinkedHashMap<>();
    for (Ticker ticker : activeTickers) {
      String symbolToken =
          StringUtils.isNotBlank(ticker.getToken())
              ? ticker.getToken()
              : AngelOneClient.resolveToken(ticker.getTickerSymbol());
      tickerTokens.put(ticker, symbolToken);
    }
    return tickerTokens;
  }

  private Map<String, AngelOneQuote> collectLiveQuotes(Collection<String> tokens) {
    List<String> allTokens = new ArrayList<>(tokens);
    webSocketClient.ensureConnected(allTokens);
    if (!webSocketClient.isConnected()) {
      log.error("Angel One WebSocket is disconnected; falling back to REST getMarketQuotes.");
    }
    Instant now = Instant.now();
    long staleThresholdSeconds = webSocketConfig.getStaleThresholdSeconds();
    Map<String, AngelOneQuote> quotesByToken = new LinkedHashMap<>();
    List<String> staleOrMissingTokens = new ArrayList<>();
    for (String token : allTokens) {
      Optional<AngelOneQuote> cachedQuote =
          liveQuoteCache.getFreshQuote(token, now, staleThresholdSeconds);
      if (cachedQuote.isPresent()) {
        quotesByToken.put(token, cachedQuote.get());
      } else {
        staleOrMissingTokens.add(token);
      }
    }
    if (!staleOrMissingTokens.isEmpty()) {
      log.warn(
          "Falling back to REST getMarketQuotes for {} stale or missing tokens.",
          staleOrMissingTokens.size());
      quotesByToken.putAll(fetchQuotesInBatches(staleOrMissingTokens));
    }
    return quotesByToken;
  }

  private Map<String, AngelOneQuote> fetchQuotesInBatches(List<String> allTokens) {
    Map<String, AngelOneQuote> quotesByToken = new LinkedHashMap<>();
    for (int i = 0; i < allTokens.size(); i += MAX_QUOTE_BATCH_SIZE) {
      int endIndex = Math.min(i + MAX_QUOTE_BATCH_SIZE, allTokens.size());
      List<String> tokenBatch = allTokens.subList(i, endIndex);
      quotesByToken.putAll(client.getMarketQuotes(MarketConfig.EXCHANGE_NSE, tokenBatch));
    }
    return quotesByToken;
  }

  private List<LiveQuote> mergeLiveQuotes(
      List<Ticker> activeTickers,
      Map<Ticker, String> tickerTokens,
      Map<String, AngelOneQuote> quotesByToken,
      OffsetDateTime currentTimestamp) {
    List<LiveQuote> existingQuotes = liveQuoteRepository.findByTickerIn(activeTickers);
    Map<Long, LiveQuote> existingByTickerId = new LinkedHashMap<>();
    for (LiveQuote existingQuote : existingQuotes) {
      existingByTickerId.put(existingQuote.getTicker().getTickerId(), existingQuote);
    }

    List<LiveQuote> quotesToSave = new ArrayList<>();
    for (Map.Entry<Ticker, String> entry : tickerTokens.entrySet()) {
      Ticker ticker = entry.getKey();
      String symbolToken = entry.getValue();
      AngelOneQuote marketQuote = quotesByToken.get(symbolToken);
      if (marketQuote != null) {
        OffsetDateTime quoteTime =
            SchedulerUtils.parseQuoteTimestamp(marketQuote.timestamp(), currentTimestamp);
        LiveQuote existingQuote = existingByTickerId.get(ticker.getTickerId());
        quotesToSave.add(buildOrUpdateLiveQuote(existingQuote, ticker, marketQuote, quoteTime));
      } else {
        log.warn("Skipping live quote update: no quote returned for {}", ticker.getTickerSymbol());
      }
    }
    return quotesToSave;
  }

  private LiveQuote buildOrUpdateLiveQuote(
      LiveQuote existingQuote, Ticker ticker, AngelOneQuote marketQuote, OffsetDateTime quoteTime) {
    if (existingQuote != null) {
      existingQuote.setTicker(ticker);
      existingQuote.setLtp(marketQuote.lastPrice());
      existingQuote.setOpen(marketQuote.open());
      existingQuote.setHigh(marketQuote.high());
      existingQuote.setLow(marketQuote.low());
      existingQuote.setClose(marketQuote.close());
      existingQuote.setChangePercent(marketQuote.changePercent());
      existingQuote.setQuoteTime(quoteTime);
      return existingQuote;
    } else {
      return LiveQuote.builder()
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
  }
}
