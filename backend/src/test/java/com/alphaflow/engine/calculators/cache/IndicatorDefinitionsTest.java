package com.alphaflow.engine.calculators.cache;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.alphaflow.persistence.entities.IndicatorDefinition;
import com.alphaflow.persistence.enums.IndicatorType;
import com.alphaflow.persistence.enums.PriceSource;
import com.alphaflow.persistence.repositories.IndicatorDefinitionRepository;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class IndicatorDefinitionsTest {

  @Test
  void testInitLoadsAndCachesDefinitions() {
    IndicatorDefinitionRepository repository = mock(IndicatorDefinitionRepository.class);
    IndicatorDefinition def1 =
        IndicatorDefinition.builder()
            .indicatorDefinitionId((short) 1)
            .indicatorType(IndicatorType.SUPERTREND)
            .source(PriceSource.CLOSE)
            .params(Map.of("period", 7, "multiplier", 3))
            .build();
    IndicatorDefinition def2 =
        IndicatorDefinition.builder()
            .indicatorDefinitionId((short) 2)
            .indicatorType(IndicatorType.SUPERTREND)
            .source(PriceSource.CLOSE)
            .params(Map.of("period", 21, "multiplier", 1))
            .build();
    when(repository.findAll()).thenReturn(List.of(def1, def2));

    IndicatorDefinitions definitions = new IndicatorDefinitions(repository);
    definitions.init();

    assertEquals(2, definitions.getDefinitions().size());
    definitions.setCachedDefinitions(List.of(def1));
    assertEquals(1, definitions.getDefinitions().size());
    definitions.setCachedDefinitions(null);
    assertEquals(0, definitions.getDefinitions().size());
  }
}
