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
  Page<StrategyRun> findByStrategyNameAndTickerOrderByEntryDateDescStrategyRunIdDesc(
      String strategyName, Ticker ticker, Pageable pageable);

  @EntityGraph(attributePaths = {"ticker"})
  Optional<StrategyRun> findFirstByStrategyNameAndTickerOrderByEntryDateDescStrategyRunIdDesc(
      String strategyName, Ticker ticker);

  @EntityGraph(attributePaths = {"ticker"})
  Optional<StrategyRun> findFirstByStrategyNameAndTickerAndExitDateIsNullOrderByEntryDateDesc(
      String strategyName, Ticker ticker);

  @EntityGraph(attributePaths = {"ticker"})
  Optional<StrategyRun> findByStrategyNameAndTickerAndEntryDateAndDirection(
      String strategyName, Ticker ticker, LocalDate entryDate, String direction);

  @EntityGraph(attributePaths = {"ticker"})
  List<StrategyRun> findByStrategyNameAndTickerAndEntryDate(
      String strategyName, Ticker ticker, LocalDate entryDate);

  @EntityGraph(attributePaths = {"ticker"})
  Optional<StrategyRun> findFirstByStrategyNameAndTickerAndExitDate(
      String strategyName, Ticker ticker, LocalDate exitDate);

  @EntityGraph(attributePaths = {"ticker"})
  Optional<StrategyRun>
      findFirstByStrategyNameAndTickerAndExitDateIsNotNullOrderByExitDateDescStrategyRunIdDesc(
          String strategyName, Ticker ticker);

  @EntityGraph(attributePaths = {"ticker"})
  Optional<StrategyRun> findFirstByStrategyNameAndTickerOrderByEntryDateAscStrategyRunIdAsc(
      String strategyName, Ticker ticker);
}
