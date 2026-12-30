package com.alphaflow.engine.downloaders.angelone;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class AngelOneBinaryTickParserTest {

  private final AngelOneBinaryTickParser parser = new AngelOneBinaryTickParser();

  @Test
  void testParseMode1PacketSuccessWithNullTerminatedToken() {
    long exchangeTimestampMs = 1735540200000L;
    long ltpPaise = 2450125L;
    byte[] packet = buildMode1Packet((byte) 1, "99926000", true, exchangeTimestampMs, ltpPaise);
    Instant receivedAt = Instant.parse("2026-12-30T06:30:00Z");

    Optional<AngelOneLiveQuoteCacheEntry> parsed = parser.parseMode1Packet(packet, receivedAt);

    assertTrue(parsed.isPresent());
    AngelOneLiveQuoteCacheEntry entry = parsed.get();
    assertEquals("99926000", entry.symbolToken());
    assertEquals(new BigDecimal("24501.2500"), entry.quote().lastPrice());
    assertEquals(receivedAt, entry.receivedAt());
  }

  @Test
  void testParseMode1PacketSuccessWithFull25ByteToken() {
    String twentyFiveCharToken = "1234567890123456789012345";
    byte[] packet = buildMode1Packet((byte) 1, twentyFiveCharToken, false, 1735540200000L, 10050L);

    Optional<AngelOneLiveQuoteCacheEntry> parsed = parser.parseMode1Packet(packet, Instant.now());

    assertTrue(parsed.isPresent());
    assertEquals(twentyFiveCharToken, parsed.get().symbolToken());
    assertEquals(new BigDecimal("100.5000"), parsed.get().quote().lastPrice());
  }

  @Test
  void testParseMode1PacketRejectsNullAndShortPayloads() {
    assertTrue(parser.parseMode1Packet(null, Instant.now()).isEmpty());
    assertTrue(parser.parseMode1Packet(new byte[50], Instant.now()).isEmpty());
  }

  @Test
  void testParseMode1PacketRejectsNonMode1Packet() {
    byte[] packet = buildMode1Packet((byte) 2, "99926000", true, 1735540200000L, 2450125L);
    assertTrue(parser.parseMode1Packet(packet, Instant.now()).isEmpty());
  }

  @Test
  void testParseMode1PacketRejectsBlankToken() {
    byte[] packet = buildMode1Packet((byte) 1, "   ", true, 1735540200000L, 2450125L);
    assertTrue(parser.parseMode1Packet(packet, Instant.now()).isEmpty());
  }

  private byte[] buildMode1Packet(
      byte mode, String token, boolean padWithZeros, long exchangeTimestampMs, long ltpPaise) {
    ByteBuffer buffer =
        ByteBuffer.allocate(AngelOneBinaryTickParser.MODE_1_MIN_BYTES)
            .order(ByteOrder.LITTLE_ENDIAN);
    buffer.put(0, mode);
    buffer.put(1, (byte) 1);
    byte[] tokenBytes = token.getBytes(StandardCharsets.US_ASCII);
    for (int i = 0; i < 25; i++) {
      if (i < tokenBytes.length) {
        buffer.put(2 + i, tokenBytes[i]);
      } else if (padWithZeros) {
        buffer.put(2 + i, (byte) 0);
      } else {
        buffer.put(2 + i, (byte) ' ');
      }
    }
    buffer.putLong(27, 1L);
    buffer.putLong(35, exchangeTimestampMs);
    buffer.putLong(43, ltpPaise);
    return buffer.array();
  }
}
