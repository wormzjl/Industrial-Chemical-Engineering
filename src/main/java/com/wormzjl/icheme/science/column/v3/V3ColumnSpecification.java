package com.wormzjl.icheme.science.column.v3;

/** One typed V3.0 specification; no product-flow or condenser-duty specification exists. */
public sealed interface V3ColumnSpecification permits V3ColumnSpecification.CondenserOutletTemperature,
        V3ColumnSpecification.OrganicRefluxRatio, V3ColumnSpecification.TotalReflux, V3ColumnSpecification.ReboilerDuty,
        V3ColumnSpecification.Absorber {
    ControlledQuantity controlledQuantity();

    /** A physical degree of freedom explicitly controlled by the narrow V3.0 specification set. */
    enum ControlledQuantity {
        CONDENSER_OUTLET_TEMPERATURE,
        ORGANIC_REFLUX_RATIO,
        REBOILER_DUTY
    }

    /** Specified partial-condenser outlet temperature in kelvin. */
    record CondenserOutletTemperature(double kelvin) implements V3ColumnSpecification {
        public CondenserOutletTemperature {
            requirePositiveFinite(kelvin, "Condenser outlet temperature");
        }

        @Override
        public ControlledQuantity controlledQuantity() {
            return ControlledQuantity.CONDENSER_OUTLET_TEMPERATURE;
        }
    }

    /**
     * Organic liquid reflux over the liquid distillate, {@code L/D}: of the condensed organic liquid the fraction
     * {@code R / (1 + R)} returns to tray one and the rest is the liquid product ({@link V3Reflux}).
     */
    record OrganicRefluxRatio(double ratio) implements V3ColumnSpecification {
        public OrganicRefluxRatio {
            requireNonNegativeFinite(ratio, "Organic reflux ratio");
        }

        @Override
        public ControlledQuantity controlledQuantity() {
            return ControlledQuantity.ORGANIC_REFLUX_RATIO;
        }
    }

    /**
     * All condensed organic liquid returns to tray one: the condenser's vapour is the only organic overhead product, so the
     * condenser is two-phase. Free water a drum decants from steam feeds is still a product. The other setting of the reflux control, at which {@link OrganicRefluxRatio} has no finite value.
     */
    record TotalReflux() implements V3ColumnSpecification {
        @Override
        public ControlledQuantity controlledQuantity() {
            return ControlledQuantity.ORGANIC_REFLUX_RATIO;
        }
    }

    /** Specified heat input to the partial reboiler in watts. */
    record ReboilerDuty(double watts) implements V3ColumnSpecification {
        public ReboilerDuty {
            requireNonNegativeFinite(watts, "Reboiler duty");
        }

        @Override
        public ControlledQuantity controlledQuantity() {
            return ControlledQuantity.REBOILER_DUTY;
        }
    }

    /**
     * A column without a condenser and without a reboiler, the only specification of its request: the solvent enters tray one as
     * a liquid, the gas enters under the last tray, the top tray's vapour is the gas product and the sump's liquid the
     * solvent's. It states no quantity, since the two feeds close the heat balance; the duty it stands for is the sump's, 0.
     * The wire form, the sizing, the operating point and the editor of a column do not carry it.
     */
    record Absorber() implements V3ColumnSpecification {
        @Override
        public ControlledQuantity controlledQuantity() {
            return ControlledQuantity.REBOILER_DUTY;
        }
    }

    private static void requirePositiveFinite(double value, String name) {
        if (!Double.isFinite(value) || value <= 0.0) {
            throw new IllegalArgumentException(name + " must be finite and positive");
        }
    }

    private static void requireNonNegativeFinite(double value, String name) {
        if (!Double.isFinite(value) || value < 0.0) {
            throw new IllegalArgumentException(name + " must be finite and nonnegative");
        }
    }
}
