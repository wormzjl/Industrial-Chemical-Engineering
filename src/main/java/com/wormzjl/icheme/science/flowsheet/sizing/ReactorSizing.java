package com.wormzjl.icheme.science.flowsheet.sizing;

import com.wormzjl.icheme.science.catalyst.CatalystCatalog;
import com.wormzjl.icheme.science.catalyst.CatalystSupport;
import com.wormzjl.icheme.science.catalyst.Pellet;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.ReactorLayout;
import com.wormzjl.icheme.science.flowsheet.unit.TrickleBedUnit;
import com.wormzjl.icheme.science.reactor.ReactorDesign;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * A trickle-bed reactor (batch 2026-12-11-catalyst-trickle-bed, S1.5; CATALYST_REACTOR_PLAN.md section 7 item 3): the reactor the
 * player set up on the unit's door, rated against its limits from what the run read ({@link TrickleBedUnit}'s readings). The
 * sheet never sizes a reactor (the owner, 2026-12-12: "it's user's job to setup the reactor and the system only resolves it"): its
 * size is its door's ({@link Size#fact} false, as a column's), so Auto proposes nothing and Size all leaves it as it is.
 *
 * <p>Must: the pressure drop at each zone's bottom under its catalyst's crush strength; each zone's outlet under its catalyst's
 * limit temperature; a liquid and a gas in every zone that holds catalyst (the top zone's inlet holds both, each such zone is
 * wetted, and the effluent still holds a gas). Should: the least wetting at least 0.8; each zone's rise at most {@link #RISE} K
 * ({@link #RISE_ACID} K on an acid catalyst, which cracks and runs away); each quench valve's flow within its capacity. Left out
 * for want of a law read (the main thread, 2026-12-21): Mears' bed-length criterion, a trickle-to-pulse boundary, the pellets
 * across the vessel and a bound on the outlet's hydrogen pressure; the hydrogen's partial pressures stay readings on the door.
 */
public final class ReactorSizing {
    private ReactorSizing() {
    }

    /** The most rise of a zone, K: 30, and 20 on an acid catalyst (CATALYST_REACTOR_PLAN.md section 7 item 3). */
    public static final double RISE = 30, RISE_ACID = 20;

    /**
     * The reactor as its door sets it up, each zone's catalyst at 0 kg: what Send to block carries ({@code SentDesign}'s reactor
     * payload) and what the constructor builds ({@link ReactorLayout}).
     */
    public record Size(ReactorDesign design) implements UnitSize {
        public Size {
            Objects.requireNonNull(design, "design");
            var zones = new ArrayList<ReactorDesign.Zone>();
            for (var zone : design.zones()) zones.add(new ReactorDesign.Zone(zone.heightMetres(), zone.catalyst(), 0));
            design = ReactorDesign.checked(new ReactorDesign(design.diameterMetres(), zones, design.distributors(), design.thermowells(), design.sets()));
        }

        public double diameter() {
            return design.diameterMetres();
        }

        /** The zones' set heights, m, top first. */
        public List<Double> zoneHeights() {
            return ReactorLayout.zones(design);
        }

        /** The trickle bed this setup builds, heading north on its least skirt. Throws where the constructor refuses its diameter. */
        @Override public EquipmentShape shape() {
            return ReactorLayout.shape(design, EquipmentShape.Heading.NORTH, ReactorLayout.leastSupport(design), 0);
        }

        /** The door's: never a sizing fact. */
        @Override public boolean fact() {
            return false;
        }
    }

    /**
     * A reactor after its run: the setup with each zone filled ({@link TrickleBedUnit#filled}), each zone's pellet (empty with no
     * catalyst) and whether its support cracks (an acid catalyst), and the run's readings of the unit.
     */
    public record Load(ReactorDesign filled, List<Optional<Pellet>> pellets, List<Boolean> acid, Map<String, Double> readings) {
        public static final Load NONE = new Load(null, List.of(), List.of(), Map.of());

        public Load {
            pellets = List.copyOf(pellets);
            acid = List.copyOf(acid);
            readings = Map.copyOf(readings);
        }

        /** The reactor {@code filled} on {@code catalog}'s records, whose run read {@code readings}. */
        public static Load of(ReactorDesign filled, CatalystCatalog catalog, Map<String, Double> readings) {
            var pellets = new ArrayList<Optional<Pellet>>();
            var acid = new ArrayList<Boolean>();
            for (var zone : filled.zones()) {
                pellets.add(zone.catalyst().map(c -> Pellet.of(c, catalog)));
                acid.add(zone.catalyst().flatMap(c -> c.support()).map(catalog.supports()::get).flatMap(CatalystSupport::kernel).isPresent());
            }
            return new Load(filled, pellets, acid, readings);
        }

        boolean flows() {
            return filled != null && readings.containsKey(TrickleBedUnit.PRESSURE_DROP);
        }

        private double read(String key) {
            return readings.getOrDefault(key, Double.NaN);
        }
    }

    /** Every limit of {@code load} read at {@code size}: the reactor as it stands, at the run's operating point. */
    public static Rating rate(Load load, Size size) {
        if (!load.flows()) return Rating.NONE;
        var readings = UnitSize.readings(UnitSize.built(size));
        var filled = load.filled();
        int zones = filled.zones().size();

        // The pressure drop at each zone's bottom against its catalyst's crush strength: the zone nearest its limit.
        double drop = 0, worstShare = -1, worstDrop = 0, worstCrush = 0;
        double hottest = Double.NEGATIVE_INFINITY, outletAt = 0, limitAt = 0, riseShare = -1, riseAt = 0, riseLimit = RISE;
        for (int z = 0; z < zones; z++) {
            drop += load.read(TrickleBedUnit.zone(z, TrickleBedUnit.DROP));
            var pellet = load.pellets().get(z);
            if (pellet.isEmpty() || filled.zones().get(z).catalystKilograms() == 0) continue;
            double crush = pellet.get().crushStrength();
            if (drop / crush > worstShare) {
                worstShare = drop / crush;
                worstDrop = drop;
                worstCrush = crush;
            }
            double outlet = load.read(TrickleBedUnit.zone(z, TrickleBedUnit.OUTLET)), limit = pellet.get().limitKelvin();
            if (outlet - limit > hottest) {
                hottest = outlet - limit;
                outletAt = outlet;
                limitAt = limit;
            }
            double rise = load.read(TrickleBedUnit.zone(z, TrickleBedUnit.RISE)), most = load.acid().get(z) ? RISE_ACID : RISE;
            if (rise / most > riseShare) {
                riseShare = rise / most;
                riseAt = rise;
                riseLimit = most;
            }
        }
        if (worstShare >= 0) {
            readings.add(Limit.REACTOR_CRUSH.against(worstDrop / 1e3, worstCrush / 1e3));
            readings.add(Limit.REACTOR_LIMIT.against(outletAt - 273.15, limitAt - 273.15));
        }
        // A liquid and a gas in every zone that holds catalyst: both at the top zone's inlet, each such zone wetted (a zone the
        // liquid does not reach is dry), and a gas still in the effluent (the gas is only consumed down the bed, never made back).
        double liquid = load.read(TrickleBedUnit.LIQUID_FLUX), gas = load.read(TrickleBedUnit.GAS_FLUX);
        boolean both = liquid > 0 && gas > 0 && !Double.isNaN(load.read(TrickleBedUnit.HYDROGEN_OUTLET));
        for (int z = 0; z < zones; z++)
            if (load.pellets().get(z).isPresent() && filled.zones().get(z).catalystKilograms() > 0 && !(load.read(TrickleBedUnit.zone(z, TrickleBedUnit.WETTING)) > 0)) both = false;
        readings.add(Limit.REACTOR_TRICKLE.read(both ? 1 : 0));
        double wetting = load.read(TrickleBedUnit.LEAST_WETTING);
        if (!Double.isNaN(wetting)) readings.add(Limit.REACTOR_WETTING.read(wetting));
        if (riseShare >= 0) readings.add(Limit.REACTOR_RISE.against(riseAt, riseLimit));
        // Each injecting valve's flow taken against its capacity: the valve nearest its limit.
        double flowShare = -1, flowAt = 0, capacityAt = 0;
        for (int d = 0; d < filled.distributors().size(); d++) {
            var valve = filled.distributors().get(d);
            double flow = load.read(TrickleBedUnit.quenchFlow(d));
            if (!valve.quench() || !(flow > 0)) continue;
            double share = flow / valve.valveCapacityKilogramsPerSecond();
            if (share > flowShare) {
                flowShare = share;
                flowAt = flow;
                capacityAt = valve.valveCapacityKilogramsPerSecond();
            }
        }
        if (flowShare >= 0) readings.add(Limit.REACTOR_QUENCH.against(flowAt, capacityAt));
        return new Rating(readings);
    }
}
