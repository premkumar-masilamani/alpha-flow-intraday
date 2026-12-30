package com.alphaflow.persistence.repositories;

import com.alphaflow.persistence.entities.IntradayIndicatorValue;
import com.alphaflow.persistence.entities.IntradayIndicatorValueId;
import com.alphaflow.persistence.projections.IndicatorColumnMaxTimeProjection;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface IntradayIndicatorValueRepository
    extends JpaRepository<IntradayIndicatorValue, IntradayIndicatorValueId> {

  @Query(
      """
      SELECT v FROM IntradayIndicatorValue v
      WHERE v.id.tickerId = :tickerId
        AND v.id.priceTime >= :startTime
        AND v.id.priceTime <= :endTime
      ORDER BY v.id.priceTime ASC
      """)
  List<IntradayIndicatorValue> findSeriesBetween(
      @Param("tickerId") Long tickerId,
      @Param("startTime") OffsetDateTime startTime,
      @Param("endTime") OffsetDateTime endTime);

  @Query(
      """
      SELECT v FROM IntradayIndicatorValue v
      WHERE v.id.tickerId = :tickerId
        AND v.id.priceTime IN :priceTimes
      ORDER BY v.id.priceTime ASC
      """)
  List<IntradayIndicatorValue> findByTickerIdAndPriceTimeIn(
      @Param("tickerId") Long tickerId, @Param("priceTimes") Collection<OffsetDateTime> priceTimes);

  @Query(
      """
      SELECT new com.alphaflow.persistence.projections.IndicatorColumnMaxTimeProjection(
        MAX(v.id.priceTime),
        MAX(CASE WHEN v.supertrendClose73Val IS NOT NULL AND v.supertrendClose73Dir IS NOT NULL
            THEN v.id.priceTime END),
        MAX(CASE WHEN v.supertrendClose142Val IS NOT NULL AND v.supertrendClose142Dir IS NOT NULL
            THEN v.id.priceTime END),
        MAX(CASE WHEN v.supertrendClose211Val IS NOT NULL AND v.supertrendClose211Dir IS NOT NULL
            THEN v.id.priceTime END),
        MAX(CASE WHEN v.smaVolume20 IS NOT NULL THEN v.id.priceTime END))
      FROM IntradayIndicatorValue v
      WHERE v.id.tickerId = :tickerId
      """)
  IndicatorColumnMaxTimeProjection findColumnMaxTimes(@Param("tickerId") Long tickerId);
}
