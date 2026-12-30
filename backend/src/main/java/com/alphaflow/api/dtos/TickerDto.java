package com.alphaflow.api.dtos;

import com.alphaflow.persistence.enums.TickerType;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Builder;

@Builder
public record TickerDto(
    @JsonProperty("id") Short id,
    @JsonProperty("symbol") String symbol,
    @JsonProperty("name") String name,
    @JsonProperty("token") String token,
    @JsonProperty("scripSymbol") String scripSymbol,
    @JsonProperty("type") TickerType type,
    @JsonProperty("isActive") Boolean isActive) {

  public Short tickerId() {
    return id;
  }

  public String tickerSymbol() {
    return symbol;
  }

  public String tickerName() {
    return name;
  }

  public static class TickerDtoBuilder {
    public TickerDtoBuilder tickerId(Short tickerId) {
      this.id = tickerId;
      return this;
    }

    public TickerDtoBuilder tickerSymbol(String tickerSymbol) {
      this.symbol = tickerSymbol;
      return this;
    }

    public TickerDtoBuilder tickerName(String tickerName) {
      this.name = tickerName;
      return this;
    }
  }
}
