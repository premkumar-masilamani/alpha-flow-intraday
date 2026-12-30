package com.alphaflow.engine.downloaders.angelone;

import com.alphaflow.engine.downloaders.angelone.dtos.AngelOneQuote;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

@Component
public class AngelOneLiveQuoteCache {

  private final ConcurrentMap<String, AngelOneLiveQuoteCacheEntry> entriesByToken =
      new ConcurrentHashMap<>();

  public void put(AngelOneLiveQuoteCacheEntry entry) {
    if (entry != null && StringUtils.isNotBlank(entry.symbolToken())) {
      entriesByToken.put(entry.symbolToken(), entry);
    }
  }

  public Optional<AngelOneQuote> getFreshQuote(
      String symbolToken, Instant now, long staleThresholdSeconds) {
    AngelOneLiveQuoteCacheEntry entry = entriesByToken.get(symbolToken);
    if (entry != null
        && Duration.between(entry.receivedAt(), now).getSeconds() <= staleThresholdSeconds) {
      return Optional.of(entry.quote());
    } else {
      return Optional.empty();
    }
  }

  public void clear() {
    entriesByToken.clear();
  }

  public int size() {
    return entriesByToken.size();
  }
}
