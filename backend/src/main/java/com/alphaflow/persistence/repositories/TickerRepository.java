package com.alphaflow.persistence.repositories;

import com.alphaflow.persistence.entities.Ticker;
import com.alphaflow.persistence.enums.TickerType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface TickerRepository extends JpaRepository<Ticker, Short> {

  Optional<Ticker> findByTickerSymbolIgnoreCase(String symbol);

  List<Ticker> findByIsActiveTrue();

  List<Ticker> findByIsActiveTrueAndTickerType(TickerType tickerType);
}
