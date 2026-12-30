package com.alphaflow.api.controllers;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.alphaflow.api.dtos.OhlcvDto;
import com.alphaflow.api.dtos.QuoteDto;
import com.alphaflow.api.services.LiveQuoteService;
import com.alphaflow.api.services.PriceService;
import com.alphaflow.api.services.TickerService;
import com.alphaflow.common.exceptions.ResourceNotFoundException;
import com.alphaflow.engine.configs.MarketConfig;
import com.alphaflow.persistence.entities.Ticker;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;

class PriceControllerTest {

  @Test
  void testGetPricesForTickerSuccess() {
    PriceService priceService = mock(PriceService.class);
    LiveQuoteService liveQuoteService = mock(LiveQuoteService.class);
    TickerService tickerService = mock(TickerService.class);

    Ticker ticker = Ticker.builder().tickerSymbol("NIFTY50").isActive(true).build();
    when(tickerService.getTicker("NIFTY50")).thenReturn(ticker);

    OffsetDateTime candleTime =
        OffsetDateTime.of(2026, 9, 23, 9, 15, 0, 0, ZoneOffset.ofHoursMinutes(5, 30));
    OhlcvDto dto =
        new OhlcvDto(
            candleTime,
            new BigDecimal("25000.00"),
            new BigDecimal("25050.00"),
            new BigDecimal("24990.00"),
            new BigDecimal("25040.00"),
            new BigDecimal("1000.00"));

    LocalDate explicitEndDate = LocalDate.of(2026, 9, 23);
    LocalDate todayInMarket = LocalDate.now(MarketConfig.IST_ZONE);

    when(priceService.getPrices(ticker, todayInMarket, 0, 250)).thenReturn(List.of(dto));
    when(priceService.getPrices(ticker, explicitEndDate, 0, 250)).thenReturn(List.of(dto));

    PriceController controller = new PriceController(priceService, liveQuoteService, tickerService);

    List<OhlcvDto> resultWithoutEndDate = controller.getPricesForTicker("NIFTY50", 0, 250, null);
    assertEquals(1, resultWithoutEndDate.size());
    assertEquals(candleTime, resultWithoutEndDate.getFirst().priceDate());

    List<OhlcvDto> resultWithEndDate =
        controller.getPricesForTicker("NIFTY50", 0, 250, explicitEndDate);
    assertEquals(1, resultWithEndDate.size());
    assertEquals(candleTime, resultWithEndDate.getFirst().priceDate());

    QuoteDto mockQuote =
        QuoteDto.builder()
            .currentPrice(BigDecimal.valueOf(25040.0))
            .timestamp("2026-09-23T09:15:00+05:30")
            .build();
    when(liveQuoteService.getQuote(ticker)).thenReturn(mockQuote);
    QuoteDto quoteRes = controller.getQuoteForTicker("NIFTY50");
    assertEquals(BigDecimal.valueOf(25040.0), quoteRes.currentPrice());
    assertEquals("2026-09-23T09:15:00+05:30", quoteRes.timestamp());
  }

  @Test
  void testGetPricesForTickerSizeClamping() {
    PriceService priceService = mock(PriceService.class);
    LiveQuoteService liveQuoteService = mock(LiveQuoteService.class);
    TickerService tickerService = mock(TickerService.class);

    Ticker ticker = Ticker.builder().tickerSymbol("NIFTY50").isActive(true).build();
    when(tickerService.getTicker("NIFTY50")).thenReturn(ticker);

    LocalDate todayInMarket = LocalDate.now(MarketConfig.IST_ZONE);

    when(priceService.getPrices(eq(ticker), eq(todayInMarket), eq(0), eq(1000)))
        .thenReturn(List.of());
    when(priceService.getPrices(eq(ticker), eq(todayInMarket), eq(0), eq(1))).thenReturn(List.of());

    PriceController controller = new PriceController(priceService, liveQuoteService, tickerService);

    List<OhlcvDto> clampedMax = controller.getPricesForTicker("NIFTY50", 0, 5000, null);
    assertEquals(0, clampedMax.size());

    List<OhlcvDto> clampedMin = controller.getPricesForTicker("NIFTY50", 0, -5, null);
    assertEquals(0, clampedMin.size());
  }

  @Test
  void testGetPricesForTickerNotFound() {
    PriceService priceService = mock(PriceService.class);
    LiveQuoteService liveQuoteService = mock(LiveQuoteService.class);
    TickerService tickerService = mock(TickerService.class);

    when(tickerService.getTicker("UNKNOWN"))
        .thenThrow(new ResourceNotFoundException("Ticker not found: UNKNOWN"));

    PriceController controller = new PriceController(priceService, liveQuoteService, tickerService);

    assertThrows(
        ResourceNotFoundException.class,
        () -> controller.getPricesForTicker("UNKNOWN", 0, 250, null));
  }
}
