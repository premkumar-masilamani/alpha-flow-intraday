package com.alphaflow.api.dtos;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Map;
import lombok.Builder;

@Builder
public record StrategyRunDto(
    @JsonProperty("id") Long id,
    @JsonProperty("strategyName") String strategyName,
    @JsonProperty("tickerSymbol") String tickerSymbol,
    @JsonProperty("entryDate") LocalDate entryDate,
    @JsonProperty("exitDate") LocalDate exitDate,
    @JsonProperty("direction") String direction,
    @JsonProperty("entryPrice") BigDecimal entryPrice,
    @JsonProperty("exitPrice") BigDecimal exitPrice,
    @JsonProperty("status") String status,
    @JsonProperty("notification") Boolean notification,
    @JsonProperty("state") Map<String, Object> state,
    @JsonProperty("updatedAt") OffsetDateTime updatedAt) {}
