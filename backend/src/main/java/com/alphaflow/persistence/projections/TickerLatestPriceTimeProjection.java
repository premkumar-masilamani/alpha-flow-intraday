package com.alphaflow.persistence.projections;

import com.alphaflow.persistence.entities.Ticker;
import java.time.OffsetDateTime;

/** Database projection for an active ticker and its latest persisted price timestamp. */
public record TickerLatestPriceTimeProjection(Ticker ticker, OffsetDateTime latestPriceTime) {}
