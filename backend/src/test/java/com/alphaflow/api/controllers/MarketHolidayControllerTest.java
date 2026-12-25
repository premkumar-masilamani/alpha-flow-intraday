package com.alphaflow.api.controllers;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.alphaflow.api.dtos.MarketHolidayDto;
import com.alphaflow.api.dtos.MarketStatusDto;
import com.alphaflow.api.dtos.SpecialTradingSessionDto;
import com.alphaflow.api.services.MarketHolidayService;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import org.junit.jupiter.api.Test;

class MarketHolidayControllerTest {

  @Test
  void testGetHolidays() {
    MarketHolidayService service = mock(MarketHolidayService.class);
    MarketHolidayDto dto =
        MarketHolidayDto.builder()
            .id(1L)
            .country("IN")
            .holidayDate(LocalDate.of(2026, 1, 26))
            .name("Republic Day")
            .build();

    when(service.getHolidays()).thenReturn(List.of(dto));

    MarketHolidayController controller = new MarketHolidayController(service);
    List<MarketHolidayDto> result = controller.getHolidays();

    assertEquals(1, result.size());
    assertEquals("Republic Day", result.getFirst().name());
    verify(service).getHolidays();
  }

  @Test
  void testGetSpecialSessions() {
    MarketHolidayService service = mock(MarketHolidayService.class);
    SpecialTradingSessionDto dto =
        SpecialTradingSessionDto.builder()
            .id(1L)
            .country("IN")
            .sessionDate(LocalDate.of(2024, 11, 1))
            .sessionName("Diwali Muhurat Trading")
            .sessionStartTime(LocalTime.of(18, 0))
            .sessionEndTime(LocalTime.of(19, 0))
            .build();

    when(service.getSpecialSessions()).thenReturn(List.of(dto));

    MarketHolidayController controller = new MarketHolidayController(service);
    List<SpecialTradingSessionDto> result = controller.getSpecialSessions();

    assertEquals(1, result.size());
    assertEquals("Diwali Muhurat Trading", result.getFirst().sessionName());
    verify(service).getSpecialSessions();
  }

  @Test
  void testGetMarketStatus() {
    MarketHolidayService service = mock(MarketHolidayService.class);
    MarketStatusDto dto =
        MarketStatusDto.builder()
            .open(true)
            .tradingDay(true)
            .specialSession(true)
            .sessionName("Diwali Muhurat Trading")
            .sessionStartTime(LocalTime.of(18, 0))
            .sessionEndTime(LocalTime.of(19, 0))
            .build();

    when(service.getMarketStatus(any())).thenReturn(dto);

    MarketHolidayController controller = new MarketHolidayController(service);
    MarketStatusDto result = controller.getMarketStatus();

    assertTrue(result.open());
    assertTrue(result.specialSession());
    assertEquals("Diwali Muhurat Trading", result.sessionName());
    verify(service).getMarketStatus(any());
  }
}
