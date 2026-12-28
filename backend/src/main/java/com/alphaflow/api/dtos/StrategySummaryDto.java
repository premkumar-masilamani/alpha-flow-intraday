package com.alphaflow.api.dtos;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.Builder;

@Builder
public record StrategySummaryDto(
    @JsonProperty("name") String name,
    @JsonProperty("tickerScope") String tickerScope,
    @JsonProperty("replayEligible") boolean replayEligible,
    @JsonProperty("runCount") long runCount,
    @JsonProperty("firstEntryDate") LocalDate firstEntryDate,
    @JsonProperty("latestEntryDate") LocalDate latestEntryDate,
    @JsonProperty("latestExitDate") LocalDate latestExitDate,
    @JsonProperty("latestFinalAmount") BigDecimal latestFinalAmount,
    @JsonProperty("totalReturnPct") BigDecimal totalReturnPct,
    @JsonProperty("cagrPct") BigDecimal cagrPct) {}
