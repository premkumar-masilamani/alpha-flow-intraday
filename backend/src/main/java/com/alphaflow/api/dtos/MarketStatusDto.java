package com.alphaflow.api.dtos;

import java.time.LocalDate;
import java.time.LocalTime;
import lombok.Builder;

@Builder
public record MarketStatusDto(
    Short id,
    String country,
    LocalDate sessionDate,
    boolean open,
    boolean tradingDay,
    boolean specialSession,
    String sessionName,
    LocalTime sessionStartTime,
    LocalTime sessionEndTime,
    String holidayName) {}
