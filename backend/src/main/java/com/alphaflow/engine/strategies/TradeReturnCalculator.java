package com.alphaflow.engine.strategies;

import com.alphaflow.persistence.entities.StrategyRun;
import com.alphaflow.persistence.entities.Ticker;
import com.alphaflow.persistence.repositories.StrategyRunRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Optional;
import org.springframework.stereotype.Component;

@Component
public class TradeReturnCalculator {

  public static final BigDecimal INITIAL_CAPITAL = new BigDecimal("100000.0000");
  private static final BigDecimal HUNDRED = new BigDecimal("100");
  private static final int AMOUNT_SCALE = 4;
  private static final int PCT_SCALE = 2;

  private final StrategyRunRepository strategyRunRepository;

  public TradeReturnCalculator(StrategyRunRepository strategyRunRepository) {
    this.strategyRunRepository = strategyRunRepository;
  }

  public BigDecimal resolveEntryCapital(String strategyName, Ticker ticker) {
    Optional<StrategyRun> latestClosed =
        strategyRunRepository
            .findFirstByStrategyNameAndTickerAndExitDateIsNotNullOrderByExitDateDescStrategyRunIdDesc(
                strategyName, ticker);
    if (latestClosed.isPresent() && latestClosed.get().getFinalAmount() != null) {
      return latestClosed.get().getFinalAmount();
    }
    return INITIAL_CAPITAL;
  }

  public BigDecimal calculateFinalAmount(
      BigDecimal investedAmount, BigDecimal entryPrice, BigDecimal exitPrice, String direction) {
    BigDecimal shares = investedAmount.divideToIntegralValue(entryPrice);
    boolean isShort = "SHORT".equals(direction) || "BEAR".equals(direction);
    BigDecimal priceDelta =
        isShort ? entryPrice.subtract(exitPrice) : exitPrice.subtract(entryPrice);
    BigDecimal profitOrLoss = shares.multiply(priceDelta);
    return investedAmount.add(profitOrLoss).setScale(AMOUNT_SCALE, RoundingMode.HALF_UP);
  }

  public BigDecimal calculateReturnPctFromInitial(BigDecimal finalAmount) {
    return finalAmount
        .subtract(INITIAL_CAPITAL)
        .multiply(HUNDRED)
        .divide(INITIAL_CAPITAL, PCT_SCALE, RoundingMode.HALF_UP);
  }
}
