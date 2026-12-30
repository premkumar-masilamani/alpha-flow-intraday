package com.alphaflow.common.mappers;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.alphaflow.api.dtos.MarketStatusDto;
import com.alphaflow.persistence.entities.SpecialTradingSession;
import java.time.LocalDate;
import java.time.LocalTime;
import org.junit.jupiter.api.Test;

class SpecialTradingSessionMapperTest {

  @Test
  void testToDtoSuccess() {
    SpecialTradingSession session =
        SpecialTradingSession.builder()
            .specialTradingSessionId((short) 1)
            .country("IN")
            .sessionDate(LocalDate.of(2024, 11, 1))
            .sessionName("Diwali Muhurat Trading")
            .sessionStartTime(LocalTime.of(18, 0))
            .sessionEndTime(LocalTime.of(19, 0))
            .build();

    MarketStatusDto dto = SpecialTradingSessionMapper.toDto(session);
    assertNotNull(dto);
    assertEquals((short) 1, dto.id());
    assertEquals("IN", dto.country());
    assertEquals(LocalDate.of(2024, 11, 1), dto.sessionDate());
    assertFalse(dto.open());
    assertTrue(dto.tradingDay());
    assertTrue(dto.specialSession());
    assertEquals("Diwali Muhurat Trading", dto.sessionName());
    assertEquals(LocalTime.of(18, 0), dto.sessionStartTime());
    assertEquals(LocalTime.of(19, 0), dto.sessionEndTime());
    assertNull(dto.holidayName());
  }

  @Test
  void testToDtoNull() {
    assertNull(SpecialTradingSessionMapper.toDto(null));
  }
}
