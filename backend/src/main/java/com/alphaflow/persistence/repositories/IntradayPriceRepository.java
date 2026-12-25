package com.alphaflow.persistence.repositories;

import com.alphaflow.persistence.entities.IntradayPrice;
import com.alphaflow.persistence.entities.Ticker;
import com.alphaflow.persistence.projections.IntradayOhlcvProjection;
import com.alphaflow.persistence.projections.TickerLatestPriceTimeProjection;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface IntradayPriceRepository extends JpaRepository<IntradayPrice, Long> {

  @Query(
      """
        SELECT new com.alphaflow.persistence.projections.TickerLatestPriceTimeProjection(
          tk, MAX(ip.priceTime))
        FROM Ticker tk
        LEFT JOIN IntradayPrice ip ON ip.ticker = tk AND ip.timeframe = :timeframe
        WHERE tk.isActive = true
        GROUP BY tk
      """)
  List<TickerLatestPriceTimeProjection> findLatestPriceTimesForActiveTickersQuery(
      @Param("timeframe") String timeframe);

  default Map<Ticker, OffsetDateTime> findLatestPriceTimesForActiveTickers(String timeframe) {
    Map<Ticker, OffsetDateTime> result = new LinkedHashMap<>();
    for (TickerLatestPriceTimeProjection row :
        findLatestPriceTimesForActiveTickersQuery(timeframe)) {
      result.put(row.ticker(), row.latestPriceTime());
    }
    return result;
  }

  @Query(
      """
        SELECT ip FROM IntradayPrice ip
        JOIN FETCH ip.ticker tk
        WHERE ip.ticker = :ticker
          AND ip.timeframe = :timeframe
          AND ip.priceTime <= :endDateTime
        ORDER BY ip.priceTime DESC
      """)
  List<IntradayPrice> findLatestByTickerAndTimeframeAndEndDate(
      @Param("ticker") Ticker ticker,
      @Param("timeframe") String timeframe,
      @Param("endDateTime") OffsetDateTime endDateTime,
      Pageable pageable);

  List<IntradayPrice> findByTickerAndTimeframeAndPriceTimeBetweenOrderByPriceTimeAsc(
      Ticker ticker, String timeframe, OffsetDateTime start, OffsetDateTime end);

  List<IntradayPrice> findByTickerAndTimeframeOrderByPriceTimeAsc(Ticker ticker, String timeframe);

  Optional<IntradayPrice> findFirstByTickerAndTimeframeOrderByPriceTimeAsc(
      Ticker ticker, String timeframe);

  Optional<IntradayPrice> findFirstByTickerAndTimeframeOrderByPriceTimeDesc(
      Ticker ticker, String timeframe);

  @Query(
      """
        SELECT new com.alphaflow.persistence.projections.IntradayOhlcvProjection(
          ip.priceTime, ip.priceOpen, ip.priceHigh, ip.priceLow, ip.priceClose, ip.volume)
        FROM IntradayPrice ip
        WHERE ip.ticker = :ticker
          AND ip.timeframe = :timeframe
        ORDER BY ip.priceTime ASC
      """)
  List<IntradayOhlcvProjection> findOhlcvSeries(
      @Param("ticker") Ticker ticker, @Param("timeframe") String timeframe);
}
