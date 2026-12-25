package com.alphaflow.persistence.entities;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.SequenceGenerator;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.util.Properties;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class SequenceBatchConfigTest {

  private static Stream<Arguments> sequenceEntityConfigurations() {
    return Stream.of(
        Arguments.of(
            IntradayPrice.class,
            "intradayPriceId",
            "intraday_prices_seq_gen",
            "intraday_prices_intraday_price_id_seq"),
        Arguments.of(
            LiveQuote.class, "liveQuoteId", "live_quotes_seq_gen", "live_quotes_live_quote_id_seq"),
        Arguments.of(
            IntradayIndicator.class,
            "intradayIndicatorId",
            "intraday_indicators_seq_gen",
            "intraday_indicators_intraday_indicator_id_seq"),
        Arguments.of(
            AngelOneScrip.class,
            "scripId",
            "angel_one_scrips_seq_gen",
            "angel_one_scrips_scrip_id_seq"));
  }

  @ParameterizedTest
  @MethodSource("sequenceEntityConfigurations")
  void highVolumeEntityUsesSequenceGenerationWithAllocationSize50(
      Class<?> entityClass, String idFieldName, String expectedGenerator, String expectedSequence)
      throws NoSuchFieldException {
    Field idField = entityClass.getDeclaredField(idFieldName);

    GeneratedValue generatedValue = idField.getAnnotation(GeneratedValue.class);
    assertNotNull(generatedValue, entityClass.getSimpleName() + " must declare @GeneratedValue");
    assertEquals(GenerationType.SEQUENCE, generatedValue.strategy());
    assertEquals(expectedGenerator, generatedValue.generator());

    SequenceGenerator sequenceGenerator = idField.getAnnotation(SequenceGenerator.class);
    assertNotNull(
        sequenceGenerator, entityClass.getSimpleName() + " must declare @SequenceGenerator");
    assertEquals(expectedGenerator, sequenceGenerator.name());
    assertEquals(expectedSequence, sequenceGenerator.sequenceName());
    assertEquals(50, sequenceGenerator.allocationSize());
  }

  @Test
  void applicationPropertiesEnablesJdbcBatchingAndBatchedInsertRewriting() throws IOException {
    Properties props = new Properties();
    try (InputStream stream = getClass().getResourceAsStream("/application.properties")) {
      assertNotNull(stream, "application.properties must exist on classpath");
      props.load(stream);
    }

    String datasourceUrl = props.getProperty("spring.datasource.url");
    assertNotNull(datasourceUrl);
    assertTrue(
        datasourceUrl.contains("reWriteBatchedInserts=true"),
        "spring.datasource.url must include reWriteBatchedInserts=true");
    assertEquals("100", props.getProperty("spring.jpa.properties.hibernate.jdbc.batch_size"));
    assertEquals("true", props.getProperty("spring.jpa.properties.hibernate.order_inserts"));
    assertEquals("true", props.getProperty("spring.jpa.properties.hibernate.order_updates"));
    assertEquals(
        "true", props.getProperty("spring.jpa.properties.hibernate.jdbc.batch_versioned_data"));
  }
}
