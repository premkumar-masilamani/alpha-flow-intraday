package com.alphaflow.api.dtos;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.Map;
import lombok.Builder;

@Builder
public record IndicatorPointDto(
    @JsonProperty("date") OffsetDateTime date,
    @JsonProperty("values") Map<String, BigDecimal> values) {}
