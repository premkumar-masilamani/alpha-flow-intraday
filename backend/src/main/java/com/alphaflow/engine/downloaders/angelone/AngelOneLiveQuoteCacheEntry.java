package com.alphaflow.engine.downloaders.angelone;

import com.alphaflow.engine.downloaders.angelone.dtos.AngelOneQuote;
import java.time.Instant;

public record AngelOneLiveQuoteCacheEntry(
    String symbolToken, AngelOneQuote quote, Instant receivedAt) {}
