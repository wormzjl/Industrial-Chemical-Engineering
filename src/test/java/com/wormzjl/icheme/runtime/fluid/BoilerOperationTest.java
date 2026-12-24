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
 * pattern): a fired drum of 2 MW rating, drum set 1020 kPa (its outlet 1000 kPa), blowdown target 3000 mg/kg, on a free heat
 * source. Its feedwater nozzle is piped to a generator of water at 105 °C and 20 bar holding 110 mg/kg of dissolved salts and
 * 110 mg/kg of hardness; its steam nozzle runs one 0.1 m pipe, a mass-flow valve (the header's take), a pipe and a void of
 * steam at 5 bar; its blowdown nozzle one 0.05 m pipe to a void at the ambient. Its fuel nozzle stays unpiped (the fuel heater
 * is WP4's). The drum is 4 m³ (2 m tall) where a gate reads the drum's pressure, 1 m³ (1 m tall) where it waits on the level.
 */
class BoilerOperationTest {
    static final double SET = 10.2e5, OUTLET = BoilerLaws.outlet(SET), RATING = 2e6, TDS = 3000e-6, FEED_SALTS = 110e-6, FEED_HARDNESS = 110e-6;
    static final VesselGeometry LARGE = VesselGeometry.prism(4, 2), SMALL = VesselGeometry.prism(1, 1);
    static final FluidDeviceSpec.Boiler BOILER = new FluidDeviceSpec.Boiler(20, RATING, FluidDeviceSpec.Heater.FUEL, SET, TDS, true);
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

    /** {@code S_cap} of the test boiler, kg/s: its rating over {@code h_g} at the outlet less 440 kJ/kg. */
    static double capacity(EventPathWorld w) {
        var t = table(w);
        return BoilerLaws.capacity(RATING, t.vapourEnthalpy(t.saturationTemperature(OUTLET)), t.liquidEnthalpy(BoilerLaws.FEED_TEMPERATURE));
    }

    /**
     * The rig on {@code geometry}, its steam valve at {@code steam} kg/s, each nozzle of {@code unpiped} left unpiped; with
     * {@code prefill} the drum first holds water at saturation at the outlet up to its level, its liquid at
     * {@code salts} and {@code hardness} kg per kg.
     */
    static Rig rig(VesselGeometry geometry, double steam, Set<BoilerCut.Nozzle> unpiped, boolean prefill, double salts, double hardness) {
        return rig(geometry, steam, unpiped, prefill, salts, hardness, BOILER);
    }

    /** The rig with the boiler facts {@code boiler}; a fuel heater's FUEL nozzle, unless unpiped, runs to a methane supply at 3 bar. */
    static Rig rig(VesselGeometry geometry, double steam, Set<BoilerCut.Nozzle> unpiped, boolean prefill, double salts, double hardness, FluidDeviceSpec.Boiler boiler) {
        return rig(geometry, steam, unpiped, prefill, salts, hardness, boiler, .05, 20e5, 5e5);
    }

    /** The rig with its feed on a {@code feedBore} m line from a supply at {@code feedPressure} Pa, its steam into a void at {@code steamVoid} Pa. */
    static Rig rig(VesselGeometry geometry, double steam, Set<BoilerCut.Nozzle> unpiped, boolean prefill, double salts, double hardness, FluidDeviceSpec.Boiler boiler,
                   double feedBore, double feedPressure, double steamVoid) {
        var w = new EventPathWorld();
        w.boilers();
        w.runTo(100);
        var node = at(0, Y, 0);
        var faces = Map.of(BoilerCut.Nozzle.FEEDWATER, PhysicalFluidTopology.Direction.WEST, BoilerCut.Nozzle.STEAM, PhysicalFluidTopology.Direction.NORTH,
                BoilerCut.Nozzle.BLOWDOWN, PhysicalFluidTopology.Direction.SOUTH, BoilerCut.Nozzle.FUEL, PhysicalFluidTopology.Direction.EAST);
        var ports = new ArrayList<PhysicalFluidTopology.Port>();
        for (var n : BoilerCut.Nozzle.values()) if (n.declared()) ports.add(new PhysicalFluidTopology.Port(node, faces.get(n), n.port()));
        long id = w.placeBoiler(node, ports, geometry, boiler);
        w.runTo(w.ledger.onlineTick() + 20);
        if (prefill) prefill(w, id, geometry, OUTLET, salts, hardness);
        double[] water = new double[w.model.components().size()];
        water[w.model.components().indexOf("Water")] = 1;
        double[] nitrogen = FluidDeviceSpec.nitrogen(EventPathWorld.CATALOG).composition();
        long valve = 0;
        if (!unpiped.contains(BoilerCut.Nozzle.FEEDWATER)) {
            w.place(-1, Y, 0, Kind.PIPE, PhysicalFluidTopology.Direction.NORTH, feedBore);
            w.place(-2, Y, 0, Kind.GENERATOR, PhysicalFluidTopology.Direction.NORTH, new FluidDeviceSpec(1, 378.15, feedPressure, water)
                    .withContents(Map.of("dissolved_salts", Map.of("Water", FEED_SALTS), "hardness", Map.of("Water", FEED_HARDNESS))), feedBore);
        }
        if (!unpiped.contains(BoilerCut.Nozzle.STEAM)) {
            w.place(0, Y, -1, Kind.PIPE, PhysicalFluidTopology.Direction.NORTH, .1);
            valve = w.place(0, Y, -2, Kind.VALVE, PhysicalFluidTopology.Direction.NORTH, new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW, steam, SENSOR, 1), null, .1);
            w.place(0, Y, -3, Kind.PIPE, PhysicalFluidTopology.Direction.NORTH, .1);
            w.place(0, Y, -4, Kind.VOID, PhysicalFluidTopology.Direction.NORTH, new FluidDeviceSpec(1, 460, steamVoid, water), .1);
        }
        if (!unpiped.contains(BoilerCut.Nozzle.BLOWDOWN)) {
            w.place(0, Y, 1, Kind.PIPE, PhysicalFluidTopology.Direction.NORTH, .05);
            w.place(0, Y, 2, Kind.VOID, PhysicalFluidTopology.Direction.NORTH, new FluidDeviceSpec(1, 298.15, 101325, nitrogen), .05);
        }
        if (boiler.heater() == FluidDeviceSpec.Heater.FUEL && !unpiped.contains(BoilerCut.Nozzle.FUEL)) {
            double[] methane = new double[w.model.components().size()];
            methane[w.model.components().indexOf("Methane")] = 1;
            w.place(1, Y, 0, Kind.PIPE, PhysicalFluidTopology.Direction.NORTH, .05);
            w.place(2, Y, 0, Kind.GENERATOR, PhysicalFluidTopology.Direction.NORTH, new FluidDeviceSpec(1, 298.15, 3e5, methane), .05);
        }
        return new Rig(w, id, valve);
    }

    /** The drum holds water at saturation at {@code pressure} up to its level, the liquid at {@code salts} and {@code hardness} kg/kg. */
    static void prefill(EventPathWorld w, long id, VesselGeometry geometry, double pressure, double salts, double hardness) {
        var t = table(w);
        double temperature = t.saturationTemperature(pressure), level = BoilerLaws.level(geometry);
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

    /**
     * The drum holds {@code liquid} m³ of water, all liquid at saturation at {@code pressure} (a drum a build before batch
     * 2026-12-09-boiler-revision saved: its water to 0.65 D of a 2:1-headed drum), at {@code salts} kg/kg of dissolved salts.
     */
    static void overfill(EventPathWorld w, long id, double liquid, double pressure, double salts) {
        var t = table(w);
        double temperature = t.saturationTemperature(pressure), water = liquid / t.liquidVolume(temperature);
        int n = w.model.components().size(), iw = w.model.components().indexOf("Water");
        double[] moles = new double[n];
        moles[iw] = water / t.molarMass();
        var tm = w.model.tagModel();
        double[][] kg = new double[tm.tagCount()][n];
        kg[tm.indexOf("dissolved_salts")][iw] = salts * water;
        w.ledger.boiler(BoilerUnit.empty(id, n).withContents(new DesalterUnit.Held(new Account(moles, water * t.liquidEnergy(temperature)), SolidInventory.EMPTY, AccountTags.of(tm.set(kg), null, tm))));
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
                assertEquals(e.nozzle().inlet(), e.arrival(), "an island's booking enters an inlet account or leaves an outlet account");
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
     * The overfull rule (batch 2026-12-09-boiler-revision, plan 2.1): a drum a build before it saved holds its water to 0.65 D of
     * a 2:1-headed drum, 0.78 of the shell's cylinder, while its flooded volume is now 0.58 of it. The water is a fact: none is
     * removed. On the 1.2 m by 4 m shell boiler's drum (2.62 m³ flooded, its level 2.11 m³) with 3.53 m³ of water at 10 bar,
     * the closure holds it as liquid at saturation, its liquid's volume over the capacity; the level law reads it over its set
     * and plans no feed while the excess over its set outweighs the steam over the law's horizon (2 cycles: 0.77 kg/s of steam
     * is 0.035 m³); the steam release takes the drum down to its level (within 0.1 %), where the feed then balances the steam,
     * with no hold. The unit's water and energy close on what its port islands booked and the heat its source gave, to rounding.
     */
    @Test
    void anOverfullSavedDrumIsHeldAsLiquidAndItsSteamTakesItDown() {
        var drum = com.wormzjl.icheme.science.equipment.EquipmentShape.shellBoilerDrum(1.2, 4);
        var w0 = new EventPathWorld();
        double cap = capacity(w0), cylinder = Math.PI * 1.2 * 1.2 / 4 * 4, level = BoilerLaws.level(drum);
        var rig = rig(drum, .9 * cap, Set.of(), false, TDS, 2000e-6);
        overfill(rig.w, rig.id, .78 * cylinder, OUTLET, TDS);
        var w = rig.w;
        int n = w.model.components().size(), width = n + 1 + w.model.tagModel().tagCount(), iw = w.model.components().indexOf("Water");
        var bookings = new Bookings(width);
        bookings.read(rig);
        java.util.Arrays.fill(bookings.in, 0);
        java.util.Arrays.fill(bookings.out, 0);
        double[] start = held(rig);
        double heat = rig.heat[0];
        double first = Double.NaN, lowest = Double.POSITIVE_INFINITY, fedOver = 0;
        long down = -1;
        BoilerOperation.Reading last = null;
        while (w.ledger.onlineTick() < 30000 && down < 0) {
            w.tick();
            bookings.read(rig);
            var r = rig.reading();
            if (r == null || r == last) continue;
            last = r;
            if (Double.isNaN(first)) {
                first = r.liquidVolume();
                assertTrue(first > drum.capacity(), "the saved water stands over the capacity: " + first + " of " + drum.capacity() + " m³");
            }
            // The level law sees the level over its set: from the second cycle on, no feed while the drum stands well over it.
            else if (r.liquidVolume() > level + .05) fedOver += r.feed();
            lowest = Math.min(lowest, r.liquidVolume());
            if (r.liquidVolume() <= 1.001 * level) down = w.ledger.onlineTick();
        }
        double[] end = held(rig);
        double given = rig.heat[0] - heat;
        double water = Math.abs(end[iw] - start[iw] - bookings.in[iw] + bookings.out[iw]) / start[iw];
        double energy = Math.abs(end[n] - start[n] - bookings.in[n] + bookings.out[n] - given) / Math.abs(start[n]);
        System.out.println("BOILER_OVERFULL first=" + first + " capacity=" + drum.capacity() + " level=" + level + " down=" + down
                + " fedOver=" + fedOver + " water=" + water + " energy=" + energy + " " + line(rig));
        assertEquals(0, fedOver, "no feed while the drum stands well over its level");
        assertTrue(down > 0, "the steam release takes the drum down to its level: lowest " + lowest + " m³ of " + level);
        assertTrue(bookings.out[iw] > 0, "steam left the drum");
        assertTrue(water <= 1e-9, "the water closes: " + water);
        assertTrue(energy <= 1e-9, "the energy closes: " + energy);
        sound(rig, "overfull");
    }

    /**
     * A trace of another compound in the feed passes to the steam account whatever its amount, at its share of the feed's
     * enthalpy (review F4): feedwater with 1e-8 kg/kg of benzene, about 3e-8 kg a cycle, under {@code TRACE_KG} (no notice).
     * Over 60 cycles the unit's benzene closes on what its port islands booked (the steam island takes it on), and its water,
     * energy and tags close as gate 1's. Dropped, the benzene would close at -1 of what came in and the energy at about 1e-8
     * of the feed's enthalpy.
     */
    @Test
    void aTraceOfAnotherCompoundInTheFeedPassesToTheSteam() {
        var w0 = new EventPathWorld();
        double cap = capacity(w0);
        var rig = rig(LARGE, .8 * cap, EnumSet.of(BoilerCut.Nozzle.FEEDWATER), true, TDS, 2000e-6);
        var w = rig.w;
        int n = w.model.components().size(), iw = w.model.components().indexOf("Water"), ib = w.model.components().indexOf("Benzene");
        assertTrue(ib >= 0, "the world carries benzene");
        var weights = w.model.molecularWeights();
        double[] feed = new double[n];
        feed[iw] = 1;
        feed[ib] = 1e-8 * weights[iw] / weights[ib];
        w.place(-1, Y, 0, Kind.PIPE, PhysicalFluidTopology.Direction.NORTH, .05);
        w.place(-2, Y, 0, Kind.GENERATOR, PhysicalFluidTopology.Direction.NORTH, new FluidDeviceSpec(1, 378.15, 20e5, feed)
                .withContents(Map.of("dissolved_salts", Map.of("Water", FEED_SALTS), "hardness", Map.of("Water", FEED_HARDNESS))), .05);
        w.runTo(6000);
        int width = n + 1 + w.model.tagModel().tagCount();
        var bookings = new Bookings(width);
        bookings.read(rig);
        java.util.Arrays.fill(bookings.in, 0);
        java.util.Arrays.fill(bookings.out, 0);
        double[] start = held(rig);
        double heat = rig.heat[0];
        long from = w.ledger.onlineTick();
        boolean noticed = false;
        while (w.ledger.onlineTick() < from + 60L * BoilerOperation.CYCLE_TICKS) {
            w.tick();
            bookings.read(rig);
            var r = rig.reading();
            if (r != null && r.notices().stream().anyMatch(s -> s.startsWith(BoilerOperation.OTHER_COMPOUNDS))) noticed = true;
        }
        double[] end = held(rig);
        double given = rig.heat[0] - heat;
        double benzene = (end[ib] - start[ib] - bookings.in[ib] + bookings.out[ib]) / bookings.in[ib];
        double water = Math.abs(end[iw] - start[iw] - bookings.in[iw] + bookings.out[iw]) / bookings.in[iw];
        double energy = Math.abs(end[n] - start[n] - bookings.in[n] + bookings.out[n] - given) / Math.max(Math.abs(given), Math.abs(bookings.in[n]));
        double resolution = 1e-8 * Math.abs(bookings.in[n]) / Math.max(Math.abs(given), Math.abs(bookings.in[n]));
        double tags = 0;
        var tm = w.model.tagModel();
        for (var tag : List.of("dissolved_salts", BoilerCut.SCALE_TAG)) {
            int k = n + 1 + tm.indexOf(tag);
            tags = Math.max(tags, Math.abs(end[k] - start[k] - bookings.in[k] + bookings.out[k]) / bookings.in[k]);
        }
        double perCycle = bookings.in[ib] * weights[ib] / 60;
        System.out.println("BOILER_TRACE benzene=" + benzene + " in=" + bookings.in[ib] + " out=" + bookings.out[ib] + " kg/cycle=" + perCycle
                + " water=" + water + " energy=" + energy + " (a drop would read " + resolution + ") tags=" + tags + " noticed=" + noticed + " " + line(rig));
        assertTrue(bookings.in[ib] > 0 && perCycle < BoilerCut.TRACE_KG, "benzene came in under the trace each cycle: " + perCycle);
        assertTrue(bookings.out[ib] > 0, "the steam island took benzene on");
        assertFalse(noticed, "no notice under the trace");
        assertTrue(Math.abs(benzene) <= 1e-9, "the benzene closes: " + benzene);
        assertTrue(water <= 1e-9, "the water closes: " + water);
        assertTrue(energy <= 1e-9, "the energy closes: " + energy);
        assertTrue(tags <= 1e-9, "the tags close with the scale: " + tags);
        var credits = credits(rig);
        assertTrue(credits.size() > 1 && credits.values().stream().allMatch(c -> c.size() == 1), "one credit a cycle holds the steam and the benzene, since the line's plan is read off the last: " + credits.keySet());
        assertTrue(credits.values().stream().allMatch(c -> c.getFirst().moles()[ib] > 0 && c.getFirst().moles()[iw] > 0), "both are in it");
        sound(rig, "a trace of benzene");
    }

    /** A cold drum sends no steam yet, and passes on what its feed brings beside the water all the same. */
    @Test
    void aColdDrumPassesOtherCompoundsBeforeItsFirstSteam() {
        var w0 = new EventPathWorld();
        var rig = rig(LARGE, .8 * capacity(w0), EnumSet.of(BoilerCut.Nozzle.FEEDWATER), false, TDS, 2000e-6);
        var w = rig.w;
        int n = w.model.components().size(), iw = w.model.components().indexOf("Water"), ib = w.model.components().indexOf("Benzene");
        double[] feed = new double[n];
        feed[iw] = 1;
        feed[ib] = .001;
        w.place(-1, Y, 0, Kind.PIPE, PhysicalFluidTopology.Direction.NORTH, .05);
        w.place(-2, Y, 0, Kind.GENERATOR, PhysicalFluidTopology.Direction.NORTH, new FluidDeviceSpec(1, 378.15, 20e5, feed), .05);
        double benzene = 0;
        while (w.ledger.onlineTick() < 6000 && benzene == 0) {
            w.tick();
            var unit = w.ledger.boiler(rig.id);
            if (unit != null) benzene = unit.held(BoilerCut.Nozzle.STEAM).account().moles()[ib];
        }
        var credits = credits(rig);
        System.out.println("BOILER_COLD_TRACE benzene=" + benzene + " credits=" + credits.size() + " " + line(rig));
        assertTrue(benzene > 0, "the steam's account holds the benzene");
        assertEquals(0, w.ledger.boiler(rig.id).held(BoilerCut.Nozzle.STEAM).account().moles()[iw], "and no steam yet");
        assertTrue(credits.values().stream().allMatch(c -> c.size() == 1), "one credit a cycle");
        sound(rig, "a cold drum");
    }

    /** What the cycles in the log credited to the steam's account, by their tick. */
    private static Map<Long, List<BoilerUnit.Entry>> credits(Rig rig) {
        return rig.w.ledger.boiler(rig.id).state().logs().stream().filter(e -> e.nozzle() == BoilerCut.Nozzle.STEAM && e.arrival())
                .collect(java.util.stream.Collectors.groupingBy(BoilerUnit.Entry::end));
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
     * A plan holds from its own cycle tick (batch 2026-12-09-boiler-revision, BUILD_REVIEW.md, the feed's first cycle): the
     * feed island's slices end at the boiler's cycle ticks, so the feed booked at each cycle is the plan the cycle before made,
     * times the cycle. The drum stands at its level with its steam valve shut, its feed plan near 0, until the valve steps to
     * the design take: the first plan after the step, F, comes whole in its first cycle, and so does every plan after it. An
     * inlet island's slice once ran up to 80 of the cycle's 100 ticks on the plan before (1.01 of 2.74 kg/s booked). A plan
     * within the port deadband (0.1 %) of the rate a certified island read leaves it on its certified rate, by design.
     */
    @Test
    void aFeedPlanStepComesWholeInItsFirstCycle() {
        var w0 = new EventPathWorld();
        double design = capacity(w0) / 1.2;
        var rig = rig(LARGE, 0, Set.of(), true, TDS, 2000e-6);
        var w = rig.w;
        w.runTo(4000);
        take(rig, design);
        long from = w.ledger.onlineTick(), last = w.boilers.operation().nextCycle(rig.id);
        double plan = w.boilers.operation().inletPlan(rig.id, BoilerCut.Nozzle.FEEDWATER), before = plan, step = Double.NaN, worst = 0;
        int cycles = 0;
        var trace = new StringBuilder();var plans = new ArrayList<Double>();var booked = new ArrayList<Double>();
        while (w.ledger.onlineTick() < from + 20L * BoilerOperation.CYCLE_TICKS) {
            w.tick();
            long cycle = w.boilers.operation().nextCycle(rig.id);
            if (cycle == last) continue;
            last = cycle;
            double delivered = rig.reading().feed();
            if (Double.isNaN(step) && plan > .5 * design) step = plan;
            worst = Math.max(worst, Math.abs(delivered - plan) / Math.max(plan, 1e-9));
            Long feedIsland = w.registry.portOwner(BoilerCut.identity(rig.id, BoilerCut.Nozzle.FEEDWATER, true));
            trace.append(String.format(Locale.ROOT, " %d:%.5f/%.5f%s", cycles, plan, delivered, feedIsland != null && w.coordinator.certified(feedIsland) ? "c" : ""));
            plans.add(plan);booked.add(delivered);
            plan = w.boilers.operation().inletPlan(rig.id, BoilerCut.Nozzle.FEEDWATER);
            cycles++;
        }
        System.out.println("BOILER_FEED_STEP before=" + before + " first=" + step + " design=" + design + " worst=" + worst + " plan/booked:" + trace + " " + line(rig));
        // A certified island replays its certified rate while each plan stands within the port deadband of the rate it last
        // read (BoilerCut#woken), so at a steady load the booked feed may stand up to two deadbands off the plan.
        for (int k = 0; k < plans.size(); k++)
            assertEquals(plans.get(k), booked.get(k), 2 * BoilerCut.DEADBAND * Math.max(plans.get(k), booked.get(k)) + 1e-9, "cycle " + k + ": the feed booked is the plan in force over the cycle");
        assertTrue(before < .05 * design, "the feed plan near 0 with the valve shut: " + before);
        assertTrue(step > .5 * design, "a plan of the design take after the step: " + step);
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

    /** Gate 5: a cold start. The empty 1 m³ drum fills, fires, reaches the outlet and sends steam; no hold. */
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
            if (reached < 0 && r != null && r.pressure() >= OUTLET) reached = w.ledger.onlineTick();
            if (reached >= 0) sent = Math.max(sent, flow(rig));
            if (reached >= 0 && w.ledger.onlineTick() > reached + 40L * BoilerOperation.CYCLE_TICKS) break;
        }
        System.out.println("BOILER_COLD reached=" + reached + " sent=" + sent + " " + line(rig));
        assertTrue(reached > 0, "the drum reaches the outlet");
        assertTrue(sent > .5 * cap, "the drum sends steam: " + sent);
        var r = rig.reading();
        assertEquals(r.levelVolume(), r.liquidVolume(), .15 * r.levelVolume(), "the level near its set");
        sound(rig, "a cold start");
    }

    /** What an empty drum's fill showed ({@link #fill}): ticks, volumes (m³), pressures (Pa), per-cycle feeds and plans (kg/s), alarms, closure. */
    record Fill(String drum, double level, double capacity, double high, long filled, long reached, long opened, double most, long mostTick, double highest, long highestTick,
                List<Double> feeds, List<Double> plans, Set<EquipmentAlarm> filling, Set<EquipmentAlarm> seen, int low, int mismatched, Set<EquipmentAlarm> after,
                double water, double energy, String trace) {
        /** The overshoot over the level, a share of it. */
        double over() {return (most - level) / level;}

        @Override public String toString() {
            var t = EventPathWorld.time;
            return String.format(Locale.ROOT, "drum=%s capacity=%.3f m3 level=%.3f m3 filled=%d (%.0f s) reached=%d (%.0f s) opened=%d most=%.3f m3 at %d (%+.2f %% of the level, %.1f %% of the capacity)"
                            + " highest=%.0f kPa at %d (P_high %.0f) feeds=%s plans=%s filling=%s seen=%s low=%d mismatched=%d after=%s water=%.2e energy=%.2e%n trace:%s",
                    drum, capacity, level, filled, t.seconds(filled), reached, t.seconds(reached), opened, most, mostTick, 100 * over(), 100 * most / capacity,
                    highest / 1e3, highestTick, high / 1e3, feeds, plans, filling, seen, low, mismatched, after, water, energy, trace);
        }
    }

    /**
     * An empty shell boiler of {@code shape}, the test world's settings (set 5.2 bar, its outlet the 5 bar
     * header, batch 2026-12-11-boiler-one-pressure; was delivery 5 bar and set 10.2 bar; a burner on a free
     * source), its feed on a {@code feedBore} m line from a supply at {@code feedPressure} Pa and 105 °C. Its steam valve
     * stays shut until the drum has stood ten cycles at its outlet (the test world's header ends at a closed
     * column valve until the column's drive), then takes 2.98 kg/s, half the column's design steam, for sixty cycles.
     */
    static Fill fill(com.wormzjl.icheme.science.equipment.EquipmentShape shape, double feedBore, double feedPressure) {
        double d = shape.diameter(), l = shape.tangentLength();
        var geometry = shape.fluidGeometry();
        var boiler = new FluidDeviceSpec.Boiler(com.wormzjl.icheme.science.equipment.ShellBoilerDesign.area(d, l), com.wormzjl.icheme.science.equipment.ShellBoilerDesign.rating(d, l),
                FluidDeviceSpec.Heater.FUEL, 5.2e5, TDS, true);
        var rig = rig(geometry, 0, Set.of(), false, 0, 0, boiler, feedBore, feedPressure, 2e5);
        var w = rig.w;
        int n = w.model.components().size(), width = n + 1 + w.model.tagModel().tagCount(), iw = w.model.components().indexOf("Water");
        double level = BoilerLaws.level(geometry), capacity = geometry.capacity();
        var bookings = new Bookings(width);
        double[] start = held(rig);
        double heat = rig.heat[0];
        long filled = -1, reached = -1, opened = -1, last = -1, mostTick = -1, highestTick = -1;
        double most = 0, highest = 0;
        var feeds = new ArrayList<Double>();var plans = new ArrayList<Double>();
        Set<EquipmentAlarm> seen = EnumSet.noneOf(EquipmentAlarm.class), filling = EnumSet.noneOf(EquipmentAlarm.class), after = EnumSet.noneOf(EquipmentAlarm.class);
        var trace = new StringBuilder();
        int cycles = 0, low = 0, mismatched = 0;
        while (w.ledger.onlineTick() < 80000) {
            w.tick();
            bookings.read(rig);
            var r = rig.reading();
            long cycle = w.boilers.operation().nextCycle(rig.id);
            if (r == null || cycle == last) continue;
            last = cycle;
            cycles++;
            long now = w.ledger.onlineTick();
            seen.addAll(r.alarms());
            // LEVEL_LOW, a plain level alarm (D2): it stands at a cycle exactly where the drum's water is under 0.9 of its level.
            boolean lowNow = r.alarms().contains(EquipmentAlarm.LEVEL_LOW);
            if (lowNow != r.liquidVolume() < BoilerLaws.levelLow(geometry)) mismatched++;
            if (filled < 0 && lowNow) low++;
            if (filled >= 0) after.addAll(r.alarms());
            if (r.liquidVolume() > most) {most = r.liquidVolume();mostTick = now;}
            if (r.pressure() > highest) {highest = r.pressure();highestTick = now;}
            double plan = w.boilers.operation().inletPlan(rig.id, BoilerCut.Nozzle.FEEDWATER);
            if (filled < 0) {filling.addAll(r.alarms());feeds.add(r.feed());plans.add(plan);}
            if (filled < 0 && r.liquidVolume() >= level) filled = now;
            if (reached < 0 && r.pressure() >= 5e5) reached = now;
            if (opened < 0 && reached > 0 && now >= reached + 10L * BoilerOperation.CYCLE_TICKS) {take(rig, 2.98);opened = now;}
            if (cycles <= 30 || cycles % 10 == 0)
                trace.append(String.format(Locale.ROOT, " %d@%d:%.2f/%.1fC/%.0fkPa/%.1f>%.1f%s", cycles, now, r.liquidVolume(), r.temperature() - 273.15, r.pressure() / 1e3, r.feed(), plan, r.alarms().isEmpty() ? "" : r.alarms().toString()));
            if (opened > 0 && now > opened + 60L * BoilerOperation.CYCLE_TICKS) break;
        }
        double[] end = held(rig);
        double given = rig.heat[0] - heat;
        double water = Math.abs(end[iw] - start[iw] - bookings.in[iw] + bookings.out[iw]) / bookings.in[iw];
        double energy = Math.abs(end[n] - start[n] - bookings.in[n] + bookings.out[n] - given) / Math.max(Math.abs(given), Math.abs(bookings.in[n]));
        sound(rig, "an empty drum's fill");
        return new Fill(String.format(Locale.ROOT, "%.1fx%.1f m", d, l), level, capacity, boiler.high(), filled, reached, opened, most, mostTick, highest, highestTick, feeds, plans, filling, seen, low, mismatched, after, water, energy, trace + " | " + line(rig));
    }

    /**
     * Batch 2026-12-10-test-world-utilities, WP1: an empty drum fills at its line's rate, with no feed bound, and its mass and
     * energy close exactly. The test world's drum (WP2: the shell boiler {@code SteamGeneratorSizing} picks for 8.25 MW,
     * 3.2 by 8 m, 27.5 t of water at its level) on the rig's 0.05 m feed line from 20 bar, at the game's time factor of 4 (a
     * 20 s cycle): every cycle whose plan stands well above what the line carries books the same rate, the line's; LEVEL_LOW,
     * a plain level alarm (the owner's decision D2), stands while the water is under 0.9 of its level and at no cycle after
     * the level is reached; the unit's water and energy close on what its port islands booked and the heat its source gave,
     * to rounding.
     */
    @Test
    void anEmptyDrumFillsAtItsLinesRateWithItsMassAndEnergyExact() {
        EventPathWorld.time = com.wormzjl.icheme.science.fluid.SimulationTime.of(4);
        try {
            var f = fill(new com.wormzjl.icheme.science.flowsheet.sizing.SteamGeneratorSizing.Size(8.25e6).shape(), .05, 20e5);
            System.out.println("BOILER_FILL_LINE " + f);
            assertTrue(f.filled() > 0 && f.reached() > 0 && f.opened() > 0, "the drum fills, reaches its outlet and sends steam");
            // A cycle k whose next plan still stands 1.5 times over its feed ran under a plan at least as large: the line set it.
            double line = Double.NaN;
            int limited = 0;
            for (int k = 1; k < f.feeds().size(); k++) {
                if (!(f.plans().get(k) > 1.5 * f.feeds().get(k)) || !(f.feeds().get(k) > 0)) continue;
                if (Double.isNaN(line)) line = f.feeds().get(k);
                limited++;
                assertEquals(line, f.feeds().get(k), 1e-3 * line, "cycle " + k + ": the line's rate under a plan of " + f.plans().get(k));
            }
            assertTrue(limited >= 5, "the line, not a bound, sets the feed over most of the fill: " + limited + " of " + f.feeds().size());
            assertTrue(f.low() > 0, "LEVEL_LOW stands while the drum fills: " + f.filling());
            assertEquals(0, f.mismatched(), "LEVEL_LOW stands exactly where the water is under 0.9 of its level");
            assertFalse(f.after().contains(EquipmentAlarm.LEVEL_LOW), "no LEVEL_LOW once the level is reached: " + f.after());
            assertTrue(f.water() <= 1e-9, "the water closes: " + f.water());
            assertTrue(f.energy() <= 1e-9, "the energy closes: " + f.energy());
        } finally {
            EventPathWorld.time = com.wormzjl.icheme.science.fluid.SimulationTime.ONLINE;
        }
    }

    /**
     * Batch 2026-12-10-test-world-utilities, WP1 step 6: the overshoot of an uncapped fill. The test world's drum (3.2 by 8 m)
     * and the largest shell boiler (3.8 by 9 m, about 40 t at its level), each empty on a 0.1 m feed line from 15 bar, at the
     * game's time factor of 4. The water filled at 105 °C swells as it heats to its set; the level law then asks no feed and
     * the steam takes the drum down. The overshoot stays under the drum's capacity (no flooded drum) and the pressure under
     * {@code P_high} (no DRUM_PRESSURE_HIGH); water and energy close. The numbers are printed for the review.
     */
    @Test
    void anUncappedFillStaysUnderTheFloodAndPHigh() {
        EventPathWorld.time = com.wormzjl.icheme.science.fluid.SimulationTime.of(4);
        try {
            var design = com.wormzjl.icheme.science.equipment.UnitDesign.of(com.wormzjl.icheme.science.equipment.EquipmentShape.Kind.SHELL_BOILER);
            double largest = design.sizes().getLast();
            for (var shape : List.of(new com.wormzjl.icheme.science.flowsheet.sizing.SteamGeneratorSizing.Size(8.25e6).shape(),
                    com.wormzjl.icheme.science.equipment.EquipmentShape.unit(com.wormzjl.icheme.science.equipment.EquipmentShape.Kind.SHELL_BOILER, largest, design.defaultLength(largest),
                            com.wormzjl.icheme.science.equipment.EquipmentShape.Heading.NORTH, 0))) {
                var f = fill(shape, .1, 15e5);
                System.out.println("BOILER_FILL_OVERSHOOT " + f);
                assertTrue(f.filled() > 0 && f.reached() > 0 && f.opened() > 0, f.drum() + ": the drum fills, reaches its outlet and sends steam");
                assertFalse(f.seen().contains(EquipmentAlarm.DRUM_PRESSURE_HIGH), f.drum() + ": no DRUM_PRESSURE_HIGH: " + f.seen());
                assertTrue(f.highest() < f.high(), f.drum() + ": under P_high: " + f.highest());
                assertTrue(f.most() < f.capacity(), f.drum() + ": the drum never floods: " + f.most() + " of " + f.capacity());
                assertEquals(0, f.mismatched(), f.drum() + ": LEVEL_LOW stands exactly where the water is under 0.9 of its level");
                assertFalse(f.after().contains(EquipmentAlarm.LEVEL_LOW), f.drum() + ": no LEVEL_LOW once the level is reached: " + f.after());
                assertTrue(f.water() <= 1e-9 && f.energy() <= 1e-9, f.drum() + ": water and energy close: " + f.water() + ", " + f.energy());
            }
        } finally {
            EventPathWorld.time = com.wormzjl.icheme.science.fluid.SimulationTime.ONLINE;
        }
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
            double stored = table.releaseTo(waterLeft, left.energy(), SMALL.capacity(), OUTLET, table.vapourEnthalpy(table.saturationTemperature(OUTLET)));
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
    /** D17 (batch 2026-12-10-test-world-utilities): the steam port's island replays to its boiler's next cycle and not past it. */
    @Test
    void theSteamIslandReplaysToTheBoilersNextCycle() {
        var w0 = new EventPathWorld();
        double cap = capacity(w0);
        var rig = rig(LARGE, .8 * cap, Set.of(), true, TDS, 2000e-6);
        var w = rig.w;
        w.runTo(2000);
        long next = w.boilers.operation().nextCycle(rig.id);
        Long island = w.registry.owner(rig.valve);
        assertNotNull(island, "the steam line's island");
        var graph = w.coordinator.observe(island).graph();
        assertEquals(next, w.boilers.replayThrough(island, graph, next - 1), "to the next cycle");
        assertEquals(com.wormzjl.icheme.science.plant.port.PortAccounts.cycleAfter(next + 1), w.boilers.replayThrough(island, graph, next + 1), "from past it, to the cycle after");
    }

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

    /**
     * A steady boiler's lines rest (batch 2026-12-23-boiler-rest): with a load that does not move, its feedwater, steam, blowdown
     * and fuel lines stand at rest in nine cycles of ten once the drum has settled, each of them flowing, with the drum at its
     * level, its salts at their target and the fuel account at its buffer.
     */
    @Test
    void aSteadyBoilersLinesRest() {
        var w0 = new EventPathWorld();
        double cap = capacity(w0);
        var h = heated(LARGE, .8 * cap, Set.of(), FluidDeviceSpec.Heater.FUEL, true);
        var rig = h.rig();
        var w = rig.w;
        // The drum starts at the hardness it settles at, f (1 + r) / (r + κ) with r the blowdown over the steam: the drum turns its
        // salts over in some 3000 cycles, and a blowdown whose hardness still drifts wakes its line each time it moved a thousandth.
        double r0 = FEED_SALTS / (TDS - FEED_SALTS);
        prefill(w, rig.id, LARGE, OUTLET, TDS, FEED_HARDNESS * (1 + r0) / (r0 + BoilerLaws.KAPPA));
        w.runTo(6000 + 100L * BoilerOperation.CYCLE_TICKS);
        var nozzles = List.of(BoilerCut.Nozzle.FEEDWATER, BoilerCut.Nozzle.STEAM, BoilerCut.Nozzle.BLOWDOWN, BoilerCut.Nozzle.FUEL);
        int[] awake = new int[nozzles.size()];
        long last = w.boilers.operation().nextCycle(rig.id);
        int cycles = 0;
        while (cycles < 200) {
            w.tick();
            long cycle = w.boilers.operation().nextCycle(rig.id);
            if (cycle == last) continue;
            last = cycle;
            cycles++;
            for (int k = 0; k < awake.length; k++) {
                Long island = w.registry.portOwner(BoilerCut.identity(rig.id, nozzles.get(k), true));
                assertNotNull(island, nozzles.get(k) + " has its line");
                if (!w.coordinator.certified(island)) awake[k]++;
            }
        }
        var r = rig.reading();
        double buffer = h.heaters().buffer(rig.id, FluidDeviceSpec.Heater.FUEL, RATING);
        System.out.println("BOILER_REST awake of " + cycles + " cycles " + nozzles + "=" + java.util.Arrays.toString(awake) + " fuel=" + account(rig, BoilerCut.Nozzle.FUEL) / buffer + " " + line(rig));
        for (int k = 0; k < awake.length; k++) assertTrue(awake[k] <= .1 * cycles, nozzles.get(k) + " rests: awake in " + awake[k] + " of " + cycles + " cycles");
        assertTrue(r.feed() > 0 && r.steam() > 0 && r.blowdown() > 0 && w.boilers.operation().inletPlan(rig.id, BoilerCut.Nozzle.FUEL) > 0, "every line flows");
        assertEquals(r.levelVolume(), r.liquidVolume(), 2e-3 * r.levelVolume(), "the level");
        assertEquals(TDS, r.tds() - r.hardness(), 3e-3 * TDS, "the salts");
        assertEquals(1, account(rig, BoilerCut.Nozzle.FUEL) / buffer, 2 * BoilerLaws.FUEL_BAND, "the fuel's buffer");
        sound(rig, "a boiler at rest");
    }

    // ---------------- WP4: the shell boiler's heaters ----------------

    /** One coal item's heat, J: 833 kg/m³ over 9 items a cubic metre, at 25 MJ/kg (the bundled coal record). */
    static final double COAL_ITEM = 833.0 / 9 * 25e6;

    /** The rig's boiler on heater {@code heater}, its heat from the world's heaters ({@link BoilerHeaters}). */
    static FluidDeviceSpec.Boiler boiler(FluidDeviceSpec.Heater heater) {
        return new FluidDeviceSpec.Boiler(20, RATING, heater, SET, TDS, true);
    }

    /** A heated rig: the rig, its heaters, its stores (an electric heater's; else null) and the coal items its slot gave. */
    record Heated(Rig rig, BoilerHeaters heaters, ElectricStores stores, int[] items) {}

    /**
     * The rig on {@code heater} with the world's heaters installed: a solid one's slot gives coal items while {@code supplied},
     * an electric one's store is refilled each tick while {@code supplied}; a fuel one burns what its FUEL line brings.
     */
    static Heated heated(VesselGeometry geometry, double steam, Set<BoilerCut.Nozzle> unpiped, FluidDeviceSpec.Heater heater, boolean supplied) {
        var rig = rig(geometry, steam, unpiped, true, TDS, 2000e-6, boiler(heater));
        var w = rig.w;
        ElectricStores stores = null;
        if (heater == FluidDeviceSpec.Heater.ELECTRIC) {
            stores = new ElectricStores(w.ledger, w.registry::owner, w.coordinator, () -> ElectricStores.Settings.DEFAULT);
            w.electric = stores;
            var s = stores;
            if (supplied) w.beforeSolves = () -> s.receive(rig.id, Integer.MAX_VALUE, false);
        }
        var heaters = new BoilerHeaters(w.boilers, w.ledger, stores, w.model, FluidWorldAuthority.heatingValues(EventPathWorld.CATALOG, w.model));
        int[] items = new int[1];
        heaters.items(unit -> {
            if (!supplied) return 0;
            items[0]++;
            return COAL_ITEM;
        });
        w.boilers.operation().heat(heaters);
        return new Heated(rig, heaters, stores, items);
    }

    /**
     * Plan section 3.6's table on the game's model: 5 t/h of 10 bar steam from 105 °C feed with 3.8 % blowdown absorbs 3.26 MW
     * (steam tables; the model's datum gives h_g − h_f(105 °C) 0.4 % above them, BUILD_REVIEW WP3 (a)); the solid heater draws it
     * over 0.75, the fuel heater over 0.85, the electric over 0.99; a coal item lasts its 2.31 GJ.
     */
    @Test
    void theHeatersInputsFollowThePlansTable() {
        var w = new EventPathWorld();
        var t = table(w);
        double steam = 5000.0 / 3600, blow = .038 * steam, saturated = t.saturationTemperature(OUTLET), feed = t.liquidEnthalpy(BoilerLaws.FEED_TEMPERATURE);
        double absorbed = steam * (t.vapourEnthalpy(saturated) - feed) + blow * (t.liquidEnthalpy(saturated) - feed);
        double solid = FluidDeviceSpec.Heater.SOLID.drawn(absorbed), fuel = FluidDeviceSpec.Heater.FUEL.drawn(absorbed), electric = FluidDeviceSpec.Heater.ELECTRIC.drawn(absorbed);
        System.out.println("BOILER_TABLE absorbed=" + absorbed + " solid=" + solid + " items/h=" + solid * 3600 / COAL_ITEM + " fuel=" + fuel + " kg/s at 50 MJ/kg=" + fuel / 5e7 + " electric=" + electric);
        assertEquals(3.26e6, absorbed, .01 * 3.26e6, "the water absorbs 3.26 MW");
        assertEquals(4.35e6, solid, .015 * 4.35e6, "the solid heater draws 4.35 MW");
        assertEquals(3.84e6, fuel, .015 * 3.84e6, "the fuel heater draws 3.84 MW");
        assertEquals(3.30e6, electric, .015 * 3.30e6, "the electric heater draws 3.30 MW");
        assertEquals(6.8, solid * 3600 / COAL_ITEM, .15, "about 6.8 coal items per process hour");
        assertEquals(.077, fuel / 5e7, .002, "0.077 kg/s of a 50 MJ/kg fuel");
    }

    /**
     * Each heater holds the drum against a header taking 80 % of S_cap: over 100 cycles after the start the drum stays between
     * the outlet and P_high, the valve takes its load, and no NO_FUEL or NO_POWER shows (a lighting boiler shows
     * none: the still's rule). The fuel heater's burnt fuel leaves the world booked as destroyed: the methane the FUEL line
     * brought is the methane destroyed plus what the account still holds, and the heat it gave is 0.85 of its heating value.
     */
    @Test
    void eachHeaterHoldsTheDrumAgainstAHeader() {
        var w0 = new EventPathWorld();
        double cap = capacity(w0), C = w0.model.time().seconds(BoilerOperation.CYCLE_TICKS);
        for (var heater : List.of(FluidDeviceSpec.Heater.SOLID, FluidDeviceSpec.Heater.FUEL, FluidDeviceSpec.Heater.ELECTRIC)) {
            var h = heated(LARGE, .8 * cap, Set.of(), heater, true);
            var rig = h.rig();
            var w = rig.w;
            int im = w.model.components().indexOf("Methane");
            Set<EquipmentAlarm> seen = EnumSet.noneOf(EquipmentAlarm.class);
            var bookings = new Bookings(w.model.components().size() + 1 + w.model.tagModel().tagCount());
            double destroyed0 = w.ledger.snapshot().destroyed().moles()[im];
            double low = Double.POSITIVE_INFINITY, high = 0, firing = 0;
            int cycles = 0;
            long last = -1;
            while (w.ledger.onlineTick() < 6000 + 100L * BoilerOperation.CYCLE_TICKS) {
                w.tick();
                bookings.read(rig);
                seen.addAll(w.boilers.operation().alarms(rig.id));
                long cycle = w.boilers.operation().nextCycle(rig.id);
                if (w.ledger.onlineTick() < 6000 || cycle == last) continue;
                last = cycle;
                var r = rig.reading();
                low = Math.min(low, r.pressure());
                high = Math.max(high, r.pressure());
                firing += r.firing();
                cycles++;
            }
            System.out.println("BOILER_HEATER " + heater + " low=" + low + " high=" + high + " firing=" + firing / cycles + " items=" + h.items()[0] + " alarms=" + seen + " " + line(rig));
            assertTrue(low >= OUTLET * (1 - 1e-6) && high < BOILER.high(), heater + ": the drum between the outlet and P_high: " + low + ", " + high);
            assertEquals(.8 * cap, flow(rig), .03 * cap, heater + ": the header takes its load");
            assertTrue(firing / cycles > 0, heater + ": it fires");
            assertFalse(seen.contains(EquipmentAlarm.NO_FUEL) || seen.contains(EquipmentAlarm.NO_POWER), heater + ": no NO_FUEL or NO_POWER: " + seen);
            switch (heater) {
                case SOLID -> assertTrue(h.items()[0] > 0, "the grate took coal items");
                case FUEL -> {
                    double brought = bookings.in[im], gone = w.ledger.snapshot().destroyed().moles()[im] - destroyed0;
                    double held = w.ledger.boiler(rig.id).held(BoilerCut.Nozzle.FUEL).account().moles()[im];
                    System.out.println("BOILER_FUEL brought=" + brought + " destroyed=" + gone + " held=" + held + " heat=" + h.heaters().fuel.heat(rig.id));
                    assertTrue(brought > 0, "the FUEL line brought methane");
                    assertEquals(brought, gone + held, 1e-9 * brought + 1e-12, "the methane brought is destroyed or still held");
                    assertEquals(5.0e7, h.heaters().fuel.heat(rig.id), .03 * 5e7, "methane's lower heating value, about 50 MJ/kg");
                }
                case ELECTRIC -> assertTrue(h.stores().powered(rig.id), "the elements' store has power");
                default -> {}
            }
            sound(rig, heater + " heater");
        }
    }

    /**
     * A fuel burner's buffer (batch 2026-12-09-boiler-revision, D9; the owner: one minute of rated firing, as the furnace's):
     * its FUEL account holds 60 s of rated firing in heating value, 60 x 2 MW / 0.85 / 50 MJ/kg = 2.8 kg of methane. At 80 %
     * of S_cap the account settles at its buffer and the reading shows it full, with no LOW_FUEL. With its line cut, LOW_FUEL
     * shows at the next burn (nothing arrives, the buffer below full), and NO_FUEL once the buffer has burnt, about
     * 60 / 0.8 = 75 s later.
     */
    @Test
    void aFuelBurnersAccountHoldsAMinuteOfRatedFiringAndWarnsWhenItsLineStops() {
        var w0 = new EventPathWorld();
        double cap = capacity(w0);
        var h = heated(LARGE, .8 * cap, Set.of(), FluidDeviceSpec.Heater.FUEL, true);
        var rig = h.rig();
        var w = rig.w;
        double buffer = h.heaters().buffer(rig.id, FluidDeviceSpec.Heater.FUEL, RATING);
        assertEquals(60 * RATING / .85 / 5e7, buffer, .03 * buffer, "a minute of rated firing: about 2.8 kg of methane");
        Set<EquipmentAlarm> steady = EnumSet.noneOf(EquipmentAlarm.class);
        long settled = 6000 + 30L * BoilerOperation.CYCLE_TICKS;
        while (w.ledger.onlineTick() < settled + 20L * BoilerOperation.CYCLE_TICKS) {
            w.tick();
            if (w.ledger.onlineTick() >= settled) steady.addAll(w.boilers.operation().alarms(rig.id));
        }
        var r = rig.reading();
        double held = account(rig, BoilerCut.Nozzle.FUEL);
        System.out.println("BOILER_BUFFER buffer=" + buffer + " held=" + held + " reading=" + r.fuelBuffer() + " alarms=" + steady + " " + line(rig));
        assertEquals(buffer, held, .1 * buffer, "the account holds its buffer");
        assertEquals(1, r.fuelBuffer(), .1, "the reading shows the buffer full");
        assertFalse(steady.contains(EquipmentAlarm.LOW_FUEL) || steady.contains(EquipmentAlarm.NO_FUEL), "no LOW_FUEL while the line brings fuel: " + steady);
        // Cut the fuel line: the pipe at the FUEL nozzle goes.
        long pipe = 0;
        for (var e : w.registry.registrations().entrySet()) {
            var p = e.getValue().device().position();
            if (p.x() == 1 && p.y() == Y && p.z() == 0) pipe = e.getKey();
        }
        assertNotEquals(0, pipe, "the fuel pipe");
        w.registry.submit(List.of(new WorldTopologyLedger.Edit(pipe, null)), w.ledger.nextIdentity(), null);
        long cut = w.ledger.onlineTick(), low = -1, none = -1;
        while (w.ledger.onlineTick() < cut + 200L * BoilerOperation.CYCLE_TICKS && none < 0) {
            w.tick();
            var a = w.boilers.operation().alarms(rig.id);
            if (low < 0 && a.contains(EquipmentAlarm.LOW_FUEL)) low = w.ledger.onlineTick();
            if (a.contains(EquipmentAlarm.NO_FUEL)) none = w.ledger.onlineTick();
        }
        double lowAfter = low < 0 ? Double.NaN : w.model.time().seconds(low - cut), noneAfter = none < 0 ? Double.NaN : w.model.time().seconds(none - cut);
        System.out.println("BOILER_LOW_FUEL low after " + lowAfter + " s, no fuel after " + noneAfter + " s " + line(rig));
        assertTrue(low >= 0, "LOW_FUEL shows once the line stops");
        assertTrue(none > low, "NO_FUEL follows LOW_FUEL");
        // The cut lands within a cycle, and the first cycle after it still counts what arrived before it.
        assertTrue(lowAfter <= 3 * w.model.time().seconds(BoilerOperation.CYCLE_TICKS), "LOW_FUEL within three cycles: " + lowAfter);
        assertEquals(75, noneAfter - lowAfter, 35, "the buffer lasts about a minute and a quarter at 80 % firing");
    }

    /** Switches the rig's burners on or off (batch 2026-12-09-boiler-revision): a registration revision, as the form's edit. */
    static void switchTo(Rig rig, boolean on) {
        var r = rig.w.registry.registrations().get(rig.id);
        rig.w.registry.submit(List.of(new WorldTopologyLedger.Edit(rig.id, new WorldTopologyLedger.Registration(r.device(),
                r.spec().withBoiler(r.spec().boiler().withOn(on)), r.revision() + 1))), rig.w.ledger.nextIdentity(), null);
    }

    /**
     * The on/off switch (batch 2026-12-09-boiler-revision, the owner: "remove that limit %", "add a on/off switch"). A drum
     * holding its set against a header taking half of S_cap is switched off: from the switch's cycle on it fires nothing; its
     * stored heat still raises steam while the drum stands over the outlet (10.2 to 10 bar), and the steam stops
     * once the drum falls to it. Switched on against a header asking 1.2 S_cap, it fires up to its rating, never above.
     */
    @Test
    void offStopsTheFiringAndTheSteamAtTheOutletAndOnFiresUpToTheRating() {
        var w0 = new EventPathWorld();
        double cap = capacity(w0);
        var rig = rig(LARGE, .5 * cap, Set.of(), true, TDS, 2000e-6);
        var w = rig.w;
        w.runTo(6000);
        assertTrue(rig.reading().firing() > 0, "it fires before the switch");
        switchTo(rig, false);
        long last = w.boilers.operation().nextCycle(rig.id);
        List<double[]> off = new ArrayList<>();
        while (off.size() < 40) {
            w.tick();
            long cycle = w.boilers.operation().nextCycle(rig.id);
            if (cycle == last) continue;
            last = cycle;
            var r = rig.reading();
            off.add(new double[]{r.firing(), r.steam(), r.pressure()});
        }
        double fired = 0, raised = 0;
        for (var c : off.subList(2, off.size())) fired = Math.max(fired, c[0]);
        for (var c : off.subList(1, 6)) raised += c[1];
        var end = off.getLast();
        System.out.println("BOILER_SWITCH off: fired after=" + fired + " steam first cycles=" + raised + " end steam=" + end[1] + " P=" + end[2] + " " + line(rig));
        assertTrue(off.getFirst()[0] == 0 || off.get(1)[0] == 0, "the switch takes at its cycle");
        assertEquals(0, fired, "off: no firing");
        assertTrue(raised > 0, "the stored heat raises steam while the drum stands over the outlet");
        assertEquals(0, end[1], 1e-3 * cap, "the steam stops");
        assertTrue(end[2] <= OUTLET * (1 + 1e-3), "the drum at or under the outlet: " + end[2]);
        assertFalse(rig.reading().alarms().contains(EquipmentAlarm.NO_FUEL), "off asks no fuel");

        switchTo(rig, true);
        take(rig, 1.2 * cap);
        double most = 0;
        int cycles = 0;
        while (cycles < 30) {
            w.tick();
            long cycle = w.boilers.operation().nextCycle(rig.id);
            if (cycle == last) continue;
            last = cycle;
            most = Math.max(most, rig.reading().firing());
            cycles++;
        }
        System.out.println("BOILER_SWITCH on: most firing=" + most + " " + line(rig));
        assertEquals(RATING, most, 1e-9 * RATING, "on: up to the rating, never above");
    }

    /**
     * NO_FUEL and NO_POWER (the still's rule: only where a cycle asked fuel or power and got none): a fuel heater whose FUEL
     * nozzle is unpiped, a solid heater whose slot is empty, an electric heater whose store is never charged. Each fires
     * nothing; the drum falls to its floor; nothing holds.
     */
    @Test
    void aHeaterWithNoFuelOrPowerRaisesItsAlarm() {
        var w0 = new EventPathWorld();
        double cap = capacity(w0);
        for (var heater : List.of(FluidDeviceSpec.Heater.FUEL, FluidDeviceSpec.Heater.SOLID, FluidDeviceSpec.Heater.ELECTRIC)) {
            var h = heated(LARGE, .5 * cap, heater == FluidDeviceSpec.Heater.FUEL ? EnumSet.of(BoilerCut.Nozzle.FUEL) : Set.of(), heater, false);
            var rig = h.rig();
            rig.w.runTo(4000);
            var a = rig.w.boilers.operation().alarms(rig.id);
            var expected = heater == FluidDeviceSpec.Heater.ELECTRIC ? EquipmentAlarm.NO_POWER : EquipmentAlarm.NO_FUEL;
            System.out.println("BOILER_LACK " + heater + " alarms=" + a + " " + line(rig));
            assertTrue(a.contains(expected), heater + ": " + expected + ": " + a);
            assertEquals(0, rig.reading().firing(), heater + ": nothing fired");
            sound(rig, heater + " with nothing to fire");
        }
    }

    /**
     * ASH_FULL (batch 2026-12-09-boiler-revision D7): a solid boiler whose slots hold fuel but whose ash pit refuses the next
     * take ({@code StillFuelInventory.blocked}) fires nothing and raises ASH_FULL, not NO_FUEL; once the pit takes ash again
     * the grate takes its items and the alarm clears.
     */
    @Test
    void aFullAshPitRaisesAshFullNotNoFuel() {
        var w0 = new EventPathWorld();
        double cap = capacity(w0);
        var h = heated(LARGE, .5 * cap, Set.of(), FluidDeviceSpec.Heater.SOLID, false);
        var rig = h.rig();
        boolean[] full = {true};
        int[] items = {0};
        h.heaters().items(unit -> {
            if (full[0]) return 0;
            items[0]++;
            return COAL_ITEM;
        }, unit -> full[0]);
        rig.w.runTo(4000);
        var a = rig.w.boilers.operation().alarms(rig.id);
        System.out.println("BOILER_ASH_FULL alarms=" + a + " " + line(rig));
        assertTrue(a.contains(EquipmentAlarm.ASH_FULL), "the pit is full: " + a);
        assertFalse(a.contains(EquipmentAlarm.NO_FUEL), "fuel is in the slots: no NO_FUEL: " + a);
        assertEquals(0, rig.reading().firing(), "nothing fired");
        full[0] = false;
        rig.w.runTo(8000);
        var b = rig.w.boilers.operation().alarms(rig.id);
        assertFalse(b.contains(EquipmentAlarm.ASH_FULL) || b.contains(EquipmentAlarm.NO_FUEL), "the pit emptied: the grate fires: " + b);
        assertTrue(items[0] > 0, "the grate took coal items");
        sound(rig, "a full ash pit");
    }

    /**
     * Fuel that arrives and gives no heat (review F13): a fuel boiler's FUEL line brings nitrogen. Its burner raises the fired
     * heater's NOT_COMBUSTIBLE, not NO_FUEL; nothing fires; the nitrogen leaves the world booked as destroyed (what the line
     * brought is what was destroyed plus what the account holds); nothing holds.
     */
    @Test
    void aFuelThatGivesNoHeatRaisesNotCombustible() {
        var w0 = new EventPathWorld();
        double cap = capacity(w0);
        var h = heated(LARGE, .5 * cap, EnumSet.of(BoilerCut.Nozzle.FUEL), FluidDeviceSpec.Heater.FUEL, true);
        var rig = h.rig();
        var w = rig.w;
        int in2 = w.model.components().indexOf("Nitrogen");
        double[] nitrogen = new double[w.model.components().size()];
        nitrogen[in2] = 1;
        w.place(1, Y, 0, Kind.PIPE, PhysicalFluidTopology.Direction.NORTH, .05);
        w.place(2, Y, 0, Kind.GENERATOR, PhysicalFluidTopology.Direction.NORTH, new FluidDeviceSpec(1, 298.15, 3e5, nitrogen), .05);
        var bookings = new Bookings(w.model.components().size() + 1 + w.model.tagModel().tagCount());
        double destroyed0 = w.ledger.snapshot().destroyed().moles()[in2];
        Set<EquipmentAlarm> seen = EnumSet.noneOf(EquipmentAlarm.class);
        while (w.ledger.onlineTick() < 4000) {
            w.tick();
            bookings.read(rig);
            seen.addAll(w.boilers.operation().alarms(rig.id));
        }
        var a = w.boilers.operation().alarms(rig.id);
        double brought = bookings.in[in2], gone = w.ledger.snapshot().destroyed().moles()[in2] - destroyed0;
        double held = w.ledger.boiler(rig.id).held(BoilerCut.Nozzle.FUEL).account().moles()[in2];
        System.out.println("BOILER_INERT alarms=" + a + " seen=" + seen + " brought=" + brought + " destroyed=" + gone + " held=" + held + " " + line(rig));
        assertTrue(a.contains(EquipmentAlarm.NOT_COMBUSTIBLE), "NOT_COMBUSTIBLE: " + a);
        assertFalse(seen.contains(EquipmentAlarm.NO_FUEL), "never NO_FUEL while nitrogen arrives: " + seen);
        assertEquals(0, rig.reading().firing(), "nothing fired");
        assertTrue(brought > 0 && gone > 0, "the line brought nitrogen and the burner let it go");
        assertEquals(brought, gone + held, 1e-9 * brought, "the nitrogen brought is destroyed or still held");
        sound(rig, "a burner on nitrogen");
    }

    /**
     * BOIL_DRY cuts the firing for a real heater: a fuel-fired drum with its FEEDWATER unpiped boils down; once BOIL_DRY shows,
     * the firing is 0, the fuel plan is 0 and the FUEL account takes no more.
     */
    @Test
    void boilDryCutsTheFuelFiring() {
        var w0 = new EventPathWorld();
        double cap = capacity(w0);
        var h = heated(SMALL, .9 * cap, EnumSet.of(BoilerCut.Nozzle.FEEDWATER), FluidDeviceSpec.Heater.FUEL, true);
        var rig = h.rig();
        var w = rig.w;
        long dry = -1;
        double fired = 0;
        while (w.ledger.onlineTick() < 20000 && dry < 0) {
            w.tick();
            var r = rig.reading();
            if (r != null) fired = Math.max(fired, r.firing());
            if (w.boilers.operation().alarms(rig.id).contains(EquipmentAlarm.BOIL_DRY)) dry = w.ledger.onlineTick();
        }
        w.runTo(w.ledger.onlineTick() + 3L * BoilerOperation.CYCLE_TICKS);
        double account = account(rig, BoilerCut.Nozzle.FUEL);
        w.runTo(w.ledger.onlineTick() + 3L * BoilerOperation.CYCLE_TICKS);
        System.out.println("BOILER_DRY_FUEL dry=" + dry + " fired=" + fired + " account=" + account + " then=" + account(rig, BoilerCut.Nozzle.FUEL) + " " + line(rig));
        assertTrue(dry > 0 && fired > 0, "the drum fired, then boiled dry: " + dry);
        assertEquals(0, rig.reading().firing(), "BOIL_DRY cuts the firing");
        assertEquals(0, w.boilers.operation().inletPlan(rig.id, BoilerCut.Nozzle.FUEL), "and the fuel plan");
        assertEquals(account, account(rig, BoilerCut.Nozzle.FUEL), 1e-9, "the FUEL account takes no more");
        sound(rig, "a fuel-fired drum boiled dry");
    }

    /**
     * The last fuel's heat is state, rebuilt after a load from the saved FUEL account (no saved field): a propane-fired drum
     * saved half a cycle before its next (the topology through the codec; the account empty since the last burn, so the
     * account's saved log gives the fuel) and loaded plans on propane's heat, not methane's;
     * a firing asks the same fuel in both, and its first cycle after the load gives the heat, the firing, the steam and the next
     * fuel plan of the run that was not loaded. The save takes the islands before the facts, as {@code FluidWorldAuthority.capture}.
     */
    @Test
    void aLoadRebuildsTheLastFuelsHeatFromItsAccount() {
        var w0 = new EventPathWorld();
        double cap = capacity(w0);
        var h = heated(LARGE, .8 * cap, EnumSet.of(BoilerCut.Nozzle.FUEL), FluidDeviceSpec.Heater.FUEL, true);
        var rig = h.rig();
        var w = rig.w;
        double[] propane = new double[w.model.components().size()];
        propane[w.model.components().indexOf("Propane")] = 1;
        w.place(1, Y, 0, Kind.PIPE, PhysicalFluidTopology.Direction.NORTH, .05);
        w.place(2, Y, 0, Kind.GENERATOR, PhysicalFluidTopology.Direction.NORTH, new FluidDeviceSpec(1, 298.15, 3e5, propane), .05);
        double[] gave = new double[1];
        w.boilers.operation().heat(counted(h.heaters(), gave));
        w.runTo(6000);
        long next = w.boilers.operation().nextCycle(rig.id);
        w.runTo(next - BoilerOperation.CYCLE_TICKS / 2);
        double known = h.heaters().fuel.heat(rig.id);
        double held = account(rig, BoilerCut.Nozzle.FUEL);
        System.out.println("BOILER_FUEL_LOAD heat=" + known + " held=" + held + " " + line(rig));
        assertTrue(Math.abs(known - 5e7) > .05 * 5e7, "propane's heat, not methane's 50 MJ/kg: " + known);
        // Saved as FluidWorldAuthority.capture saves: the islands first (a certified island's replay books its takes on the
        // unit's accounts through the save tick), then the facts that carry those bookings.
        var islands = w.entries();
        var saved = FluidCheckpointCodec.decodeTopology(FluidCheckpointCodec.encodeTopology(w.ledger.snapshot()), w.ledger.onlineTick(), k -> w.model);
        var again = new EventPathWorld(1, saved, islands);
        again.boilers();
        var loaded = new BoilerHeaters(again.boilers, again.ledger, null, again.model, FluidWorldAuthority.heatingValues(EventPathWorld.CATALOG, again.model));
        double[] gaveAgain = new double[1];
        again.boilers.operation().heat(counted(loaded, gaveAgain));
        assertEquals(known, loaded.fuel.heat(rig.id), 1e-12 * known, "the loaded burner's heat is the saved account's");
        double plan = .8 * RATING;
        assertEquals(h.heaters().fuel(rig.id, FluidDeviceSpec.Heater.FUEL, plan), loaded.fuel(rig.id, FluidDeviceSpec.Heater.FUEL, plan), 1e-12,
                "a firing asks the same propane before the first cycle after the load");
        gave[0] = 0;
        // Each world through its cycle at {@code next} (a cycle waits for its islands to book through it).
        for (var world : List.of(w, again))
            while (!world.boilers.operation().cycledThrough(rig.id, next) && world.ledger.onlineTick() < next + 20L * BoilerOperation.CYCLE_TICKS) world.tick();
        assertTrue(w.boilers.operation().cycledThrough(rig.id, next) && again.boilers.operation().cycledThrough(rig.id, next), "both worlds ran the cycle");
        var a = rig.reading();
        var b = again.boilers.operation().reading(rig.id);
        System.out.println("BOILER_FUEL_LOAD first cycle gave=" + gave[0] + " loaded=" + gaveAgain[0] + " firing=" + a.firing() + " loaded=" + b.firing()
                + " plan=" + w.boilers.operation().inletPlan(rig.id, BoilerCut.Nozzle.FUEL) + " loaded=" + again.boilers.operation().inletPlan(rig.id, BoilerCut.Nozzle.FUEL)
                + " steam=" + a.steam() + " loaded=" + b.steam() + " feed=" + a.feed() + " loaded=" + b.feed()
                + " fuelAccount=" + account(rig, BoilerCut.Nozzle.FUEL) + " loaded=" + again.ledger.boiler(rig.id).held(BoilerCut.Nozzle.FUEL).account().moles()[w.model.components().indexOf("Propane")]
                + " heat=" + h.heaters().fuel.heat(rig.id) + " loaded=" + loaded.fuel.heat(rig.id) + " buffer=" + h.heaters().buffer(rig.id, FluidDeviceSpec.Heater.FUEL, RATING) + " loaded=" + loaded.buffer(rig.id, FluidDeviceSpec.Heater.FUEL, RATING)
                + " propaneMol=" + w.ledger.boiler(rig.id).held(BoilerCut.Nozzle.FUEL).account().moles()[w.model.components().indexOf("Propane")]);
        assertTrue(gave[0] > 0, "the first cycle burns fuel");
        assertEquals(gave[0], gaveAgain[0], 1e-9 * gave[0], "the first cycle's heat");
        assertEquals(a.firing(), b.firing(), 1e-9 * a.firing(), "the firing");
        assertEquals(a.steam(), b.steam(), 1e-9 * a.steam(), "the steam");
        double fuelPlan = w.boilers.operation().inletPlan(rig.id, BoilerCut.Nozzle.FUEL);
        // The plan reads the account after the burn (D9: its buffer over a minute); both worlds' fuel lines end their slices at
        // the cycle tick, so the accounts and the plans agree.
        assertEquals(fuelPlan, again.boilers.operation().inletPlan(rig.id, BoilerCut.Nozzle.FUEL), 1e-9 * fuelPlan, "the next fuel plan");
        sound(rig, "the run");
        assertTrue(again.held.isEmpty(), "the loaded run holds nothing: " + again.held);
    }

    /**
     * The burner burns what its firing asks (review F6): a fuel drum at full fire (its header taking S_cap) whose header then
     * takes 10 %. Each cycle's burn gives at most the heat its firing asked; fuel the island brought beyond it stays on the
     * account, and the fuel plan asks the firing's fuel plus what the account lacks of its buffer, over a minute (D9; with the
     * port islands ending at the cycle ticks the line brings the plan exactly, so the account never stands over its buffer
     * after the step and no plan falls below the firing's fuel). Over the 30 cycles after the step the
     * methane closes (what the account held, plus what the line brought, is what burnt plus what it holds) and the heat given
     * is 0.85 times methane's heating value times the mass burnt.
     */
    @Test
    void theBurnerBurnsOnlyWhatItsFiringAsks() {
        var w0 = new EventPathWorld();
        double cap = capacity(w0), C = w0.model.time().seconds(BoilerOperation.CYCLE_TICKS);
        var h = heated(LARGE, cap, Set.of(), FluidDeviceSpec.Heater.FUEL, true);
        var rig = h.rig();
        var w = rig.w;
        int im = w.model.components().indexOf("Methane");
        double mw = w.model.molecularWeights()[im];
        List<double[]> gives = new ArrayList<>();
        w.boilers.operation().heat(new BoilerOperation.Heat() {
            @Override public double give(long unit, FluidDeviceSpec.Heater heater, double wanted, long tick) {
                // The plan the last cycle made (replanned only after this give) against the fuel this firing asks.
                double before = account(rig, BoilerCut.Nozzle.FUEL), plan = w.boilers.operation().inletPlan(unit, BoilerCut.Nozzle.FUEL);
                double asks = h.heaters().fuel(unit, heater, wanted / C);
                double g = h.heaters().give(unit, heater, wanted, tick);
                gives.add(new double[]{tick, wanted, g, before, account(rig, BoilerCut.Nozzle.FUEL), plan, asks});
                return g;
            }
            @Override public double fuel(long unit, FluidDeviceSpec.Heater heater, double firing) {return h.heaters().fuel(unit, heater, firing);}
            @Override public EquipmentAlarm lacked(long unit, FluidDeviceSpec.Heater heater) {return h.heaters().lacked(unit, heater);}
            @Override public double buffer(long unit, FluidDeviceSpec.Heater heater, double rating) {return h.heaters().buffer(unit, heater, rating);}
        });
        w.runTo(6000);
        var full = rig.reading();
        var bookings = new Bookings(w.model.components().size() + 1 + w.model.tagModel().tagCount());
        bookings.read(rig);
        java.util.Arrays.fill(bookings.in, 0);
        java.util.Arrays.fill(bookings.out, 0);
        double held0 = w.ledger.boiler(rig.id).held(BoilerCut.Nozzle.FUEL).account().moles()[im], destroyed0 = w.ledger.snapshot().destroyed().moles()[im];
        take(rig, .1 * cap);
        int first = gives.size();
        double leftover = 0, worst = 0, buffer0 = h.heaters().buffer(rig.id, FluidDeviceSpec.Heater.FUEL, RATING);
        boolean covered = true;
        while (w.ledger.onlineTick() < 6000 + 30L * BoilerOperation.CYCLE_TICKS) {
            w.tick();
            bookings.read(rig);
        }
        double gave = 0;
        for (var g : gives.subList(first, gives.size())) {
            gave += g[2];
            worst = Math.max(worst, (g[2] - g[1]) / g[1]);
            leftover = Math.max(leftover, g[4]);
            if (g[4] < buffer0 && g[5] < g[6] * (1 - 1e-9)) covered = false;
        }
        // D9: the plan returns the account to its buffer over a minute.
        double buffer = h.heaters().buffer(rig.id, FluidDeviceSpec.Heater.FUEL, RATING), last = account(rig, BoilerCut.Nozzle.FUEL);
        double brought = bookings.in[im], burnt = w.ledger.snapshot().destroyed().moles()[im] - destroyed0;
        double held = w.ledger.boiler(rig.id).held(BoilerCut.Nozzle.FUEL).account().moles()[im];
        double heat = h.heaters().fuel.heat(rig.id);
        var g0 = gives.get(first);
        System.out.println("BOILER_BURN full firing=" + full.firing() + " first after the step: wanted=" + g0[1] + " gave=" + g0[2] + " account " + g0[3] + " -> " + g0[4]
                + " kg; gives=" + (gives.size() - first) + " worst=" + worst + " leftover=" + leftover + " covered=" + covered
                + " buffer=" + buffer + " last=" + last + " held0=" + held0 + " brought=" + brought + " burnt=" + burnt + " held=" + held + " gave=" + gave + " " + line(rig));
        assertTrue(full.firing() > .9 * RATING, "full fire before the step: " + full.firing());
        assertTrue(worst <= 1e-12, "no burn gives more heat than its firing asked: " + worst);
        assertTrue(leftover > BoilerCut.TRACE_KG, "fuel stays on the account after a burn: " + leftover);
        assertTrue(covered, "the fuel plan asks at least the firing's fuel while the account stands under its buffer");
        assertEquals(buffer, last, .05 * buffer, "the fuel plan returns the account to its buffer");
        assertEquals(held0 + brought, burnt + held, 1e-9 * (held0 + brought), "the methane closes");
        assertEquals(.85 * heat * burnt * mw, gave, 1e-9 * gave, "the heat given is 0.85 of the heating value of the mass burnt");
        sound(rig, "a burner after a step down");
    }

    /**
     * The plan's lower branch (D9, the main thread's ask): an account over its buffer is drawn down. A fuel drum at 30 % fire whose
     * rating is then halved: its buffer halves (60 s of the new rating) while the account still holds the old one, so the plan
     * asks less than the firing's fuel, by (account - buffer) / 60 s, until the account comes down to its new buffer.
     */
    @Test
    void anAccountOverItsBufferIsDrawnDownByAPlanUnderTheFiringsFuel() {
        var w0 = new EventPathWorld();
        double cap = capacity(w0), C = w0.model.time().seconds(BoilerOperation.CYCLE_TICKS);
        var h = heated(LARGE, .3 * cap, Set.of(), FluidDeviceSpec.Heater.FUEL, true);
        var rig = h.rig();
        var w = rig.w;
        List<double[]> gives = new ArrayList<>();
        w.boilers.operation().heat(new BoilerOperation.Heat() {
            @Override public double give(long unit, FluidDeviceSpec.Heater heater, double wanted, long tick) {
                double before = account(rig, BoilerCut.Nozzle.FUEL), plan = w.boilers.operation().inletPlan(unit, BoilerCut.Nozzle.FUEL);
                double asks = h.heaters().fuel(unit, heater, wanted / C);
                double g = h.heaters().give(unit, heater, wanted, tick);
                gives.add(new double[]{tick, before, account(rig, BoilerCut.Nozzle.FUEL), plan, asks});
                return g;
            }
            @Override public double fuel(long unit, FluidDeviceSpec.Heater heater, double firing) {return h.heaters().fuel(unit, heater, firing);}
            @Override public EquipmentAlarm lacked(long unit, FluidDeviceSpec.Heater heater) {return h.heaters().lacked(unit, heater);}
            @Override public double buffer(long unit, FluidDeviceSpec.Heater heater, double rating) {return h.heaters().buffer(unit, heater, rating);}
        });
        w.runTo(6000);
        double before = account(rig, BoilerCut.Nozzle.FUEL), full = h.heaters().buffer(rig.id, FluidDeviceSpec.Heater.FUEL, RATING);
        var r = w.registry.registrations().get(rig.id);
        var b = r.spec().boiler();
        w.registry.submit(List.of(new WorldTopologyLedger.Edit(rig.id, new WorldTopologyLedger.Registration(r.device(),
                r.spec().withBoiler(new FluidDeviceSpec.Boiler(b.area(), RATING / 2, b.heater(), b.set(), b.tds(), b.on())), r.revision() + 1))),
                w.ledger.nextIdentity(), null);
        double half = h.heaters().buffer(rig.id, FluidDeviceSpec.Heater.FUEL, RATING / 2);
        int first = gives.size();
        while (w.ledger.onlineTick() < 6000 + 60L * BoilerOperation.CYCLE_TICKS) w.tick();
        int under = 0;
        for (var g : gives.subList(first + 1, gives.size()))
            if (g[2] > half * 1.01 && g[3] < g[4] * (1 - 1e-9)) under++;
        double last = account(rig, BoilerCut.Nozzle.FUEL);
        System.out.println("BOILER_BUFFER_DOWN before=" + before + " full=" + full + " half=" + half + " under=" + under + " of " + (gives.size() - first)
                + " last=" + last + " " + line(rig));
        assertEquals(full, before, .05 * full, "the account at its buffer before");
        assertTrue(under > 0, "over its buffer, the plan asks less than the firing's fuel");
        assertTrue(last < before - .3 * (before - half), "the account comes down toward its new buffer: " + last);
    }

    /**
     * A fuel line through a valve that takes {@code kg} kg/s (MASS_FLOW): the FUEL nozzle's pipe, the valve, a pipe and the
     * methane supply at 3 bar, east of the drum. Returns the valve's identity.
     */
    static long fuelLine(Rig rig, double kg) {
        var w = rig.w;
        double[] methane = new double[w.model.components().size()];
        methane[w.model.components().indexOf("Methane")] = 1;
        w.place(1, Y, 0, Kind.PIPE, PhysicalFluidTopology.Direction.NORTH, .05);
        long valve = w.place(2, Y, 0, Kind.VALVE, PhysicalFluidTopology.Direction.WEST, new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW, kg, SENSOR, 1), null, .05);
        w.place(3, Y, 0, Kind.PIPE, PhysicalFluidTopology.Direction.NORTH, .05);
        w.place(4, Y, 0, Kind.GENERATOR, PhysicalFluidTopology.Direction.NORTH, new FluidDeviceSpec(1, 298.15, 3e5, methane), .05);
        return valve;
    }

    /** Valve {@code valve}'s take set to {@code kg} kg/s, as an edit of its law. */
    static void take(EventPathWorld w, long valve, double kg) {
        var r = w.registry.registrations().get(valve);
        var v = (FlowControl.ControlValve) r.device().control();
        var law = new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW, v.targetPressure(), kg, v.volumeTarget(), v.sensor(), v.revision() + 1);
        w.registry.submit(List.of(new WorldTopologyLedger.Edit(valve, new WorldTopologyLedger.Registration(r.device().withControl(law), r.spec(), r.revision() + 1))), w.ledger.nextIdentity(), null);
    }

    /** {@code heat} with each give's tick, the FUEL account after it and the FUEL plan standing at it added to {@code gives}. */
    static BoilerOperation.Heat recorded(Heated h, List<double[]> gives) {
        var rig = h.rig();
        return new BoilerOperation.Heat() {
            @Override public double give(long unit, FluidDeviceSpec.Heater heater, double wanted, long tick) {
                double plan = rig.w.boilers.operation().inletPlan(unit, BoilerCut.Nozzle.FUEL);
                double g = h.heaters().give(unit, heater, wanted, tick);
                gives.add(new double[]{tick, account(rig, BoilerCut.Nozzle.FUEL), plan});
                return g;
            }
            @Override public double fuel(long unit, FluidDeviceSpec.Heater heater, double firing) {return h.heaters().fuel(unit, heater, firing);}
            @Override public EquipmentAlarm lacked(long unit, FluidDeviceSpec.Heater heater) {return h.heaters().lacked(unit, heater);}
            @Override public double buffer(long unit, FluidDeviceSpec.Heater heater, double rating) {return h.heaters().buffer(unit, heater, rating);}
        };
    }

    /**
     * The buffer's refill at a time factor of 72 (the review of batch 2026-12-09-boiler-revision): a cycle is 360 s, six
     * minutes of the buffer's refill, so paid over a minute the difference came back six times over each cycle (a loop gain
     * of 6) and the plan swung to 0 every other cycle. Paid over the cycle, a fuel drum at 80 % of S_cap holds its account at
     * its buffer after each burn, and its plan never falls to 0.
     */
    @Test
    void atTimeFactorSeventyTwoTheAccountSettlesAtItsBufferAfterEachBurn() {
        EventPathWorld.time = com.wormzjl.icheme.science.fluid.SimulationTime.of(72);
        try {
            var w0 = new EventPathWorld();
            double cap = capacity(w0);
            var h = heated(LARGE, .8 * cap, Set.of(), FluidDeviceSpec.Heater.FUEL, true);
            var rig = h.rig();
            var w = rig.w;
            assertEquals(360, w.model.time().seconds(BoilerOperation.CYCLE_TICKS), 1e-9, "a cycle is 360 s at factor 72");
            List<double[]> gives = new ArrayList<>();
            w.boilers.operation().heat(recorded(h, gives));
            double buffer = h.heaters().buffer(rig.id, FluidDeviceSpec.Heater.FUEL, RATING);
            w.runTo(6000);
            int first = gives.size();
            while (w.ledger.onlineTick() < 6000 + 20L * BoilerOperation.CYCLE_TICKS) w.tick();
            var steady = gives.subList(first, gives.size());
            double low = Double.POSITIVE_INFINITY, high = 0;
            int zero = 0;
            for (var g : steady) {
                low = Math.min(low, g[1]);
                high = Math.max(high, g[1]);
                if (g[2] <= 0) zero++;
            }
            System.out.println("BOILER_BUFFER_72 buffer=" + buffer + " after-burn " + low + " to " + high + " zero plans=" + zero + " of " + steady.size() + " " + line(rig));
            assertTrue(steady.size() >= 15, "the drum burns at each cycle: " + steady.size());
            assertEquals(0, zero, "the plan never clamps to 0");
            assertEquals(buffer, low, .1 * buffer, "the account after each burn at its buffer (lowest)");
            assertEquals(buffer, high, .1 * buffer, "the account after each burn at its buffer (highest)");
        } finally {
            EventPathWorld.time = com.wormzjl.icheme.science.fluid.SimulationTime.ONLINE;
        }
    }

    /**
     * LOW_FUEL reads the account after the burn (the review of batch 2026-12-09-boiler-revision). At a time factor of 72 the
     * account before a burn holds the cycle's whole inflow, far over the buffer, so a short line never showed LOW_FUEL. A fuel
     * drum at 80 % of S_cap holding its buffer has its line's valve cut to 0.9 of the burn: LOW_FUEL shows at the first burn
     * after a whole cycle on the capped line, and none shows before the cut.
     */
    @Test
    void aLineCappedUnderTheBurnShowsLowFuelWithinOneCycleAtFactorSeventyTwo() {
        EventPathWorld.time = com.wormzjl.icheme.science.fluid.SimulationTime.of(72);
        try {
            var w0 = new EventPathWorld();
            double cap = capacity(w0);
            var h = heated(LARGE, .8 * cap, Set.of(BoilerCut.Nozzle.FUEL), FluidDeviceSpec.Heater.FUEL, true);
            var rig = h.rig();
            var w = rig.w;
            long valve = fuelLine(rig, 1);
            List<double[]> gives = new ArrayList<>();
            w.boilers.operation().heat(recorded(h, gives));
            Set<EquipmentAlarm> before = EnumSet.noneOf(EquipmentAlarm.class);
            while (w.ledger.onlineTick() < 6000) {
                w.tick();
                if (w.ledger.onlineTick() > 4000) before.addAll(w.boilers.operation().alarms(rig.id));
            }
            double buffer = h.heaters().buffer(rig.id, FluidDeviceSpec.Heater.FUEL, RATING);
            assertEquals(buffer, gives.getLast()[1], .1 * buffer, "the account at its buffer before the cut");
            assertFalse(before.contains(EquipmentAlarm.LOW_FUEL), "no LOW_FUEL on the open line: " + before);
            double C = w.model.time().seconds(BoilerOperation.CYCLE_TICKS);
            double burn = h.heaters().fuel(rig.id, FluidDeviceSpec.Heater.FUEL, rig.reading().firing());
            take(w, valve, .9 * burn);
            long cut = w.ledger.onlineTick(), low = -1;
            while (w.ledger.onlineTick() < cut + 4L * BoilerOperation.CYCLE_TICKS && low < 0) {
                w.tick();
                if (w.boilers.operation().alarms(rig.id).contains(EquipmentAlarm.LOW_FUEL)) low = w.ledger.onlineTick();
            }
            double after = low < 0 ? Double.NaN : w.model.time().seconds(low - cut);
            System.out.println("BOILER_LOW_FUEL_72 burn=" + burn + " kg/s capped=" + .9 * burn + " low after " + after + " s (C " + C + " s) " + line(rig));
            assertTrue(low >= 0, "LOW_FUEL shows on the capped line");
            // The cut lands within a cycle; the next burn after one whole cycle on the capped line shows it.
            assertTrue(after <= 2 * C, "LOW_FUEL within one cycle of a whole cycle on the capped line: " + after + " s");
        } finally {
            EventPathWorld.time = com.wormzjl.icheme.science.fluid.SimulationTime.ONLINE;
        }
    }

    /** {@code heat} with the heat each give returned added to {@code gave[0]}, J. */
    static BoilerOperation.Heat counted(BoilerOperation.Heat heat, double[] gave) {
        return new BoilerOperation.Heat() {
            @Override public double give(long unit, FluidDeviceSpec.Heater heater, double wanted, long tick) {
                double g = heat.give(unit, heater, wanted, tick);
                gave[0] += g;
                return g;
            }
            @Override public double fuel(long unit, FluidDeviceSpec.Heater heater, double firing) {return heat.fuel(unit, heater, firing);}
            @Override public EquipmentAlarm lacked(long unit, FluidDeviceSpec.Heater heater) {return heat.lacked(unit, heater);}
            @Override public double buffer(long unit, FluidDeviceSpec.Heater heater, double rating) {return heat.buffer(unit, heater, rating);}
        };
    }
}
