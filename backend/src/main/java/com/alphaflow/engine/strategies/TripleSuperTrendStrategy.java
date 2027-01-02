package com.alphaflow.engine.strategies;

import com.alphaflow.engine.configs.MarketConfig;
import com.alphaflow.engine.services.NotificationTemplateEngine;
import com.alphaflow.engine.services.TelegramNotificationService;
import com.alphaflow.engine.strategies.enums.StrategyExecutionMode;
import com.alphaflow.engine.strategies.enums.StrategyTickerScope;
import com.alphaflow.engine.strategies.enums.TripleSuperTrendRegime;
import com.alphaflow.engine.strategies.model.TripleSuperTrendStrategyState;
import com.alphaflow.persistence.entities.IndicatorValue;
import com.alphaflow.persistence.entities.LiveQuote;
import com.alphaflow.persistence.entities.Price;
import com.alphaflow.persistence.entities.StrategyRun;
import com.alphaflow.persistence.entities.Ticker;
import com.alphaflow.persistence.repositories.IndicatorValueRepository;
import com.alphaflow.persistence.repositories.PriceRepository;
import com.alphaflow.persistence.repositories.StrategyRunRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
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
public class TripleSuperTrendStrategy implements Strategy {

  private static final String STRATEGY_NAME = "TRIPLE_SUPERTREND";
  private static final StrategyTickerScope TICKER_SCOPE = StrategyTickerScope.BOTH;
  private static final StrategyExecutionMode EXECUTION_MODE = StrategyExecutionMode.BOTH;
  private static final String DIRECTION_SHORT = "SHORT";
  private static final String DIRECTION_LONG = "LONG";
  private static final String EXIT_TYPE_TP = "TP";
  private static final String EXIT_TYPE_SL = "SL";
  private static final String EXIT_REASON_ST3_TOUCH = "ST3_MAGNET_TOUCH";
  private static final String EXIT_REASON_ST2_FLIP = "ST2_FLIP_SL";
  private static final String KEY_CONFIRM_1_TIME = "confirm1Time";
  private static final String KEY_CONFIRM_1_CLOSE = "confirm1Close";
  private static final String KEY_ENTRY_TIME = "entryTime";
  private static final String KEY_ST1_AT_ENTRY = "st1AtEntry";
  private static final String KEY_ST2_AT_ENTRY = "st2AtEntry";
  private static final String KEY_ST3_AT_ENTRY = "st3AtEntry";
  private static final String KEY_TARGET_DISTANCE_PTS = "targetDistancePts";
  private static final String KEY_MAX_FAVORABLE_PTS = "maxFavorableExcursionPts";
  private static final String KEY_EXIT_TIME = "exitTime";
  private static final String KEY_EXIT_DIRECTION = "exitDirection";
  private static final String KEY_EXIT_TYPE = "exitType";
  private static final String KEY_EXIT_REASON = "exitReason";
  private static final String ENTRY_TEMPLATE_PATH = "notifications/triple_supertrend/entry.md";
  private static final String TP_EXIT_TEMPLATE_PATH = "notifications/triple_supertrend/tp_exit.md";
  private static final String SL_EXIT_TEMPLATE_PATH = "notifications/triple_supertrend/sl_exit.md";
  private static final int WARMUP_BAR_LIMIT = 100;
  private static final int MINUTES_PER_BAR = 15;
  private static final int PRICE_SCALE = 2;
  private static final short BULLISH = 1;
  private static final short BEARISH = -1;
  private static final DateTimeFormatter DATE_TIME_FORMATTER =
      DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

  private final PriceRepository priceRepository;
  private final IndicatorValueRepository indicatorValueRepository;
  private final StrategyRunRepository strategyRunRepository;
  private final TelegramNotificationService notificationService;
  private final NotificationTemplateEngine notificationTemplateEngine;
  private final TradeReturnCalculator tradeReturnCalculator;
  private final ConcurrentMap<Short, TripleSuperTrendStrategyState> stateMap =
      new ConcurrentHashMap<>();

  public TripleSuperTrendStrategy(
      PriceRepository priceRepository,
      IndicatorValueRepository indicatorValueRepository,
      StrategyRunRepository strategyRunRepository,
      TelegramNotificationService notificationService,
      NotificationTemplateEngine notificationTemplateEngine,
      TradeReturnCalculator tradeReturnCalculator) {
    this.priceRepository = priceRepository;
    this.indicatorValueRepository = indicatorValueRepository;
    this.strategyRunRepository = strategyRunRepository;
    this.notificationService = notificationService;
    this.notificationTemplateEngine = notificationTemplateEngine;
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
      ZonedDateTime quoteZoned = liveQuote.getQuoteTime().atZoneSameInstant(MarketConfig.IST_ZONE);
      OffsetDateTime bucketTime = floorToQuarterHour(quoteZoned);
      LocalDate quoteSessionDate = quoteZoned.toLocalDate();

      TripleSuperTrendStrategyState state =
          stateMap.computeIfAbsent(
              ticker.getTickerId(), tickerId -> initializeState(ticker, liveQuote.getQuoteTime()));

      if (state.getLastCheckedBucketTime() == null
          || bucketTime.isAfter(state.getLastCheckedBucketTime())) {
        state.setLastCheckedBucketTime(bucketTime);
        evaluateLatestFinalizedBar(ticker, state, quoteSessionDate);
      } else {
        log.debug(
            "Ticker {}: Already checked 15M bucket {} for {}.",
            ticker.getTickerSymbol(),
            bucketTime,
            STRATEGY_NAME);
      }
    } else {
      log.debug("Skipping TripleSuperTrendStrategy execution for ineligible ticker.");
    }
  }

  @Override
  public void backtestSession(Ticker ticker, LocalDate sessionDate, List<Price> sessionCandles) {
    if (isEligibleTicker(ticker) && !sessionCandles.isEmpty()) {
      OffsetDateTime firstBarTime = sessionCandles.getFirst().getPriceTime();
      TripleSuperTrendStrategyState state =
          stateMap.computeIfAbsent(
              ticker.getTickerId(), tickerId -> initializeState(ticker, firstBarTime));

      OffsetDateTime startOfDay =
          sessionDate.atStartOfDay(MarketConfig.IST_ZONE).toOffsetDateTime();
      OffsetDateTime endOfDay =
          sessionDate.atTime(LocalTime.MAX).atZone(MarketConfig.IST_ZONE).toOffsetDateTime();
      List<IndicatorValue> indicatorRows =
          indicatorValueRepository.findSeriesBetween(ticker.getTickerId(), startOfDay, endOfDay);

      Map<OffsetDateTime, IndicatorValue> indicatorByTime = new LinkedHashMap<>();
      for (IndicatorValue indicatorRow : indicatorRows) {
        indicatorByTime.put(indicatorRow.resolvePriceTime(), indicatorRow);
      }

      for (Price candle : sessionCandles) {
        OffsetDateTime barTime = candle.getPriceTime();
        if (state.getLastEvaluatedBarTime() == null
            || barTime.isAfter(state.getLastEvaluatedBarTime())) {
          IndicatorValue indicatorRow = indicatorByTime.get(barTime);
          if (hasAllSuperTrends(indicatorRow)) {
            processBar(ticker, state, candle, indicatorRow, false, null);
          } else {
            log.debug(
                "Ticker {}: Missing or incomplete SuperTrend values at {}.",
                ticker.getTickerSymbol(),
                barTime);
          }
        }
      }
    } else {
      log.debug("Skipping TripleSuperTrendStrategy backtest for ineligible ticker or empty bars.");
    }
  }

  private void evaluateLatestFinalizedBar(
      Ticker ticker, TripleSuperTrendStrategyState state, LocalDate quoteSessionDate) {
    Optional<Price> latestCandleOptional =
        priceRepository.findFirstByTickerOrderByPriceTimeDesc(ticker);
    if (latestCandleOptional.isPresent()) {
      Price latestCandle = latestCandleOptional.get();
      OffsetDateTime barTime = latestCandle.getPriceTime();
      if (state.getLastEvaluatedBarTime() == null
          || barTime.isAfter(state.getLastEvaluatedBarTime())) {
        List<IndicatorValue> indicatorRows =
            indicatorValueRepository.findByTickerIdAndPriceTimeIn(
                ticker.getTickerId(), List.of(barTime));
        if (!indicatorRows.isEmpty() && hasAllSuperTrends(indicatorRows.getFirst())) {
          processBar(ticker, state, latestCandle, indicatorRows.getFirst(), true, quoteSessionDate);
        } else {
          log.debug(
              "Ticker {}: Indicator values not ready for finalized candle {}.",
              ticker.getTickerSymbol(),
              barTime);
        }
      } else {
        log.debug(
            "Ticker {}: Finalized candle {} already evaluated.", ticker.getTickerSymbol(), barTime);
      }
    } else {
      log.debug("Ticker {}: No finalized 15M candles found.", ticker.getTickerSymbol());
    }
  }

  private TripleSuperTrendStrategyState initializeState(Ticker ticker, OffsetDateTime reference) {
    TripleSuperTrendStrategyState state = new TripleSuperTrendStrategyState();
    Optional<StrategyRun> openRunOptional =
        strategyRunRepository.findFirstByStrategyNameAndTickerAndExitDateIsNullOrderByEntryDateDesc(
            STRATEGY_NAME, ticker);
    if (openRunOptional.isPresent()) {
      restoreOpenTrade(state, openRunOptional.get());
    } else {
      Optional<StrategyRun> latestClosedOptional =
          strategyRunRepository
              .findFirstByStrategyNameAndTickerAndExitDateIsNotNullOrderByExitDateDescStrategyRunIdDesc(
                  STRATEGY_NAME, ticker);
      latestClosedOptional.ifPresent(closedRun -> restoreLastProcessedTime(state, closedRun));
      warmUpRegime(ticker, state, reference);
    }
    return state;
  }

  private void restoreOpenTrade(TripleSuperTrendStrategyState state, StrategyRun openRun) {
    Map<String, Object> serializedState = openRun.getState();
    OffsetDateTime entryTime = parseOffsetDateTime(serializedState.get(KEY_ENTRY_TIME));
    state.setRegime(
        DIRECTION_SHORT.equals(openRun.getDirection())
            ? TripleSuperTrendRegime.OPEN_SHORT
            : TripleSuperTrendRegime.OPEN_LONG);
    state.setEntryDate(openRun.getEntryDate());
    state.setEntryTime(entryTime);
    state.setEntryPrice(openRun.getEntryPrice());
    state.setConfirm1Time(parseOffsetDateTime(serializedState.get(KEY_CONFIRM_1_TIME)));
    state.setConfirm1Close(parseBigDecimal(serializedState.get(KEY_CONFIRM_1_CLOSE)));
    state.setSt1AtEntry(parseBigDecimal(serializedState.get(KEY_ST1_AT_ENTRY)));
    state.setSt2AtEntry(parseBigDecimal(serializedState.get(KEY_ST2_AT_ENTRY)));
    state.setSt3AtEntry(parseBigDecimal(serializedState.get(KEY_ST3_AT_ENTRY)));
    state.setMaxFavorableExcursionPts(parseBigDecimal(serializedState.get(KEY_MAX_FAVORABLE_PTS)));
    state.setLastEvaluatedBarTime(entryTime);
  }

  private void restoreLastProcessedTime(
      TripleSuperTrendStrategyState state, StrategyRun closedRun) {
    OffsetDateTime exitTime = parseOffsetDateTime(closedRun.getState().get(KEY_EXIT_TIME));
    if (exitTime != null) {
      state.setLastEvaluatedBarTime(exitTime);
    }
  }

  private void warmUpRegime(
      Ticker ticker, TripleSuperTrendStrategyState state, OffsetDateTime beforeTime) {
    List<IndicatorValue> recentDesc =
        indicatorValueRepository.findLatestByTickerIdAndEndTime(
            ticker.getTickerId(), beforeTime, PageRequest.of(0, WARMUP_BAR_LIMIT));
    for (int i = recentDesc.size() - 1; i >= 0; i--) {
      IndicatorValue indicatorRow = recentDesc.get(i);
      if (hasAllSuperTrends(indicatorRow)) {
        advanceWarmUpRegime(
            state,
            indicatorRow.resolvePriceTime(),
            indicatorRow.getSupertrendClose211Val(),
            indicatorRow.getSupertrendClose211Dir(),
            indicatorRow.getSupertrendClose142Dir(),
            indicatorRow.getSupertrendClose73Dir());
      }
    }
  }

  private void advanceWarmUpRegime(
      TripleSuperTrendStrategyState state,
      OffsetDateTime barTime,
      BigDecimal st1Value,
      short dir1,
      short dir2,
      short dir3) {
    TripleSuperTrendRegime regime = state.getRegime();
    if (isAllBullish(dir1, dir2, dir3)) {
      state.setRegime(TripleSuperTrendRegime.ARMED_BULL);
      clearConfirm1(state);
    } else if (isAllBearish(dir1, dir2, dir3)) {
      state.setRegime(TripleSuperTrendRegime.ARMED_BEAR);
      clearConfirm1(state);
    } else if (regime == TripleSuperTrendRegime.ARMED_BULL
        && dir1 == BEARISH
        && dir2 == BULLISH
        && dir3 == BULLISH) {
      state.setRegime(TripleSuperTrendRegime.BEAR_CONFIRM_1);
      state.setConfirm1Time(barTime);
      state.setConfirm1Close(scalePrice(st1Value));
    } else if (regime == TripleSuperTrendRegime.ARMED_BEAR
        && dir1 == BULLISH
        && dir2 == BEARISH
        && dir3 == BEARISH) {
      state.setRegime(TripleSuperTrendRegime.BULL_CONFIRM_1);
      state.setConfirm1Time(barTime);
      state.setConfirm1Close(scalePrice(st1Value));
    } else {
      state.setRegime(TripleSuperTrendRegime.NEUTRAL);
      clearConfirm1(state);
    }
  }

  private void processBar(
      Ticker ticker,
      TripleSuperTrendStrategyState state,
      Price candle,
      IndicatorValue indicatorRow,
      boolean liveMode,
      LocalDate quoteSessionDate) {
    OffsetDateTime barTime = candle.getPriceTime();
    LocalDate barDate = barTime.atZoneSameInstant(MarketConfig.IST_ZONE).toLocalDate();
    boolean notifyLive = liveMode && barDate.equals(quoteSessionDate);

    TripleSuperTrendRegime regime = state.getRegime();
    if (regime == TripleSuperTrendRegime.OPEN_SHORT) {
      evaluateOpenShort(ticker, state, candle, indicatorRow, barDate, notifyLive);
    } else if (regime == TripleSuperTrendRegime.OPEN_LONG) {
      evaluateOpenLong(ticker, state, candle, indicatorRow, barDate, notifyLive);
    } else {
      evaluateFlatBar(ticker, state, candle, indicatorRow, barDate, notifyLive);
    }
    state.setLastEvaluatedBarTime(barTime);
  }

  private void evaluateFlatBar(
      Ticker ticker,
      TripleSuperTrendStrategyState state,
      Price candle,
      IndicatorValue indicatorRow,
      LocalDate barDate,
      boolean notifyLive) {
    short dir1 = indicatorRow.getSupertrendClose211Dir();
    short dir2 = indicatorRow.getSupertrendClose142Dir();
    short dir3 = indicatorRow.getSupertrendClose73Dir();
    BigDecimal st3Value = indicatorRow.getSupertrendClose73Val();
    TripleSuperTrendRegime regime = state.getRegime();

    if (isAllBullish(dir1, dir2, dir3)) {
      state.setRegime(TripleSuperTrendRegime.ARMED_BULL);
      clearConfirm1(state);
    } else if (isAllBearish(dir1, dir2, dir3)) {
      state.setRegime(TripleSuperTrendRegime.ARMED_BEAR);
      clearConfirm1(state);
    } else if (regime == TripleSuperTrendRegime.ARMED_BULL
        && dir1 == BEARISH
        && dir2 == BULLISH
        && dir3 == BULLISH) {
      state.setRegime(TripleSuperTrendRegime.BEAR_CONFIRM_1);
      state.setConfirm1Time(candle.getPriceTime());
      state.setConfirm1Close(scalePrice(candle.getPriceClose()));
    } else if (regime == TripleSuperTrendRegime.ARMED_BEAR
        && dir1 == BULLISH
        && dir2 == BEARISH
        && dir3 == BEARISH) {
      state.setRegime(TripleSuperTrendRegime.BULL_CONFIRM_1);
      state.setConfirm1Time(candle.getPriceTime());
      state.setConfirm1Close(scalePrice(candle.getPriceClose()));
    } else if (isBearEntryCandidate(regime, dir1, dir2, dir3)) {
      handleBearEntryCandidate(ticker, state, candle, indicatorRow, st3Value, barDate, notifyLive);
    } else if (isBullEntryCandidate(regime, dir1, dir2, dir3)) {
      handleBullEntryCandidate(ticker, state, candle, indicatorRow, st3Value, barDate, notifyLive);
    } else {
      state.setRegime(TripleSuperTrendRegime.NEUTRAL);
      clearConfirm1(state);
    }
  }

  private void handleBearEntryCandidate(
      Ticker ticker,
      TripleSuperTrendStrategyState state,
      Price candle,
      IndicatorValue indicatorRow,
      BigDecimal st3Value,
      LocalDate barDate,
      boolean notifyLive) {
    if (candle.getPriceLow().compareTo(st3Value) > 0) {
      openTrade(ticker, state, candle, indicatorRow, barDate, DIRECTION_SHORT, notifyLive);
    } else {
      log.debug(
          "Ticker {}: Skipping SHORT entry at {} because low {} already touched ST3 {}.",
          ticker.getTickerSymbol(),
          candle.getPriceTime(),
          candle.getPriceLow(),
          st3Value);
      state.setRegime(TripleSuperTrendRegime.NEUTRAL);
      clearConfirm1(state);
    }
  }

  private void handleBullEntryCandidate(
      Ticker ticker,
      TripleSuperTrendStrategyState state,
      Price candle,
      IndicatorValue indicatorRow,
      BigDecimal st3Value,
      LocalDate barDate,
      boolean notifyLive) {
    if (candle.getPriceHigh().compareTo(st3Value) < 0) {
      openTrade(ticker, state, candle, indicatorRow, barDate, DIRECTION_LONG, notifyLive);
    } else {
      log.debug(
          "Ticker {}: Skipping LONG entry at {} because high {} already touched ST3 {}.",
          ticker.getTickerSymbol(),
          candle.getPriceTime(),
          candle.getPriceHigh(),
          st3Value);
      state.setRegime(TripleSuperTrendRegime.NEUTRAL);
      clearConfirm1(state);
    }
  }

  private void openTrade(
      Ticker ticker,
      TripleSuperTrendStrategyState state,
      Price candle,
      IndicatorValue indicatorRow,
      LocalDate barDate,
      String direction,
      boolean notifyLive) {
    Optional<StrategyRun> existingEntry =
        strategyRunRepository.findByStrategyNameAndTickerAndEntryDateAndDirection(
            STRATEGY_NAME, ticker, barDate, direction);
    if (existingEntry.isEmpty()) {
      BigDecimal entryPrice = scalePrice(candle.getPriceClose());
      BigDecimal st1Value = scalePrice(indicatorRow.getSupertrendClose211Val());
      BigDecimal st2Value = scalePrice(indicatorRow.getSupertrendClose142Val());
      BigDecimal st3Value = scalePrice(indicatorRow.getSupertrendClose73Val());
      OffsetDateTime confirm1Time =
          state.getConfirm1Time() != null ? state.getConfirm1Time() : candle.getPriceTime();
      BigDecimal confirm1Close =
          state.getConfirm1Close() != null ? state.getConfirm1Close() : entryPrice;
      final BigDecimal targetDistance =
          DIRECTION_SHORT.equals(direction)
              ? scalePrice(entryPrice.subtract(st3Value))
              : scalePrice(st3Value.subtract(entryPrice));

      state.setRegime(
          DIRECTION_SHORT.equals(direction)
              ? TripleSuperTrendRegime.OPEN_SHORT
              : TripleSuperTrendRegime.OPEN_LONG);
      state.setConfirm1Time(confirm1Time);
      state.setConfirm1Close(confirm1Close);
      state.setEntryDate(barDate);
      state.setEntryTime(candle.getPriceTime());
      state.setEntryPrice(entryPrice);
      state.setSt1AtEntry(st1Value);
      state.setSt2AtEntry(st2Value);
      state.setSt3AtEntry(st3Value);
      state.setMaxFavorableExcursionPts(
          BigDecimal.ZERO.setScale(PRICE_SCALE, RoundingMode.HALF_UP));

      boolean notificationSent = false;
      if (notifyLive) {
        String message =
            renderEntryMessage(
                ticker,
                direction,
                entryPrice,
                st1Value,
                st2Value,
                st3Value,
                targetDistance,
                candle.getPriceTime());
        notificationSent = dispatchNotification(message);
      }

      Map<String, Object> serializedState = new LinkedHashMap<>();
      serializedState.put(KEY_CONFIRM_1_TIME, confirm1Time.toString());
      serializedState.put(KEY_CONFIRM_1_CLOSE, confirm1Close);
      serializedState.put(KEY_ENTRY_TIME, candle.getPriceTime().toString());
      serializedState.put(KEY_ST1_AT_ENTRY, st1Value);
      serializedState.put(KEY_ST2_AT_ENTRY, st2Value);
      serializedState.put(KEY_ST3_AT_ENTRY, st3Value);
      serializedState.put(KEY_TARGET_DISTANCE_PTS, targetDistance);
      serializedState.put(KEY_MAX_FAVORABLE_PTS, state.getMaxFavorableExcursionPts());

      BigDecimal investedAmount = tradeReturnCalculator.resolveEntryCapital(STRATEGY_NAME, ticker);
      StrategyRun strategyRun =
          StrategyRun.builder()
              .strategyName(STRATEGY_NAME)
              .ticker(ticker)
              .entryDate(barDate)
              .direction(direction)
              .entryPrice(entryPrice)
              .investedAmount(investedAmount)
              .notification(notificationSent)
              .state(serializedState)
              .build();
      strategyRunRepository.save(strategyRun);
      log.info(
          "Ticker {}: Opened {} trade for {} at {} (ST3 target {}).",
          ticker.getTickerSymbol(),
          direction,
          STRATEGY_NAME,
          entryPrice,
          st3Value);
    } else {
      log.debug(
          "Ticker {}: Duplicate same-day {} entry skipped on {}.",
          ticker.getTickerSymbol(),
          direction,
          barDate);
      state.setRegime(TripleSuperTrendRegime.NEUTRAL);
      clearConfirm1(state);
    }
  }

  private void evaluateOpenShort(
      Ticker ticker,
      TripleSuperTrendStrategyState state,
      Price candle,
      IndicatorValue indicatorRow,
      LocalDate barDate,
      boolean notifyLive) {
    BigDecimal favorablePts = state.getEntryPrice().subtract(candle.getPriceLow());
    updateMaxFavorable(state, favorablePts);

    BigDecimal st3Value = indicatorRow.getSupertrendClose73Val();
    short dir1 = indicatorRow.getSupertrendClose211Dir();
    short dir2 = indicatorRow.getSupertrendClose142Dir();
    short dir3 = indicatorRow.getSupertrendClose73Dir();

    if (candle.getPriceLow().compareTo(st3Value) <= 0) {
      BigDecimal exitPrice = scalePrice(candle.getPriceOpen().min(st3Value));
      closeTrade(
          ticker,
          state,
          candle.getPriceTime(),
          barDate,
          exitPrice,
          EXIT_TYPE_TP,
          EXIT_REASON_ST3_TOUCH,
          dir1,
          dir2,
          dir3,
          notifyLive);
    } else if (dir2 == BULLISH) {
      BigDecimal exitPrice = scalePrice(candle.getPriceClose());
      closeTrade(
          ticker,
          state,
          candle.getPriceTime(),
          barDate,
          exitPrice,
          EXIT_TYPE_SL,
          EXIT_REASON_ST2_FLIP,
          dir1,
          dir2,
          dir3,
          notifyLive);
    }
  }

  private void evaluateOpenLong(
      Ticker ticker,
      TripleSuperTrendStrategyState state,
      Price candle,
      IndicatorValue indicatorRow,
      LocalDate barDate,
      boolean notifyLive) {
    BigDecimal favorablePts = candle.getPriceHigh().subtract(state.getEntryPrice());
    updateMaxFavorable(state, favorablePts);

    BigDecimal st3Value = indicatorRow.getSupertrendClose73Val();
    short dir1 = indicatorRow.getSupertrendClose211Dir();
    short dir2 = indicatorRow.getSupertrendClose142Dir();
    short dir3 = indicatorRow.getSupertrendClose73Dir();

    if (candle.getPriceHigh().compareTo(st3Value) >= 0) {
      BigDecimal exitPrice = scalePrice(candle.getPriceOpen().max(st3Value));
      closeTrade(
          ticker,
          state,
          candle.getPriceTime(),
          barDate,
          exitPrice,
          EXIT_TYPE_TP,
          EXIT_REASON_ST3_TOUCH,
          dir1,
          dir2,
          dir3,
          notifyLive);
    } else if (dir2 == BEARISH) {
      BigDecimal exitPrice = scalePrice(candle.getPriceClose());
      closeTrade(
          ticker,
          state,
          candle.getPriceTime(),
          barDate,
          exitPrice,
          EXIT_TYPE_SL,
          EXIT_REASON_ST2_FLIP,
          dir1,
          dir2,
          dir3,
          notifyLive);
    }
  }

  private void closeTrade(
      Ticker ticker,
      TripleSuperTrendStrategyState state,
      OffsetDateTime exitTime,
      LocalDate exitDate,
      BigDecimal exitPrice,
      String exitType,
      String exitReason,
      short dir1,
      short dir2,
      short dir3,
      boolean notifyLive) {
    Optional<StrategyRun> openRunOptional =
        strategyRunRepository.findFirstByStrategyNameAndTickerAndExitDateIsNullOrderByEntryDateDesc(
            STRATEGY_NAME, ticker);
    if (openRunOptional.isPresent()) {
      StrategyRun openRun = openRunOptional.get();
      boolean notificationSent = false;
      if (notifyLive) {
        String templatePath =
            EXIT_TYPE_TP.equals(exitType) ? TP_EXIT_TEMPLATE_PATH : SL_EXIT_TEMPLATE_PATH;
        String message =
            renderExitMessage(
                templatePath,
                ticker,
                openRun.getDirection(),
                openRun.getEntryPrice(),
                exitPrice,
                exitReason,
                exitTime);
        notificationSent = dispatchNotification(message);
      }

      Map<String, Object> updatedState = new LinkedHashMap<>(openRun.getState());
      updatedState.put(KEY_MAX_FAVORABLE_PTS, state.getMaxFavorableExcursionPts());
      updatedState.put(KEY_EXIT_TIME, exitTime.toString());
      updatedState.put(KEY_EXIT_DIRECTION, openRun.getDirection());
      updatedState.put(KEY_EXIT_TYPE, exitType);
      updatedState.put(KEY_EXIT_REASON, exitReason);

      BigDecimal investedAmount = openRun.getInvestedAmount();
      BigDecimal finalAmount =
          tradeReturnCalculator.calculateFinalAmount(
              ticker,
              exitDate,
              investedAmount,
              openRun.getEntryPrice(),
              exitPrice,
              openRun.getDirection());
      openRun.setExitDate(exitDate);
      openRun.setExitPrice(exitPrice);
      openRun.setFinalAmount(finalAmount);
      openRun.setNotification(Boolean.TRUE.equals(openRun.getNotification()) || notificationSent);
      openRun.setState(updatedState);
      strategyRunRepository.save(openRun);
      log.info(
          "Ticker {}: Closed {} trade ({}) for {} at {} ({}).",
          ticker.getTickerSymbol(),
          openRun.getDirection(),
          exitType,
          STRATEGY_NAME,
          exitPrice,
          exitReason);
    }

    resetPostExitState(state, dir1, dir2, dir3);
  }

  private void resetPostExitState(
      TripleSuperTrendStrategyState state, short dir1, short dir2, short dir3) {
    if (isAllBullish(dir1, dir2, dir3)) {
      state.setRegime(TripleSuperTrendRegime.ARMED_BULL);
    } else if (isAllBearish(dir1, dir2, dir3)) {
      state.setRegime(TripleSuperTrendRegime.ARMED_BEAR);
    } else {
      state.setRegime(TripleSuperTrendRegime.NEUTRAL);
    }
    clearConfirm1(state);
    state.setEntryDate(null);
    state.setEntryTime(null);
    state.setEntryPrice(null);
    state.setSt1AtEntry(null);
    state.setSt2AtEntry(null);
    state.setSt3AtEntry(null);
    state.setMaxFavorableExcursionPts(null);
  }

  private void updateMaxFavorable(TripleSuperTrendStrategyState state, BigDecimal favorablePts) {
    BigDecimal currentMax = state.getMaxFavorableExcursionPts();
    if (currentMax == null || favorablePts.compareTo(currentMax) > 0) {
      state.setMaxFavorableExcursionPts(scalePrice(favorablePts));
    }
  }

  private String renderEntryMessage(
      Ticker ticker,
      String direction,
      BigDecimal entryPrice,
      BigDecimal st1Value,
      BigDecimal st2Value,
      BigDecimal st3Value,
      BigDecimal targetDistance,
      OffsetDateTime barTime) {
    String formattedTime =
        barTime.atZoneSameInstant(MarketConfig.IST_ZONE).format(DATE_TIME_FORMATTER);
    Map<String, String> variables =
        Map.ofEntries(
            Map.entry("direction", TelegramNotificationService.escape(direction)),
            Map.entry("ticker", TelegramNotificationService.escape(ticker.getTickerSymbol())),
            Map.entry("entryPrice", TelegramNotificationService.escape(entryPrice.toPlainString())),
            Map.entry("st1", TelegramNotificationService.escape(st1Value.toPlainString())),
            Map.entry("st2", TelegramNotificationService.escape(st2Value.toPlainString())),
            Map.entry("st3", TelegramNotificationService.escape(st3Value.toPlainString())),
            Map.entry(
                "targetDistancePts",
                TelegramNotificationService.escape(targetDistance.toPlainString())),
            Map.entry("timestamp", TelegramNotificationService.escape(formattedTime)));
    return notificationTemplateEngine.render(ENTRY_TEMPLATE_PATH, variables);
  }

  private String renderExitMessage(
      String templatePath,
      Ticker ticker,
      String direction,
      BigDecimal entryPrice,
      BigDecimal exitPrice,
      String exitReason,
      OffsetDateTime exitTime) {
    String formattedTime =
        exitTime.atZoneSameInstant(MarketConfig.IST_ZONE).format(DATE_TIME_FORMATTER);
    Map<String, String> variables =
        Map.ofEntries(
            Map.entry("direction", TelegramNotificationService.escape(direction)),
            Map.entry("ticker", TelegramNotificationService.escape(ticker.getTickerSymbol())),
            Map.entry("entryPrice", TelegramNotificationService.escape(entryPrice.toPlainString())),
            Map.entry("exitPrice", TelegramNotificationService.escape(exitPrice.toPlainString())),
            Map.entry("exitReason", TelegramNotificationService.escape(exitReason)),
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

  private boolean isEligibleTicker(Ticker ticker) {
    return ticker != null && TICKER_SCOPE.supports(ticker.getTickerType());
  }

  private boolean hasAllSuperTrends(IndicatorValue indicatorRow) {
    return indicatorRow != null
        && indicatorRow.getSupertrendClose211Val() != null
        && indicatorRow.getSupertrendClose211Dir() != null
        && indicatorRow.getSupertrendClose142Val() != null
        && indicatorRow.getSupertrendClose142Dir() != null
        && indicatorRow.getSupertrendClose73Val() != null
        && indicatorRow.getSupertrendClose73Dir() != null;
  }

  private boolean isAllBullish(short dir1, short dir2, short dir3) {
    return dir1 == BULLISH && dir2 == BULLISH && dir3 == BULLISH;
  }

  private boolean isAllBearish(short dir1, short dir2, short dir3) {
    return dir1 == BEARISH && dir2 == BEARISH && dir3 == BEARISH;
  }

  private boolean isBearEntryCandidate(
      TripleSuperTrendRegime regime, short dir1, short dir2, short dir3) {
    return (regime == TripleSuperTrendRegime.BEAR_CONFIRM_1
            || regime == TripleSuperTrendRegime.ARMED_BULL)
        && dir1 == BEARISH
        && dir2 == BEARISH
        && dir3 == BULLISH;
  }

  private boolean isBullEntryCandidate(
      TripleSuperTrendRegime regime, short dir1, short dir2, short dir3) {
    return (regime == TripleSuperTrendRegime.BULL_CONFIRM_1
            || regime == TripleSuperTrendRegime.ARMED_BEAR)
        && dir1 == BULLISH
        && dir2 == BULLISH
        && dir3 == BEARISH;
  }

  private OffsetDateTime floorToQuarterHour(ZonedDateTime zonedDateTime) {
    int flooredMinute = (zonedDateTime.getMinute() / MINUTES_PER_BAR) * MINUTES_PER_BAR;
    return zonedDateTime.withMinute(flooredMinute).withSecond(0).withNano(0).toOffsetDateTime();
  }

  private void clearConfirm1(TripleSuperTrendStrategyState state) {
    state.setConfirm1Time(null);
    state.setConfirm1Close(null);
  }

  private BigDecimal scalePrice(BigDecimal price) {
    return price.setScale(PRICE_SCALE, RoundingMode.HALF_UP);
  }

  private OffsetDateTime parseOffsetDateTime(Object rawValue) {
    if (rawValue != null) {
      return OffsetDateTime.parse(rawValue.toString());
    } else {
      return null;
    }
  }

  private BigDecimal parseBigDecimal(Object rawValue) {
    if (rawValue != null) {
      return new BigDecimal(rawValue.toString());
    } else {
      return null;
    }
  }
}
