package com.alphaflow.persistence.repositories;

import com.alphaflow.persistence.entities.StrategyRun;
import com.alphaflow.persistence.entities.Ticker;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface StrategyRunRepository extends JpaRepository<StrategyRun, Long> {

  @EntityGraph(attributePaths = {"ticker"})
  Optional<StrategyRun> findByStrategyNameAndTicker(String strategyName, Ticker ticker);
}
