package com.wormzjl.icheme.science.reactor;

import com.wormzjl.icheme.science.catalyst.CatalystCatalog;
import com.wormzjl.icheme.science.catalyst.CatalystDesign;
import com.wormzjl.icheme.science.catalyst.Pellet;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * A trickle-bed reactor as the player set it up: the vessel's diameter, its zones from top to bottom, a distributor between each two
 * zones, the thermowells and the sets. SI throughout. It holds no inlet temperature, no flow and no mode: the streams bring their temperature and flow, and
 * the reactor only simulates what this setup does. Inert packing is no part of it: a
 * zone's bed is the height its catalyst fills ({@link #filledHeight}). The catalyst in a zone is a bulk solid, counted by
 * mass (it is loaded and unloaded as items during downtime, which is the loading's matter, not the bed's).
 *
 * <p>{@link #checked} refuses a value outside its range, naming the field, and never repairs one.
 */
public record ReactorDesign(double diameterMetres, List<Zone> zones, List<Distributor> distributors, List<Thermowell> thermowells, Sets sets) {
    /** The fewest and most zones: the vessel's. */
    public static final int FEWEST_ZONES = 1, MOST_ZONES = EquipmentShape.MAX_ZONES;
    /** The shortest and tallest zone, m: the vessel's. */
    public static final double SHORTEST_ZONE = EquipmentShape.MIN_ZONE_HEIGHT, TALLEST_ZONE = EquipmentShape.MAX_ZONE_HEIGHT;
    /** The narrowest and widest vessel, m (its shape and the sizing hold the list of sizes). */
    public static final double NARROWEST = EquipmentShape.MIN_REACTOR_DIAMETER, WIDEST = EquipmentShape.MAX_REACTOR_DIAMETER;
    /** The most thermowell points: the vessel's. */
    public static final int MOST_THERMOWELLS = EquipmentShape.MAX_THERMOWELLS;

    /**
     * A zone: its set height (m), the catalyst design loaded in it (empty: no catalyst, the zone passes its stream) and the
     * catalyst's mass loaded, kg, 0 with no catalyst.
     */
    public record Zone(double heightMetres, Optional<CatalystDesign> catalyst, double catalystKilograms) {
        public Zone {
            Objects.requireNonNull(catalyst);
        }
    }

    /**
     * A thermowell point: the zone it stands in (0 at the top) and its depth below that zone's top, m of bed. A point below
     * the bed the zone's catalyst fills reads the bed's outlet (the converter's matter, not a refusal).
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
    public record Sets(double outletPascal, double[] quenchKilogramsPerSecond) {
        public Sets {
            quenchKilogramsPerSecond = quenchKilogramsPerSecond.clone();
        }

        /** A design is a value: equal sets have equal flow sets (the array compared by content). */
        @Override
        public boolean equals(Object o) {
            return o instanceof Sets s && Double.compare(outletPascal, s.outletPascal) == 0 && java.util.Arrays.equals(quenchKilogramsPerSecond, s.quenchKilogramsPerSecond);
        }

        @Override
        public int hashCode() {
            return 31 * Double.hashCode(outletPascal) + java.util.Arrays.hashCode(quenchKilogramsPerSecond);
        }

        @Override
        public String toString() {
            return "Sets[outletPascal=" + outletPascal + ", quenchKilogramsPerSecond=" + java.util.Arrays.toString(quenchKilogramsPerSecond) + "]";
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

    /** The catalyst a zone of {@code heightMetres} holds in a vessel of {@code diameterMetres} at {@code bulkDensity} kg/m³, kg: its volume full. */
    public static double capacityKilograms(double heightMetres, double diameterMetres, double bulkDensity) {
        return Math.PI * diameterMetres * diameterMetres / 4 * heightMetres * bulkDensity;
    }

    /** The height, m, that {@code kilograms} of catalyst fill in a vessel of {@code diameterMetres} at {@code bulkDensity} kg/m³: the bed the model has. */
    public static double filledHeight(double kilograms, double diameterMetres, double bulkDensity) {
        return kilograms / (bulkDensity * (Math.PI * diameterMetres * diameterMetres / 4));
    }

    /** The flow a standard quench valve passes per m² of bed, kg/(s m²). */
    private static final double STANDARD_QUENCH = .5;

    /**
     * The capacity, kg/s, of the quench valve a vessel of {@code diameterMetres} gets where no design sized one: 0.5 kg/(s m²)
     * of its cross-section, 2.26 kg/s at 2.4 m and 0.063 kg/s at 0.4 m.
     */
    public static double standardValveCapacity(double diameterMetres) {
        return STANDARD_QUENCH * Math.PI / 4 * diameterMetres * diameterMetres;
    }

    /**
     * {@code design} if every value lies in its range, else a refusal naming the field: a diameter of {@link #NARROWEST} to
     * {@link #WIDEST} m; {@link #FEWEST_ZONES} to {@link #MOST_ZONES} zones, each {@link #SHORTEST_ZONE} to {@link #TALLEST_ZONE} m,
     * a catalyst mass not negative and finite, 0 with no catalyst, a valid catalyst design, and no more than the zone holds at
     * its pellet's bulk density (1e-9 relative); one distributor between each two zones, a quench's valve
     * capacity above 0 and none with the quench off; at most {@link #MOST_THERMOWELLS} thermowells, each in a zone and no deeper than its set height;
     * an outlet pressure above 0 and at most {@link EquipmentShape#MAX_OPERATING_PRESSURE}; one quench flow set per distributor,
     * not negative, 0 with the quench off. Never repairs a value.
     */
    public static ReactorDesign checked(ReactorDesign design, CatalystCatalog catalog) {
        checked(design);
        for (int i = 0; i < design.zones.size(); i++) {
            var zone = design.zones.get(i);
            if (zone.catalyst.isEmpty()) continue;
            Pellet pellet;
            try {
                pellet = Pellet.of(zone.catalyst.get(), catalog);
            } catch (IllegalArgumentException refused) {
                throw new IllegalArgumentException("zones[" + i + "].catalyst." + refused.getMessage(), refused);
            }
            double capacity = capacityKilograms(zone.heightMetres, design.diameterMetres, pellet.bulkDensity());
            if (zone.catalystKilograms > capacity * (1 + 1e-9))
                throw new IllegalArgumentException("zones[" + i + "].catalyst_kilograms: at most the zone's " + capacity + " kg at the pellet's bulk density, got " + zone.catalystKilograms);
        }
        return design;
    }

    /**
     * {@code design} if every value lies in its range, as {@link #checked(ReactorDesign, CatalystCatalog)} checks it, but for
     * what needs the catalog: a catalyst's ids and the mass a zone holds at its pellet's bulk density. A design read from a
     * block or a packet is checked so: it travels by value, as a catalyst item's design does, and the reactor checks it
     * against its own records.
     */
    public static ReactorDesign checked(ReactorDesign design) {
        range("diameter_metres", design.diameterMetres, NARROWEST, WIDEST);
        int n = design.zones.size();
        if (n < FEWEST_ZONES || n > MOST_ZONES) throw new IllegalArgumentException("zones: " + FEWEST_ZONES + " to " + MOST_ZONES + ", got " + n);
        for (int i = 0; i < n; i++) {
            var zone = design.zones.get(i);
            range("zones[" + i + "].height_metres", zone.heightMetres, SHORTEST_ZONE, TALLEST_ZONE);
            String mass = "zones[" + i + "].catalyst_kilograms";
            if (!(zone.catalystKilograms >= 0) || Double.isInfinite(zone.catalystKilograms))
                throw new IllegalArgumentException(mass + ": not negative and finite, got " + zone.catalystKilograms);
            if (zone.catalyst.isEmpty() && zone.catalystKilograms != 0) throw new IllegalArgumentException(mass + ": 0 with no catalyst, got " + zone.catalystKilograms);
            if (zone.catalyst.isPresent())
                try {
                    CatalystDesign.checked(zone.catalyst.get());
                } catch (IllegalArgumentException refused) {
                    throw new IllegalArgumentException("zones[" + i + "].catalyst." + refused.getMessage(), refused);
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
        if (sets.quenchKilogramsPerSecond.length != design.distributors.size())
            throw new IllegalArgumentException("sets.quench_kilograms_per_second: one per distributor, " + design.distributors.size() + ", got " + sets.quenchKilogramsPerSecond.length);
        for (int i = 0; i < sets.quenchKilogramsPerSecond.length; i++) {
            double set = sets.quenchKilogramsPerSecond[i];
            if (design.distributors.get(i).quench ? !(set >= 0) || Double.isInfinite(set) : set != 0)
                throw new IllegalArgumentException("sets.quench_kilograms_per_second[" + i + "]: not negative and finite with the quench on, 0 with it off, got " + set);
        }
        return design;
    }

    private static void range(String field, double value, double low, double high) {
        if (!(value >= low && value <= high)) throw new IllegalArgumentException(field + ": in " + low + " to " + high + ", got " + value);
    }
}
