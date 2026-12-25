package com.alphaflow.persistence.entities;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;

@Entity
@Table(
    name = "angel_one_scrips",
    uniqueConstraints =
        @UniqueConstraint(
            name = "uk_angel_one_scrips_ticker_token_session",
            columnNames = {"ticker_id", "token", "session_date"}))
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@ToString(exclude = "ticker")
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
public class AngelOneScrip {

  @Id
  @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "angel_one_scrips_seq_gen")
  @SequenceGenerator(
      name = "angel_one_scrips_seq_gen",
      sequenceName = "angel_one_scrips_scrip_id_seq",
      allocationSize = 50)
  @Column(name = "scrip_id")
  @EqualsAndHashCode.Include
  private Long scripId;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "ticker_id", nullable = false)
  private Ticker ticker;

  @Column(name = "session_date", nullable = false)
  private LocalDate sessionDate;

  @Column(name = "token", length = 50, nullable = false)
  private String token;

  @Column(name = "symbol", length = 100, nullable = false)
  private String symbol;

  @Column(name = "name", length = 50, nullable = false)
  private String name;

  @Column(name = "expiry_date", nullable = false)
  private LocalDate expiryDate;

  @Column(name = "strike_price", precision = 18, scale = 4, nullable = false)
  private BigDecimal strikePrice;

  @Column(name = "lot_size", nullable = false)
  private Integer lotSize;

  @Column(name = "instrument_type", length = 20, nullable = false)
  private String instrumentType;

  @Column(name = "exchange", length = 20, nullable = false)
  private String exchange;

  @Column(name = "tick_size", precision = 10, scale = 4, nullable = false)
  private BigDecimal tickSize;

  @Column(name = "created_at", nullable = false, updatable = false)
  private OffsetDateTime createdAt;

  @PrePersist
  void onCreate() {
    if (createdAt == null) {
      createdAt = OffsetDateTime.now(ZoneOffset.UTC);
    }
  }
}
