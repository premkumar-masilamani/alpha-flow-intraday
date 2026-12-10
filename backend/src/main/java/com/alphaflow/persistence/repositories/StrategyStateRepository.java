package com.alphaflow.persistence.repositories;

import com.alphaflow.persistence.entities.StrategyState;
import com.alphaflow.persistence.entities.Ticker;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface StrategyStateRepository extends JpaRepository<StrategyState, Long> {

  @EntityGraph(attributePaths = {"ticker"})
  Optional<StrategyState> findByStrategyNameAndTickerAndSessionDate(
      String strategyName, Ticker ticker, LocalDate sessionDate);

  @EntityGraph(attributePaths = {"ticker"})
  List<StrategyState> findByStrategyNameAndTickerOrderBySessionDateAsc(
      String strategyName, Ticker ticker);
}
