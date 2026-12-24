package com.alphaflow.engine.pipeline;

/** Common lifecycle contract for in-memory Spring Batch pipeline steps. */
@FunctionalInterface
public interface PipelineJob {

  /**
   * Checks whether this pipeline step should execute on the current run.
   *
   * @return true if the step should execute; false to skip
   */
  default boolean shouldRun() {
    return true;
  }

  /** Executes the pipeline step logic. */
  void execute();
}
