package com.bondx.model.common;

/**
 * Supported yield-curve interpolation strategies (reserved for future engine phases).
 */
public enum InterpolationMethod {
    NONE,
    LINEAR,
    LOG_LINEAR,
    CUBIC_SPLINE
}
