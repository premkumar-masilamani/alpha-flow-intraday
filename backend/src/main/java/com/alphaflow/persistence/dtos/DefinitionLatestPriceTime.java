package com.alphaflow.persistence.dtos;

import java.time.OffsetDateTime;

public record DefinitionLatestPriceTime(
    Long indicatorDefinitionId, OffsetDateTime latestPriceTime) {}
