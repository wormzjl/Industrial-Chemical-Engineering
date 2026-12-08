package com.wormzjl.icheme.science.flowsheet.sizing;

import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.flowsheet.FlowStream;
import com.wormzjl.icheme.science.flowsheet.FlowThermo;
import com.wormzjl.icheme.science.fluid.network.Separation;
import com.wormzjl.icheme.science.fluid.transport.MixtureViscosity;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * A drum (batch 2026-11-02-process-simulator, {@code SIZING_PLAN.md} sections 3.4, 3.5 and 3.10): lying with a boot for a second
 * liquid; lying if a standing drum's hold would need more than the type's L/D; standing otherwise; then the least volume. What a size
 * holds is the shape's own {@link EquipmentShape#volume}, heads and all, and its boot is what the boot adds to it.
 */
public final class DrumSizing {
    /** The constructor's diameters. */
    private static final double DIAMETER_STEP = .5;
    private static final List<Size> STANDING = sizes(UnitType.STANDING_DRUM, false), LYING = sizes(UnitType.LYING_DRUM, false), BOOTED = sizes(UnitType.LYING_DRUM, true);

    private DrumSizing() {
    }

    /** The least diameter of a standing or a lying drum, m. */
    private static double least(UnitType type) {
        return EquipmentShape.minDiameter(EquipmentShape.Kind.DRUM, type == UnitType.LYING_DRUM ? EquipmentShape.Orientation.HORIZONTAL : EquipmentShape.Orientation.VERTICAL);
    }

    /** Every size the constructor builds, by volume. */
    private static List<Size> sizes(UnitType type, boolean boot) {
        var sizes = new ArrayList<Size>();
        for (double diameter = least(type); diameter <= EquipmentShape.MAX_DIAMETER; diameter += DIAMETER_STEP)
            for (int length = 1; length <= EquipmentShape.MAX_TANGENT_LENGTH; length++) {
                var size = new Size(type, diameter, length, boot);
                if (UnitSize.built(size) != null) sizes.add(size);
            }
        sizes.sort(Comparator.comparingDouble(size -> size.shape().volume()));
        return List.copyOf(sizes);
    }

    /**
     * A size of drum.
     *
     * @param diameter m
     * @param length   tangent to tangent, m
     * @param boot     whether a lying drum has one
     * @param demister whether it has a mesh pad under its gas outlet (batch 2026-11-17-three-phase-separator): Auto never
     *                 proposes one; a Fixed size the player chose with one is rated with it
     */
    public record Size(UnitType type, double diameter, int length, boolean boot, boolean demister) implements UnitSize {
        /** A drum without a demister. */
        public Size(UnitType type, double diameter, int length, boolean boot) {
            this(type, diameter, length, boot, false);
        }

        public Size {
            if (type != UnitType.STANDING_DRUM && type != UnitType.LYING_DRUM) throw new IllegalArgumentException("Not a drum: " + type);
            if (!(diameter > 0) || !Double.isFinite(diameter) || length < 1) throw new IllegalArgumentException("Invalid drum size");
        }

        /** This size with a demister or without one. */
        public Size withDemister(boolean value) {
            return new Size(type, diameter, length, boot, value);
        }

        /** The least diameter the constructor builds a drum of this type at, m. */
        public double leastDiameter() {
            return least(type);
        }

        private boolean lying() {
            return type == UnitType.LYING_DRUM;
        }

        private EquipmentShape.Orientation orientation() {
            return lying() ? EquipmentShape.Orientation.HORIZONTAL : EquipmentShape.Orientation.VERTICAL;
        }

        private EquipmentShape withBoot(boolean with) {
            int support = with ? EquipmentShape.minimumBootSupport(diameter, length) : EquipmentShape.defaultSupport(diameter, orientation());
            return EquipmentShape.drum(diameter, length, orientation(), EquipmentShape.Heading.NORTH, support, List.of(), with).withDemister(demister);
        }

        @Override public EquipmentShape shape() {
            return withBoot(boot);
        }
    }

    /**
     * A drum at design flow.
     *
     * @param gas    m³/s
     * @param oil    m³/s
     * @param water  m³/s
     * @param light  the gas's density, kg/m³
     * @param heavy  the liquid's it settles from, kg/m³
     * @param hold   the drum's entry, min
     * @param oilDensity     kg/m³; 0 where the load does not say how its liquids settle
     * @param waterDensity   kg/m³
     * @param oilViscosity   Pa s
     * @param waterViscosity Pa s
     */
    public record Load(double gas, double oil, double water, double light, double heavy, double hold, double oilDensity, double waterDensity, double oilViscosity, double waterViscosity) {
        /** A load that does not say how its liquids settle: no settling rows. */
        public Load(double gas, double oil, double water, double light, double heavy, double hold) {
            this(gas, oil, water, light, heavy, hold, 0, 0, 0, 0);
        }

        /** A drum with no flow: no size, no lamp. */
        public static final Load NONE = new Load(0, 0, 0, 0, 0, 0);

        /** The drum whose outlets carry these streams, each possibly empty. @param hold its entry (min), null for the row's */
        public static Load of(FlowStream gas, FlowStream oil, FlowStream water, @Nullable Double hold, DesignBasis basis, FlowThermo thermo, MixtureViscosity.Workspace scratch) {
            if (gas.empty() && oil.empty() && water.empty()) return NONE;
            double flow = basis.designFlow();
            var top = gas.empty() ? null : LineSizing.Carried.of(gas, flow, thermo, scratch);
            var bottom = oil.empty() ? null : LineSizing.Carried.of(oil, flow, thermo, scratch);
            var boot = water.empty() ? null : LineSizing.Carried.of(water, flow, thermo, scratch);
            var liquid = bottom != null ? bottom : boot;
            return new Load(top == null ? 0 : top.volume(), bottom == null ? 0 : bottom.volume(), boot == null ? 0 : boot.volume(), top == null ? 0 : top.density(), liquid == null ? 0 : liquid.density(),
                    hold == null ? Limit.DRUM_HOLD.value() : hold,
                    bottom == null ? 0 : bottom.density(), boot == null ? 0 : boot.density(), bottom == null ? 0 : bottom.viscosity(), boot == null ? 0 : boot.viscosity());
        }

        /** Whether the load says how its two liquids settle. */
        private boolean settles() {
            return twoLiquids() && oilDensity > 0 && waterDensity > 0 && oilViscosity > 0 && waterViscosity > 0 && oilDensity != waterDensity;
        }

        boolean flows() {
            return gas + oil + water > 0;
        }

        private boolean twoLiquids() {
            return oil > 0 && water > 0;
        }
    }

    /** The type for {@code load}. */
    public static UnitType type(Load load) {
        return load.twoLiquids() || standingSlenderness(load) > Limit.TYPE_DRUM_STANDING.value() ? UnitType.LYING_DRUM : UnitType.STANDING_DRUM;
    }

    /** The L/D a standing drum's hold needs at the least diameter its gas allows; a hold no standing drum meets needs more than any. */
    private static double standingSlenderness(Load load) {
        if (!(load.oil() + load.water() > 0)) return 0;
        Size least = null;
        for (var size : STANDING) {
            var rating = rate(load, size);
            if (rating.reading(Limit.DRUM_HOLD).met() && (load.gas() == 0 || rating.reading(Limit.DRUM_GAS_STANDING).met()) && (least == null || size.diameter() < least.diameter())) least = size;
        }
        return least == null ? Double.POSITIVE_INFINITY : least.length() / least.diameter();
    }

    /** Every limit of {@code load} read at {@code size}, either type. */
    public static Rating rate(Load load, Size size) {
        if (!load.flows()) return Rating.NONE;
        var shape = UnitSize.built(size);
        var readings = UnitSize.readings(shape);
        readings.add(Limit.DRUM_DIAMETER.read(size.diameter()));
        readings.add(Limit.DRUM_LENGTH.read(size.length()));
        boolean boot = size.boot() && size.lying();
        if (boot) readings.add(Limit.DRUM_BOOT.read(EquipmentShape.bootFor(size.diameter(), size.length()) == null ? 0 : 1));
        double slender = size.length() / size.diameter();
        readings.add(size.lying() ? Limit.DRUM_SLENDERNESS_LYING.read(slender) : Limit.DRUM_SLENDERNESS_STANDING.read(slender));
        if (load.gas() > 0 && load.heavy() > 0) {
            // The world's law (Separation) at design flow, half full: a standing drum's limit falls with its gas space; a pad doubles it.
            double section = Math.PI * size.diameter() * size.diameter() / (size.lying() ? 8 : 4);
            var row = size.lying() ? Limit.DRUM_GAS_LYING : Limit.DRUM_GAS_STANDING;
            var geometry = shape == null ? null : shape.fluidGeometry();
            double limit = geometry == null ? Separation.gasLimit(size.lying(), size.demister(), load.heavy(), load.light())
                    : Separation.gasLimit(geometry, geometry.heightAt(geometry.capacity() / 2), load.heavy(), load.light());
            readings.add(row.against(load.gas() / section, limit));
        }
        if (shape != null) {
            double held = boot ? size.withBoot(false).volume() : shape.volume(), settled = boot ? load.oil() : load.oil() + load.water();
            if (settled > 0) readings.add(Limit.DRUM_HOLD.against(held / 2 / settled / 60, load.hold()));
            if (boot && load.water() > 0) readings.add(Limit.DRUM_BOOT_HOLD.read((shape.volume() - held) / load.water() / 60));
            var geometry = shape.fluidGeometry();
            if (boot && geometry.boot() && load.settles()) {
                // The world's law (Separation) at design flow: the body half full of oil over a boot full of water.
                var oil = new Separation.Layer(geometry.volumeAt(size.diameter() / 2) - geometry.bootCapacity(), load.oilDensity(), load.oilViscosity(), load.oil(), load.oil());
                var water = new Separation.Layer(geometry.bootCapacity(), load.waterDensity(), load.waterViscosity(), load.water(), load.water());
                double[] numbers = Separation.numbers(geometry, Separation.DROPS, oil, water);
                if (Double.isFinite(numbers[0])) readings.add(Limit.DRUM_SETTLE_WATER.read(numbers[0]));
                if (Double.isFinite(numbers[1])) readings.add(Limit.DRUM_SETTLE_OIL.read(numbers[1]));
            }
        }
        return new Rating(readings);
    }

    /** {@code type}'s least volume: the player's type, on Auto's size, or the proposed type where it is null. No flow, no size. */
    public static Selection.Choice<Size> auto(Load load, @Nullable UnitType type) {
        if (!load.flows()) return Selection.Choice.none();
        if (type == null) type = type(load);
        var sizes = type == UnitType.STANDING_DRUM ? STANDING : load.twoLiquids() ? BOOTED : LYING;
        return Selection.smallest(sizes, size -> rate(load, size));
    }
}
