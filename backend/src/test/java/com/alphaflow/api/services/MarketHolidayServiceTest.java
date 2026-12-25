package com.alphaflow.api.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.alphaflow.api.dtos.MarketHolidayDto;
import com.alphaflow.api.dtos.MarketStatusDto;
import com.alphaflow.api.dtos.SpecialTradingSessionDto;
import com.alphaflow.common.mappers.MarketHolidayMapper;
import com.alphaflow.engine.configs.AngelOneConfig;
import com.alphaflow.engine.configs.MarketConfig;
import com.alphaflow.engine.services.TradingCalendarService;
import com.alphaflow.persistence.entities.MarketHoliday;
import com.alphaflow.persistence.entities.SpecialTradingSession;
import com.alphaflow.persistence.repositories.MarketHolidayRepository;
import com.alphaflow.persistence.repositories.SpecialTradingSessionRepository;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class MarketHolidayServiceTest {

  private MarketHolidayRepository marketHolidayRepository;
  private SpecialTradingSessionRepository specialTradingSessionRepository;
  private AngelOneConfig angelOneConfig;
  private MarketHolidayService marketHolidayService;

  @BeforeEach
  void setUp() {
    TradingCalendarService.clearHolidays();
    marketHolidayRepository = mock(MarketHolidayRepository.class);
    specialTradingSessionRepository = mock(SpecialTradingSessionRepository.class);
    angelOneConfig = new AngelOneConfig();
    angelOneConfig.setSessionStartTime(LocalTime.of(9, 15));
    angelOneConfig.setSessionEndTime(LocalTime.of(15, 30));
    marketHolidayService =
        new MarketHolidayService(
            marketHolidayRepository, specialTradingSessionRepository, angelOneConfig);
  }

  @AfterEach
  void tearDown() {
    TradingCalendarService.clearHolidays();
  }

  @Test
  void testGetHolidaysReturnsAllRecords() {
    MarketHoliday holiday =
        MarketHoliday.builder()
            .marketHolidayId(1L)
            .country("IN")
            .holidayDate(LocalDate.of(2026, 1, 26))
            .name("Republic Day")
            .build();

    when(marketHolidayRepository.findAllByOrderByHolidayDateAsc()).thenReturn(List.of(holiday));

    List<MarketHolidayDto> result = marketHolidayService.getHolidays();

    assertEquals(1, result.size());
    assertEquals(1L, result.getFirst().id());
    assertEquals("IN", result.getFirst().country());
    assertEquals(LocalDate.of(2026, 1, 26), result.getFirst().holidayDate());
    assertEquals("Republic Day", result.getFirst().name());
    verify(marketHolidayRepository).findAllByOrderByHolidayDateAsc();
  }

  @Test
  void testGetSpecialSessionsReturnsAllRecords() {
    SpecialTradingSession session =
        SpecialTradingSession.builder()
            .specialTradingSessionId(1L)
            .country("IN")
            .sessionDate(LocalDate.of(2024, 11, 1))
            .sessionName("Diwali Muhurat Trading")
            .sessionStartTime(LocalTime.of(18, 0))
            .sessionEndTime(LocalTime.of(19, 0))
            .build();

    when(specialTradingSessionRepository.findAllByOrderBySessionDateAsc())
        .thenReturn(List.of(session));

    List<SpecialTradingSessionDto> result = marketHolidayService.getSpecialSessions();

    assertEquals(1, result.size());
    assertEquals(1L, result.getFirst().id());
    assertEquals("Diwali Muhurat Trading", result.getFirst().sessionName());
    assertEquals(LocalTime.of(18, 0), result.getFirst().sessionStartTime());
    assertEquals(LocalTime.of(19, 0), result.getFirst().sessionEndTime());
    verify(specialTradingSessionRepository).findAllByOrderBySessionDateAsc();
  }

  @Test
  void testGetMarketStatusSpecialSessionOpen() {
    TradingCalendarService.setSpecialSessions(
        List.of(
            SpecialTradingSession.builder()
                .country("IN")
                .sessionDate(LocalDate.of(2024, 11, 1))
                .sessionName("Diwali Muhurat Trading")
                .sessionStartTime(LocalTime.of(18, 0))
                .sessionEndTime(LocalTime.of(19, 0))
                .build()));

    MarketStatusDto status =
        marketHolidayService.getMarketStatus(
            ZonedDateTime.of(
                LocalDate.of(2024, 11, 1), LocalTime.of(18, 30), MarketConfig.IST_ZONE));

    assertTrue(status.open());
    assertTrue(status.tradingDay());
    assertTrue(status.specialSession());
    assertEquals("Diwali Muhurat Trading", status.sessionName());
    assertEquals(LocalTime.of(18, 0), status.sessionStartTime());
    assertEquals(LocalTime.of(19, 0), status.sessionEndTime());
    assertNull(status.holidayName());
  }

  @Test
  void testGetMarketStatusHolidayClosed() {
    TradingCalendarService.setHolidays(Map.of(LocalDate.of(2026, 1, 26), "Republic Day"));

    MarketStatusDto status =
        marketHolidayService.getMarketStatus(
            ZonedDateTime.of(
                LocalDate.of(2026, 1, 26), LocalTime.of(11, 0), MarketConfig.IST_ZONE));

    assertFalse(status.open());
    assertFalse(status.tradingDay());
    assertFalse(status.specialSession());
    assertNull(status.sessionName());
    assertEquals("Republic Day", status.holidayName());
  }

  @Test
  void testMarketHolidayMapperNull() {
    assertNull(MarketHolidayMapper.toDto(null));
  }
}
