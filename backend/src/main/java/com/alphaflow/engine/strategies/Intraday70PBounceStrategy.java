package com.alphaflow.engine.strategies;

import com.alphaflow.common.enums.Timeframe;
import com.alphaflow.engine.configs.MarketConfig;
import com.alphaflow.engine.dtos.PriceBar;
import com.alphaflow.engine.services.NotificationTemplateEngine;
import com.alphaflow.engine.services.TelegramNotificationService;
import com.alphaflow.engine.services.TradingCalendarService;
import com.alphaflow.engine.strategies.enums.StrategyTickerScope;
import com.alphaflow.engine.strategies.model.Intraday70PBounceStrategyState;
import com.alphaflow.engine.strategies.options.NiftyOptionSelectorService;
import com.alphaflow.engine.strategies.options.dtos.RecommendedOptionDto;
import com.alphaflow.engine.strategies.options.enums.OptionType;
import com.alphaflow.persistence.entities.IntradayPrice;
import com.alphaflow.persistence.entities.LiveQuote;
import com.alphaflow.persistence.entities.StrategyRun;
import com.alphaflow.persistence.entities.Ticker;
import com.alphaflow.persistence.repositories.IntradayPriceRepository;
import com.alphaflow.persistence.repositories.StrategyRunRepository;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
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
public class Intraday70PBounceStrategy implements Strategy {

  private static final String STRATEGY_NAME = "INTRADAY_70P_BOUNCE";
  private static final String DIRECTION_BEAR = "BEAR";
  private static final String DIRECTION_BULL = "BULL";
  private static final StrategyTickerScope TICKER_SCOPE = StrategyTickerScope.INDICES;
  private static final boolean REPLAY_ELIGIBLE = false;
  private static final BigDecimal REBOUND_THRESHOLD_POINTS = new BigDecimal("70");
  private static final LocalTime EXIT_WINDOW_START = LocalTime.of(15, 15);
  private static final LocalTime EXIT_WINDOW_END = LocalTime.of(15, 30);
  private static final DateTimeFormatter DATE_TIME_FORMATTER =
      DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
  private static final DateTimeFormatter OPTION_EXPIRY_FORMATTER =
      DateTimeFormatter.ofPattern("dd-MMM-yyyy", Locale.ENGLISH);

  private final IntradayPriceRepository intradayPriceRepository;
  private final StrategyRunRepository strategyRunRepository;
  private final TelegramNotificationService notificationService;
  private final NiftyOptionSelectorService niftyOptionSelectorService;
  private final NotificationTemplateEngine notificationTemplateEngine;
  private final ObjectMapper objectMapper;
  private final TradeReturnCalculator tradeReturnCalculator;
  private final ConcurrentMap<Long, Intraday70PBounceStrategyState> stateMap =
      new ConcurrentHashMap<>();

  public Intraday70PBounceStrategy(
      IntradayPriceRepository intradayPriceRepository,
      StrategyRunRepository strategyRunRepository,
      TelegramNotificationService notificationService,
      NiftyOptionSelectorService niftyOptionSelectorService,
      NotificationTemplateEngine notificationTemplateEngine,
      ObjectMapper objectMapper,
      TradeReturnCalculator tradeReturnCalculator) {
    this.intradayPriceRepository = intradayPriceRepository;
    this.strategyRunRepository = strategyRunRepository;
    this.notificationService = notificationService;
    this.niftyOptionSelectorService = niftyOptionSelectorService;
    this.notificationTemplateEngine = notificationTemplateEngine;
    this.objectMapper = objectMapper;
    this.tradeReturnCalculator = tradeReturnCalculator;
  }

  @Override
  public String getStrategyName() {
    return STRATEGY_NAME;
  }

  @Override
  public StrategyTickerScope getTickerScope() {
    return TICKER_SCOPE;
  }

  @Override
  public boolean isReplayEligible() {
    return REPLAY_ELIGIBLE;
  }

  public BigDecimal getReboundThresholdPoints() {
    return REBOUND_THRESHOLD_POINTS;
  }

  @Override
  public void execute(Ticker ticker, LiveQuote liveQuote) {
    if (isEligibleTicker(ticker)) {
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
        evaluateEndOfDayExits(ticker, liveQuote, state, currentPrice);

        if (hasEntryOrExit(state)) {
          persistStrategyRun(ticker, sessionDate, state);
        }
      } else {
        log.debug(
            "Skipping {} evaluation for {} on {}: previous trading date unavailable.",
            STRATEGY_NAME,
            ticker.getTickerSymbol(),
            sessionDate);
      }
    } else {
      log.debug(
          "Skipping {} for ticker {}: unsupported ticker scope (requires {}).",
          STRATEGY_NAME,
          ticker != null ? ticker.getTickerSymbol() : "null",
          TICKER_SCOPE);
    }
  }

  @Override
  public void replaySession(
      Ticker ticker, LocalDate sessionDate, List<IntradayPrice> sessionCandles) {
    log.debug(
        "Skipping {} replay for ticker {} on {}: strategy is not eligible for historical replay.",
        STRATEGY_NAME,
        ticker != null ? ticker.getTickerSymbol() : "null",
        sessionDate);
  }

  private boolean isEligibleTicker(Ticker ticker) {
    return ticker != null && getTickerScope().supports(ticker.getTickerType());
  }

  private Intraday70PBounceStrategyState resolveStrategyState(
      Ticker ticker, LocalDate sessionDate) {
    List<StrategyRun> existingRuns =
        strategyRunRepository.findByStrategyNameAndTickerAndEntryDate(
            STRATEGY_NAME, ticker, sessionDate);
    if (!existingRuns.isEmpty()) {
      log.debug(
          "Resuming {} state from {} persisted StrategyRun(s) for {} on {}.",
          STRATEGY_NAME,
          existingRuns.size(),
          ticker.getTickerSymbol(),
          sessionDate);
      return restoreStateFromRuns(sessionDate, existingRuns);
    } else {
      Optional<PriceBar> previousDayData = fetchPreviousTradingDayData(ticker, sessionDate);
      if (previousDayData.isPresent()) {
        PriceBar priceBar = previousDayData.get();
        log.info(
            "Initialized {} state for {} on {}: PDH={}, PDL={}",
            STRATEGY_NAME,
            ticker.getTickerSymbol(),
            sessionDate,
            priceBar.high(),
            priceBar.low());
        return new Intraday70PBounceStrategyState(
            sessionDate, priceBar.date(), priceBar.high(), priceBar.low());
      } else {
        return new Intraday70PBounceStrategyState(sessionDate);
      }
    }
  }

  private Intraday70PBounceStrategyState restoreStateFromRuns(
      LocalDate sessionDate, List<StrategyRun> existingRuns) {
    Intraday70PBounceStrategyState restored = new Intraday70PBounceStrategyState(sessionDate);
    for (StrategyRun run : existingRuns) {
      Map<String, Object> runState = run.getState();
      if (restored.getPreviousTradingDate() == null
          && runState.get("previousTradingDate") != null) {
        restored.setPreviousTradingDate(
            objectMapper.convertValue(runState.get("previousTradingDate"), LocalDate.class));
        restored.setPreviousDayHigh(
            objectMapper.convertValue(runState.get("previousDayHigh"), BigDecimal.class));
        restored.setPreviousDayLow(
            objectMapper.convertValue(runState.get("previousDayLow"), BigDecimal.class));
      }
      if (DIRECTION_BEAR.equals(run.getDirection())) {
        restored.setBearBreachDetected(true);
        restored.setBearReversalDetected(true);
        restored.setBearReversalPrice(run.getEntryPrice());
        restored.setBearReversalTime(
            objectMapper.convertValue(runState.get("entryTime"), OffsetDateTime.class));
        restored.setBearBreachTime(
            objectMapper.convertValue(runState.get("breachTime"), OffsetDateTime.class));
        restored.setBearLowestPrice(
            objectMapper.convertValue(runState.get("extremePrice"), BigDecimal.class));
        restored.setBearRecommendedOption((String) runState.get("recommendedOption"));
        restored.setBearReversalNotificationSent(
            Boolean.TRUE.equals(runState.get("reversalNotificationSent")));
        restored.setBearExitNotificationSent(
            Boolean.TRUE.equals(runState.get("exitNotificationSent")));
        restored.setBearExitPrice(run.getExitPrice());
        restored.setBearExitTime(
            objectMapper.convertValue(runState.get("exitTime"), OffsetDateTime.class));
      } else if (DIRECTION_BULL.equals(run.getDirection())) {
        restored.setBullBreachDetected(true);
        restored.setBullReversalDetected(true);
        restored.setBullReversalPrice(run.getEntryPrice());
        restored.setBullReversalTime(
            objectMapper.convertValue(runState.get("entryTime"), OffsetDateTime.class));
        restored.setBullBreachTime(
            objectMapper.convertValue(runState.get("breachTime"), OffsetDateTime.class));
        restored.setBullHighestPrice(
            objectMapper.convertValue(runState.get("extremePrice"), BigDecimal.class));
        restored.setBullRecommendedOption((String) runState.get("recommendedOption"));
        restored.setBullReversalNotificationSent(
            Boolean.TRUE.equals(runState.get("reversalNotificationSent")));
        restored.setBullExitNotificationSent(
            Boolean.TRUE.equals(runState.get("exitNotificationSent")));
        restored.setBullExitPrice(run.getExitPrice());
        restored.setBullExitTime(
            objectMapper.convertValue(runState.get("exitTime"), OffsetDateTime.class));
      }
    }
    return restored;
  }

  private boolean hasEntryOrExit(Intraday70PBounceStrategyState state) {
    return Boolean.TRUE.equals(state.getBearReversalDetected())
        || Boolean.TRUE.equals(state.getBullReversalDetected());
  }

  private void persistStrategyRun(
      Ticker ticker, LocalDate sessionDate, Intraday70PBounceStrategyState state) {
    if (Boolean.TRUE.equals(state.getBearReversalDetected())) {
      persistDirectionTrade(
          ticker,
          sessionDate,
          DIRECTION_BEAR,
          state.getBearReversalPrice(),
          state.getBearReversalTime(),
          state.getBearExitPrice(),
          state.getBearExitTime(),
          state.getBearBreachTime(),
          state.getBearLowestPrice(),
          state.getBearRecommendedOption(),
          Boolean.TRUE.equals(state.getBearReversalNotificationSent()),
          Boolean.TRUE.equals(state.getBearExitNotificationSent()),
          state);
    }
    if (Boolean.TRUE.equals(state.getBullReversalDetected())) {
      persistDirectionTrade(
          ticker,
          sessionDate,
          DIRECTION_BULL,
          state.getBullReversalPrice(),
          state.getBullReversalTime(),
          state.getBullExitPrice(),
          state.getBullExitTime(),
          state.getBullBreachTime(),
          state.getBullHighestPrice(),
          state.getBullRecommendedOption(),
          Boolean.TRUE.equals(state.getBullReversalNotificationSent()),
          Boolean.TRUE.equals(state.getBullExitNotificationSent()),
          state);
    }
  }

  private void persistDirectionTrade(
      Ticker ticker,
      LocalDate sessionDate,
      String direction,
      BigDecimal entryPrice,
      OffsetDateTime entryTime,
      BigDecimal exitPrice,
      OffsetDateTime exitTime,
      OffsetDateTime breachTime,
      BigDecimal extremePrice,
      String recommendedOption,
      boolean reversalNotificationSent,
      boolean exitNotificationSent,
      Intraday70PBounceStrategyState state) {
    Map<String, Object> tradeState = new LinkedHashMap<>();
    tradeState.put("previousTradingDate", state.getPreviousTradingDate());
    tradeState.put("previousDayHigh", state.getPreviousDayHigh());
    tradeState.put("previousDayLow", state.getPreviousDayLow());
    tradeState.put("breachTime", breachTime);
    tradeState.put("extremePrice", extremePrice);
    tradeState.put("entryTime", entryTime);
    tradeState.put("exitTime", exitTime);
    tradeState.put("recommendedOption", recommendedOption);
    tradeState.put("reversalNotificationSent", reversalNotificationSent);
    tradeState.put("exitNotificationSent", exitNotificationSent);
    Map<String, Object> serializedState =
        objectMapper.convertValue(tradeState, new TypeReference<Map<String, Object>>() {});

    boolean isClosed = exitTime != null;
    boolean notification = reversalNotificationSent || exitNotificationSent;

    StrategyRun strategyRun =
        strategyRunRepository
            .findByStrategyNameAndTickerAndEntryDateAndDirection(
                STRATEGY_NAME, ticker, sessionDate, direction)
            .orElseGet(() ->
                StrategyRun.builder()
                    .strategyName(STRATEGY_NAME)
                    .ticker(ticker)
                    .entryDate(sessionDate)
                    .direction(direction)
                    .entryPrice(entryPrice)
                    .investedAmount(
                        tradeReturnCalculator.resolveEntryCapital(STRATEGY_NAME, ticker))
                    .build());

    strategyRun.setEntryPrice(entryPrice);
    strategyRun.setExitDate(isClosed ? sessionDate : null);
    strategyRun.setExitPrice(exitPrice);
    if (isClosed) {
      BigDecimal investedAmount =
          strategyRun.getInvestedAmount() != null
              ? strategyRun.getInvestedAmount()
              : tradeReturnCalculator.resolveEntryCapital(STRATEGY_NAME, ticker);
      BigDecimal finalAmount =
          tradeReturnCalculator.calculateFinalAmount(
              investedAmount, entryPrice, exitPrice, direction);
      BigDecimal returnPct =
          tradeReturnCalculator.calculateCagrPct(STRATEGY_NAME, ticker, sessionDate, finalAmount);
      strategyRun.setInvestedAmount(investedAmount);
      strategyRun.setFinalAmount(finalAmount);
      strategyRun.setReturnPct(returnPct);
    }
    strategyRun.setNotification(notification);
    strategyRun.setState(serializedState);
    strategyRunRepository.save(strategyRun);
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
          prices.stream().map(IntradayPrice::getVolume).reduce(BigDecimal.ZERO, BigDecimal::add);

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
        log.info(
            "{} BEAR BREACH detected for {}: price={} < PDL={}",
            STRATEGY_NAME,
            ticker.getTickerSymbol(),
            currentPrice,
            previousDayLow);
        state.setBearBreachDetected(true);
        state.setBearBreachTime(liveQuote.getQuoteTime());
        state.setBearLowestPrice(currentPrice);
      }
    } else if (!Boolean.TRUE.equals(state.getBearReversalDetected())) {
      if (currentPrice.compareTo(state.getBearLowestPrice()) < 0) {
        state.setBearLowestPrice(currentPrice);
      } else if (currentPrice.compareTo(state.getBearLowestPrice().add(REBOUND_THRESHOLD_POINTS))
          >= 0) {
        LocalDate sessionDate = state.getSessionDate();
        log.info(
            "{} BEAR REVERSAL triggered for {}: price={} rebounded >= {} from low={}",
            STRATEGY_NAME,
            ticker.getTickerSymbol(),
            currentPrice,
            REBOUND_THRESHOLD_POINTS,
            state.getBearLowestPrice());
        Optional<RecommendedOptionDto> recommendedOption =
            fetchOptionRecommendation(ticker, currentPrice, OptionType.PUT, sessionDate);
        recommendedOption.ifPresent(opt -> state.setBearRecommendedOption(opt.tradingSymbol()));
        state.setBearReversalDetected(true);
        state.setBearReversalTime(liveQuote.getQuoteTime());
        state.setBearReversalPrice(currentPrice);
        boolean sent =
            dispatchNotification(
                buildEntryMessage(
                    ticker,
                    liveQuote,
                    "BULLISH REVERSAL",
                    "70-Point Reversal from Low",
                    "Previous Day Low",
                    previousDayLow,
                    "Today Low",
                    state.getBearLowestPrice(),
                    "Rebound",
                    currentPrice.subtract(state.getBearLowestPrice()),
                    recommendedOption,
                    OptionType.PUT));
        state.setBearReversalNotificationSent(sent);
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
        log.info(
            "{} BULL BREACH detected for {}: price={} > PDH={}",
            STRATEGY_NAME,
            ticker.getTickerSymbol(),
            currentPrice,
            previousDayHigh);
        state.setBullBreachDetected(true);
        state.setBullBreachTime(liveQuote.getQuoteTime());
        state.setBullHighestPrice(currentPrice);
      }
    } else if (!Boolean.TRUE.equals(state.getBullReversalDetected())) {
      if (currentPrice.compareTo(state.getBullHighestPrice()) > 0) {
        state.setBullHighestPrice(currentPrice);
      } else if (currentPrice.compareTo(
              state.getBullHighestPrice().subtract(REBOUND_THRESHOLD_POINTS))
          <= 0) {
        LocalDate sessionDate = state.getSessionDate();
        log.info(
            "{} BULL REVERSAL triggered for {}: price={} pulled back >= {} from high={}",
            STRATEGY_NAME,
            ticker.getTickerSymbol(),
            currentPrice,
            REBOUND_THRESHOLD_POINTS,
            state.getBullHighestPrice());
        Optional<RecommendedOptionDto> recommendedOption =
            fetchOptionRecommendation(ticker, currentPrice, OptionType.CALL, sessionDate);
        recommendedOption.ifPresent(opt -> state.setBullRecommendedOption(opt.tradingSymbol()));
        state.setBullReversalDetected(true);
        state.setBullReversalTime(liveQuote.getQuoteTime());
        state.setBullReversalPrice(currentPrice);
        boolean sent =
            dispatchNotification(
                buildEntryMessage(
                    ticker,
                    liveQuote,
                    "BEARISH REVERSAL",
                    "70-Point Pullback from High",
                    "Previous Day High",
                    previousDayHigh,
                    "Today High",
                    state.getBullHighestPrice(),
                    "Pullback",
                    state.getBullHighestPrice().subtract(currentPrice),
                    recommendedOption,
                    OptionType.CALL));
        state.setBullReversalNotificationSent(sent);
      }
    }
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

  private void evaluateEndOfDayExits(
      Ticker ticker,
      LiveQuote liveQuote,
      Intraday70PBounceStrategyState state,
      BigDecimal currentPrice) {
    LocalTime quoteLocalTime =
        liveQuote.getQuoteTime().atZoneSameInstant(MarketConfig.IST_ZONE).toLocalTime();
    if (!quoteLocalTime.isBefore(EXIT_WINDOW_START) && !quoteLocalTime.isAfter(EXIT_WINDOW_END)) {
      if (Boolean.TRUE.equals(state.getBearReversalDetected())
          && !Boolean.TRUE.equals(state.getBearExitNotificationSent())) {
        boolean sent =
            dispatchNotification(
                buildExitMessage(
                    ticker, "BEARISH REVERSAL", state.getBearReversalPrice(), liveQuote));
        state.setBearExitNotificationSent(sent);
        if (sent) {
          state.setBearExitTime(liveQuote.getQuoteTime());
          state.setBearExitPrice(currentPrice);
        }
      }
      if (Boolean.TRUE.equals(state.getBullReversalDetected())
          && !Boolean.TRUE.equals(state.getBullExitNotificationSent())) {
        boolean sent =
            dispatchNotification(
                buildExitMessage(
                    ticker, "BULLISH REVERSAL", state.getBullReversalPrice(), liveQuote));
        state.setBullExitNotificationSent(sent);
        if (sent) {
          state.setBullExitTime(liveQuote.getQuoteTime());
          state.setBullExitPrice(currentPrice);
        }
      }
    }
  }

  public String buildExitMessage(
      Ticker ticker, String directionLabel, BigDecimal entryPrice, LiveQuote liveQuote) {
    BigDecimal exitPrice = liveQuote.getLastPrice();
    BigDecimal pointsMove = exitPrice.subtract(entryPrice);
    Map<String, String> variables =
        Map.ofEntries(
            Map.entry("direction", TelegramNotificationService.escape(directionLabel)),
            Map.entry("ticker", TelegramNotificationService.escape(ticker.getTickerSymbol())),
            Map.entry("entryPrice", TelegramNotificationService.escape(formatPrice(entryPrice))),
            Map.entry("exitPrice", TelegramNotificationService.escape(formatPrice(exitPrice))),
            Map.entry("pointsMove", TelegramNotificationService.escape(formatPrice(pointsMove))),
            Map.entry(
                "timestamp",
                TelegramNotificationService.escape(formatTimestamp(liveQuote.getQuoteTime()))));
    return notificationTemplateEngine.render(
        "notifications/intraday_70p_bounce/exit.md", variables);
  }

  private String buildEntryMessage(
      Ticker ticker,
      LiveQuote liveQuote,
      String direction,
      String headline,
      String referenceLabel,
      BigDecimal referencePrice,
      String extremeLabel,
      BigDecimal extremePrice,
      String moveLabel,
      BigDecimal movePoints,
      Optional<RecommendedOptionDto> recommendedOption,
      OptionType optionType) {
    Map<String, String> variables =
        Map.ofEntries(
            Map.entry("direction", TelegramNotificationService.escape(direction)),
            Map.entry("headline", TelegramNotificationService.escape(headline)),
            Map.entry("ticker", TelegramNotificationService.escape(ticker.getTickerSymbol())),
            Map.entry(
                "entryPrice",
                TelegramNotificationService.escape(formatPrice(liveQuote.getLastPrice()))),
            Map.entry(
                "timestamp",
                TelegramNotificationService.escape(formatTimestamp(liveQuote.getQuoteTime()))),
            Map.entry("referenceLabel", TelegramNotificationService.escape(referenceLabel)),
            Map.entry(
                "referencePrice", TelegramNotificationService.escape(formatPrice(referencePrice))),
            Map.entry("extremeLabel", TelegramNotificationService.escape(extremeLabel)),
            Map.entry(
                "extremePrice", TelegramNotificationService.escape(formatPrice(extremePrice))),
            Map.entry("moveLabel", TelegramNotificationService.escape(moveLabel)),
            Map.entry("movePoints", TelegramNotificationService.escape(formatPrice(movePoints))),
            Map.entry("optionDetails", buildOptionDetailsMessage(recommendedOption, optionType)));
    return notificationTemplateEngine.render(
        "notifications/intraday_70p_bounce/entry.md", variables);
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

      return notificationTemplateEngine.render(
          "notifications/intraday_70p_bounce/option_details.md", variables);
    } else {
      return notificationTemplateEngine.render(
          "notifications/intraday_70p_bounce/option_fallback.md", Map.of());
    }
  }

  private String formatPrice(BigDecimal price) {
    return price.stripTrailingZeros().toPlainString();
  }

  private String formatTimestamp(OffsetDateTime timestamp) {
    return timestamp.atZoneSameInstant(MarketConfig.IST_ZONE).format(DATE_TIME_FORMATTER);
  }
}
