package com.alphaflow.common.mappers;

import com.alphaflow.api.dtos.SpecialTradingSessionDto;
import com.alphaflow.persistence.entities.SpecialTradingSession;

public final class SpecialTradingSessionMapper {

  public static SpecialTradingSessionDto toDto(SpecialTradingSession session) {
    if (session != null) {
      return SpecialTradingSessionDto.builder()
          .id(session.getSpecialTradingSessionId())
          .country(session.getCountry())
          .sessionDate(session.getSessionDate())
          .sessionName(session.getSessionName())
          .sessionStartTime(session.getSessionStartTime())
          .sessionEndTime(session.getSessionEndTime())
          .build();
    } else {
      return null;
    }
  }
}
