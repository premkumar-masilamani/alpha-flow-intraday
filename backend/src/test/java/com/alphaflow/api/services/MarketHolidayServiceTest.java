package com.alphaflow.api.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.alphaflow.api.dtos.MarketHolidayDto;
import com.alphaflow.api.dtos.MarketStatusDto;
import com.alphaflow.common.mappers.MarketHolidayMapper;
import com.alphaflow.persistence.entities.MarketHoliday;
import com.alphaflow.persistence.entities.SpecialTradingSession;
import com.alphaflow.persistence.repositories.MarketHolidayRepository;
import com.alphaflow.persistence.repositories.SpecialTradingSessionRepository;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class MarketHolidayServiceTest {

  private MarketHolidayRepository marketHolidayRepository;
  private SpecialTradingSessionRepository specialTradingSessionRepository;
  private MarketHolidayService marketHolidayService;

  @BeforeEach
  void setUp() {
    marketHolidayRepository = mock(MarketHolidayRepository.class);
    specialTradingSessionRepository = mock(SpecialTradingSessionRepository.class);
    marketHolidayService =
        new MarketHolidayService(marketHolidayRepository, specialTradingSessionRepository);
  }

  @Test
  void testGetHolidaysReturnsAllRecords() {
    MarketHoliday holiday =
        MarketHoliday.builder()
            .marketHolidayId((short) 1)
            .country("IN")
            .holidayDate(LocalDate.of(2026, 1, 26))
            .name("Republic Day")
            .build();

    when(marketHolidayRepository.findAllByOrderByHolidayDateAsc()).thenReturn(List.of(holiday));

    List<MarketHolidayDto> result = marketHolidayService.getHolidays();

    assertEquals(1, result.size());
    assertEquals((short) 1, result.getFirst().id());
    assertEquals("IN", result.getFirst().country());
    assertEquals(LocalDate.of(2026, 1, 26), result.getFirst().holidayDate());
    assertEquals("Republic Day", result.getFirst().name());
    verify(marketHolidayRepository).findAllByOrderByHolidayDateAsc();
  }

  @Test
  void testGetSpecialSessionsReturnsAllRecords() {
    SpecialTradingSession session =
        SpecialTradingSession.builder()
            .specialTradingSessionId((short) 1)
            .country("IN")
            .sessionDate(LocalDate.of(2024, 11, 1))
            .sessionName("Diwali Muhurat Trading")
            .sessionStartTime(LocalTime.of(18, 0))
            .sessionEndTime(LocalTime.of(19, 0))
            .build();

    when(specialTradingSessionRepository.findAllByOrderBySessionDateAsc())
        .thenReturn(List.of(session));

    List<MarketStatusDto> result = marketHolidayService.getSpecialSessions();

    assertEquals(1, result.size());
    assertEquals((short) 1, result.getFirst().id());
    assertEquals("Diwali Muhurat Trading", result.getFirst().sessionName());
    assertEquals(LocalTime.of(18, 0), result.getFirst().sessionStartTime());
    assertEquals(LocalTime.of(19, 0), result.getFirst().sessionEndTime());
    verify(specialTradingSessionRepository).findAllByOrderBySessionDateAsc();
  }

  @Test
  void testMarketHolidayMapperNull() {
    assertNull(MarketHolidayMapper.toDto(null));
  }
}
