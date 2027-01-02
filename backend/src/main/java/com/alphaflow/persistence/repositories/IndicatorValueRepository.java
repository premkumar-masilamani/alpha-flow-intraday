package com.alphaflow.persistence.repositories;

import com.alphaflow.persistence.entities.IndicatorValue;
import com.alphaflow.persistence.entities.IndicatorValueId;
import com.alphaflow.persistence.projections.IndicatorColumnMaxTimeProjection;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface IndicatorValueRepository extends JpaRepository<IndicatorValue, IndicatorValueId> {

  @Query(
      """
      SELECT v FROM IndicatorValue v
      WHERE v.id.tickerId = :tickerId
        AND v.id.priceTime < :endTime
      ORDER BY v.id.priceTime DESC
      """)
  List<IndicatorValue> findLatestByTickerIdAndEndTime(
      @Param("tickerId") Short tickerId,
      @Param("endTime") OffsetDateTime endTime,
      Pageable pageable);

  @Query(
      """
      SELECT v FROM IndicatorValue v
      WHERE v.id.tickerId = :tickerId
        AND v.id.priceTime >= :startTime
        AND v.id.priceTime <= :endTime
      ORDER BY v.id.priceTime ASC
      """)
  List<IndicatorValue> findSeriesBetween(
      @Param("tickerId") Short tickerId,
      @Param("startTime") OffsetDateTime startTime,
      @Param("endTime") OffsetDateTime endTime);

  @Query(
      """
      SELECT v FROM IndicatorValue v
      WHERE v.id.tickerId = :tickerId
        AND v.id.priceTime IN :priceTimes
      ORDER BY v.id.priceTime ASC
      """)
  List<IndicatorValue> findByTickerIdAndPriceTimeIn(
      @Param("tickerId") Short tickerId,
      @Param("priceTimes") Collection<OffsetDateTime> priceTimes);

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
      FROM IndicatorValue v
      WHERE v.id.tickerId = :tickerId
      """)
  IndicatorColumnMaxTimeProjection findColumnMaxTimes(@Param("tickerId") Short tickerId);
}
