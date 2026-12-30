package com.alphaflow.engine.downloaders.angelone;

import com.alphaflow.engine.configs.MarketConfig;
import com.alphaflow.engine.downloaders.angelone.dtos.AngelOneQuote;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Optional;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

@Component
@Slf4j
public class AngelOneBinaryTickParser {

  static final int MODE_1_MIN_BYTES = 51;
  static final byte MODE_1_LTP = 1;
  private static final int TOKEN_OFFSET = 2;
  private static final int TOKEN_BYTE_LENGTH = 25;
  private static final int EXCHANGE_TIMESTAMP_OFFSET = 35;
  private static final int LTP_OFFSET = 43;
  private static final BigDecimal PAISE_DIVISOR = BigDecimal.valueOf(100);

  public Optional<AngelOneLiveQuoteCacheEntry> parseMode1Packet(
      byte[] payload, Instant receivedAt) {
    if (payload != null && payload.length >= MODE_1_MIN_BYTES) {
      ByteBuffer buffer = ByteBuffer.wrap(payload).order(ByteOrder.LITTLE_ENDIAN);
      byte subscriptionMode = buffer.get(0);
      if (subscriptionMode == MODE_1_LTP) {
        String token = extractToken(payload);
        if (StringUtils.isNotBlank(token)) {
          long exchangeTimestampMs = buffer.getLong(EXCHANGE_TIMESTAMP_OFFSET);
          long ltpPaise = buffer.getLong(LTP_OFFSET);
          BigDecimal ltp =
              BigDecimal.valueOf(ltpPaise).divide(PAISE_DIVISOR, 4, RoundingMode.HALF_UP);
          OffsetDateTime quoteTime =
              Instant.ofEpochMilli(exchangeTimestampMs)
                  .atZone(MarketConfig.IST_ZONE)
                  .toOffsetDateTime();
          AngelOneQuote quote =
              new AngelOneQuote(ltp, ltp, ltp, ltp, ltp, BigDecimal.ZERO, quoteTime.toString());
          return Optional.of(new AngelOneLiveQuoteCacheEntry(token, quote, receivedAt));
        } else {
          log.warn("Ignoring Angel One Mode 1 binary packet with blank token.");
          return Optional.empty();
        }
      } else {
        log.warn("Ignoring Angel One binary packet with unsupported mode: {}", subscriptionMode);
        return Optional.empty();
      }
    } else {
      log.warn(
          "Ignoring malformed Angel One binary packet (length={}).",
          payload != null ? payload.length : 0);
      return Optional.empty();
    }
  }

  private String extractToken(byte[] payload) {
    int tokenLength = TOKEN_BYTE_LENGTH;
    for (int i = 0; i < TOKEN_BYTE_LENGTH; i++) {
      if (payload[TOKEN_OFFSET + i] == 0) {
        tokenLength = i;
        break;
      }
    }
    return new String(payload, TOKEN_OFFSET, tokenLength, StandardCharsets.US_ASCII).trim();
  }
}
