package com.alphaflow.engine.calculators.cache;

import com.alphaflow.persistence.entities.IndicatorDefinition;
import com.alphaflow.persistence.repositories.IndicatorDefinitionRepository;
import jakarta.annotation.PostConstruct;
import java.util.ArrayList;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

@Component
@Slf4j
public class IndicatorDefinitions {

  private final Object cacheLock = new Object();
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
    synchronized (cacheLock) {
      log.info("Loading indicator definitions from database...");
      List<IndicatorDefinition> all = indicatorDefinitionRepository.findAll();
      cachedDefinitions.clear();
      cachedDefinitions.addAll(all);
      log.info("Successfully loaded and cached {} indicator definitions.", all.size());
    }
  }

  public List<IndicatorDefinition> getDefinitions() {
    synchronized (cacheLock) {
      return new ArrayList<>(cachedDefinitions);
    }
  }

  public void setCachedDefinitions(List<IndicatorDefinition> definitions) {
    synchronized (cacheLock) {
      this.cachedDefinitions.clear();
      if (definitions != null) {
        this.cachedDefinitions.addAll(definitions);
      }
    }
  }
}
