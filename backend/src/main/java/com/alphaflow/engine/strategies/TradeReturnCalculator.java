package com.alphaflow.engine.strategies;

import com.alphaflow.persistence.entities.StrategyRun;
import com.alphaflow.persistence.entities.Ticker;
import com.alphaflow.persistence.repositories.StrategyRunRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import org.springframework.stereotype.Component;

@Component
public class TradeReturnCalculator {

  public static final BigDecimal INITIAL_CAPITAL = new BigDecimal("100000.0000");
  private static final BigDecimal STT_RATE = new BigDecimal("0.001");
  private static final BigDecimal STAMP_DUTY_RATE = new BigDecimal("0.00015");
  private static final BigDecimal NSE_TXN_RATE = new BigDecimal("0.0000297");
  private static final BigDecimal SEBI_TURNOVER_RATE = new BigDecimal("0.000001");
  private static final BigDecimal GST_RATE = new BigDecimal("0.18");
  private static final BigDecimal DP_CHARGE_WITH_GST = new BigDecimal("15.93");
  private static final double DAYS_IN_YEAR = 365.0;
  private static final double HUNDRED = 100.0;
  private static final int RATIO_SCALE = 12;
  private static final int AMOUNT_SCALE = 4;
  private static final int CHARGE_SCALE = 2;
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
      Ticker ticker,
      LocalDate exitDate,
      BigDecimal investedAmount,
      BigDecimal entryPrice,
      BigDecimal exitPrice,
      String direction) {
    BigDecimal shares = investedAmount.divideToIntegralValue(entryPrice);
    if (shares.signum() <= 0) {
      return investedAmount.setScale(AMOUNT_SCALE, RoundingMode.HALF_UP);
    }
    boolean isShort = "SHORT".equals(direction) || "BEAR".equals(direction);
    BigDecimal priceDelta =
        isShort ? entryPrice.subtract(exitPrice) : exitPrice.subtract(entryPrice);
    BigDecimal profitOrLoss = shares.multiply(priceDelta);
    BigDecimal buyValue = shares.multiply(isShort ? exitPrice : entryPrice);
    BigDecimal sellValue = shares.multiply(isShort ? entryPrice : exitPrice);
    boolean applyDpCharge =
        "LONG".equals(direction)
            && !strategyRunRepository.existsByTickerAndExitDateAndDirection(
                ticker, exitDate, "LONG");
    BigDecimal totalCharges = calculateTotalCharges(buyValue, sellValue, applyDpCharge);
    return investedAmount
        .add(profitOrLoss)
        .subtract(totalCharges)
        .setScale(AMOUNT_SCALE, RoundingMode.HALF_UP);
  }

  public BigDecimal calculateTotalCharges(
      BigDecimal buyValue, BigDecimal sellValue, boolean applyDpCharge) {
    BigDecimal turnover = buyValue.add(sellValue);
    BigDecimal stt = turnover.multiply(STT_RATE).setScale(CHARGE_SCALE, RoundingMode.HALF_UP);
    BigDecimal stampDuty =
        buyValue.multiply(STAMP_DUTY_RATE).setScale(CHARGE_SCALE, RoundingMode.HALF_UP);
    BigDecimal nseTxnCharge =
        turnover.multiply(NSE_TXN_RATE).setScale(CHARGE_SCALE, RoundingMode.HALF_UP);
    BigDecimal sebiFee =
        turnover.multiply(SEBI_TURNOVER_RATE).setScale(CHARGE_SCALE, RoundingMode.HALF_UP);
    BigDecimal gst =
        nseTxnCharge.add(sebiFee).multiply(GST_RATE).setScale(CHARGE_SCALE, RoundingMode.HALF_UP);
    BigDecimal dpCharge = applyDpCharge ? DP_CHARGE_WITH_GST : BigDecimal.ZERO;
    return stt.add(stampDuty).add(nseTxnCharge).add(sebiFee).add(gst).add(dpCharge);
  }

  public BigDecimal calculateCagrPct(
      LocalDate firstEntryDate, LocalDate exitDate, BigDecimal finalAmount) {
    if (finalAmount.signum() <= 0) {
      return new BigDecimal("-100.00");
    }
    long elapsedDays = Math.max(1L, ChronoUnit.DAYS.between(firstEntryDate, exitDate));
    double ratio =
        finalAmount.divide(INITIAL_CAPITAL, RATIO_SCALE, RoundingMode.HALF_UP).doubleValue();
    double cagrPct = (Math.pow(ratio, DAYS_IN_YEAR / elapsedDays) - 1.0) * HUNDRED;
    return BigDecimal.valueOf(cagrPct).setScale(PCT_SCALE, RoundingMode.HALF_UP);
  }
}
