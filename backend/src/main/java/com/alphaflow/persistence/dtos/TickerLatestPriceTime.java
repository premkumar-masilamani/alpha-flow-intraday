package com.alphaflow.persistence.dtos;

import com.alphaflow.persistence.entities.Ticker;
import java.time.OffsetDateTime;

public record TickerLatestPriceTime(Ticker ticker, OffsetDateTime latestPriceTime) {}
