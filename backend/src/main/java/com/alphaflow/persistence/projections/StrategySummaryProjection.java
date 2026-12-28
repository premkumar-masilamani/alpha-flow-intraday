package com.alphaflow.persistence.projections;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Database projection for per-strategy trade summary metrics on a ticker. */
public interface StrategySummaryProjection {

  String getStrategyName();

  long getRunCount();

  LocalDate getLatestEntryDate();

  LocalDate getFirstEntryDate();

  LocalDate getLatestExitDate();

  BigDecimal getLatestFinalAmount();
}
