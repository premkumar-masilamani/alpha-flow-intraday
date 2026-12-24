package com.alphaflow.engine.configs;

import com.alphaflow.engine.configs.enums.IntradayPipelineStepName;
import java.util.List;
import lombok.Data;

@Data
public class PipelineSteps {

  private List<IntradayPipelineStepName> steps;
}
