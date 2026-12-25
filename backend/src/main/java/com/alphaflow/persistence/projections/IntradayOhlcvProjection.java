package com.alphaflow.persistence.projections;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

/** Database projection for lightweight OHLCV candle columns without full entity loading. */
public record IntradayOhlcvProjection(
    OffsetDateTime priceTime,
    BigDecimal priceOpen,
    BigDecimal priceHigh,
    BigDecimal priceLow,
    BigDecimal priceClose,
    BigDecimal volume) {}
