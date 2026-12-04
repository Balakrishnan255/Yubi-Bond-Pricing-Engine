package com.bondx.engine.elasticity;

/**
 * Economic demand regime classification for downward-sloping demand ({@code E < 0}).
 */
public enum ElasticityRegime {
    /** {@code E < -1}: demand percentage changes more than proportionally to price percentage changes. */
    ELASTIC,
    /** {@code E == -1}: demand changes proportionally in the opposite direction for infinitesimal price moves. */
    UNIT_ELASTIC,
    /** {@code -1 < E < 0}: demand percentage changes less than proportionally to price percentage changes. */
    INELASTIC
}
