package com.alphaflow.engine.calculators.cache;

import com.alphaflow.persistence.entities.IndicatorDefinition;
import com.alphaflow.persistence.repositories.IndicatorDefinitionRepository;
import jakarta.annotation.PostConstruct;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

@Component
@Slf4j
public class IndicatorDefinitions {

  private final Lock cacheLock = new ReentrantLock();
  private final IndicatorDefinitionRepository indicatorDefinitionRepository;
  private final List<IndicatorDefinition> cachedDefinitions = new ArrayList<>();

  @Autowired
  public IndicatorDefinitions(IndicatorDefinitionRepository indicatorDefinitionRepository) {
    this.indicatorDefinitionRepository = indicatorDefinitionRepository;
  }

  @PostConstruct
  public void init() {
    loadFromDatabase();
  }

  public void loadFromDatabase() {
    cacheLock.lock();
    try {
      log.info("Loading indicator definitions from database...");
      List<IndicatorDefinition> all = indicatorDefinitionRepository.findAll();
      cachedDefinitions.clear();
      cachedDefinitions.addAll(all);
      log.info("Successfully loaded and cached {} indicator definitions.", all.size());
    } finally {
      cacheLock.unlock();
    }
  }

  public List<IndicatorDefinition> getDefinitions() {
    cacheLock.lock();
    try {
      return new ArrayList<>(cachedDefinitions);
    } finally {
      cacheLock.unlock();
    }
  }

  public void setCachedDefinitions(List<IndicatorDefinition> definitions) {
    cacheLock.lock();
    try {
      this.cachedDefinitions.clear();
      if (definitions != null) {
        this.cachedDefinitions.addAll(definitions);
      }
    } finally {
      cacheLock.unlock();
    }
  }
}
