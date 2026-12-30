package com.alphaflow.persistence.repositories;

import com.alphaflow.persistence.entities.AngelOneScrip;
import com.alphaflow.persistence.entities.Ticker;
import java.time.LocalDate;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface AngelOneScripRepository extends JpaRepository<AngelOneScrip, Integer> {

  boolean existsByTickerAndSessionDate(Ticker ticker, LocalDate sessionDate);

  List<AngelOneScrip> findByTickerAndSessionDateOrderByExpiryDateAscStrikePriceAsc(
      Ticker ticker, LocalDate sessionDate);

  @Modifying
  @Query("DELETE FROM AngelOneScrip s WHERE s.sessionDate < :sessionDate")
  int deleteBySessionDateBefore(@Param("sessionDate") LocalDate sessionDate);
}
