package com.alphaflow.engine.strategies.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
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
public class Reversal411StrategyState {

  private LocalDate sessionDate;
  private BigDecimal dayOpen;
  private List<String> priorDayColors;
  private int streakCount;
  private String matchedDirection;
  private String matchedPattern;
  @Builder.Default private boolean notificationSent = false;
  private OffsetDateTime alertTimestamp;

  public Reversal411StrategyState(LocalDate sessionDate) {
    this.sessionDate = sessionDate;
    this.matchedDirection = "NONE";
    this.notificationSent = false;
  }

  public Reversal411StrategyState(
      LocalDate sessionDate, BigDecimal dayOpen, List<String> priorDayColors) {
    this.sessionDate = sessionDate;
    this.dayOpen = dayOpen;
    this.priorDayColors = priorDayColors;
    this.matchedDirection = "NONE";
    this.notificationSent = false;
  }
}
