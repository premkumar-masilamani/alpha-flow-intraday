package com.alphaflow.persistence.entities;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.time.LocalTime;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;

@Entity
@Table(name = "special_trading_sessions")
@Getter
@Setter
@ToString
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SpecialTradingSession {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "special_trading_session_id")
  private Short specialTradingSessionId;

  @EqualsAndHashCode.Include
  @Column(name = "country", nullable = false, length = 10)
  @Builder.Default
  private String country = "IN";

  @EqualsAndHashCode.Include
  @Column(name = "session_date", nullable = false)
  private LocalDate sessionDate;

  @Column(name = "session_name", nullable = false, length = 100)
  private String sessionName;

  @Column(name = "session_start_time", nullable = false)
  private LocalTime sessionStartTime;

  @Column(name = "session_end_time", nullable = false)
  private LocalTime sessionEndTime;
}
