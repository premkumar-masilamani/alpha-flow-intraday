package com.alphaflow.persistence.entities;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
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
@Table(name = "intraday_indicators")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@ToString(exclude = {"ticker", "indicatorDefinition"})
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
public class IntradayIndicator {

  @Id
  @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "intraday_indicators_seq_gen")
  @SequenceGenerator(
      name = "intraday_indicators_seq_gen",
      sequenceName = "intraday_indicators_intraday_indicator_id_seq",
      allocationSize = 50)
  @Column(name = "intraday_indicator_id")
  private Long intradayIndicatorId;

  @EqualsAndHashCode.Include
  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "indicator_id", nullable = false)
  private IndicatorDefinition indicatorDefinition;

  @EqualsAndHashCode.Include
  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "ticker_id", nullable = false)
  private Ticker ticker;

  @EqualsAndHashCode.Include
  @Column(name = "timeframe", nullable = false, length = 20)
  private String timeframe;

  @EqualsAndHashCode.Include
  @Column(name = "price_time", nullable = false)
  private OffsetDateTime priceTime;

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(name = "values", columnDefinition = "jsonb", nullable = false)
  private Map<String, BigDecimal> values;
}
