package com.alphaflow.engine.strategies;

import com.alphaflow.common.enums.Timeframe;
import com.alphaflow.engine.configs.MarketConfig;
import com.alphaflow.engine.services.NotificationTemplateEngine;
import com.alphaflow.engine.services.TelegramNotificationService;
import com.alphaflow.engine.services.TradingCalendarService;
import com.alphaflow.engine.strategies.enums.StrategyExecutionMode;
import com.alphaflow.engine.strategies.enums.StrategyTickerScope;
import com.alphaflow.engine.strategies.model.Reversal411StrategyState;
import com.alphaflow.persistence.entities.IntradayPrice;
import com.alphaflow.persistence.entities.LiveQuote;
import com.alphaflow.persistence.entities.StrategyRun;
import com.alphaflow.persistence.entities.Ticker;
import com.alphaflow.persistence.repositories.IntradayPriceRepository;
import com.alphaflow.persistence.repositories.StrategyRunRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;

@Component
@Slf4j
public class Reversal411Strategy implements Strategy {

  private static final String STRATEGY_NAME = "REVERSAL_4_1_1";
  private static final StrategyTickerScope TICKER_SCOPE = StrategyTickerScope.BOTH;
  private static final StrategyExecutionMode EXECUTION_MODE = StrategyExecutionMode.BACKTEST_ONLY;
  private static final LocalTime WINDOW_START = LocalTime.of(15, 15);
  private static final LocalTime WINDOW_END = LocalTime.of(15, 30);
  private static final int PRIOR_TRADING_DAYS_LOOKBACK = 10;
  private static final int MIN_PRIOR_DAYS = 5;
  private static final int MIN_STREAK_DAYS = 4;
  private static final int CANDLE_FETCH_LIMIT = 400;
  private static final BigDecimal HUNDRED = new BigDecimal("100");
  private static final String COLOR_RED = "R";
  private static final String COLOR_GREEN = "G";
  private static final String COLOR_DOJI = "D";
  private static final String DIRECTION_LONG = "LONG";
  private static final String DIRECTION_SHORT = "SHORT";
  private static final String DIRECTION_NONE = "NONE";
  private static final String EXIT_LONG_SL = "EXIT_LONG_SL";
  private static final String EXIT_SHORT_SL = "EXIT_SHORT_SL";
  private static final String EXIT_LONG_TP = "EXIT_LONG_TP";
  private static final String EXIT_SHORT_TP = "EXIT_SHORT_TP";
  private static final String TEMPLATE_PATH = "notifications/reversal_4_1_1/entry.md";
  private static final String SL_EXIT_TEMPLATE_PATH = "notifications/reversal_4_1_1/sl_exit.md";
  private static final String TP_EXIT_TEMPLATE_PATH = "notifications/reversal_4_1_1/tp_exit.md";
  private static final DateTimeFormatter DATE_TIME_FORMATTER =
      DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

  private final IntradayPriceRepository intradayPriceRepository;
  private final StrategyRunRepository strategyRunRepository;
  private final TelegramNotificationService notificationService;
  private final NotificationTemplateEngine notificationTemplateEngine;
  private final ObjectMapper objectMapper;
  private final TradeReturnCalculator tradeReturnCalculator;
  private final ConcurrentMap<Long, Reversal411StrategyState> stateMap = new ConcurrentHashMap<>();

  public Reversal411Strategy(
      IntradayPriceRepository intradayPriceRepository,
      StrategyRunRepository strategyRunRepository,
      TelegramNotificationService notificationService,
      NotificationTemplateEngine notificationTemplateEngine,
      ObjectMapper objectMapper,
      TradeReturnCalculator tradeReturnCalculator) {
    this.intradayPriceRepository = intradayPriceRepository;
    this.strategyRunRepository = strategyRunRepository;
    this.notificationService = notificationService;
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
  public StrategyExecutionMode getExecutionMode() {
    return EXECUTION_MODE;
  }

  @Override
  public void execute(Ticker ticker, LiveQuote liveQuote) {
    if (isEligibleTicker(ticker)) {
      ZonedDateTime quoteZonedTime =
          liveQuote.getQuoteTime().atZoneSameInstant(MarketConfig.IST_ZONE);
      LocalTime localTime = quoteZonedTime.toLocalTime();
      if (isWithinExecutionWindow(localTime)) {
        LocalDate sessionDate = quoteZonedTime.toLocalDate();
        Reversal411StrategyState state =
            stateMap.compute(
                ticker.getTickerId(),
                (tickerId, existingState) -> {
                  if (existingState != null && sessionDate.equals(existingState.getSessionDate())) {
                    return existingState;
                  } else {
                    return resolveStrategyState(ticker, sessionDate);
                  }
                });

        if (hasSufficientSessionData(state)) {
          if (!state.isNotificationSent()) {
            evaluateAndPersist(ticker, state, liveQuote.getLtp(), liveQuote.getQuoteTime(), true);
          } else {
            log.debug(
                "Ticker {}: Alert already sent for session {}, skipping duplicate.",
                ticker.getTickerSymbol(),
                sessionDate);
          }
        } else {
          log.debug(
              "Ticker {}: Insufficient prior 15M data for session {}.",
              ticker.getTickerSymbol(),
              sessionDate);
        }
      } else {
        log.debug(
            "Ticker {}: Quote time {} outside 15:15-15:30 IST window.",
            ticker.getTickerSymbol(),
            localTime);
      }
    } else {
      log.debug("Skipping Reversal411Strategy execution for ineligible ticker.");
    }
  }

  @Override
  public void backtestSession(
      Ticker ticker, LocalDate sessionDate, List<IntradayPrice> sessionCandles) {
    if (isEligibleTicker(ticker) && sessionCandles != null && !sessionCandles.isEmpty()) {
      BigDecimal dayOpen = sessionCandles.getFirst().getPriceOpen();
      IntradayPrice lastCandle = sessionCandles.getLast();
      BigDecimal dayClose = lastCandle.getPriceClose();

      Reversal411StrategyState sessionState =
          resolveBacktestSessionState(ticker, sessionDate, dayOpen);
      List<String> priorDayColors = sessionState.getPriorDayColors();

      if (priorDayColors.size() >= MIN_PRIOR_DAYS) {
        evaluateAndPersist(ticker, sessionState, dayClose, lastCandle.getPriceTime(), false);
      } else {
        log.debug(
            "Ticker {}: Insufficient prior 15M data during backtest for session {} (found {}).",
            ticker.getTickerSymbol(),
            sessionDate,
            priorDayColors.size());
      }

      List<String> nextPriorColors = rollPriorColors(dayOpen, dayClose, priorDayColors);
      Reversal411StrategyState nextRollingState =
          new Reversal411StrategyState(sessionDate, dayOpen, nextPriorColors);
      nextRollingState.setMatchedDirection(sessionState.getMatchedDirection());
      nextRollingState.setMatchedPattern(sessionState.getMatchedPattern());
      nextRollingState.setPreviousEntryDirection(sessionState.getPreviousEntryDirection());
      nextRollingState.setPreviousEntryPattern(sessionState.getPreviousEntryPattern());
      nextRollingState.setPositionAgeDays(sessionState.getPositionAgeDays());
      nextRollingState.setExitSignal(sessionState.getExitSignal());
      stateMap.put(ticker.getTickerId(), nextRollingState);
    } else {
      log.debug("Skipping Reversal411Strategy backtest for ineligible ticker or empty candles.");
    }
  }

  private Reversal411StrategyState resolveBacktestSessionState(
      Ticker ticker, LocalDate sessionDate, BigDecimal dayOpen) {
    Reversal411StrategyState existingState = stateMap.get(ticker.getTickerId());
    if (existingState != null && existingState.getPriorDayColors() != null) {
      Reversal411StrategyState sessionState =
          new Reversal411StrategyState(sessionDate, dayOpen, existingState.getPriorDayColors());
      carryPositionForward(existingState, sessionState);
      return sessionState;
    } else {
      Reversal411StrategyState initialState = buildInitialSessionState(ticker, sessionDate);
      List<String> priorDayColors =
          initialState.getPriorDayColors() != null ? initialState.getPriorDayColors() : List.of();
      Reversal411StrategyState sessionState =
          new Reversal411StrategyState(sessionDate, dayOpen, priorDayColors);
      sessionState.setPreviousEntryDirection(initialState.getPreviousEntryDirection());
      sessionState.setPreviousEntryPattern(initialState.getPreviousEntryPattern());
      sessionState.setPositionAgeDays(initialState.getPositionAgeDays());
      return sessionState;
    }
  }

  private List<String> rollPriorColors(
      BigDecimal dayOpen, BigDecimal dayClose, List<String> priorDayColors) {
    List<String> nextPriorColors = new ArrayList<>();
    nextPriorColors.add(classifyCandle(dayOpen, dayClose));
    int limit = Math.min(priorDayColors.size(), PRIOR_TRADING_DAYS_LOOKBACK - 1);
    for (int i = 0; i < limit; i++) {
      nextPriorColors.add(priorDayColors.get(i));
    }
    return nextPriorColors;
  }

  private boolean isEligibleTicker(Ticker ticker) {
    return ticker != null && TICKER_SCOPE.supports(ticker.getTickerType());
  }

  private boolean isWithinExecutionWindow(LocalTime localTime) {
    return !localTime.isBefore(WINDOW_START) && !localTime.isAfter(WINDOW_END);
  }

  private boolean hasSufficientSessionData(Reversal411StrategyState state) {
    return state.getDayOpen() != null && state.getPriorDayColors().size() >= MIN_PRIOR_DAYS;
  }

  private Reversal411StrategyState resolveStrategyState(Ticker ticker, LocalDate sessionDate) {
    List<StrategyRun> todayEntries =
        strategyRunRepository.findByStrategyNameAndTickerAndEntryDate(
            STRATEGY_NAME, ticker, sessionDate);
    for (StrategyRun entryRun : todayEntries) {
      if (Boolean.TRUE.equals(entryRun.getNotification())) {
        Reversal411StrategyState restored =
            objectMapper.convertValue(entryRun.getState(), Reversal411StrategyState.class);
        restored.setNotificationSent(true);
        restored.setSessionDate(sessionDate);
        return restored;
      }
    }
    Optional<StrategyRun> todayExit =
        strategyRunRepository.findFirstByStrategyNameAndTickerAndExitDate(
            STRATEGY_NAME, ticker, sessionDate);
    if (todayExit.isPresent() && Boolean.TRUE.equals(todayExit.get().getNotification())) {
      Reversal411StrategyState restored =
          objectMapper.convertValue(todayExit.get().getState(), Reversal411StrategyState.class);
      restored.setNotificationSent(true);
      restored.setSessionDate(sessionDate);
      return restored;
    }
    return buildInitialSessionState(ticker, sessionDate);
  }

  private Reversal411StrategyState buildInitialSessionState(Ticker ticker, LocalDate sessionDate) {
    OffsetDateTime endOfDay =
        sessionDate.atTime(LocalTime.MAX).atZone(MarketConfig.IST_ZONE).toOffsetDateTime();
    List<IntradayPrice> recentCandlesDesc =
        intradayPriceRepository.findLatestByTickerAndTimeframeAndEndDate(
            ticker, Timeframe._15M.getValue(), endOfDay, PageRequest.of(0, CANDLE_FETCH_LIMIT));

    if (!recentCandlesDesc.isEmpty()) {
      Map<LocalDate, List<IntradayPrice>> candlesByDate = new LinkedHashMap<>();
      for (IntradayPrice candle : recentCandlesDesc) {
        LocalDate candleDate =
            candle.getPriceTime().atZoneSameInstant(MarketConfig.IST_ZONE).toLocalDate();
        candlesByDate.computeIfAbsent(candleDate, dateKey -> new ArrayList<>()).add(candle);
      }

      List<IntradayPrice> todayCandles = candlesByDate.get(sessionDate);
      if (todayCandles != null) {
        todayCandles.sort(Comparator.comparing(IntradayPrice::getPriceTime));
        BigDecimal todayOpen = todayCandles.getFirst().getPriceOpen();

        List<String> priorDayColors = new ArrayList<>();
        for (Map.Entry<LocalDate, List<IntradayPrice>> entry : candlesByDate.entrySet()) {
          if (entry.getKey().isBefore(sessionDate)
              && priorDayColors.size() < PRIOR_TRADING_DAYS_LOOKBACK) {
            List<IntradayPrice> dayCandles = entry.getValue();
            dayCandles.sort(Comparator.comparing(IntradayPrice::getPriceTime));
            BigDecimal open = dayCandles.getFirst().getPriceOpen();
            BigDecimal close = dayCandles.getLast().getPriceClose();
            priorDayColors.add(classifyCandle(open, close));
          }
        }
        Reversal411StrategyState initialState =
            new Reversal411StrategyState(sessionDate, todayOpen, priorDayColors);
        populatePreviousEntryContext(ticker, sessionDate, initialState);
        return initialState;
      } else {
        log.debug(
            "Ticker {}: No 15M candles found for session {}.",
            ticker.getTickerSymbol(),
            sessionDate);
      }
    } else {
      log.debug(
          "Ticker {}: No recent 15M candles found up to {}.",
          ticker.getTickerSymbol(),
          sessionDate);
    }
    return new Reversal411StrategyState(sessionDate);
  }

  private void populatePreviousEntryContext(
      Ticker ticker, LocalDate sessionDate, Reversal411StrategyState state) {
    strategyRunRepository
        .findFirstByStrategyNameAndTickerAndExitDateIsNullOrderByEntryDateDesc(
            STRATEGY_NAME, ticker)
        .ifPresent(openRun -> {
          if (openRun.getEntryDate().isBefore(sessionDate)) {
            Reversal411StrategyState openState =
                objectMapper.convertValue(openRun.getState(), Reversal411StrategyState.class);
            state.setPreviousEntryDirection(openRun.getDirection());
            state.setPreviousEntryPattern(openState.getMatchedPattern());
            state.setPositionAgeDays(countTradingDaysAfter(openRun.getEntryDate(), sessionDate));
          }
        });
  }

  private int countTradingDaysAfter(LocalDate fromDate, LocalDate toDate) {
    int count = 0;
    LocalDate current = fromDate.plusDays(1);
    while (!current.isAfter(toDate)) {
      if (TradingCalendarService.isTradingDay(current)) {
        count++;
      }
      current = current.plusDays(1);
    }
    return count;
  }

  private void carryPositionForward(
      Reversal411StrategyState fromState, Reversal411StrategyState toState) {
    String matchedDir = fromState.getMatchedDirection();
    if (DIRECTION_LONG.equals(matchedDir) || DIRECTION_SHORT.equals(matchedDir)) {
      toState.setPreviousEntryDirection(matchedDir);
      toState.setPreviousEntryPattern(fromState.getMatchedPattern());
      toState.setPositionAgeDays(1);
    } else {
      String openDir = fromState.getPreviousEntryDirection();
      if (DIRECTION_NONE.equals(fromState.getExitSignal())
          && (DIRECTION_LONG.equals(openDir) || DIRECTION_SHORT.equals(openDir))) {
        toState.setPreviousEntryDirection(openDir);
        toState.setPreviousEntryPattern(fromState.getPreviousEntryPattern());
        toState.setPositionAgeDays(fromState.getPositionAgeDays() + 1);
      }
    }
  }

  private void evaluateAndPersist(
      Ticker ticker,
      Reversal411StrategyState state,
      BigDecimal currentClose,
      OffsetDateTime quoteTime,
      boolean sendLiveNotification) {
    state.setMatchedDirection(DIRECTION_NONE);
    state.setMatchedPattern(null);
    state.setStreakCount(0);
    state.setExitSignal(DIRECTION_NONE);

    String todayColor = classifyCandle(state.getDayOpen(), currentClose);
    List<String> priorDayColors = state.getPriorDayColors();
    String previousDayColor = priorDayColors.getFirst();

    if (COLOR_RED.equals(todayColor) && COLOR_GREEN.equals(previousDayColor)) {
      int streakCount = countConsecutiveColors(priorDayColors, COLOR_RED);
      if (streakCount >= MIN_STREAK_DAYS) {
        String pattern = streakCount + "R -> 1G -> 1R";
        applyMatchAndNotify(
            ticker,
            state,
            DIRECTION_LONG,
            "LONG REVERSAL",
            pattern,
            streakCount,
            currentClose,
            quoteTime,
            sendLiveNotification);
      }
    } else if (COLOR_GREEN.equals(todayColor) && COLOR_RED.equals(previousDayColor)) {
      int streakCount = countConsecutiveColors(priorDayColors, COLOR_GREEN);
      if (streakCount >= MIN_STREAK_DAYS) {
        String pattern = streakCount + "G -> 1R -> 1G";
        applyMatchAndNotify(
            ticker,
            state,
            DIRECTION_SHORT,
            "SHORT REVERSAL",
            pattern,
            streakCount,
            currentClose,
            quoteTime,
            sendLiveNotification);
      }
    }

    evaluatePositionExit(ticker, state, todayColor, currentClose, quoteTime, sendLiveNotification);

    if (!DIRECTION_NONE.equals(state.getExitSignal())) {
      persistTradeExit(ticker, state, currentClose);
    }
    if (!DIRECTION_NONE.equals(state.getMatchedDirection())) {
      persistTradeEntry(ticker, state, currentClose);
    }
  }

  private void evaluatePositionExit(
      Ticker ticker,
      Reversal411StrategyState state,
      String todayColor,
      BigDecimal currentClose,
      OffsetDateTime quoteTime,
      boolean sendLiveNotification) {
    String prevEntryDirection = state.getPreviousEntryDirection();
    if (DIRECTION_LONG.equals(prevEntryDirection) && COLOR_RED.equals(todayColor)) {
      boolean isDay7 = state.getPositionAgeDays() <= 1;
      String exitCode = isDay7 ? EXIT_LONG_SL : EXIT_LONG_TP;
      applyExitAndNotify(
          ticker,
          state,
          exitCode,
          "LONG REVERSAL",
          isDay7,
          currentClose,
          quoteTime,
          sendLiveNotification);
    } else if (DIRECTION_SHORT.equals(prevEntryDirection) && COLOR_GREEN.equals(todayColor)) {
      boolean isDay7 = state.getPositionAgeDays() <= 1;
      String exitCode = isDay7 ? EXIT_SHORT_SL : EXIT_SHORT_TP;
      applyExitAndNotify(
          ticker,
          state,
          exitCode,
          "SHORT REVERSAL",
          isDay7,
          currentClose,
          quoteTime,
          sendLiveNotification);
    }
  }

  private void applyExitAndNotify(
      Ticker ticker,
      Reversal411StrategyState state,
      String exitCode,
      String directionLabel,
      boolean isStopLoss,
      BigDecimal currentClose,
      OffsetDateTime quoteTime,
      boolean sendLiveNotification) {
    state.setExitSignal(exitCode);
    if (sendLiveNotification) {
      String templatePath = isStopLoss ? SL_EXIT_TEMPLATE_PATH : TP_EXIT_TEMPLATE_PATH;
      String message =
          renderExitMessage(
              templatePath,
              ticker,
              directionLabel,
              state.getPreviousEntryPattern(),
              state.getDayOpen(),
              currentClose,
              quoteTime);
      boolean dispatched = dispatchNotification(message);
      if (dispatched) {
        state.setNotificationSent(true);
        state.setNotificationTimestamp(quoteTime);
        log.info(
            "Ticker {}: Sent {} {} exit alert (entry {}) for session {}.",
            ticker.getTickerSymbol(),
            directionLabel,
            isStopLoss ? "Day 7 SL" : "Day 8+ Trailing TP",
            state.getPreviousEntryPattern(),
            state.getSessionDate());
      }
    }
  }

  private void applyMatchAndNotify(
      Ticker ticker,
      Reversal411StrategyState state,
      String directionCode,
      String directionLabel,
      String pattern,
      int streakCount,
      BigDecimal currentClose,
      OffsetDateTime quoteTime,
      boolean sendLiveNotification) {
    state.setMatchedDirection(directionCode);
    state.setMatchedPattern(pattern);
    state.setStreakCount(streakCount);

    if (sendLiveNotification) {
      String message =
          renderAlertMessage(
              ticker, directionLabel, pattern, state.getDayOpen(), currentClose, quoteTime);
      boolean dispatched = dispatchNotification(message);
      if (dispatched) {
        state.setNotificationSent(true);
        state.setNotificationTimestamp(quoteTime);
        log.info(
            "Ticker {}: Sent {} alert ({}) for session {}.",
            ticker.getTickerSymbol(),
            directionLabel,
            pattern,
            state.getSessionDate());
      }
    }
  }

  private int countConsecutiveColors(List<String> priorDayColors, String targetColor) {
    int streakCount = 0;
    for (int i = 1; i < priorDayColors.size(); i++) {
      if (targetColor.equals(priorDayColors.get(i))) {
        streakCount++;
      } else {
        break;
      }
    }
    return streakCount;
  }

  private String classifyCandle(BigDecimal open, BigDecimal close) {
    int comparison = close.compareTo(open);
    if (comparison < 0) {
      return COLOR_RED;
    } else if (comparison > 0) {
      return COLOR_GREEN;
    } else {
      return COLOR_DOJI;
    }
  }

  private String renderAlertMessage(
      Ticker ticker,
      String directionLabel,
      String pattern,
      BigDecimal dayOpen,
      BigDecimal ltp,
      OffsetDateTime quoteTime) {
    BigDecimal changePct =
        ltp.subtract(dayOpen).multiply(HUNDRED).divide(dayOpen, 2, RoundingMode.HALF_UP);
    String formattedTime =
        quoteTime.atZoneSameInstant(MarketConfig.IST_ZONE).format(DATE_TIME_FORMATTER);

    Map<String, String> variables =
        Map.ofEntries(
            Map.entry("direction", TelegramNotificationService.escape(directionLabel)),
            Map.entry("pattern", TelegramNotificationService.escape(pattern)),
            Map.entry("ticker", TelegramNotificationService.escape(ticker.getTickerSymbol())),
            Map.entry(
                "dayOpen",
                TelegramNotificationService.escape(
                    dayOpen.setScale(2, RoundingMode.HALF_UP).toPlainString())),
            Map.entry(
                "ltp",
                TelegramNotificationService.escape(
                    ltp.setScale(2, RoundingMode.HALF_UP).toPlainString())),
            Map.entry("changePct", TelegramNotificationService.escape(changePct.toPlainString())),
            Map.entry("timestamp", TelegramNotificationService.escape(formattedTime)));

    return notificationTemplateEngine.render(TEMPLATE_PATH, variables);
  }

  private String renderExitMessage(
      String templatePath,
      Ticker ticker,
      String directionLabel,
      String entryPattern,
      BigDecimal dayOpen,
      BigDecimal ltp,
      OffsetDateTime quoteTime) {
    BigDecimal changePct =
        ltp.subtract(dayOpen).multiply(HUNDRED).divide(dayOpen, 2, RoundingMode.HALF_UP);
    String formattedTime =
        quoteTime.atZoneSameInstant(MarketConfig.IST_ZONE).format(DATE_TIME_FORMATTER);

    Map<String, String> variables =
        Map.ofEntries(
            Map.entry("direction", TelegramNotificationService.escape(directionLabel)),
            Map.entry("ticker", TelegramNotificationService.escape(ticker.getTickerSymbol())),
            Map.entry("entryPattern", TelegramNotificationService.escape(entryPattern)),
            Map.entry(
                "dayOpen",
                TelegramNotificationService.escape(
                    dayOpen.setScale(2, RoundingMode.HALF_UP).toPlainString())),
            Map.entry(
                "ltp",
                TelegramNotificationService.escape(
                    ltp.setScale(2, RoundingMode.HALF_UP).toPlainString())),
            Map.entry("changePct", TelegramNotificationService.escape(changePct.toPlainString())),
            Map.entry("timestamp", TelegramNotificationService.escape(formattedTime)));

    return notificationTemplateEngine.render(templatePath, variables);
  }

  private boolean dispatchNotification(String message) {
    try {
      return notificationService.sendNotification(message);
    } catch (Exception exception) {
      log.error("Failed to send Telegram alert: {}", exception.getMessage(), exception);
      return false;
    }
  }

  private void persistTradeEntry(
      Ticker ticker, Reversal411StrategyState state, BigDecimal entryPrice) {
    Optional<StrategyRun> existingEntry =
        strategyRunRepository.findByStrategyNameAndTickerAndEntryDateAndDirection(
            STRATEGY_NAME, ticker, state.getSessionDate(), state.getMatchedDirection());
    if (existingEntry.isEmpty()) {
      Map<String, Object> serializedState = buildSerializedState(state);
      BigDecimal investedAmount = tradeReturnCalculator.resolveEntryCapital(STRATEGY_NAME, ticker);
      StrategyRun strategyRun =
          StrategyRun.builder()
              .strategyName(STRATEGY_NAME)
              .ticker(ticker)
              .entryDate(state.getSessionDate())
              .direction(state.getMatchedDirection())
              .entryPrice(entryPrice)
              .investedAmount(investedAmount)
              .notification(state.isNotificationSent())
              .state(serializedState)
              .build();
      strategyRunRepository.save(strategyRun);
      log.info(
          "Ticker {}: Opened {} trade for {} on {}.",
          ticker.getTickerSymbol(),
          state.getMatchedDirection(),
          STRATEGY_NAME,
          state.getSessionDate());
    }
  }

  private void persistTradeExit(
      Ticker ticker, Reversal411StrategyState state, BigDecimal exitPrice) {
    Optional<StrategyRun> openRunOpt =
        strategyRunRepository.findFirstByStrategyNameAndTickerAndExitDateIsNullOrderByEntryDateDesc(
            STRATEGY_NAME, ticker);
    if (openRunOpt.isPresent()) {
      StrategyRun openRun = openRunOpt.get();
      Map<String, Object> updatedState = new LinkedHashMap<>(openRun.getState());
      String exitType = state.getExitSignal().endsWith("_SL") ? "SL" : "TP";
      updatedState.put("exitDirection", openRun.getDirection());
      updatedState.put("exitType", exitType);
      updatedState.put("positionAgeDays", state.getPositionAgeDays());
      if (state.getNotificationTimestamp() != null) {
        updatedState.put("notificationTimestamp", state.getNotificationTimestamp().toString());
      }
      openRun.setExitDate(state.getSessionDate());
      openRun.setExitPrice(exitPrice);
      BigDecimal investedAmount =
          openRun.getInvestedAmount() != null
              ? openRun.getInvestedAmount()
              : tradeReturnCalculator.resolveEntryCapital(STRATEGY_NAME, ticker);
      BigDecimal finalAmount =
          tradeReturnCalculator.calculateFinalAmount(
              ticker,
              state.getSessionDate(),
              investedAmount,
              openRun.getEntryPrice(),
              exitPrice,
              openRun.getDirection());
      openRun.setInvestedAmount(investedAmount);
      openRun.setFinalAmount(finalAmount);
      openRun.setNotification(
          Boolean.TRUE.equals(openRun.getNotification()) || state.isNotificationSent());
      openRun.setState(updatedState);
      strategyRunRepository.save(openRun);
      log.info(
          "Ticker {}: Closed {} trade ({}) for {} on {}.",
          ticker.getTickerSymbol(),
          openRun.getDirection(),
          state.getExitSignal(),
          STRATEGY_NAME,
          state.getSessionDate());
    }
  }

  private Map<String, Object> buildSerializedState(Reversal411StrategyState state) {
    List<String> streakColors =
        List.copyOf(state.getPriorDayColors().subList(0, state.getStreakCount() + 1));
    Map<String, Object> serialized = new LinkedHashMap<>();
    serialized.put("dayOpen", state.getDayOpen());
    serialized.put("matchedPattern", state.getMatchedPattern());
    serialized.put("priorDayColors", streakColors);
    if (state.getNotificationTimestamp() != null) {
      serialized.put("notificationTimestamp", state.getNotificationTimestamp().toString());
    }
    return serialized;
  }
}
