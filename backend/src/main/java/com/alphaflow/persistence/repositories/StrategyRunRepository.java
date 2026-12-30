package com.alphaflow.persistence.repositories;

import com.alphaflow.persistence.entities.StrategyRun;
import com.alphaflow.persistence.entities.Ticker;
import com.alphaflow.persistence.projections.StrategySummaryProjection;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface StrategyRunRepository extends JpaRepository<StrategyRun, Integer> {

  @Query(
      value =
          """
          SELECT
              sr.strategy_name AS strategyName,
              COUNT(*) AS runCount,
              MAX(sr.entry_date) AS latestEntryDate,
              MIN(sr.entry_date) AS firstEntryDate,
              MAX(sr.exit_date) AS latestExitDate,
              (ARRAY_AGG(sr.final_amount ORDER BY sr.exit_date DESC, sr.strategy_run_id DESC)
                  FILTER (WHERE sr.exit_date IS NOT NULL))[1] AS latestFinalAmount
          FROM strategy_runs sr
          WHERE sr.ticker_id = :tickerId
          GROUP BY sr.strategy_name
          """,
      nativeQuery = true)
  List<StrategySummaryProjection> findStrategySummariesByTickerId(
      @Param("tickerId") Short tickerId);

  Page<StrategyRun> findByStrategyNameAndTickerOrderByEntryDateDescStrategyRunIdDesc(
      String strategyName, Ticker ticker, Pageable pageable);

  Optional<StrategyRun> findFirstByStrategyNameAndTickerOrderByEntryDateDescStrategyRunIdDesc(
      String strategyName, Ticker ticker);

  Optional<StrategyRun> findFirstByStrategyNameAndTickerAndExitDateIsNullOrderByEntryDateDesc(
      String strategyName, Ticker ticker);

  Optional<StrategyRun> findByStrategyNameAndTickerAndEntryDateAndDirection(
      String strategyName, Ticker ticker, LocalDate entryDate, String direction);

  List<StrategyRun> findByStrategyNameAndTickerAndEntryDate(
      String strategyName, Ticker ticker, LocalDate entryDate);

  Optional<StrategyRun> findFirstByStrategyNameAndTickerAndExitDate(
      String strategyName, Ticker ticker, LocalDate exitDate);

  Optional<StrategyRun>
      findFirstByStrategyNameAndTickerAndExitDateIsNotNullOrderByExitDateDescStrategyRunIdDesc(
          String strategyName, Ticker ticker);

  boolean existsByTickerAndExitDateAndDirection(
      Ticker ticker, LocalDate exitDate, String direction);
}
