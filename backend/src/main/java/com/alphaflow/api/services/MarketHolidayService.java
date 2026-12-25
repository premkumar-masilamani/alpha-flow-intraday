package com.alphaflow.api.services;

import com.alphaflow.api.dtos.MarketHolidayDto;
import com.alphaflow.api.dtos.MarketStatusDto;
import com.alphaflow.common.mappers.MarketHolidayMapper;
import com.alphaflow.common.mappers.SpecialTradingSessionMapper;
import com.alphaflow.engine.configs.AngelOneConfig;
import com.alphaflow.engine.services.TradingCalendarService;
import com.alphaflow.persistence.entities.MarketHoliday;
import com.alphaflow.persistence.entities.SpecialTradingSession;
import com.alphaflow.persistence.repositories.MarketHolidayRepository;
import com.alphaflow.persistence.repositories.SpecialTradingSessionRepository;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Optional;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
@Slf4j
public class MarketHolidayService {

  private final MarketHolidayRepository marketHolidayRepository;
  private final SpecialTradingSessionRepository specialTradingSessionRepository;
  private final AngelOneConfig angelOneConfig;

  public MarketHolidayService(
      MarketHolidayRepository marketHolidayRepository,
      SpecialTradingSessionRepository specialTradingSessionRepository,
      AngelOneConfig angelOneConfig) {
    this.marketHolidayRepository = marketHolidayRepository;
    this.specialTradingSessionRepository = specialTradingSessionRepository;
    this.angelOneConfig = angelOneConfig;
  }

  public List<MarketHolidayDto> getHolidays() {
    log.debug("Fetching all market holidays");
    List<MarketHoliday> holidayEntities = marketHolidayRepository.findAllByOrderByHolidayDateAsc();
    return holidayEntities.stream().map(MarketHolidayMapper::toDto).toList();
  }

  public List<MarketStatusDto> getSpecialSessions() {
    log.debug("Fetching all special trading sessions");
    List<SpecialTradingSession> sessionEntities =
        specialTradingSessionRepository.findAllByOrderBySessionDateAsc();
    return sessionEntities.stream().map(SpecialTradingSessionMapper::toDto).toList();
  }

  public MarketStatusDto getMarketStatus(ZonedDateTime currentMarketTime) {
    LocalDate currentDate = currentMarketTime.toLocalDate();
    LocalTime defaultStart = angelOneConfig.getSessionStartTime();
    LocalTime defaultEnd = angelOneConfig.getSessionEndTime();
    boolean tradingDay = TradingCalendarService.isTradingDay(currentDate);
    boolean open =
        TradingCalendarService.isMarketSessionOpen(currentMarketTime, defaultStart, defaultEnd);
    Optional<SpecialTradingSession> specialSession =
        TradingCalendarService.getSpecialSession(currentDate);

    if (specialSession.isPresent()) {
      SpecialTradingSession session = specialSession.get();
      return MarketStatusDto.builder()
          .id(session.getSpecialTradingSessionId())
          .country(session.getCountry())
          .sessionDate(session.getSessionDate())
          .open(open)
          .tradingDay(tradingDay)
          .specialSession(true)
          .sessionName(session.getSessionName())
          .sessionStartTime(session.getSessionStartTime())
          .sessionEndTime(session.getSessionEndTime())
          .holidayName(null)
          .build();
    } else {
      return MarketStatusDto.builder()
          .id(null)
          .country("IN")
          .sessionDate(currentDate)
          .open(open)
          .tradingDay(tradingDay)
          .specialSession(false)
          .sessionName(null)
          .sessionStartTime(defaultStart)
          .sessionEndTime(defaultEnd)
          .holidayName(TradingCalendarService.getHolidayName(currentDate).orElse(null))
          .build();
    }
  }
}
