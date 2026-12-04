package com.bondx.engine.batch;

/**
 * Execution strategy for batch bond valuation runs.
 */
public enum BatchExecutionMode {
    /** Evaluates items strictly one by one on the calling thread. */
    SEQUENTIAL,
    /** Evaluates independent items concurrently using a bounded worker pool. */
    PARALLEL
}
