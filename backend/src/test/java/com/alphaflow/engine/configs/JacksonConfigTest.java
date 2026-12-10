package com.alphaflow.engine.configs;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import com.alphaflow.api.configs.JacksonConfig;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class JacksonConfigTest {

  @Test
  void testObjectMapperBean() throws Exception {
    JacksonConfig config = new JacksonConfig();
    ObjectMapper mapper = config.objectMapper();
    assertNotNull(mapper);
    assertFalse(mapper.isEnabled(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES));
    assertFalse(mapper.isEnabled(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS));

    LocalDate date = LocalDate.of(2026, 12, 10);
    String json = mapper.writeValueAsString(date);
    assertEquals("\"2026-12-10\"", json);
    assertEquals(date, mapper.readValue(json, LocalDate.class));
  }
}
