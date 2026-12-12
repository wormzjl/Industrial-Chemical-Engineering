package com.wormzjl.icheme.science.reactor;

import com.wormzjl.icheme.science.catalyst.CatalystDesign;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * A trickle-bed reactor as the player set it up (batch 2026-12-11-catalyst-trickle-bed, K3.1; CATALYST_REACTOR_PLAN.md 5.1 and
 * 5.5): the vessel's diameter, its zones from top to bottom, a distributor between each two zones, the thermowells and the
 * sets. SI throughout. It holds no inlet temperature, no flow and no mode: the streams bring their temperature and flow, and
 * the reactor only simulates what this setup does (the owner, 2026-12-12). Inert packing is no part of it (plan T14): a
 * zone's bed is the height its catalyst items fill ({@link #filledHeight}).
 *
 * <p>{@link #checked} refuses a value outside its range, naming the field, and never repairs one. A zone's item count against
 * its capacity needs the pellet's bulk density ({@code science/catalyst.Pellet}), so that check is the caller's, with
 * {@link #itemCapacity}.
 */
public record ReactorDesign(double diameterMetres, List<Zone> zones, List<Distributor> distributors, List<Thermowell> thermowells, Sets sets) {
    /** The fewest and most zones. */
    public static final int FEWEST_ZONES = 1, MOST_ZONES = 4;
    /** The shortest and tallest zone, m. */
    public static final double SHORTEST_ZONE = .5, TALLEST_ZONE = 7;
    /** The narrowest and widest vessel, m (the list of sizes is W1's and the sizing's). */
    public static final double NARROWEST = .4, WIDEST = 5;
    /** The most thermowell points. */
    public static final int MOST_THERMOWELLS = 12;
    /** One catalyst item, kg (the owner; plan T8). */
    public static final double ITEM_KILOGRAMS = 100;

    /**
     * A zone: its set height (m), the catalyst design loaded in it (empty: no catalyst, the zone passes its stream) and the
     * items loaded, 0 with no catalyst.
     */
    public record Zone(double heightMetres, Optional<CatalystDesign> catalyst, int items) {
        public Zone {
            Objects.requireNonNull(catalyst);
        }
    }

    /**
     * A thermowell point: the zone it stands in (0 at the top) and its depth below that zone's top, m of bed. A point below
     * the bed the zone's items fill reads the bed's outlet (the converter's matter, not a refusal).
     */
    public record Thermowell(int zone, double depthMetres) {
    }

    /** A distributor between two zones: whether its quench is on, and its valve's capacity, kg/s (0 with the quench off). */
    public record Distributor(boolean quench, double valveCapacityKilogramsPerSecond) {
    }

    /**
     * The sets: the outlet pressure (Pa, absolute) and each distributor's quench valve flow set (kg/s, top to bottom, 0 where
     * the quench is off). A flow set above its valve's capacity stands: the cycle passes what the valve and the quench account
     * allow and names {@code QUENCH_SHORT}.
     */
    public record Sets(double outletPascal, List<Double> quenchKilogramsPerSecond) {
        public Sets {
            quenchKilogramsPerSecond = List.copyOf(quenchKilogramsPerSecond);
        }
    }

    public ReactorDesign {
        zones = List.copyOf(zones);
        distributors = List.copyOf(distributors);
        thermowells = List.copyOf(thermowells);
        Objects.requireNonNull(sets);
    }

    /** The cross-section of the vessel, m². */
    public double area() {
        return Math.PI * diameterMetres * diameterMetres / 4;
    }

    /** The zones' set heights together, m. */
    public double height() {
        double h = 0;
        for (var zone : zones) h += zone.heightMetres;
        return h;
    }

    /** The whole items a zone of {@code heightMetres} holds in a vessel of {@code diameterMetres} at {@code bulkDensity} kg/m³ (plan T8). */
    public static int itemCapacity(double heightMetres, double diameterMetres, double bulkDensity) {
        return (int) Math.floor(Math.PI * diameterMetres * diameterMetres / 4 * heightMetres * bulkDensity / ITEM_KILOGRAMS);
    }

    /** The height, m, that {@code items} fill in a vessel of {@code diameterMetres} at {@code bulkDensity} kg/m³: the bed the model has. */
    public static double filledHeight(int items, double diameterMetres, double bulkDensity) {
        return items * ITEM_KILOGRAMS / (bulkDensity * (Math.PI * diameterMetres * diameterMetres / 4));
    }

    /**
     * {@code design} if every value lies in its range, else a refusal naming the field: a diameter of {@link #NARROWEST} to
     * {@link #WIDEST} m; {@link #FEWEST_ZONES} to {@link #MOST_ZONES} zones, each {@link #SHORTEST_ZONE} to {@link #TALLEST_ZONE} m,
     * with items only with a catalyst and a valid catalyst design; one distributor between each two zones, a quench's valve
     * capacity above 0 and none with the quench off; at most {@link #MOST_THERMOWELLS} thermowells, each in a zone and no deeper than its set height;
     * an outlet pressure above 0 and at most {@link EquipmentShape#MAX_OPERATING_PRESSURE}; one quench flow set per distributor,
     * not negative, 0 with the quench off. Never repairs a value.
     */
    public static ReactorDesign checked(ReactorDesign design) {
        range("diameter_metres", design.diameterMetres, NARROWEST, WIDEST);
        int n = design.zones.size();
        if (n < FEWEST_ZONES || n > MOST_ZONES) throw new IllegalArgumentException("zones: " + FEWEST_ZONES + " to " + MOST_ZONES + ", got " + n);
        for (int i = 0; i < n; i++) {
            var zone = design.zones.get(i);
            range("zones[" + i + "].height_metres", zone.heightMetres, SHORTEST_ZONE, TALLEST_ZONE);
            if (zone.items < 0) throw new IllegalArgumentException("zones[" + i + "].items: not negative, got " + zone.items);
            if (zone.catalyst.isEmpty() && zone.items != 0) throw new IllegalArgumentException("zones[" + i + "].items: 0 with no catalyst, got " + zone.items);
            if (zone.catalyst.isPresent()) {
                try {
                    CatalystDesign.checked(zone.catalyst.get());
                } catch (IllegalArgumentException refused) {
                    throw new IllegalArgumentException("zones[" + i + "].catalyst." + refused.getMessage(), refused);
                }
            }
        }
        if (design.distributors.size() != n - 1) throw new IllegalArgumentException("distributors: one between each two zones, " + (n - 1) + ", got " + design.distributors.size());
        for (int i = 0; i < design.distributors.size(); i++) {
            var d = design.distributors.get(i);
            if (d.quench ? !(d.valveCapacityKilogramsPerSecond > 0) || Double.isInfinite(d.valveCapacityKilogramsPerSecond) : d.valveCapacityKilogramsPerSecond != 0)
                throw new IllegalArgumentException("distributors[" + i + "].valve_capacity_kilograms_per_second: above 0 and finite with the quench on, 0 with it off, got " + d.valveCapacityKilogramsPerSecond);
        }
        if (design.thermowells.size() > MOST_THERMOWELLS) throw new IllegalArgumentException("thermowells: at most " + MOST_THERMOWELLS + ", got " + design.thermowells.size());
        for (int i = 0; i < design.thermowells.size(); i++) {
            var well = design.thermowells.get(i);
            if (well.zone < 0 || well.zone >= n) throw new IllegalArgumentException("thermowells[" + i + "].zone: 0 to " + (n - 1) + ", got " + well.zone);
            range("thermowells[" + i + "].depth_metres", well.depthMetres, 0, design.zones.get(well.zone).heightMetres);
        }
        var sets = design.sets;
        if (!(sets.outletPascal > 0 && sets.outletPascal <= EquipmentShape.MAX_OPERATING_PRESSURE))
            throw new IllegalArgumentException("sets.outlet_pascal: above 0 and at most " + EquipmentShape.MAX_OPERATING_PRESSURE + ", got " + sets.outletPascal);
        if (sets.quenchKilogramsPerSecond.size() != design.distributors.size())
            throw new IllegalArgumentException("sets.quench_kilograms_per_second: one per distributor, " + design.distributors.size() + ", got " + sets.quenchKilogramsPerSecond.size());
        for (int i = 0; i < sets.quenchKilogramsPerSecond.size(); i++) {
            double set = sets.quenchKilogramsPerSecond.get(i);
            if (design.distributors.get(i).quench ? !(set >= 0) || Double.isInfinite(set) : set != 0)
                throw new IllegalArgumentException("sets.quench_kilograms_per_second[" + i + "]: not negative and finite with the quench on, 0 with it off, got " + set);
        }
        return design;
    }

    private static void range(String field, double value, double low, double high) {
        if (!(value >= low && value <= high)) throw new IllegalArgumentException(field + ": in " + low + " to " + high + ", got " + value);
    }
}
