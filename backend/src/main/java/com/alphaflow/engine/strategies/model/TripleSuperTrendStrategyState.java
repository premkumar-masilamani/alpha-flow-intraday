package com.alphaflow.engine.strategies.model;

import com.alphaflow.engine.strategies.enums.TripleSuperTrendRegime;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@JsonIgnoreProperties(ignoreUnknown = true)
public class TripleSuperTrendStrategyState {

  @Builder.Default private TripleSuperTrendRegime regime = TripleSuperTrendRegime.NEUTRAL;
  private OffsetDateTime lastEvaluatedBarTime;
  private OffsetDateTime lastCheckedBucketTime;
  private OffsetDateTime confirm1Time;
  private BigDecimal confirm1Close;
  private OffsetDateTime entryTime;
  private LocalDate entryDate;
  private BigDecimal entryPrice;
  private BigDecimal st1AtEntry;
  private BigDecimal st2AtEntry;
  private BigDecimal st3AtEntry;
  private BigDecimal maxFavorableExcursionPts;
}
