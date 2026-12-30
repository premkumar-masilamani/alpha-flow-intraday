package com.alphaflow.persistence.projections;

import java.time.OffsetDateTime;

public record IndicatorColumnMaxTimeProjection(
    OffsetDateTime overallMaxTime,
    OffsetDateTime st73MaxTime,
    OffsetDateTime st142MaxTime,
    OffsetDateTime st211MaxTime,
    OffsetDateTime smaVol20MaxTime) {}
