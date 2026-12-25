package com.alphaflow.persistence.repositories;

import com.alphaflow.persistence.entities.IntradayIndicator;
import com.alphaflow.persistence.entities.Ticker;
import com.alphaflow.persistence.projections.DefinitionLatestPriceTimeProjection;
import java.time.OffsetDateTime;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface IntradayIndicatorRepository extends JpaRepository<IntradayIndicator, Long> {

  @Query(
      """
      SELECT ii FROM IntradayIndicator ii
      JOIN FETCH ii.indicatorDefinition def
      WHERE ii.ticker = :ticker
        AND def.indicatorDefinitionId IN :indicatorIds
        AND ii.timeframe = :timeframe
        AND ii.priceTime >= :startTime
        AND ii.priceTime <= :endTime
      ORDER BY ii.priceTime ASC
      """)
  List<IntradayIndicator> findSeriesBetween(
      @Param("ticker") Ticker ticker,
      @Param("indicatorIds") List<Long> indicatorIds,
      @Param("timeframe") String timeframe,
      @Param("startTime") OffsetDateTime startTime,
      @Param("endTime") OffsetDateTime endTime);

  @Query(
      """
      SELECT new com.alphaflow.persistence.projections.DefinitionLatestPriceTimeProjection(
        ii.indicatorDefinition.indicatorDefinitionId, MAX(ii.priceTime))
      FROM IntradayIndicator ii
      WHERE ii.ticker = :ticker
        AND ii.indicatorDefinition.indicatorDefinitionId IN :indicatorIds
        AND ii.timeframe = :timeframe
      GROUP BY ii.indicatorDefinition.indicatorDefinitionId
      """)
  List<DefinitionLatestPriceTimeProjection> findLatestPriceTimesByDefinition(
      @Param("ticker") Ticker ticker,
      @Param("indicatorIds") List<Long> indicatorIds,
      @Param("timeframe") String timeframe);

  @Modifying
  @Query(
      """
      DELETE FROM IntradayIndicator ii
      WHERE ii.ticker = :ticker
        AND ii.timeframe = :timeframe
        AND ii.priceTime >= :startTime
      """)
  void deleteByTickerAndTimeframeFromTime(
      @Param("ticker") Ticker ticker,
      @Param("timeframe") String timeframe,
      @Param("startTime") OffsetDateTime startTime);
}
