package com.alphaflow.engine.downloaders.angelone;

import com.alphaflow.engine.configs.AngelOneConfig;
import com.alphaflow.engine.configs.MarketConfig;
import com.alphaflow.engine.downloaders.angelone.dtos.AngelOneInstrument;
import com.alphaflow.engine.services.TradingCalendarService;
import com.alphaflow.persistence.entities.AngelOneScrip;
import com.alphaflow.persistence.entities.Ticker;
import com.alphaflow.persistence.enums.TickerType;
import com.alphaflow.persistence.repositories.AngelOneScripRepository;
import com.alphaflow.persistence.repositories.TickerRepository;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Component
@Slf4j
public class AngelOneScripMasterManager {

  private static final int BATCH_SIZE = 500;
  private static final int DEFAULT_LOT_SIZE = 1;
  private static final BigDecimal HUNDRED = new BigDecimal("100");
  private static final BigDecimal STRIKE_SCALE_THRESHOLD = new BigDecimal("100000");
  private static final BigDecimal ZERO_TICK_SIZE =
      BigDecimal.ZERO.setScale(4, RoundingMode.HALF_UP);
  private static final DateTimeFormatter EXPIRY_FORMATTER =
      new DateTimeFormatterBuilder()
          .parseCaseInsensitive()
          .appendPattern("ddMMMyyyy")
          .toFormatter(Locale.ENGLISH);

  private final AngelOneConfig config;
  private final ObjectMapper objectMapper;
  private final TickerRepository tickerRepository;
  private final AngelOneScripRepository angelOneScripRepository;
  private final RestClient restClient;

  @Autowired
  public AngelOneScripMasterManager(
      AngelOneConfig config,
      ObjectMapper objectMapper,
      TickerRepository tickerRepository,
      AngelOneScripRepository angelOneScripRepository,
      @Autowired(required = false) RestClient.Builder restClientBuilder) {
    this.config = config;
    this.objectMapper = objectMapper;
    this.tickerRepository = tickerRepository;
    this.angelOneScripRepository = angelOneScripRepository;
    this.restClient =
        (restClientBuilder != null ? restClientBuilder : RestClient.builder()).build();
  }

  @Transactional
  public void syncScripMaster() {
    syncScripMaster(LocalDate.now(MarketConfig.IST_ZONE));
  }

  @Transactional
  public void syncScripMaster(LocalDate sessionDate) {
    if (TradingCalendarService.isTradingDay(sessionDate)) {
      List<Ticker> activeTickers =
          tickerRepository.findByIsActiveTrueAndTickerType(TickerType.INDEX);
      Map<String, Ticker> missingScripsByName = findMissingScripNames(activeTickers, sessionDate);
      if (!missingScripsByName.isEmpty()) {
        downloadAndPersistScrips(sessionDate, missingScripsByName);
      } else {
        log.info(
            "Angel One Scrip Master is already populated in DB for session date {}.", sessionDate);
      }
    } else {
      log.info(
          "Skipping Angel One Scrip Master sync: {} is not an active Indian trading day.",
          sessionDate);
    }
  }

  @Transactional
  public List<AngelOneInstrument> getNfoOptions(Ticker ticker, LocalDate sessionDate) {
    if (ticker != null && TradingCalendarService.isTradingDay(sessionDate)) {
      if (!angelOneScripRepository.existsByTickerAndSessionDate(ticker, sessionDate)) {
        log.info(
            "NFO options missing in DB for ticker {} on {}; triggering on-demand scrip master sync.",
            ticker.getTickerSymbol(),
            sessionDate);
        syncScripMaster(sessionDate);
      }
      List<AngelOneScrip> scrips =
          angelOneScripRepository.findByTickerAndSessionDateOrderByExpiryDateAscStrikePriceAsc(
              ticker, sessionDate);
      return scrips.stream().map(this::toInstrument).toList();
    } else {
      log.debug("Skipping NFO options lookup for ticker {} on date {}.", ticker, sessionDate);
      return Collections.emptyList();
    }
  }

  private Map<String, Ticker> findMissingScripNames(
      List<Ticker> activeTickers, LocalDate sessionDate) {
    Map<String, Ticker> missingScripsByName = new HashMap<>();
    for (Ticker ticker : activeTickers) {
      if (StringUtils.isNotBlank(ticker.getScripSymbol())
          && !angelOneScripRepository.existsByTickerAndSessionDate(ticker, sessionDate)) {
        missingScripsByName.put(ticker.getScripSymbol().trim().toUpperCase(Locale.ROOT), ticker);
      }
    }
    return missingScripsByName;
  }

  private void downloadAndPersistScrips(
      LocalDate sessionDate, Map<String, Ticker> missingScripsByName) {
    log.info(
        "Streaming Angel One NFO Scrip Master for session date {} ({} underlyings)...",
        sessionDate,
        missingScripsByName.size());
    try {
      Optional<List<AngelOneScrip>> parsedScripsOptional =
          restClient
              .get()
              .uri(config.getScripMasterUrl())
              .exchange((request, response) -> {
                if (response.getStatusCode().isError()) {
                  throw new RestClientException(
                      "HTTP error fetching scrip master: " + response.getStatusCode());
                }
                return parseMatchingScrips(response.getBody(), sessionDate, missingScripsByName);
              });

      if (parsedScripsOptional.isPresent()) {
        List<AngelOneScrip> parsedScrips = parsedScripsOptional.get();
        int deletedCount = angelOneScripRepository.deleteBySessionDateBefore(sessionDate);
        saveInBatches(parsedScrips);
        log.info(
            "Synced {} Angel One NFO scrips for {} (purged {} stale rows).",
            parsedScrips.size(),
            sessionDate,
            deletedCount);
      }
    } catch (RestClientException exception) {
      log.error("Failed to fetch Angel One Scrip Master: {}", exception.getMessage(), exception);
    }
  }

  private Optional<List<AngelOneScrip>> parseMatchingScrips(
      InputStream inputStream, LocalDate sessionDate, Map<String, Ticker> missingScripsByName)
      throws IOException {
    List<AngelOneScrip> matchingScrips = new ArrayList<>();
    JsonParser parser = objectMapper.getFactory().createParser(inputStream);
    try {
      JsonToken firstToken = parser.nextToken();
      if (firstToken == JsonToken.START_ARRAY) {
        while (parser.nextToken() != JsonToken.END_ARRAY) {
          if (parser.currentToken() == JsonToken.START_OBJECT) {
            AngelOneScrip scrip = parseObject(parser, sessionDate, missingScripsByName);
            if (scrip != null) {
              matchingScrips.add(scrip);
            }
          } else {
            throw new IOException(
                "Unexpected token inside scrip master array: " + parser.currentToken());
          }
        }
        return Optional.of(matchingScrips);
      } else {
        log.warn("Scrip master response is empty or not a JSON array (token={}).", firstToken);
        return Optional.empty();
      }
    } finally {
      parser.close();
    }
  }

  private AngelOneScrip parseObject(
      JsonParser parser, LocalDate sessionDate, Map<String, Ticker> missingScripsByName)
      throws IOException {
    String token = null;
    String symbol = null;
    String name = null;
    String rawExpiry = null;
    String rawStrike = null;
    String rawLotSize = null;
    String instrumentType = null;
    String exchange = null;
    String rawTickSize = null;

    while (parser.nextToken() != JsonToken.END_OBJECT) {
      String fieldName = parser.currentName();
      parser.nextToken();
      switch (fieldName) {
        case "token" -> token = parser.getValueAsString();
        case "symbol" -> symbol = parser.getValueAsString();
        case "name" -> name = parser.getValueAsString();
        case "expiry" -> rawExpiry = parser.getValueAsString();
        case "strike" -> rawStrike = parser.getValueAsString();
        case "lotsize" -> rawLotSize = parser.getValueAsString();
        case "instrumenttype" -> instrumentType = parser.getValueAsString();
        case "exch_seg" -> exchange = parser.getValueAsString();
        case "tick_size" -> rawTickSize = parser.getValueAsString();
        default -> parser.skipChildren();
      }
    }

    if (isMatchingNfoOption(exchange, instrumentType, name, missingScripsByName)) {
      LocalDate expiryDate = parseExpiryDate(rawExpiry);
      BigDecimal strikePrice = normalizeStrike(rawStrike);
      if (expiryDate != null && strikePrice != null && StringUtils.isNotBlank(token)) {
        String normalizedName = name.trim().toUpperCase(Locale.ROOT);
        Ticker ticker = missingScripsByName.get(normalizedName);
        return AngelOneScrip.builder()
            .ticker(ticker)
            .sessionDate(sessionDate)
            .token(token.trim())
            .symbol(symbol)
            .name(normalizedName)
            .expiryDate(expiryDate)
            .strikePrice(strikePrice)
            .lotSize((short) parseIntOrDefault(rawLotSize, DEFAULT_LOT_SIZE))
            .instrumentType(instrumentType)
            .exchange(exchange)
            .tickSize(parseTickSize(rawTickSize))
            .build();
      }
    }
    return null;
  }

  private boolean isMatchingNfoOption(
      String exchange,
      String instrumentType,
      String name,
      Map<String, Ticker> missingScripsByName) {
    return MarketConfig.EXCHANGE_SEGMENT_NFO.equalsIgnoreCase(exchange)
        && "OPTIDX".equalsIgnoreCase(instrumentType)
        && name != null
        && missingScripsByName.containsKey(name.trim().toUpperCase(Locale.ROOT));
  }

  private void saveInBatches(List<AngelOneScrip> scrips) {
    for (int i = 0; i < scrips.size(); i += BATCH_SIZE) {
      int endIndex = Math.min(i + BATCH_SIZE, scrips.size());
      angelOneScripRepository.saveAll(scrips.subList(i, endIndex));
    }
  }

  private AngelOneInstrument toInstrument(AngelOneScrip scrip) {
    return new AngelOneInstrument(
        scrip.getToken(),
        scrip.getSymbol(),
        scrip.getName(),
        scrip.getExpiryDate(),
        scrip.getStrikePrice(),
        scrip.getLotSize(),
        scrip.getInstrumentType(),
        scrip.getExchange());
  }

  private LocalDate parseExpiryDate(String rawExpiry) {
    if (StringUtils.isNotBlank(rawExpiry)) {
      try {
        return LocalDate.parse(rawExpiry.trim(), EXPIRY_FORMATTER);
      } catch (DateTimeParseException exception) {
        log.debug("Unable to parse expiry date '{}': {}", rawExpiry, exception.getMessage());
        return null;
      }
    } else {
      return null;
    }
  }

  private BigDecimal normalizeStrike(String rawStrike) {
    if (StringUtils.isNotBlank(rawStrike)) {
      try {
        BigDecimal parsedStrike = new BigDecimal(rawStrike.trim());
        if (parsedStrike.compareTo(STRIKE_SCALE_THRESHOLD) >= 0) {
          return parsedStrike.divide(HUNDRED, 4, RoundingMode.HALF_UP);
        } else {
          return parsedStrike.setScale(4, RoundingMode.HALF_UP);
        }
      } catch (NumberFormatException exception) {
        log.debug("Unable to parse strike price '{}': {}", rawStrike, exception.getMessage());
        return null;
      }
    } else {
      return null;
    }
  }

  private int parseIntOrDefault(String rawValue, int defaultValue) {
    if (StringUtils.isNotBlank(rawValue)) {
      try {
        return Integer.parseInt(rawValue.trim());
      } catch (NumberFormatException exception) {
        log.debug("Unable to parse integer '{}': {}", rawValue, exception.getMessage());
        return defaultValue;
      }
    } else {
      return defaultValue;
    }
  }

  private BigDecimal parseTickSize(String rawTickSize) {
    if (StringUtils.isNotBlank(rawTickSize)) {
      try {
        return new BigDecimal(rawTickSize.trim()).setScale(4, RoundingMode.HALF_UP);
      } catch (NumberFormatException exception) {
        log.debug("Unable to parse tick size '{}': {}", rawTickSize, exception.getMessage());
        return ZERO_TICK_SIZE;
      }
    } else {
      return ZERO_TICK_SIZE;
    }
  }
}
