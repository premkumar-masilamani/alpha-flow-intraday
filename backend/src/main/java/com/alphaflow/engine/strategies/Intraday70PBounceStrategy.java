package com.alphaflow.engine.strategies;

import com.alphaflow.common.enums.Timeframe;
import com.alphaflow.engine.configs.MarketConfig;
import com.alphaflow.engine.dtos.PriceBar;
import com.alphaflow.engine.services.NotificationTemplateEngine;
import com.alphaflow.engine.services.TelegramNotificationService;
import com.alphaflow.engine.services.TradingCalendarService;
import com.alphaflow.engine.strategies.model.Intraday70PBounceStrategyState;
import com.alphaflow.engine.strategies.options.NiftyOptionSelectorService;
import com.alphaflow.engine.strategies.options.dtos.RecommendedOptionDto;
import com.alphaflow.engine.strategies.options.enums.OptionType;
import com.alphaflow.persistence.entities.IntradayPrice;
import com.alphaflow.persistence.entities.LiveQuote;
import com.alphaflow.persistence.entities.StrategyRun;
import com.alphaflow.persistence.entities.StrategyState;
import com.alphaflow.persistence.entities.Ticker;
import com.alphaflow.persistence.repositories.IntradayPriceRepository;
import com.alphaflow.persistence.repositories.StrategyRunRepository;
import com.alphaflow.persistence.repositories.StrategyStateRepository;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

@Component
@Slf4j
public class Intraday70PBounceStrategy {

  public static final String STRATEGY_NAME = "INTRADAY_70P_BOUNCE";
  public static final BigDecimal REBOUND_THRESHOLD_POINTS = new BigDecimal("70");
  private static final DateTimeFormatter DATE_TIME_FORMATTER =
      DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
  private static final DateTimeFormatter OPTION_EXPIRY_FORMATTER =
      DateTimeFormatter.ofPattern("dd-MMM-yyyy", Locale.ENGLISH);

  private final IntradayPriceRepository intradayPriceRepository;
  private final StrategyStateRepository strategyStateRepository;
  private final StrategyRunRepository strategyRunRepository;
  private final TelegramNotificationService notificationService;
  private final NiftyOptionSelectorService niftyOptionSelectorService;
  private final NotificationTemplateEngine notificationTemplateEngine;
  private final ObjectMapper objectMapper;
  private final ConcurrentMap<Long, Intraday70PBounceStrategyState> stateMap =
      new ConcurrentHashMap<>();

  public Intraday70PBounceStrategy(
      IntradayPriceRepository intradayPriceRepository,
      StrategyStateRepository strategyStateRepository,
      StrategyRunRepository strategyRunRepository,
      TelegramNotificationService notificationService,
      NiftyOptionSelectorService niftyOptionSelectorService,
      NotificationTemplateEngine notificationTemplateEngine,
      ObjectMapper objectMapper) {
    this.intradayPriceRepository = intradayPriceRepository;
    this.strategyStateRepository = strategyStateRepository;
    this.strategyRunRepository = strategyRunRepository;
    this.notificationService = notificationService;
    this.niftyOptionSelectorService = niftyOptionSelectorService;
    this.notificationTemplateEngine = notificationTemplateEngine;
    this.objectMapper = objectMapper;
  }

  public Intraday70PBounceStrategyState execute(Ticker ticker, LiveQuote liveQuote) {
    LocalDate sessionDate =
        liveQuote.getQuoteTime().atZoneSameInstant(MarketConfig.IST_ZONE).toLocalDate();

    Intraday70PBounceStrategyState state =
        stateMap.compute(
            ticker.getTickerId(),
            (tickerId, existingState) -> {
              if (existingState != null && sessionDate.equals(existingState.getSessionDate())) {
                return existingState;
              } else {
                return resolveStrategyState(ticker, sessionDate);
              }
            });

    if (state != null && state.getPreviousTradingDate() != null) {
      BigDecimal previousDayHigh = state.getPreviousDayHigh();
      BigDecimal previousDayLow = state.getPreviousDayLow();
      BigDecimal currentPrice = liveQuote.getLastPrice();

      evaluateBearCaseLive(ticker, liveQuote, state, currentPrice, previousDayLow);
      evaluateBullCaseLive(ticker, liveQuote, state, currentPrice, previousDayHigh);

      persistStrategyState(ticker, sessionDate, state);
      updateStrategyRun(ticker, sessionDate, liveQuote.getQuoteTime());
    }
    return state;
  }

  public Intraday70PBounceStrategyState replaySession(
      Ticker ticker, LocalDate sessionDate, List<IntradayPrice> sessionCandles) {
    Intraday70PBounceStrategyState state = resolveStrategyState(ticker, sessionDate);
    if (state != null && state.getPreviousTradingDate() != null) {
      for (IntradayPrice candle : sessionCandles) {
        evaluateBearCandle(ticker, candle, state);
        evaluateBullCandle(ticker, candle, state);
      }
      persistStrategyState(ticker, sessionDate, state);
      stateMap.put(ticker.getTickerId(), state);
    }
    return state;
  }

  private Intraday70PBounceStrategyState resolveStrategyState(
      Ticker ticker, LocalDate sessionDate) {
    Optional<StrategyState> existing =
        strategyStateRepository.findByStrategyNameAndTickerAndSessionDate(
            STRATEGY_NAME, ticker, sessionDate);
    if (existing.isPresent()) {
      return deserializeState(existing.get().getStateData());
    } else {
      Optional<PriceBar> previousDayData = fetchPreviousTradingDayData(ticker, sessionDate);
      if (previousDayData.isPresent()) {
        PriceBar priceBar = previousDayData.get();
        Intraday70PBounceStrategyState newState =
            new Intraday70PBounceStrategyState(
                sessionDate, priceBar.date(), priceBar.high(), priceBar.low());
        persistStrategyState(ticker, sessionDate, newState);
        return newState;
      } else {
        return new Intraday70PBounceStrategyState(sessionDate);
      }
    }
  }

  private void persistStrategyState(
      Ticker ticker, LocalDate sessionDate, Intraday70PBounceStrategyState state) {
    Map<String, Object> stateData = serializeState(state);
    boolean notificationSent =
        Boolean.TRUE.equals(state.getBearBreachNotificationSent())
            || Boolean.TRUE.equals(state.getBearReversalNotificationSent())
            || Boolean.TRUE.equals(state.getBullBreachNotificationSent())
            || Boolean.TRUE.equals(state.getBullReversalNotificationSent());

    StrategyState strategyState =
        strategyStateRepository
            .findByStrategyNameAndTickerAndSessionDate(STRATEGY_NAME, ticker, sessionDate)
            .orElseGet(
                () ->
                    StrategyState.builder()
                        .strategyName(STRATEGY_NAME)
                        .ticker(ticker)
                        .sessionDate(sessionDate)
                        .notificationSent(notificationSent)
                        .stateData(stateData)
                        .createdAt(OffsetDateTime.now())
                        .updatedAt(OffsetDateTime.now())
                        .build());

    strategyState.setStateData(stateData);
    strategyState.setNotificationSent(notificationSent);
    strategyState.setUpdatedAt(OffsetDateTime.now());
    strategyStateRepository.save(strategyState);
  }

  private Map<String, Object> serializeState(Intraday70PBounceStrategyState state) {
    return objectMapper.convertValue(state, new TypeReference<Map<String, Object>>() {});
  }

  private Intraday70PBounceStrategyState deserializeState(Map<String, Object> stateData) {
    if (stateData != null && !stateData.isEmpty()) {
      return objectMapper.convertValue(stateData, Intraday70PBounceStrategyState.class);
    } else {
      return new Intraday70PBounceStrategyState();
    }
  }

  private Optional<PriceBar> fetchPreviousTradingDayData(Ticker ticker, LocalDate sessionDate) {
    LocalDate previousTradingDate = TradingCalendarService.getPreviousTradingDay(sessionDate);

    ZoneId zoneId = MarketConfig.IST_ZONE;
    OffsetDateTime startOfDay = previousTradingDate.atStartOfDay(zoneId).toOffsetDateTime();
    OffsetDateTime endOfDay =
        previousTradingDate.atTime(LocalTime.MAX).atZone(zoneId).toOffsetDateTime();

    List<IntradayPrice> prices =
        intradayPriceRepository.findByTickerAndTimeframeAndPriceTimeBetweenOrderByPriceTimeAsc(
            ticker, Timeframe._15M.getValue(), startOfDay, endOfDay);

    if (!prices.isEmpty()) {
      BigDecimal high =
          prices.stream()
              .map(IntradayPrice::getPriceHigh)
              .max(BigDecimal::compareTo)
              .orElse(BigDecimal.ZERO);
      BigDecimal low =
          prices.stream()
              .map(IntradayPrice::getPriceLow)
              .min(BigDecimal::compareTo)
              .orElse(BigDecimal.ZERO);
      BigDecimal open = prices.getFirst().getPriceOpen();
      BigDecimal close = prices.getLast().getPriceClose();
      BigDecimal volume =
          prices.stream()
              .map(IntradayPrice::getVolume)
              .reduce(BigDecimal.ZERO, BigDecimal::add);

      return Optional.of(new PriceBar(previousTradingDate, open, high, low, close, volume));
    } else {
      log.warn(
          "Skipping {} evaluation for {}: no prior intraday prices found on or before {}",
          STRATEGY_NAME,
          ticker.getTickerSymbol(),
          previousTradingDate);
      return Optional.empty();
    }
  }

  private void evaluateBearCaseLive(
      Ticker ticker,
      LiveQuote liveQuote,
      Intraday70PBounceStrategyState state,
      BigDecimal currentPrice,
      BigDecimal previousDayLow) {
    if (!Boolean.TRUE.equals(state.getBearBreachDetected())) {
      if (currentPrice.compareTo(previousDayLow) < 0) {
        state.setBearBreachDetected(true);
        state.setBearBreachTime(liveQuote.getQuoteTime());
        state.setBearLowestPrice(currentPrice);
        boolean sent =
            dispatchNotification(buildBearBreachMessage(ticker, liveQuote, previousDayLow));
        state.setBearBreachNotificationSent(sent);
      }
    } else if (!Boolean.TRUE.equals(state.getBearReversalDetected())) {
      if (currentPrice.compareTo(state.getBearLowestPrice()) < 0) {
        state.setBearLowestPrice(currentPrice);
      } else if (currentPrice.compareTo(state.getBearLowestPrice().add(REBOUND_THRESHOLD_POINTS))
          >= 0) {
        LocalDate sessionDate = state.getSessionDate();
        Optional<RecommendedOptionDto> recommendedOption =
            fetchOptionRecommendation(ticker, currentPrice, OptionType.PUT, sessionDate);
        recommendedOption.ifPresent(opt -> state.setBearRecommendedOption(opt.tradingSymbol()));
        state.setBearReversalDetected(true);
        state.setBearReversalTime(liveQuote.getQuoteTime());
        state.setBearReversalPrice(currentPrice);
        boolean sent =
            dispatchNotification(
                buildBearReversalMessage(
                    ticker,
                    liveQuote,
                    state.getBearLowestPrice(),
                    previousDayLow,
                    recommendedOption));
        state.setBearReversalNotificationSent(sent);
      }
    }
  }

  private void evaluateBearCandle(
      Ticker ticker, IntradayPrice candle, Intraday70PBounceStrategyState state) {
    BigDecimal previousDayLow = state.getPreviousDayLow();
    if (!Boolean.TRUE.equals(state.getBearBreachDetected())) {
      if (candle.getPriceLow().compareTo(previousDayLow) < 0) {
        state.setBearBreachDetected(true);
        state.setBearBreachTime(candle.getPriceTime());
        state.setBearLowestPrice(candle.getPriceLow());
        state.setBearBreachNotificationSent(false);
      }
    } else if (!Boolean.TRUE.equals(state.getBearReversalDetected())) {
      if (candle.getPriceLow().compareTo(state.getBearLowestPrice()) < 0) {
        state.setBearLowestPrice(candle.getPriceLow());
      }
      if (candle.getPriceHigh().compareTo(state.getBearLowestPrice().add(REBOUND_THRESHOLD_POINTS))
          >= 0) {
        state.setBearReversalDetected(true);
        state.setBearReversalTime(candle.getPriceTime());
        state.setBearReversalPrice(candle.getPriceHigh());
        state.setBearReversalNotificationSent(false);
        Optional<RecommendedOptionDto> recommendedOption =
            fetchOptionRecommendation(
                ticker, candle.getPriceHigh(), OptionType.PUT, state.getSessionDate());
        recommendedOption.ifPresent(opt -> state.setBearRecommendedOption(opt.tradingSymbol()));
      }
    }
  }

  private void evaluateBullCaseLive(
      Ticker ticker,
      LiveQuote liveQuote,
      Intraday70PBounceStrategyState state,
      BigDecimal currentPrice,
      BigDecimal previousDayHigh) {
    if (!Boolean.TRUE.equals(state.getBullBreachDetected())) {
      if (currentPrice.compareTo(previousDayHigh) > 0) {
        state.setBullBreachDetected(true);
        state.setBullBreachTime(liveQuote.getQuoteTime());
        state.setBullHighestPrice(currentPrice);
        boolean sent =
            dispatchNotification(buildBullBreachMessage(ticker, liveQuote, previousDayHigh));
        state.setBullBreachNotificationSent(sent);
      }
    } else if (!Boolean.TRUE.equals(state.getBullReversalDetected())) {
      if (currentPrice.compareTo(state.getBullHighestPrice()) > 0) {
        state.setBullHighestPrice(currentPrice);
      } else if (currentPrice.compareTo(
              state.getBullHighestPrice().subtract(REBOUND_THRESHOLD_POINTS))
          <= 0) {
        LocalDate sessionDate = state.getSessionDate();
        Optional<RecommendedOptionDto> recommendedOption =
            fetchOptionRecommendation(ticker, currentPrice, OptionType.CALL, sessionDate);
        recommendedOption.ifPresent(opt -> state.setBullRecommendedOption(opt.tradingSymbol()));
        state.setBullReversalDetected(true);
        state.setBullReversalTime(liveQuote.getQuoteTime());
        state.setBullReversalPrice(currentPrice);
        boolean sent =
            dispatchNotification(
                buildBullReversalMessage(
                    ticker,
                    liveQuote,
                    state.getBullHighestPrice(),
                    previousDayHigh,
                    recommendedOption));
        state.setBullReversalNotificationSent(sent);
      }
    }
  }

  private void evaluateBullCandle(
      Ticker ticker, IntradayPrice candle, Intraday70PBounceStrategyState state) {
    BigDecimal previousDayHigh = state.getPreviousDayHigh();
    if (!Boolean.TRUE.equals(state.getBullBreachDetected())) {
      if (candle.getPriceHigh().compareTo(previousDayHigh) > 0) {
        state.setBullBreachDetected(true);
        state.setBullBreachTime(candle.getPriceTime());
        state.setBullHighestPrice(candle.getPriceHigh());
        state.setBullBreachNotificationSent(false);
      }
    } else if (!Boolean.TRUE.equals(state.getBullReversalDetected())) {
      if (candle.getPriceHigh().compareTo(state.getBullHighestPrice()) > 0) {
        state.setBullHighestPrice(candle.getPriceHigh());
      }
      if (candle.getPriceLow().compareTo(
              state.getBullHighestPrice().subtract(REBOUND_THRESHOLD_POINTS))
          <= 0) {
        state.setBullReversalDetected(true);
        state.setBullReversalTime(candle.getPriceTime());
        state.setBullReversalPrice(candle.getPriceLow());
        state.setBullReversalNotificationSent(false);
        Optional<RecommendedOptionDto> recommendedOption =
            fetchOptionRecommendation(
                ticker, candle.getPriceLow(), OptionType.CALL, state.getSessionDate());
        recommendedOption.ifPresent(opt -> state.setBullRecommendedOption(opt.tradingSymbol()));
      }
    }
  }

  private void updateStrategyRun(
      Ticker ticker, LocalDate sessionDate, OffsetDateTime processedTime) {
    StrategyRun strategyRun =
        strategyRunRepository
            .findByStrategyNameAndTicker(STRATEGY_NAME, ticker)
            .orElseGet(
                () ->
                    StrategyRun.builder()
                        .strategyName(STRATEGY_NAME)
                        .ticker(ticker)
                        .lastRunDate(sessionDate)
                        .lastProcessedTime(processedTime)
                        .status("COMPLETED")
                        .updatedAt(OffsetDateTime.now())
                        .build());

    strategyRun.setLastRunDate(sessionDate);
    strategyRun.setLastProcessedTime(processedTime);
    strategyRun.setStatus("COMPLETED");
    strategyRun.setUpdatedAt(OffsetDateTime.now());
    strategyRunRepository.save(strategyRun);
  }

  private Optional<RecommendedOptionDto> fetchOptionRecommendation(
      Ticker ticker, BigDecimal spotPrice, OptionType optionType, LocalDate sessionDate) {
    try {
      return niftyOptionSelectorService.selectBestOption(
          ticker, spotPrice, optionType, sessionDate);
    } catch (Exception exception) {
      log.error(
          "Error selecting option recommendation for {}: {}",
          ticker.getTickerSymbol(),
          exception.getMessage(),
          exception);
      return Optional.empty();
    }
  }

  private boolean dispatchNotification(String message) {
    try {
      return notificationService.sendNotification(message);
    } catch (Exception exception) {
      log.error("Failed to send Telegram alert: {}", exception.getMessage(), exception);
      return false;
    }
  }

  public String buildBearBreachMessage(
      Ticker ticker, LiveQuote liveQuote, BigDecimal previousDayLow) {
    Map<String, String> variables =
        Map.ofEntries(
            Map.entry("ticker", TelegramNotificationService.escape(ticker.getTickerSymbol())),
            Map.entry(
                "spotPrice",
                TelegramNotificationService.escape(formatPrice(liveQuote.getLastPrice()))),
            Map.entry(
                "previousDayLow",
                TelegramNotificationService.escape(formatPrice(previousDayLow))),
            Map.entry(
                "timestamp",
                TelegramNotificationService.escape(formatTimestamp(liveQuote.getQuoteTime()))));
    return notificationTemplateEngine.render("notifications/bear_breach.md", variables);
  }

  public String buildBearReversalMessage(
      Ticker ticker,
      LiveQuote liveQuote,
      BigDecimal lowestPrice,
      BigDecimal previousDayLow,
      Optional<RecommendedOptionDto> recommendedOption) {
    BigDecimal reboundPoints = liveQuote.getLastPrice().subtract(lowestPrice);
    Map<String, String> variables =
        Map.ofEntries(
            Map.entry("ticker", TelegramNotificationService.escape(ticker.getTickerSymbol())),
            Map.entry(
                "spotPrice",
                TelegramNotificationService.escape(formatPrice(liveQuote.getLastPrice()))),
            Map.entry("dayLow", TelegramNotificationService.escape(formatPrice(lowestPrice))),
            Map.entry(
                "reboundPoints", TelegramNotificationService.escape(formatPrice(reboundPoints))),
            Map.entry(
                "previousDayLow",
                TelegramNotificationService.escape(formatPrice(previousDayLow))),
            Map.entry(
                "timestamp",
                TelegramNotificationService.escape(formatTimestamp(liveQuote.getQuoteTime()))),
            Map.entry(
                "optionDetails", buildOptionDetailsMessage(recommendedOption, OptionType.PUT)));
    return notificationTemplateEngine.render("notifications/bear_reversal.md", variables);
  }

  public String buildBullBreachMessage(
      Ticker ticker, LiveQuote liveQuote, BigDecimal previousDayHigh) {
    Map<String, String> variables =
        Map.ofEntries(
            Map.entry("ticker", TelegramNotificationService.escape(ticker.getTickerSymbol())),
            Map.entry(
                "spotPrice",
                TelegramNotificationService.escape(formatPrice(liveQuote.getLastPrice()))),
            Map.entry(
                "previousDayHigh",
                TelegramNotificationService.escape(formatPrice(previousDayHigh))),
            Map.entry(
                "timestamp",
                TelegramNotificationService.escape(formatTimestamp(liveQuote.getQuoteTime()))));
    return notificationTemplateEngine.render("notifications/bull_breach.md", variables);
  }

  public String buildBullReversalMessage(
      Ticker ticker,
      LiveQuote liveQuote,
      BigDecimal highestPrice,
      BigDecimal previousDayHigh,
      Optional<RecommendedOptionDto> recommendedOption) {
    BigDecimal pullbackPoints = highestPrice.subtract(liveQuote.getLastPrice());
    Map<String, String> variables =
        Map.ofEntries(
            Map.entry("ticker", TelegramNotificationService.escape(ticker.getTickerSymbol())),
            Map.entry(
                "spotPrice",
                TelegramNotificationService.escape(formatPrice(liveQuote.getLastPrice()))),
            Map.entry("dayHigh", TelegramNotificationService.escape(formatPrice(highestPrice))),
            Map.entry(
                "pullbackPoints",
                TelegramNotificationService.escape(formatPrice(pullbackPoints))),
            Map.entry(
                "previousDayHigh",
                TelegramNotificationService.escape(formatPrice(previousDayHigh))),
            Map.entry(
                "timestamp",
                TelegramNotificationService.escape(formatTimestamp(liveQuote.getQuoteTime()))),
            Map.entry(
                "optionDetails", buildOptionDetailsMessage(recommendedOption, OptionType.CALL)));
    return notificationTemplateEngine.render("notifications/bull_reversal.md", variables);
  }

  private String buildOptionDetailsMessage(
      Optional<RecommendedOptionDto> recommendedOptionOptional, OptionType optionType) {
    if (recommendedOptionOptional.isPresent()) {
      RecommendedOptionDto option = recommendedOptionOptional.get();
      String action = optionType == OptionType.PUT ? "BUY PUT" : "BUY CALL";

      final String expiryStr =
          option.expiryDate().format(OPTION_EXPIRY_FORMATTER).toUpperCase(Locale.ENGLISH)
              + " ("
              + option.daysToExpiry()
              + " DTE)";

      Map<String, String> variables =
          Map.ofEntries(
              Map.entry("action", TelegramNotificationService.escape(action)),
              Map.entry("contract", TelegramNotificationService.escape(option.tradingSymbol())),
              Map.entry(
                  "strikePrice",
                  TelegramNotificationService.escape(formatPrice(option.strikePrice()))),
              Map.entry("expiry", TelegramNotificationService.escape(expiryStr)),
              Map.entry(
                  "lastPrice", TelegramNotificationService.escape(formatPrice(option.lastPrice()))),
              Map.entry(
                  "intrinsicValue",
                  TelegramNotificationService.escape(formatPrice(option.intrinsicValue()))),
              Map.entry(
                  "timeValue",
                  TelegramNotificationService.escape(formatPrice(option.timeValue()))));

      return notificationTemplateEngine.render("notifications/option_details.md", variables);
    } else {
      return notificationTemplateEngine.render("notifications/option_fallback.md", Map.of());
    }
  }

  private String formatPrice(BigDecimal price) {
    return price.stripTrailingZeros().toPlainString();
  }

  private String formatTimestamp(OffsetDateTime timestamp) {
    return timestamp.atZoneSameInstant(MarketConfig.IST_ZONE).format(DATE_TIME_FORMATTER);
  }
}
