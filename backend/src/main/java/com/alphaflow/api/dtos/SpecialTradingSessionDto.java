package com.alphaflow.api.dtos;

import java.time.LocalDate;
import java.time.LocalTime;
import lombok.Builder;

@Builder
public record SpecialTradingSessionDto(
    Long id,
    String country,
    LocalDate sessionDate,
    String sessionName,
    LocalTime sessionStartTime,
    LocalTime sessionEndTime) {}
