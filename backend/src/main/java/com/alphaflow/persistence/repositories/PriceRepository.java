package com.alphaflow.persistence.repositories;

import com.alphaflow.persistence.entities.Price;
import com.alphaflow.persistence.entities.Ticker;
import com.alphaflow.persistence.projections.OhlcvProjection;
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
public interface PriceRepository extends JpaRepository<Price, Integer> {

  @Query(
      """
        SELECT new com.alphaflow.persistence.projections.TickerLatestPriceTimeProjection(
          tk, MAX(p.priceTime))
        FROM Ticker tk
        LEFT JOIN Price p ON p.ticker = tk
        WHERE tk.isActive = true
        GROUP BY tk
      """)
  List<TickerLatestPriceTimeProjection> findLatestPriceTimesForActiveTickersQuery();

  default Map<Ticker, OffsetDateTime> findLatestPriceTimesForActiveTickers() {
    Map<Ticker, OffsetDateTime> result = new LinkedHashMap<>();
    for (TickerLatestPriceTimeProjection row : findLatestPriceTimesForActiveTickersQuery()) {
      result.put(row.ticker(), row.latestPriceTime());
    }
    return result;
  }

  @Query(
      """
        SELECT p FROM Price p
        JOIN FETCH p.ticker tk
        WHERE p.ticker = :ticker
          AND p.priceTime <= :endDateTime
        ORDER BY p.priceTime DESC
      """)
  List<Price> findLatestByTickerAndEndDate(
      @Param("ticker") Ticker ticker,
      @Param("endDateTime") OffsetDateTime endDateTime,
      Pageable pageable);

  List<Price> findByTickerAndPriceTimeBetweenOrderByPriceTimeAsc(
      Ticker ticker, OffsetDateTime start, OffsetDateTime end);

  List<Price> findByTickerOrderByPriceTimeAsc(Ticker ticker);

  Optional<Price> findFirstByTickerOrderByPriceTimeAsc(Ticker ticker);

  Optional<Price> findFirstByTickerOrderByPriceTimeDesc(Ticker ticker);

  @Query(
      """
        SELECT new com.alphaflow.persistence.projections.OhlcvProjection(
          p.priceTime, p.priceOpen, p.priceHigh, p.priceLow, p.priceClose, p.volume)
        FROM Price p
        WHERE p.ticker = :ticker
        ORDER BY p.priceTime ASC
      """)
  List<OhlcvProjection> findOhlcvSeries(@Param("ticker") Ticker ticker);
}
