package com.alphaflow.persistence.projections;

import java.time.OffsetDateTime;

/** Database projection for an indicator definition ID and its latest computed timestamp. */
public record DefinitionLatestPriceTimeProjection(
    Long indicatorDefinitionId, OffsetDateTime latestPriceTime) {}
