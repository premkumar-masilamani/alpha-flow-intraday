package com.alphaflow.api.dtos;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.Builder;

@Builder
public record StrategySummaryDto(
    @JsonProperty("name") String name,
    @JsonProperty("tickerScope") String tickerScope,
    @JsonProperty("executionMode") String executionMode,
    @JsonProperty("backtestEligible") boolean backtestEligible,
    @JsonProperty("runCount") long runCount,
    @JsonProperty("latestEntryDate") LocalDate latestEntryDate,
    @JsonProperty("latestFinalAmount") BigDecimal latestFinalAmount,
    @JsonProperty("cagrPct") BigDecimal cagrPct) {}
