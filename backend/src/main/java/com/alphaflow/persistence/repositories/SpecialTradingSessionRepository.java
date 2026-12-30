package com.alphaflow.persistence.repositories;

import com.alphaflow.persistence.entities.SpecialTradingSession;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface SpecialTradingSessionRepository
    extends JpaRepository<SpecialTradingSession, Short> {
  List<SpecialTradingSession> findAllByOrderBySessionDateAsc();
}
