package com.alphaflow.api.dtos;

import java.time.LocalTime;
import lombok.Builder;

@Builder
public record MarketStatusDto(
    boolean open,
    boolean tradingDay,
    boolean specialSession,
    String sessionName,
    LocalTime sessionStartTime,
    LocalTime sessionEndTime,
    String holidayName) {}
