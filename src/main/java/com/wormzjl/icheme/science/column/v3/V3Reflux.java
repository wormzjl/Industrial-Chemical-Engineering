package com.wormzjl.icheme.science.column.v3;

/**
 * How the condenser's organic liquid is shared between the reflux and the liquid distillate, read from a request's reflux
 * control: {@code ratio} is reflux over liquid distillate, infinite for {@link V3ColumnSpecification.TotalReflux}. The one
 * statement of the split for the residual, the seeds, the support, the audit and the streams.
 *
 * <p>A request without a reflux control reads as ratio 0: the degree-of-freedom ledger refuses it with
 * {@code MISSING_CONTROL} before any split is used, and nothing that reads the request earlier throws on it.</p>
 */
record V3Reflux(double ratio) {
    V3Reflux {
        if (!(ratio >= 0.0)) throw new IllegalArgumentException("V3 reflux ratio must be nonnegative");
    }

    static V3Reflux of(V3ColumnInput input) {
        for (V3ColumnSpecification specification : input.specifications()) {
            if (specification instanceof V3ColumnSpecification.OrganicRefluxRatio reflux) return new V3Reflux(reflux.ratio());
            if (specification instanceof V3ColumnSpecification.TotalReflux) return new V3Reflux(Double.POSITIVE_INFINITY);
        }
        return new V3Reflux(0.0);
    }

    /** Whether all condensed liquid returns, so that the condenser's vapour is the only overhead product. */
    boolean total() {
        return ratio == Double.POSITIVE_INFINITY;
    }

    /** Whether any condensed liquid returns to tray one. */
    boolean returnsLiquid() {
        return ratio > 0.0;
    }

    /** The share of the condensed liquid that returns to tray one: exactly 1 at total reflux. */
    double returnedFraction() {
        return total() ? 1.0 : ratio / (1.0 + ratio);
    }

    /** The share of the condensed liquid that leaves as liquid distillate: exactly 0 at total reflux. */
    double distillateFraction() {
        return 1.0 / (1.0 + ratio);
    }
}
