package com.alphaflow.persistence.entities;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.Map;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "strategy_states")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@ToString(exclude = "ticker")
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
public class StrategyState {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "strategy_state_id")
  @EqualsAndHashCode.Include
  private Long strategyStateId;

  @Column(name = "strategy_name", nullable = false, length = 100)
  private String strategyName;

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "ticker_id", nullable = false)
  private Ticker ticker;

  @Column(name = "session_date", nullable = false)
  private LocalDate sessionDate;

  @Column(name = "notification_sent", nullable = false)
  @Builder.Default
  private Boolean notificationSent = false;

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(name = "state_data", columnDefinition = "jsonb", nullable = false)
  @Builder.Default
  private Map<String, Object> stateData = new HashMap<>();

  @Column(name = "created_at", nullable = false)
  @Builder.Default
  private OffsetDateTime createdAt = OffsetDateTime.now();

  @Column(name = "updated_at", nullable = false)
  @Builder.Default
  private OffsetDateTime updatedAt = OffsetDateTime.now();
}
