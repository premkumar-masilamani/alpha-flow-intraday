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
import java.math.BigDecimal;
import java.time.LocalDate;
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
@Table(name = "strategy_runs")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@ToString(exclude = "ticker")
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
public class StrategyRun {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "strategy_run_id")
  @EqualsAndHashCode.Include
  private Long strategyRunId;

  @Column(name = "strategy_name", nullable = false, length = 100)
  private String strategyName;

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "ticker_id", nullable = false)
  private Ticker ticker;

  @Column(name = "entry_date", nullable = false)
  private LocalDate entryDate;

  @Column(name = "exit_date")
  private LocalDate exitDate;

  @Column(name = "direction", nullable = false, length = 10)
  private String direction;

  @Column(name = "entry_price", precision = 18, scale = 4, nullable = false)
  private BigDecimal entryPrice;

  @Column(name = "exit_price", precision = 18, scale = 4)
  private BigDecimal exitPrice;

  @Column(name = "invested_amount", precision = 18, scale = 4)
  private BigDecimal investedAmount;

  @Column(name = "final_amount", precision = 18, scale = 4)
  private BigDecimal finalAmount;

  @Column(name = "return_pct", precision = 10, scale = 2)
  private BigDecimal returnPct;

  @Column(name = "notification", nullable = false)
  @Builder.Default
  private Boolean notification = false;

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(name = "state", columnDefinition = "jsonb", nullable = false)
  @Builder.Default
  private Map<String, Object> state = new HashMap<>();
}
