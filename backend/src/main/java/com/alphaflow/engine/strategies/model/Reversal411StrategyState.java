package com.alphaflow.engine.strategies.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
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
@JsonIgnoreProperties(ignoreUnknown = true)
public class Reversal411StrategyState {

  private LocalDate sessionDate;
  private BigDecimal dayOpen;
  private List<String> priorDayColors;
  private int streakCount;
  private String matchedDirection;
  private String matchedPattern;
  private String previousEntryDirection;
  private String previousEntryPattern;
  @Builder.Default private int positionAgeDays = 0;
  @Builder.Default private String exitSignal = "NONE";
  @Builder.Default private boolean notificationSent = false;
  private OffsetDateTime notificationTimestamp;

  public Reversal411StrategyState(LocalDate sessionDate) {
    this.sessionDate = sessionDate;
    this.matchedDirection = "NONE";
    this.exitSignal = "NONE";
    this.notificationSent = false;
  }

  public Reversal411StrategyState(
      LocalDate sessionDate, BigDecimal dayOpen, List<String> priorDayColors) {
    this.sessionDate = sessionDate;
    this.dayOpen = dayOpen;
    this.priorDayColors = priorDayColors;
    this.matchedDirection = "NONE";
    this.exitSignal = "NONE";
    this.notificationSent = false;
  }
}
