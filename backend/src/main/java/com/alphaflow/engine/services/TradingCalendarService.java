package com.alphaflow.engine.services;

import com.alphaflow.persistence.entities.MarketHoliday;
import com.alphaflow.persistence.entities.SpecialTradingSession;
import com.alphaflow.persistence.repositories.MarketHolidayRepository;
import com.alphaflow.persistence.repositories.SpecialTradingSessionRepository;
import jakarta.annotation.PostConstruct;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZonedDateTime;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Service
@Slf4j
public class TradingCalendarService {

  private static final Lock HOLIDAY_LOCK = new ReentrantLock();
  private static final Set<LocalDate> HOLIDAYS = new HashSet<>();
  private static final Map<LocalDate, String> HOLIDAY_NAMES = new HashMap<>();
  private static final Map<LocalDate, SpecialTradingSession> SPECIAL_SESSIONS = new HashMap<>();
  private static Boolean tradingDayOverride = null;

  private final MarketHolidayRepository marketHolidayRepository;
  private final SpecialTradingSessionRepository specialTradingSessionRepository;

  public TradingCalendarService(
      MarketHolidayRepository marketHolidayRepository,
      SpecialTradingSessionRepository specialTradingSessionRepository) {
    this.marketHolidayRepository = marketHolidayRepository;
    this.specialTradingSessionRepository = specialTradingSessionRepository;
    loadCalendarData();
  }

  @PostConstruct
  public void initializeHolidays() {
    loadCalendarData();
  }

  public final void loadCalendarData() {
    HOLIDAY_LOCK.lock();
    try {
      HOLIDAYS.clear();
      HOLIDAY_NAMES.clear();
      SPECIAL_SESSIONS.clear();

      if (marketHolidayRepository != null) {
        List<MarketHoliday> holidayList = marketHolidayRepository.findAllByOrderByHolidayDateAsc();
        for (MarketHoliday holiday : holidayList) {
          HOLIDAYS.add(holiday.getHolidayDate());
          HOLIDAY_NAMES.put(holiday.getHolidayDate(), holiday.getName());
        }
        log.info(
            "Loaded {} market holidays into TradingCalendarService cache.", holidayList.size());
      } else {
        log.debug("MarketHolidayRepository is null; skipping holiday cache load.");
      }

      if (specialTradingSessionRepository != null) {
        List<SpecialTradingSession> sessionList =
            specialTradingSessionRepository.findAllByOrderBySessionDateAsc();
        for (SpecialTradingSession session : sessionList) {
          SPECIAL_SESSIONS.put(session.getSessionDate(), session);
        }
        log.info(
            "Loaded {} special trading sessions into TradingCalendarService cache.",
            sessionList.size());
      } else {
        log.debug("SpecialTradingSessionRepository is null; skipping special session cache load.");
      }
    } finally {
      HOLIDAY_LOCK.unlock();
    }
  }

  public static void clearHolidays() {
    HOLIDAY_LOCK.lock();
    try {
      HOLIDAYS.clear();
      HOLIDAY_NAMES.clear();
      SPECIAL_SESSIONS.clear();
      tradingDayOverride = null;
    } finally {
      HOLIDAY_LOCK.unlock();
    }
  }

  public static void setTradingDayOverride(Boolean override) {
    HOLIDAY_LOCK.lock();
    try {
      tradingDayOverride = override;
      log.debug("TradingCalendarService tradingDayOverride set to {}", override);
    } finally {
      HOLIDAY_LOCK.unlock();
    }
  }

  public static void setHolidays(Map<LocalDate, String> holidays) {
    HOLIDAY_LOCK.lock();
    try {
      clearHolidays();
      if (holidays != null) {
        HOLIDAYS.addAll(holidays.keySet());
        HOLIDAY_NAMES.putAll(holidays);
        log.debug("Set {} custom holidays in TradingCalendarService.", holidays.size());
      }
    } finally {
      HOLIDAY_LOCK.unlock();
    }
  }

  public static void setSpecialSessions(List<SpecialTradingSession> sessions) {
    HOLIDAY_LOCK.lock();
    try {
      SPECIAL_SESSIONS.clear();
      if (sessions != null) {
        for (SpecialTradingSession session : sessions) {
          SPECIAL_SESSIONS.put(session.getSessionDate(), session);
        }
        log.debug("Set {} custom special sessions in TradingCalendarService.", sessions.size());
      }
    } finally {
      HOLIDAY_LOCK.unlock();
    }
  }

  public static Set<LocalDate> getHolidays() {
    return Set.copyOf(HOLIDAYS);
  }

  public static Optional<String> getHolidayName(LocalDate date) {
    return Optional.ofNullable(HOLIDAY_NAMES.get(date));
  }

  public static Optional<SpecialTradingSession> getSpecialSession(LocalDate date) {
    return Optional.ofNullable(SPECIAL_SESSIONS.get(date));
  }

  public static LocalTime getSessionStartTime(LocalDate date, LocalTime defaultStartTime) {
    SpecialTradingSession specialSession = SPECIAL_SESSIONS.get(date);
    if (specialSession != null) {
      return specialSession.getSessionStartTime();
    } else {
      return defaultStartTime;
    }
  }

  public static LocalTime getSessionEndTime(LocalDate date, LocalTime defaultEndTime) {
    SpecialTradingSession specialSession = SPECIAL_SESSIONS.get(date);
    if (specialSession != null) {
      return specialSession.getSessionEndTime();
    } else {
      return defaultEndTime;
    }
  }

  public static boolean isTradingDay(LocalDate date) {
    if (tradingDayOverride != null) {
      return tradingDayOverride;
    }
    if (SPECIAL_SESSIONS.containsKey(date)) {
      return true;
    }
    DayOfWeek dayOfWeek = date.getDayOfWeek();
    if (dayOfWeek != DayOfWeek.SATURDAY && dayOfWeek != DayOfWeek.SUNDAY) {
      return !HOLIDAYS.contains(date);
    } else {
      return false;
    }
  }

  public static boolean isMarketSessionOpen(
      ZonedDateTime currentMarketTime, LocalTime defaultStartTime, LocalTime defaultEndTime) {
    LocalDate currentDate = currentMarketTime.toLocalDate();
    LocalTime currentTime = currentMarketTime.toLocalTime();
    LocalTime sessionStartTime = getSessionStartTime(currentDate, defaultStartTime);
    LocalTime sessionEndTime = getSessionEndTime(currentDate, defaultEndTime);
    return isTradingDay(currentDate)
        && !currentTime.isBefore(sessionStartTime)
        && !currentTime.isAfter(sessionEndTime);
  }

  public static LocalDate getPreviousTradingDay(LocalDate date) {
    LocalDate candidate = date.minusDays(1);
    while (!isTradingDay(candidate)) {
      candidate = candidate.minusDays(1);
    }
    return candidate;
  }

  public static OffsetDateTime getExpectedLatestCompletedCandleTime(
      ZonedDateTime nowInMarket,
      LocalTime defaultSessionStart,
      LocalTime defaultSessionEnd,
      int candleMinutes) {
    LocalDate currentDate = nowInMarket.toLocalDate();
    LocalTime currentTime = nowInMarket.toLocalTime();
    LocalTime sessionStart = getSessionStartTime(currentDate, defaultSessionStart);
    LocalTime sessionEnd = getSessionEndTime(currentDate, defaultSessionEnd);
    LocalTime firstCandleEndTime = sessionStart.plusMinutes(candleMinutes);

    if (isTradingDay(currentDate) && !currentTime.isBefore(firstCandleEndTime)) {
      if (currentTime.isBefore(sessionEnd)) {
        long elapsedMinutes = Duration.between(sessionStart, currentTime).toMinutes();
        long completedCandleCount = elapsedMinutes / candleMinutes;
        LocalTime candleStartTime =
            sessionStart.plusMinutes((completedCandleCount - 1) * candleMinutes);
        return currentDate.atTime(candleStartTime).atZone(nowInMarket.getZone()).toOffsetDateTime();
      } else {
        LocalTime lastCandleStartTime = sessionEnd.minusMinutes(candleMinutes);
        return currentDate
            .atTime(lastCandleStartTime)
            .atZone(nowInMarket.getZone())
            .toOffsetDateTime();
      }
    } else {
      LocalDate previousTradingDay = getPreviousTradingDay(currentDate);
      LocalTime previousSessionEnd = getSessionEndTime(previousTradingDay, defaultSessionEnd);
      LocalTime previousLastCandleStartTime = previousSessionEnd.minusMinutes(candleMinutes);
      return previousTradingDay
          .atTime(previousLastCandleStartTime)
          .atZone(nowInMarket.getZone())
          .toOffsetDateTime();
    }
  }
}
