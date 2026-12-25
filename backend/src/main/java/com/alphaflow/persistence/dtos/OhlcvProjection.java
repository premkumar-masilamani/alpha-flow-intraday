package com.alphaflow.persistence.dtos;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

public record OhlcvProjection(
    OffsetDateTime priceTime,
    BigDecimal priceOpen,
    BigDecimal priceHigh,
    BigDecimal priceLow,
    BigDecimal priceClose,
    BigDecimal volume) {}
