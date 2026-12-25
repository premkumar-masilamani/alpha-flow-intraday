package com.alphaflow.common.mappers;

import com.alphaflow.api.dtos.MarketStatusDto;
import com.alphaflow.persistence.entities.SpecialTradingSession;

public final class SpecialTradingSessionMapper {

  public static MarketStatusDto toDto(SpecialTradingSession session) {
    if (session != null) {
      return MarketStatusDto.builder()
          .id(session.getSpecialTradingSessionId())
          .country(session.getCountry())
          .sessionDate(session.getSessionDate())
          .open(false)
          .tradingDay(true)
          .specialSession(true)
          .sessionName(session.getSessionName())
          .sessionStartTime(session.getSessionStartTime())
          .sessionEndTime(session.getSessionEndTime())
          .holidayName(null)
          .build();
    } else {
      return null;
    }
  }
}
