package com.alphaflow.persistence.entities;

import com.alphaflow.persistence.enums.TickerType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "tickers")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
public class Ticker {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "ticker_id")
  @EqualsAndHashCode.Include
  private Short tickerId;

  @Column(name = "ticker_symbol", length = 20, nullable = false, unique = true)
  private String tickerSymbol;

  @Column(name = "ticker_name", length = 100, nullable = false)
  private String tickerName;

  @Column(name = "token", length = 20, nullable = false)
  private String token;

  @Column(name = "scrip_symbol", length = 20, nullable = false)
  private String scripSymbol;

  @Enumerated(EnumType.STRING)
  @Column(name = "ticker_type", length = 10, nullable = false)
  @Builder.Default
  private TickerType tickerType = TickerType.STOCK;

  @Column(name = "is_active", nullable = false)
  private Boolean isActive;
}
