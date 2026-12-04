package com.bondx.engine.batch;

/**
 * Coarse failure classification preserving per-item diagnostics without exposing internal stack traces.
 */
public enum BatchFailureType {
    NONE,
    VALIDATION_ERROR,
    PROCESSING_ERROR,
    TASK_REJECTED,
    INTERRUPTED
}
