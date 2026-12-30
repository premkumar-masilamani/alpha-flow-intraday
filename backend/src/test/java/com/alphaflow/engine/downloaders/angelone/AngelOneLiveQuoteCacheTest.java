package com.alphaflow.engine.downloaders.angelone;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.alphaflow.engine.downloaders.angelone.dtos.AngelOneQuote;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class AngelOneLiveQuoteCacheTest {

  private final AngelOneLiveQuoteCache cache = new AngelOneLiveQuoteCache();

  @Test
  void testPutAndGetFreshQuote() {
    Instant receivedAt = Instant.parse("2026-12-30T06:30:00Z");
    AngelOneQuote quote =
        new AngelOneQuote(
            new BigDecimal("24500.00"),
            new BigDecimal("24500.00"),
            new BigDecimal("24500.00"),
            new BigDecimal("24500.00"),
            new BigDecimal("24500.00"),
            BigDecimal.ZERO,
            "2026-12-30T12:00:00+05:30");
    cache.put(new AngelOneLiveQuoteCacheEntry("99926000", quote, receivedAt));

    Optional<AngelOneQuote> fresh = cache.getFreshQuote("99926000", receivedAt.plusSeconds(30), 90);
    assertTrue(fresh.isPresent());
    assertEquals(new BigDecimal("24500.00"), fresh.get().lastPrice());
    assertEquals(1, cache.size());

    Optional<AngelOneQuote> stale = cache.getFreshQuote("99926000", receivedAt.plusSeconds(91), 90);
    assertTrue(stale.isEmpty());

    Optional<AngelOneQuote> missing =
        cache.getFreshQuote("UNKNOWN", receivedAt.plusSeconds(10), 90);
    assertTrue(missing.isEmpty());

    cache.clear();
    assertEquals(0, cache.size());
  }

  @Test
  void testPutIgnoresNullAndBlankToken() {
    cache.put(null);
    cache.put(
        new AngelOneLiveQuoteCacheEntry(
            "  ",
            new AngelOneQuote(
                BigDecimal.ONE,
                BigDecimal.ONE,
                BigDecimal.ONE,
                BigDecimal.ONE,
                BigDecimal.ONE,
                BigDecimal.ZERO,
                "2026-12-30T12:00:00+05:30"),
            Instant.now()));
    assertEquals(0, cache.size());
  }
}
