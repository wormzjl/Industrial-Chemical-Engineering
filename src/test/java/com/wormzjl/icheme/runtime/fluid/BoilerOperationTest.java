package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.fluid.network.BoilerLaws;
import com.wormzjl.icheme.science.fluid.network.BoilerTable;
import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.network.VesselGeometry;
import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;
import com.wormzjl.icheme.science.plant.column.ColumnCycle.Account;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The boiler as a simulated boundary unit (steam generation batch, plan section 3.3 and 8a WP3; {@link DesalterOperationTest}'s
 * pattern): a fired drum of 2 MW rating, delivery 1000 kPa, drum set 1020 kPa, blowdown target 3000 mg/kg, on a free heat
 * source. Its feedwater nozzle is piped to a generator of water at 105 °C and 20 bar holding 110 mg/kg of dissolved salts and
 * 110 mg/kg of hardness; its steam nozzle runs one 0.1 m pipe, a mass-flow valve (the header's take), a pipe and a void of
 * steam at 5 bar; its blowdown nozzle one 0.05 m pipe to a void at the ambient. Its fuel nozzle stays unpiped (the fuel heater
 * is WP4's). The drum is 4 m³ (2 m tall) where a gate reads the drum's pressure, 1 m³ (1 m tall) where it waits on the level.
 */
class BoilerOperationTest {
    static final double DELIVERY = 10e5, SET = 10.2e5, RATING = 2e6, TDS = 3000e-6, FEED_SALTS = 110e-6, FEED_HARDNESS = 110e-6;
    static final VesselGeometry LARGE = VesselGeometry.prism(4, 2), SMALL = VesselGeometry.prism(1, 1);
    static final FluidDeviceSpec.Boiler BOILER = new FluidDeviceSpec.Boiler(20, RATING, FluidDeviceSpec.Heater.FUEL, DELIVERY, SET, TDS, 1);
    static final int Y = 64;
    static final UUID SENSOR = new UUID(7, 7);

    static PhysicalFluidTopology.Position at(int x, int y, int z) {
        return new PhysicalFluidTopology.Position(EventPathWorld.DIM, x, y, z);
    }

    /** A rig: its world, its boiler and its steam valve; {@code heat} the heat its source gave, J. */
    static final class Rig {
        final EventPathWorld w;
        final long id, valve;
        final double[] heat = new double[1];

        Rig(EventPathWorld w, long id, long valve) {
            this.w = w;
            this.id = id;
            this.valve = valve;
            w.boilers.operation().heat((unit, heater, wanted, tick) -> {
                double gave = BoilerOperation.FREE.give(unit, heater, wanted, tick);
                heat[0] += gave;
                return gave;
            });
        }

        BoilerOperation.Reading reading() {
            return w.boilers.operation().reading(id);
        }
    }

    /** The world's steam table (built at once). */
    static BoilerTable table(EventPathWorld w) {
        return BoilerTable.of(w.model.on(List.of()));
    }

    /** {@code S_cap} of the test boiler, kg/s: its rating over {@code h_g} at the delivery pressure less 440 kJ/kg. */
    static double capacity(EventPathWorld w) {
        var t = table(w);
        return BoilerLaws.capacity(RATING, 1, t.vapourEnthalpy(t.saturationTemperature(DELIVERY)), t.liquidEnthalpy(BoilerLaws.FEED_TEMPERATURE));
    }

    /**
     * The rig on {@code geometry}, its steam valve at {@code steam} kg/s, each nozzle of {@code unpiped} left unpiped; with
     * {@code prefill} the drum first holds water at saturation at the delivery pressure up to its level, its liquid at
     * {@code salts} and {@code hardness} kg per kg.
     */
    static Rig rig(VesselGeometry geometry, double steam, Set<BoilerCut.Nozzle> unpiped, boolean prefill, double salts, double hardness) {
        var w = new EventPathWorld();
        w.boilers();
        w.runTo(100);
        var node = at(0, Y, 0);
        var faces = Map.of(BoilerCut.Nozzle.FEEDWATER, PhysicalFluidTopology.Direction.WEST, BoilerCut.Nozzle.STEAM, PhysicalFluidTopology.Direction.NORTH,
                BoilerCut.Nozzle.BLOWDOWN, PhysicalFluidTopology.Direction.SOUTH, BoilerCut.Nozzle.FUEL, PhysicalFluidTopology.Direction.EAST);
        var ports = new ArrayList<PhysicalFluidTopology.Port>();
        for (var n : BoilerCut.Nozzle.values()) ports.add(new PhysicalFluidTopology.Port(node, faces.get(n), n.port));
        long id = w.placeBoiler(node, ports, geometry, BOILER);
        w.runTo(w.ledger.onlineTick() + 20);
        if (prefill) prefill(w, id, geometry, DELIVERY, salts, hardness);
        double[] water = new double[w.model.components().size()];
        water[w.model.components().indexOf("Water")] = 1;
        double[] nitrogen = FluidDeviceSpec.nitrogen(EventPathWorld.CATALOG).composition();
        long valve = 0;
        if (!unpiped.contains(BoilerCut.Nozzle.FEEDWATER)) {
            w.place(-1, Y, 0, Kind.PIPE, PhysicalFluidTopology.Direction.NORTH, .05);
            w.place(-2, Y, 0, Kind.GENERATOR, PhysicalFluidTopology.Direction.NORTH, new FluidDeviceSpec(1, 378.15, 20e5, water)
                    .withContents(Map.of("dissolved_salts", Map.of("Water", FEED_SALTS), "hardness", Map.of("Water", FEED_HARDNESS))), .05);
        }
        if (!unpiped.contains(BoilerCut.Nozzle.STEAM)) {
            w.place(0, Y, -1, Kind.PIPE, PhysicalFluidTopology.Direction.NORTH, .1);
            valve = w.place(0, Y, -2, Kind.VALVE, PhysicalFluidTopology.Direction.NORTH, new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW, steam, SENSOR, 1), null, .1);
            w.place(0, Y, -3, Kind.PIPE, PhysicalFluidTopology.Direction.NORTH, .1);
            w.place(0, Y, -4, Kind.VOID, PhysicalFluidTopology.Direction.NORTH, new FluidDeviceSpec(1, 460, 5e5, water), .1);
        }
        if (!unpiped.contains(BoilerCut.Nozzle.BLOWDOWN)) {
            w.place(0, Y, 1, Kind.PIPE, PhysicalFluidTopology.Direction.NORTH, .05);
            w.place(0, Y, 2, Kind.VOID, PhysicalFluidTopology.Direction.NORTH, new FluidDeviceSpec(1, 298.15, 101325, nitrogen), .05);
        }
        return new Rig(w, id, valve);
    }

    /** The drum holds water at saturation at {@code pressure} up to its level, the liquid at {@code salts} and {@code hardness} kg/kg. */
    static void prefill(EventPathWorld w, long id, VesselGeometry geometry, double pressure, double salts, double hardness) {
        var t = table(w);
        double temperature = t.saturationTemperature(pressure), level = geometry.volumeAt(BoilerLaws.LEVEL_SHARE * geometry.height());
        double liquid = level / t.liquidVolume(temperature), water = liquid + (geometry.capacity() - level) / t.vapourVolume(temperature);
        double energy = t.energyAt(water, geometry.capacity(), pressure);
        int n = w.model.components().size(), iw = w.model.components().indexOf("Water");
        double[] moles = new double[n];
        moles[iw] = water / t.molarMass();
        var tm = w.model.tagModel();
        double[][] kg = new double[tm.tagCount()][n];
        kg[tm.indexOf("dissolved_salts")][iw] = salts * liquid;
        kg[tm.indexOf(BoilerCut.SCALE_TAG)][iw] = hardness * liquid;
        w.ledger.boiler(BoilerUnit.empty(id, n).withContents(new DesalterUnit.Held(new Account(moles, energy), SolidInventory.EMPTY, AccountTags.of(tm.set(kg), null, tm))));
    }

    /** The steam valve's take set to {@code kg} kg/s, as an edit of its law. */
    static void take(Rig rig, double kg) {
        var r = rig.w.registry.registrations().get(rig.valve);
        var v = (FlowControl.ControlValve) r.device().control();
        var law = new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW, v.targetPressure(), kg, v.volumeTarget(), v.sensor(), v.revision() + 1);
        rig.w.registry.submit(List.of(new WorldTopologyLedger.Edit(rig.valve, new WorldTopologyLedger.Registration(r.device().withControl(law), r.spec(), r.revision() + 1))), rig.w.ledger.nextIdentity(), null);
    }

    /** The steam valve's mass flow over its island's last slice, kg/s; NaN before one. */
    static double flow(Rig rig) {
        Long island = rig.w.registry.owner(rig.valve);
        if (island == null || rig.w.coordinator.lastResult(island).isEmpty()) return Double.NaN;
        var r = rig.w.coordinator.lastResult(island).get();
        var pipes = r.graph().pipes();
        for (int e = 0; e < pipes.size(); e++)
            if (pipes.get(e).control() instanceof FlowControl.ControlValve v && SENSOR.equals(v.sensor())) return Math.abs(r.averageMassFlows()[e]);
        return Double.NaN;
    }

    /** The mass in account {@code nozzle} of the rig's boiler, kg. */
    static double account(Rig rig, BoilerCut.Nozzle nozzle) {
        var u = rig.w.ledger.boiler(rig.id);
        if (u == null) return 0;
        var m = u.held(nozzle).account().moles();
        var weights = rig.w.model.molecularWeights();
        double kg = 0;
        for (int i = 0; i < m.length; i++) kg += m[i] * weights[i];
        return kg;
    }

    /** Which of the rig's outlet islands stand certified: the steam island 1, the blowdown island 2 (no materialisation). */
    static int certified(Rig rig) {
        var w = rig.w;
        Long steam = w.registry.owner(rig.valve), blow = w.registry.portOwner(BoilerCut.identity(rig.id, BoilerCut.Nozzle.BLOWDOWN, true));
        return (steam != null && w.coordinator.certified(steam) ? 1 : 0) + (blow != null && !blow.equals(steam) && w.coordinator.certified(blow) ? 2 : 0);
    }

    /**
     * Folds the steam account's molar enthalpy (J/mol, while it holds over 1 mol) into {@code molar[0..1]} as its lowest and
     * highest, and the steam generator's temperature over the drum's into {@code molar[2]} as its highest (K).
     */
    static void steamState(Rig rig, double[] molar) {
        var w = rig.w;
        var u = w.ledger.boiler(rig.id);
        if (u == null) return;
        var a = u.held(BoilerCut.Nozzle.STEAM).account();
        double n = 0;
        for (double v : a.moles()) n += v;
        if (n > 1) {molar[0] = Math.min(molar[0], a.energy() / n);molar[1] = Math.max(molar[1], a.energy() / n);}
        Long island = w.registry.owner(rig.valve);
        var reading = rig.reading();
        if (island == null || reading == null || w.coordinator.lastResult(island).isEmpty()) return;
        for (var node : w.coordinator.lastResult(island).get().graph().reservoirs())
            if (node.kind() == PassiveNetwork.NodeKind.GENERATOR) molar[2] = Math.max(molar[2], node.state().temperature() - reading.temperature());
    }

    /** The rig's drum contents (moles on the world list, energy J). */
    static Account drum(Rig rig) {
        var all = rig.w.ledger.boiler(rig.id).holdings();
        return all.get(all.size() - 1).account();
    }

    static void sound(Rig rig, String label) {
        assertTrue(rig.w.held.isEmpty(), label + ": no hold: " + rig.w.held);
        assertEquals(0, rig.w.boilers.overdrawn(), label + ": no account overdrawn");
        assertEquals(0, rig.w.boilers.clamped(), label + ": no account's clamp made moles");
    }

    static String line(Rig rig) {
        var r = rig.reading();
        if (r == null) return "no reading";
        return String.format(Locale.ROOT, "P=%.0f T=%.2f liquid=%.4f level=%.4f steam=%.4f feed=%.4f blow=%.5f firing=%.0f tds=%.6f hard=%.6f scale=%.6f metal=%.2f valve=%.4f alarms=%s notices=%s",
                r.pressure(), r.temperature(), r.liquidVolume(), r.levelVolume(), r.steam(), r.feed(), r.blowdown(), r.firing(), r.tds(), r.hardness(), r.scaleKg(), r.metalTemperature(), flow(rig), r.alarms(), r.notices());
    }

    /** The unit's holdings summed: moles on the world list, energy (J), then each tag's kg (the scale counted in the hardness). */
    static double[] held(Rig rig) {
        var w = rig.w;
        var tm = w.model.tagModel();
        int n = w.model.components().size(), q = tm.tagCount();
        double[] out = new double[n + 1 + q];
        var u = w.ledger.boiler(rig.id);
        if (u == null) return out;
        for (var h : u.holdings()) {
            var m = h.account().moles();
            for (int i = 0; i < n; i++) out[i] += m[i];
            out[n] += h.account().energy();
            var kg = (h.tags() == null ? tm.defaults(m) : AccountTags.onAxis(h.tags(), tm)).kg();
            for (int k = 0; k < q; k++) for (double v : kg[k]) out[n + 1 + k] += v;
        }
        out[n + 1 + tm.indexOf(BoilerCut.SCALE_TAG)] += u.scaleKg();
        return out;
    }

    /** What the port islands booked on the unit's accounts, each booking once (its logs, read each tick before they are pruned). */
    static final class Bookings {
        final Set<String> seen = new HashSet<>();
        final double[] in, out;

        Bookings(int width) {
            in = new double[width];
            out = new double[width];
        }

        void read(Rig rig) {
            var tm = rig.w.model.tagModel();
            int n = rig.w.model.components().size();
            for (var e : rig.w.boilers.logs(rig.id)) {
                if (e.start() == e.end()) continue;
                if (!seen.add(e.nozzle() + ":" + e.start() + ":" + e.end() + ":" + e.arrival() + ":" + Double.doubleToLongBits(e.mass()))) continue;
                assertEquals(e.nozzle().inlet, e.arrival(), "an island's booking enters an inlet account or leaves an outlet account");
                double[] into = e.arrival() ? in : out;
                var m = e.moles();
                for (int i = 0; i < n; i++) into[i] += m[i];
                into[n] += e.energy();
                if (e.tags() != null) {
                    var kg = AccountTags.onAxis(e.tags(), tm).kg();
                    for (int k = 0; k < kg.length; k++) for (double v : kg[k]) into[n + 1 + k] += v;
                }
            }
        }
    }

    /**
     * Gate 1: conservation over 100 cycles at a steady load. The unit's holdings (its accounts, its drum and its scale) change
     * by what the port islands booked into and out of its accounts plus the heat its source gave: water, energy and each tag
     * (the scale counted in the hardness), to rounding.
     */
    @Test
    void theUnitConservesWaterEnergyAndTags() {
        var w0 = new EventPathWorld();
        double cap = capacity(w0);
        var rig = rig(LARGE, .8 * cap, Set.of(), true, TDS, 2000e-6);
        rig.w.runTo(6000);
        var w = rig.w;
        int n = w.model.components().size(), width = n + 1 + w.model.tagModel().tagCount();
        var bookings = new Bookings(width);
        bookings.read(rig);
        java.util.Arrays.fill(bookings.in, 0);
        java.util.Arrays.fill(bookings.out, 0);
        double[] start = held(rig);
        double heat = rig.heat[0];
        long from = w.ledger.onlineTick();
        while (w.ledger.onlineTick() < from + 100L * BoilerOperation.CYCLE_TICKS) {
            w.tick();
            bookings.read(rig);
        }
        double[] end = held(rig);
        double given = rig.heat[0] - heat;
        int iw = w.model.components().indexOf("Water");
        double water = Math.abs(end[iw] - start[iw] - bookings.in[iw] + bookings.out[iw]) / bookings.in[iw];
        double energy = Math.abs(end[n] - start[n] - bookings.in[n] + bookings.out[n] - given) / Math.max(Math.abs(given), Math.abs(bookings.in[n]));
        double tags = 0;
        var tm = w.model.tagModel();
        for (var tag : List.of("dissolved_salts", BoilerCut.SCALE_TAG)) {
            int k = n + 1 + tm.indexOf(tag);
            tags = Math.max(tags, Math.abs(end[k] - start[k] - bookings.in[k] + bookings.out[k]) / bookings.in[k]);
        }
        System.out.println("BOILER_CONSERVATION water=" + water + " energy=" + energy + " tags=" + tags + " heat=" + given + " in=" + bookings.in[iw] + " " + line(rig));
        assertTrue(bookings.in[iw] > 0 && bookings.out[iw] > 0, "water passed through the unit");
        assertTrue(water <= 1e-9, "the water closes: " + water);
        assertTrue(energy <= 1e-9, "the energy closes: " + energy);
        assertTrue(tags <= 1e-9, "the tags close with the scale: " + tags);
        assertTrue(rig.reading().scaleKg() > 0, "scale laid down");
        sound(rig, "conservation");
    }

    /**
     * Gate 2: a header that takes less. At a steady load the valve shuts. The steam account fills and stays at or under
     * 2 C S_cap, the firing reaches 0 and the drum peaks within 0.6 bar of its set (section 3.3: one cycle of firing with no
     * outlet).
     */
    @Test
    void aHeaderThatTakesLessStopsTheReleaseAndTheFiring() {
        var w0 = new EventPathWorld();
        double cap = capacity(w0), C = w0.model.time().seconds(BoilerOperation.CYCLE_TICKS);
        var rig = rig(LARGE, .9 * cap, Set.of(), true, TDS, 2000e-6);
        var w = rig.w;
        w.runTo(6000);
        System.out.println("BOILER_HEADER before " + line(rig));
        take(rig, 0);
        long from = w.ledger.onlineTick();
        double peak = 0, most = 0;
        boolean cold = false;
        while (w.ledger.onlineTick() < from + 60L * BoilerOperation.CYCLE_TICKS) {
            w.tick();
            most = Math.max(most, account(rig, BoilerCut.Nozzle.STEAM));
            var r = rig.reading();
            if (r != null) {
                peak = Math.max(peak, r.pressure());
                if (w.ledger.onlineTick() > from + 2L * BoilerOperation.CYCLE_TICKS && r.firing() == 0) cold = true;
            }
        }
        System.out.println("BOILER_HEADER after peak=" + peak + " account=" + most + " limit=" + 2 * C * cap + " " + line(rig));
        assertTrue(most <= 2 * C * cap * (1 + 1e-9), "the steam account stays at or under 2 C S_cap: " + most);
        assertTrue(cold, "the firing reaches 0");
        assertEquals(0, rig.reading().firing(), "the firing stays at 0");
        assertTrue(peak <= SET + .6e5, "the drum peaks within 0.6 bar of its set: " + peak);
        assertTrue(rig.reading().pressure() < BOILER.high(), "the drum stays under P_high");
        sound(rig, "a shut header");
    }

    /**
     * Gate 3: a step of the header's take from 60 to 100 % of the design load, S_cap over 1.2 (the design excess rule: real
     * equipment with a 20 % spare; at 0.95 S_cap the feed's catch-up after the step leaves the rating 5 % and the steam dips
     * for some cycles). The steam island stands certified before it; the valve's flow follows within two cycles and holds,
     * and nothing holds at the re-solve.
     */
    @Test
    void aStepOfTheLoadIsFollowedWithinTwoCycles() {
        var w0 = new EventPathWorld();
        double design = capacity(w0) / 1.2;
        var step = step(design);
        assertEquals(.6 * design, step[0], .03 * design, "the valve takes 60 % before the step");
        assertTrue(step[1] >= 0 && step[1] <= 2L * BoilerOperation.CYCLE_TICKS, "followed within two cycles: " + step[1]);
        assertEquals(design, step[2], .03 * design, "the flow holds at 100 %");
        assertEquals(1, ((int) step[5]) & 1, "the steam island certified at the step");
    }

    /**
     * The rig on the large drum at 60 % of {@code design}, stepped to 100 %: the valve's flow before the step, the ticks to
     * within 3 % of the new take (-1: never), the lowest flow after, and the feed's lowest and highest cycle reading after.
     */
    static double[] step(double design) {
        var rig = rig(LARGE, .6 * design, Set.of(), true, TDS, 2000e-6);
        var w = rig.w;
        w.runTo(6000);
        double before = flow(rig);
        // The steam island stands certified when the step comes (follow-up "cut-unit outlets certify"): the edit ends its
        // certificate and the island re-solves from the certified state. The feed island's state is reported (2: certified).
        Long steamIsland = w.registry.owner(rig.valve), feedIsland = w.registry.portOwner(BoilerCut.identity(rig.id, BoilerCut.Nozzle.FEEDWATER, true));
        double certified = (steamIsland != null && w.coordinator.certified(steamIsland) ? 1 : 0) + (feedIsland != null && w.coordinator.certified(feedIsland) ? 2 : 0);
        take(rig, design);
        long from = w.ledger.onlineTick(), followed = -1, last = -1;
        double lowest = Double.POSITIVE_INFINITY, feedLow = Double.POSITIVE_INFINITY, feedHigh = 0;
        while (w.ledger.onlineTick() < from + 40L * BoilerOperation.CYCLE_TICKS) {
            w.tick();
            double f = flow(rig);
            if (followed < 0 && Math.abs(f - design) <= .03 * design) followed = w.ledger.onlineTick() - from;
            if (followed >= 0) lowest = Math.min(lowest, f);
            long cycle = w.boilers.operation().nextCycle(rig.id);
            if (cycle != last) {
                last = cycle;
                var r = rig.reading();
                if (r != null) { feedLow = Math.min(feedLow, r.feed()); feedHigh = Math.max(feedHigh, r.feed()); }
            }
        }
        System.out.println("BOILER_STEP certifiedAtStep=" + certified + " before=" + before + " design=" + design + " followedAfter=" + followed + " ticks lowestAfter=" + lowest
                + " feed=[" + feedLow + "," + feedHigh + "] " + line(rig));
        sound(rig, "a load step to " + design + " kg/s");
        return new double[]{before, followed, lowest, feedLow, feedHigh, certified};
    }

    /**
     * The level law at a steady load: the feed pairs the level's change with the feed that moved it, so after the start it
     * follows the steam and blowdown out with no alternation. Over 100 cycles the mean feed is the mean outflow within 3 %
     * and successive feeds do not swing about their mean (the lag-1 correlation of their deviations above −0.5; paired with
     * the last cycle's feed the loop alternated, 1.27 and 0.17 kg/s on 0.68, a correlation near −1).
     */
    @Test
    void theFeedFollowsTheLoadWithoutAlternating() {
        var w0 = new EventPathWorld();
        double cap = capacity(w0);
        var rig = rig(LARGE, .8 * cap, Set.of(), true, TDS, 2000e-6);
        var w = rig.w;
        w.runTo(6000);
        var feeds = new ArrayList<Double>();
        double out = 0;
        long last = -1;
        while (feeds.size() < 100) {
            w.tick();
            long cycle = w.boilers.operation().nextCycle(rig.id);
            if (cycle == last) continue;
            last = cycle;
            var r = rig.reading();
            feeds.add(r.feed());
            out += r.steam() + r.blowdown();
        }
        double mean = feeds.stream().mapToDouble(Double::doubleValue).average().orElseThrow(), low = Double.POSITIVE_INFINITY, high = 0, num = 0, den = 0;
        for (int k = 0; k < feeds.size(); k++) {
            double d = feeds.get(k) - mean;
            low = Math.min(low, feeds.get(k));
            high = Math.max(high, feeds.get(k));
            den += d * d;
            if (k > 0) num += d * (feeds.get(k - 1) - mean);
        }
        double lag = den > 0 ? num / den : 0;
        out /= feeds.size();
        System.out.println("BOILER_FEED mean=" + mean + " out=" + out + " range=[" + low + "," + high + "] lag1=" + lag + " " + line(rig));
        assertEquals(out, mean, .03 * out, "the feed follows the outflow");
        assertTrue(lag > -.5, "no alternation: lag-1 correlation " + lag);
        sound(rig, "a steady feed");
    }

    /**
     * Gate 4: the blowdown holds 3000 mg/kg of dissolved salts at {@code B/S = f/(b − f)} = 110/2890 = 3.8 % of the steam,
     * over 1000 cycles of a steady load from a drum at its target (the drum holds about 100 times a window's salts in, so a
     * window short of that reads the drift of its inventory).
     */
    @Test
    void theBlowdownHoldsItsTarget() {
        var w0 = new EventPathWorld();
        double cap = capacity(w0);
        var rig = rig(LARGE, .8 * cap, Set.of(), true, TDS, 2000e-6);
        var w = rig.w;
        w.runTo(6000);
        long from = w.ledger.onlineTick(), last = -1;
        double steam = 0, blow = 0, salts = 0;
        int cycles = 0;
        while (w.ledger.onlineTick() < from + 1000L * BoilerOperation.CYCLE_TICKS) {
            w.tick();
            var r = rig.reading();
            long cycle = w.boilers.operation().nextCycle(rig.id);
            if (r == null || cycle == last) continue;
            last = cycle;
            steam += r.steam();
            blow += r.blowdown();
            salts += r.tds() - r.hardness();
            cycles++;
        }
        double ratio = blow / steam, expected = FEED_SALTS / (TDS - FEED_SALTS), held = salts / cycles;
        System.out.println("BOILER_BLOWDOWN cycles=" + cycles + " ratio=" + ratio + " expected=" + expected + " salts=" + held + " " + line(rig));
        assertEquals(TDS, held, .02 * TDS, "the drum holds its target");
        assertEquals(expected, ratio, .05 * expected, "the blowdown at f/(b − f) of the steam");
        sound(rig, "the blowdown");
    }

    /** Gate 5: a cold start. The empty 1 m³ drum fills, fires, reaches the delivery pressure and sends steam; no hold. */
    @Test
    void aColdStartReachesTheSet() {
        var w0 = new EventPathWorld();
        double cap = capacity(w0);
        var rig = rig(SMALL, 2 * cap, Set.of(), false, 0, 0);
        var w = rig.w;
        long reached = -1;
        double sent = 0;
        while (w.ledger.onlineTick() < 30000) {
            w.tick();
            var r = rig.reading();
            if (reached < 0 && r != null && r.pressure() >= DELIVERY) reached = w.ledger.onlineTick();
            if (reached >= 0) sent = Math.max(sent, flow(rig));
            if (reached >= 0 && w.ledger.onlineTick() > reached + 40L * BoilerOperation.CYCLE_TICKS) break;
        }
        System.out.println("BOILER_COLD reached=" + reached + " sent=" + sent + " " + line(rig));
        assertTrue(reached > 0, "the drum reaches the delivery pressure");
        assertTrue(sent > .5 * cap, "the drum sends steam: " + sent);
        var r = rig.reading();
        assertEquals(r.levelVolume(), r.liquidVolume(), .15 * r.levelVolume(), "the level near its set");
        sound(rig, "a cold start");
    }

    /**
     * Gate 6: each nozzle unpiped in turn (section 3.3): FEEDWATER, LEVEL_LOW then BOIL_DRY cuts the firing; STEAM, the account
     * fills and the release stops; BLOWDOWN, HIGH_TDS and BLOWDOWN_HELD (the drum starts above 1.1 times its target). No hold.
     * FUEL's NO_FUEL is WP4's (no fuel heater in this package).
     */
    @Test
    void eachUnpipedNozzleRaisesItsAlarm() {
        var w0 = new EventPathWorld();
        double cap = capacity(w0), C = w0.model.time().seconds(BoilerOperation.CYCLE_TICKS);
        {
            var rig = rig(SMALL, .9 * cap, EnumSet.of(BoilerCut.Nozzle.FEEDWATER), true, TDS, 2000e-6);
            Set<EquipmentAlarm> seen = EnumSet.noneOf(EquipmentAlarm.class);
            long low = -1, dry = -1;
            // Whether the steam (1) and blowdown (2) islands stood certified when the firing was cut: a cycle that credits
            // nothing must still wake a certified outlet (BoilerCut.cycled), which sound() then proves (no overdraw, no clamp).
            int certifiedAtDry = 0;
            // The steam account stores steam at h_g of the floor: every credit is at it and every debit at the account's own
            // state, so its molar enthalpy never moves, and the port's generator is never hotter than the drum (no heat
            // reaches released steam). At WP3's tip a T,P re-flash stated the generator liquid for its first slices; their
            // debits at h_f left the latent heat in the account, which then stood at 12 408 J/mol and its generator at 873 K.
            double[] molar = {Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, 0};
            while (rig.w.ledger.onlineTick() < 20000 && dry < 0) {
                certifiedAtDry = certified(rig);
                rig.w.tick();
                steamState(rig, molar);
                var a = rig.w.boilers.operation().alarms(rig.id);
                seen.addAll(a);
                if (low < 0 && a.contains(EquipmentAlarm.LEVEL_LOW)) low = rig.w.ledger.onlineTick();
                if (dry < 0 && a.contains(EquipmentAlarm.BOIL_DRY)) dry = rig.w.ledger.onlineTick();
            }
            // The low-low trip inhibits the blowdown with the firing (decision B): from the decision that raised BOIL_DRY on,
            // nothing is blown down, and the drum's water falls only by the steam its stored heat raises down to the floor.
            var table = table(rig.w);
            int iw = rig.w.model.components().indexOf("Water");
            var left = drum(rig);
            double waterLeft = left.moles()[iw] * table.molarMass();
            double stored = table.releaseTo(waterLeft, left.energy(), SMALL.capacity(), DELIVERY, table.vapourEnthalpy(table.saturationTemperature(DELIVERY)));
            double blowLeft = account(rig, BoilerCut.Nozzle.BLOWDOWN), blowRise = 0;
            long until = rig.w.ledger.onlineTick() + 2L * BoilerOperation.CYCLE_TICKS;
            while (rig.w.ledger.onlineTick() < until) {
                double before = account(rig, BoilerCut.Nozzle.BLOWDOWN);
                rig.w.tick();
                blowRise = Math.max(blowRise, account(rig, BoilerCut.Nozzle.BLOWDOWN) - before);
            }
            double waterAfter = drum(rig).moles()[iw] * table.molarMass();
            System.out.println("BOILER_TRIP blowLeft=" + blowLeft + " blowRise=" + blowRise + " waterLeft=" + waterLeft + " waterAfter=" + waterAfter + " stored=" + stored);
            assertTrue(blowRise <= 1e-12, "no blowdown while BOIL_DRY stands: " + blowRise + " kg credited");
            assertEquals(stored, waterLeft - waterAfter, 1e-9 * waterLeft, "the drum's water falls only by the steam its stored heat raises");
            System.out.println("BOILER_UNPIPED FEEDWATER low=" + low + " dry=" + dry + " certifiedAtDry=" + certifiedAtDry + " certifiedAfter=" + certified(rig)
                    + " steamAccount=" + account(rig, BoilerCut.Nozzle.STEAM) + " blowdownAccount=" + account(rig, BoilerCut.Nozzle.BLOWDOWN) + " " + line(rig));
            System.out.println("BOILER_STEAM_ACCOUNT molar=[" + molar[0] + "," + molar[1] + "] generatorOverDrum=" + molar[2]);
            assertTrue(low > 0 && dry > low, "LEVEL_LOW, then BOIL_DRY: " + low + ", " + dry);
            assertEquals(0, rig.reading().firing(), "BOIL_DRY cuts the firing");
            assertEquals(molar[0], molar[1], 1, "the steam account's molar enthalpy stays at its credits'");
            assertTrue(molar[2] <= 1, "the steam generator is never hotter than the drum: " + molar[2] + " K over");
            sound(rig, "feedwater unpiped");
        }
        {
            var rig = rig(SMALL, .9 * cap, EnumSet.of(BoilerCut.Nozzle.STEAM), true, TDS, 2000e-6);
            double most = 0;
            while (rig.w.ledger.onlineTick() < 4000) {
                rig.w.tick();
                most = Math.max(most, account(rig, BoilerCut.Nozzle.STEAM));
            }
            System.out.println("BOILER_UNPIPED STEAM account=" + most + " limit=" + 2 * C * cap + " " + line(rig));
            assertTrue(most > C * cap && most <= 2 * C * cap * (1 + 1e-9), "the account fills to 2 C S_cap: " + most);
            assertEquals(0, rig.reading().steam(), "the release stops");
            assertEquals(0, rig.reading().firing(), "the firing stops");
            sound(rig, "steam unpiped");
        }
        {
            var rig = rig(SMALL, .9 * cap, EnumSet.of(BoilerCut.Nozzle.BLOWDOWN), true, 1.2 * TDS, 2000e-6);
            rig.w.runTo(3000);
            var a = rig.w.boilers.operation().alarms(rig.id);
            System.out.println("BOILER_UNPIPED BLOWDOWN account=" + account(rig, BoilerCut.Nozzle.BLOWDOWN) + " " + line(rig));
            assertTrue(a.contains(EquipmentAlarm.HIGH_TDS), "HIGH_TDS: " + a);
            assertTrue(a.contains(EquipmentAlarm.BLOWDOWN_HELD), "BLOWDOWN_HELD: " + a);
            sound(rig, "blowdown unpiped");
        }
    }

    /**
     * Gate 7: at a steady load the steam island certifies (the plan's gate 7: Q1 B states the steam at h_g of the floor and the
     * port's rate holds through a cycle, so a stationary interval is there) and runs on certified for 200 cycles: nothing
     * holds, no account is overdrawn or clamped, and the steam holds its load. (Its certificate's horizon lies past the run;
     * a certificate's end restating the generator is gate 3's case.)
     */
    @Test
    void theSteamIslandCertifiesAtASteadyLoad() {
        var w0 = new EventPathWorld();
        double cap = capacity(w0);
        var rig = rig(LARGE, .8 * cap, Set.of(), true, TDS, 2000e-6);
        var w = rig.w;
        w.runTo(6000);
        long from = w.ledger.onlineTick(), certified = -1, horizon = -1;
        Long island = null;
        while (w.ledger.onlineTick() < from + 200L * BoilerOperation.CYCLE_TICKS) {
            w.tick();
            island = w.registry.owner(rig.valve);
            var c = island == null ? null : w.coordinator.snapshot(island).certificate().orElse(null);
            if (certified < 0 && c != null) {certified = w.ledger.onlineTick(); horizon = c.horizonTick();}
        }
        String refusal = island == null ? "no island" : w.coordinator.certificationRefusal(island);
        System.out.println("BOILER_CERTIFIED certified=" + certified + " horizon=" + horizon + " end=" + w.ledger.onlineTick() + " island=" + island + " refusal=" + refusal + " " + line(rig));
        assertTrue(certified >= 0, "the steam island certifies: " + refusal);
        assertTrue(w.held.isEmpty(), "no hold: " + w.held);
        assertEquals(0, w.boilers.overdrawn(), "no account overdrawn");
        assertEquals(0, w.boilers.clamped(), "no clamp");
        assertEquals(.8 * cap, flow(rig), .03 * cap, "the steam at its load");
        sound(rig, "a certified steam island");
    }
}
