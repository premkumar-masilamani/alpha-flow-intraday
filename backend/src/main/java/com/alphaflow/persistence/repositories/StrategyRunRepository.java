package com.alphaflow.persistence.repositories;

import com.alphaflow.persistence.entities.StrategyRun;
import com.alphaflow.persistence.entities.Ticker;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface StrategyRunRepository extends JpaRepository<StrategyRun, Long> {

  long countByStrategyNameAndTicker(String strategyName, Ticker ticker);

  @EntityGraph(attributePaths = {"ticker"})
  Page<StrategyRun> findByStrategyNameAndTickerOrderBySessionDateDesc(
      String strategyName, Ticker ticker, Pageable pageable);

  @EntityGraph(attributePaths = {"ticker"})
  Optional<StrategyRun> findFirstByStrategyNameAndTickerOrderBySessionDateDesc(
      String strategyName, Ticker ticker);

  @EntityGraph(attributePaths = {"ticker"})
  Optional<StrategyRun>
      findFirstByStrategyNameAndTickerAndSessionDateLessThanOrderBySessionDateDesc(
          String strategyName, Ticker ticker, LocalDate sessionDate);

  @EntityGraph(attributePaths = {"ticker"})
  Optional<StrategyRun> findByStrategyNameAndTickerAndSessionDate(
      String strategyName, Ticker ticker, LocalDate sessionDate);

  @EntityGraph(attributePaths = {"ticker"})
  List<StrategyRun> findByStrategyNameAndTickerOrderBySessionDateAsc(
      String strategyName, Ticker ticker);
}
