package com.alphaflow.api.dtos;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Map;
import lombok.Builder;

@Builder
public record StrategyRunDto(
    @JsonProperty("id") Long id,
    @JsonProperty("strategyName") String strategyName,
    @JsonProperty("tickerSymbol") String tickerSymbol,
    @JsonProperty("sessionDate") LocalDate sessionDate,
    @JsonProperty("notification") Boolean notification,
    @JsonProperty("state") Map<String, Object> state,
    @JsonProperty("updatedAt") OffsetDateTime updatedAt) {}
