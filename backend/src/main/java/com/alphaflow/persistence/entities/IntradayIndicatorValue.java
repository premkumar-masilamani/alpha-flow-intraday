package com.alphaflow.persistence.entities;

import com.alphaflow.persistence.converters.RealBigDecimalConverter;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MapsId;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;
import org.springframework.data.domain.Persistable;

@Entity
@Table(name = "intraday_indicator_values")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@ToString(exclude = {"ticker"})
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
public class IntradayIndicatorValue implements Persistable<IntradayIndicatorValueId> {

  @EqualsAndHashCode.Include @EmbeddedId private IntradayIndicatorValueId id;

  @ManyToOne(fetch = FetchType.LAZY)
  @MapsId("tickerId")
  @JoinColumn(name = "ticker_id", nullable = false)
  private Ticker ticker;

  @Convert(converter = RealBigDecimalConverter.class)
  @Column(name = "supertrend_close_7_3_val", columnDefinition = "real", precision = 18, scale = 4)
  private BigDecimal supertrendClose73Val;

  @Convert(converter = RealBigDecimalConverter.class)
  @Column(name = "supertrend_close_14_2_val", columnDefinition = "real", precision = 18, scale = 4)
  private BigDecimal supertrendClose142Val;

  @Convert(converter = RealBigDecimalConverter.class)
  @Column(name = "supertrend_close_21_1_val", columnDefinition = "real", precision = 18, scale = 4)
  private BigDecimal supertrendClose211Val;

  @Convert(converter = RealBigDecimalConverter.class)
  @Column(name = "sma_volume_20", columnDefinition = "real", precision = 18, scale = 4)
  private BigDecimal smaVolume20;

  @Column(name = "supertrend_close_7_3_dir")
  private Short supertrendClose73Dir;

  @Column(name = "supertrend_close_14_2_dir")
  private Short supertrendClose142Dir;

  @Column(name = "supertrend_close_21_1_dir")
  private Short supertrendClose211Dir;

  @Transient @Builder.Default private boolean isNewRecord = true;

  @Override
  public IntradayIndicatorValueId getId() {
    return id;
  }

  @Override
  public boolean isNew() {
    return isNewRecord;
  }

  public OffsetDateTime resolvePriceTime() {
    return id.getPriceTime();
  }

  @PostLoad
  @PostPersist
  void markNotNew() {
    this.isNewRecord = false;
  }
}
