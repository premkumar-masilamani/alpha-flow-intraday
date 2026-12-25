package com.alphaflow.engine.strategies.model;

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
public class Intraday70PBounceStrategyState {

  private LocalDate sessionDate;
  private LocalDate previousTradingDate;
  private BigDecimal previousDayHigh;
  private BigDecimal previousDayLow;

  @Builder.Default private Boolean bearBreachDetected = false;
  private OffsetDateTime bearBreachTime;
  private BigDecimal bearLowestPrice;
  @Builder.Default private Boolean bearBreachNotificationSent = false;

  @Builder.Default private Boolean bearReversalDetected = false;
  private OffsetDateTime bearReversalTime;
  private BigDecimal bearReversalPrice;
  @Builder.Default private Boolean bearReversalNotificationSent = false;
  private String bearRecommendedOption;
  @Builder.Default private Boolean bearExitNotificationSent = false;
  private OffsetDateTime bearExitTime;
  private BigDecimal bearExitPrice;

  @Builder.Default private Boolean bullBreachDetected = false;
  private OffsetDateTime bullBreachTime;
  private BigDecimal bullHighestPrice;
  @Builder.Default private Boolean bullBreachNotificationSent = false;

  @Builder.Default private Boolean bullReversalDetected = false;
  private OffsetDateTime bullReversalTime;
  private BigDecimal bullReversalPrice;
  @Builder.Default private Boolean bullReversalNotificationSent = false;
  private String bullRecommendedOption;
  @Builder.Default private Boolean bullExitNotificationSent = false;
  private OffsetDateTime bullExitTime;
  private BigDecimal bullExitPrice;

  public Intraday70PBounceStrategyState(LocalDate sessionDate) {
    this.sessionDate = sessionDate;
    this.bearBreachDetected = false;
    this.bearBreachNotificationSent = false;
    this.bearReversalDetected = false;
    this.bearReversalNotificationSent = false;
    this.bearExitNotificationSent = false;
    this.bullBreachDetected = false;
    this.bullBreachNotificationSent = false;
    this.bullReversalDetected = false;
    this.bullReversalNotificationSent = false;
    this.bullExitNotificationSent = false;
  }

  public Intraday70PBounceStrategyState(
      LocalDate sessionDate,
      LocalDate previousTradingDate,
      BigDecimal previousDayHigh,
      BigDecimal previousDayLow) {
    this(sessionDate);
    this.previousTradingDate = previousTradingDate;
    this.previousDayHigh = previousDayHigh;
    this.previousDayLow = previousDayLow;
  }

  public boolean isBearBreachNotified() {
    return Boolean.TRUE.equals(bearBreachDetected);
  }

  public void setBearBreachNotified(boolean notified) {
    this.bearBreachDetected = notified;
  }

  public boolean isBearReversalNotified() {
    return Boolean.TRUE.equals(bearReversalDetected);
  }

  public void setBearReversalNotified(boolean notified) {
    this.bearReversalDetected = notified;
  }

  public boolean isBullBreachNotified() {
    return Boolean.TRUE.equals(bullBreachDetected);
  }

  public void setBullBreachNotified(boolean notified) {
    this.bullBreachDetected = notified;
  }

  public boolean isBullReversalNotified() {
    return Boolean.TRUE.equals(bullReversalDetected);
  }

  public void setBullReversalNotified(boolean notified) {
    this.bullReversalDetected = notified;
  }

  public void resetForNewSession(LocalDate newSessionDate) {
    this.sessionDate = newSessionDate;
    this.previousTradingDate = null;
    this.previousDayHigh = null;
    this.previousDayLow = null;
    this.bearBreachDetected = false;
    this.bearBreachNotificationSent = false;
    this.bearBreachTime = null;
    this.bearLowestPrice = null;
    this.bearReversalDetected = false;
    this.bearReversalNotificationSent = false;
    this.bearReversalTime = null;
    this.bearReversalPrice = null;
    this.bearRecommendedOption = null;
    this.bearExitNotificationSent = false;
    this.bearExitTime = null;
    this.bearExitPrice = null;
    this.bullBreachDetected = false;
    this.bullBreachNotificationSent = false;
    this.bullBreachTime = null;
    this.bullHighestPrice = null;
    this.bullReversalDetected = false;
    this.bullReversalNotificationSent = false;
    this.bullReversalTime = null;
    this.bullReversalPrice = null;
    this.bullRecommendedOption = null;
    this.bullExitNotificationSent = false;
    this.bullExitTime = null;
    this.bullExitPrice = null;
  }
}
