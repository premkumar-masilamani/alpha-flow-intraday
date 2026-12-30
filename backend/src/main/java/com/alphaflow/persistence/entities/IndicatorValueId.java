package com.alphaflow.persistence.entities;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.io.Serializable;
import java.time.OffsetDateTime;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Embeddable
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode
public class IndicatorValueId implements Serializable {

  private static final long serialVersionUID = 1L;

  @Column(name = "ticker_id", nullable = false)
  private Short tickerId;

  @Column(name = "price_time", nullable = false)
  private OffsetDateTime priceTime;
}
