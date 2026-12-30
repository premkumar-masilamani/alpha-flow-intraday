package com.alphaflow.engine.calculators;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

class IndicatorPrecisionGuardTest {

  private static final ZoneOffset IST = ZoneOffset.ofHoursMinutes(5, 30);

  @Test
  void logsWarningOnlyWhenRealConversionExceedsToleranceOrIsNonFinite() {
    Logger logger = (Logger) LoggerFactory.getLogger(IndicatorPrecisionGuard.class);
    ListAppender<ILoggingEvent> appender = new ListAppender<>();
    appender.start();
    logger.addAppender(appender);

    try {
      OffsetDateTime time = OffsetDateTime.of(2026, 12, 30, 9, 15, 0, 0, IST);

      IndicatorPrecisionGuard.checkPrecision("RELIANCE", time, "supertrend_close_7_3_val", null);
      IndicatorPrecisionGuard.checkPrecision(
          "RELIANCE", time, "supertrend_close_7_3_val", new BigDecimal("2500.25"));
      assertEquals(0, appender.list.size());

      IndicatorPrecisionGuard.checkPrecision(
          "MRF", time, "supertrend_close_7_3_val", new BigDecimal("100000000.05"));
      assertEquals(1, appender.list.size());
      assertEquals(Level.WARN, appender.list.getFirst().getLevel());
      assertTrue(appender.list.getFirst().getFormattedMessage().contains("MRF"));

      IndicatorPrecisionGuard.checkPrecision(
          "OVERFLOW", time, "sma_volume_20", new BigDecimal("1e40"));
      assertEquals(2, appender.list.size());
      assertTrue(appender.list.get(1).getFormattedMessage().contains("Non-finite REAL conversion"));
    } finally {
      logger.detachAppender(appender);
    }
  }
}
