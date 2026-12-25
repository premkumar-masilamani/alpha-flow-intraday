package com.alphaflow.api.services;

import com.alphaflow.api.dtos.MarketHolidayDto;
import com.alphaflow.api.dtos.MarketStatusDto;
import com.alphaflow.common.mappers.MarketHolidayMapper;
import com.alphaflow.common.mappers.SpecialTradingSessionMapper;
import com.alphaflow.persistence.entities.MarketHoliday;
import com.alphaflow.persistence.entities.SpecialTradingSession;
import com.alphaflow.persistence.repositories.MarketHolidayRepository;
import com.alphaflow.persistence.repositories.SpecialTradingSessionRepository;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
@Slf4j
public class MarketHolidayService {

  private final MarketHolidayRepository marketHolidayRepository;
  private final SpecialTradingSessionRepository specialTradingSessionRepository;

  public MarketHolidayService(
      MarketHolidayRepository marketHolidayRepository,
      SpecialTradingSessionRepository specialTradingSessionRepository) {
    this.marketHolidayRepository = marketHolidayRepository;
    this.specialTradingSessionRepository = specialTradingSessionRepository;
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
}
