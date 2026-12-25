package com.alphaflow.common.mappers;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.alphaflow.api.dtos.SpecialTradingSessionDto;
import com.alphaflow.persistence.entities.SpecialTradingSession;
import java.time.LocalDate;
import java.time.LocalTime;
import org.junit.jupiter.api.Test;

class SpecialTradingSessionMapperTest {

  @Test
  void testToDtoSuccess() {
    SpecialTradingSession session =
        SpecialTradingSession.builder()
            .specialTradingSessionId(1L)
            .country("IN")
            .sessionDate(LocalDate.of(2024, 11, 1))
            .sessionName("Diwali Muhurat Trading")
            .sessionStartTime(LocalTime.of(18, 0))
            .sessionEndTime(LocalTime.of(19, 0))
            .build();

    SpecialTradingSessionDto dto = SpecialTradingSessionMapper.toDto(session);
    assertNotNull(dto);
    assertEquals(1L, dto.id());
    assertEquals("IN", dto.country());
    assertEquals(LocalDate.of(2024, 11, 1), dto.sessionDate());
    assertEquals("Diwali Muhurat Trading", dto.sessionName());
    assertEquals(LocalTime.of(18, 0), dto.sessionStartTime());
    assertEquals(LocalTime.of(19, 0), dto.sessionEndTime());
  }

  @Test
  void testToDtoNull() {
    assertNull(SpecialTradingSessionMapper.toDto(null));
  }
}
