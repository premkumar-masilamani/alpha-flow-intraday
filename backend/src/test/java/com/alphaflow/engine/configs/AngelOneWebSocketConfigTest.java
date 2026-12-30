package com.alphaflow.engine.configs;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class AngelOneWebSocketConfigTest {

  @Test
  void testValidateSucceedsWithValidProperties() {
    AngelOneWebSocketConfig config = new AngelOneWebSocketConfig();
    config.setUrl("wss://smartapisocket.angelone.in/smart-stream");
    config.setHeartbeatSeconds(10L);
    config.setStaleThresholdSeconds(90L);

    assertDoesNotThrow(config::validate);
  }

  @Test
  void testValidateFailsWhenUrlMissingOrUnexpanded() {
    AngelOneWebSocketConfig nullUrl = new AngelOneWebSocketConfig();
    nullUrl.setHeartbeatSeconds(10L);
    nullUrl.setStaleThresholdSeconds(90L);
    assertThrows(IllegalStateException.class, nullUrl::validate);

    AngelOneWebSocketConfig blankUrl = new AngelOneWebSocketConfig();
    blankUrl.setUrl("   ");
    blankUrl.setHeartbeatSeconds(10L);
    blankUrl.setStaleThresholdSeconds(90L);
    assertThrows(IllegalStateException.class, blankUrl::validate);

    AngelOneWebSocketConfig unexpandedUrl = new AngelOneWebSocketConfig();
    unexpandedUrl.setUrl("${ANGEL_ONE_WS_URL}");
    unexpandedUrl.setHeartbeatSeconds(10L);
    unexpandedUrl.setStaleThresholdSeconds(90L);
    assertThrows(IllegalStateException.class, unexpandedUrl::validate);
  }

  @Test
  void testValidateFailsWhenHeartbeatInvalid() {
    AngelOneWebSocketConfig nullHeartbeat = new AngelOneWebSocketConfig();
    nullHeartbeat.setUrl("wss://smartapisocket.angelone.in/smart-stream");
    nullHeartbeat.setStaleThresholdSeconds(90L);
    assertThrows(IllegalStateException.class, nullHeartbeat::validate);

    AngelOneWebSocketConfig zeroHeartbeat = new AngelOneWebSocketConfig();
    zeroHeartbeat.setUrl("wss://smartapisocket.angelone.in/smart-stream");
    zeroHeartbeat.setHeartbeatSeconds(0L);
    zeroHeartbeat.setStaleThresholdSeconds(90L);
    assertThrows(IllegalStateException.class, zeroHeartbeat::validate);
  }

  @Test
  void testValidateFailsWhenStaleThresholdInvalid() {
    AngelOneWebSocketConfig nullStale = new AngelOneWebSocketConfig();
    nullStale.setUrl("wss://smartapisocket.angelone.in/smart-stream");
    nullStale.setHeartbeatSeconds(10L);
    assertThrows(IllegalStateException.class, nullStale::validate);

    AngelOneWebSocketConfig zeroStale = new AngelOneWebSocketConfig();
    zeroStale.setUrl("wss://smartapisocket.angelone.in/smart-stream");
    zeroStale.setHeartbeatSeconds(10L);
    zeroStale.setStaleThresholdSeconds(0L);
    assertThrows(IllegalStateException.class, zeroStale::validate);
  }
}
