package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.equipment.ExchangerType;
import com.wormzjl.icheme.science.equipment.HeatSides;
import com.wormzjl.icheme.science.equipment.design.UnitRatings;
import com.wormzjl.icheme.science.fluid.network.BoilerLaws;
import com.wormzjl.icheme.science.fluid.network.BoilerTable;
import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.network.PipeResistance;
import com.wormzjl.icheme.runtime.fluid.SlurryFeed;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * A kettle in steam service (steam generation batch, plan section 3.4 and 8a WP5) on the event path: a kettle of bundle 0.5 m
 * over 3 m tubes (56.25 m² of tube, a shell of 0.8 m over 3.0 m) whose shell is a boiler unit and whose tubes carry
 * pressurised water at 300 °C and 120 bar, 2 kg/s set by a mass-flow valve downstream, into 110 bar. The shell's FEED takes
 * water at 105 °C and 20 bar holding 110 mg/kg of dissolved salts and of hardness; its VAPOUR_OUTLET runs a 0.1 m line, a
 * mass-flow valve that takes all the steam made (the header) and a void of steam at 5 bar; its LIQUID_OUTLET past the weir
 * the blowdown, to a void at the ambient. The drum starts full to its level at its set, its liquid at the blowdown target.
 */
class KettleSteamTest {
    static final double BUNDLE = .5, TUBES = 3, AREA = UnitRatings.tubeSurface(BUNDLE, TUBES);
    static final double HOT = 573.15, HOT_PRESSURE = 120e5, HOT_FLOW = 2, TDS = BoilerLaws.TDS_DEFAULT;
    static final int Y = 64;
    static final UUID HOT_VALVE = new UUID(5, 1), STEAM_VALVE = new UUID(5, 2), DUTY_VALVE = new UUID(5, 3);

    static PhysicalFluidTopology.Position at(int x, int z) {
        return new PhysicalFluidTopology.Position(EventPathWorld.DIM, x, Y, z);
    }

    static double[] water(EventPathWorld w) {
        double[] n = new double[w.model.components().size()];
        n[w.model.components().indexOf("Water")] = 1;
        return n;
    }

    /** A rig: its world, the shell (the boiler unit), the tubes and the cycle readings it collected. */
    static final class Rig {
        final EventPathWorld w;
        final long shell, tubes;
        final List<BoilerOperation.Reading> readings = new ArrayList<>();
        /** The superheater's steam side, 0 for none. */
        long superheater;

        Rig(EventPathWorld w, long shell, long tubes) {
            this.w = w;
            this.shell = shell;
            this.tubes = tubes;
        }

        BoilerOperation.Reading reading() {
            return w.boilers.operation().reading(shell);
        }

        Long tubeIsland() {
            return w.registry.owner(tubes);
        }
    }

    /**
     * The rig at drum set {@code set} (delivery 0.2 bar under it), its tubes under {@code control}; with {@code superheater} the
     * steam line passes the tube side of a 0.5 m by 3 m exchanger whose shell side carries 1 kg/s of the same 300 °C water.
     */
    static Rig rig(double set, HeatUnit.Control control, boolean superheater) {
        return rig(set, control, superheater, false);
    }

    /** {@link #rig(double, HeatUnit.Control, boolean)}; with {@code shellFirst} the shell takes the lower id, else the tubes do. */
    static Rig rig(double set, HeatUnit.Control control, boolean superheater, boolean shellFirst) {
        return rig(set, control, superheater, shellFirst, 5);
    }

    /** {@link #rig(double, HeatUnit.Control, boolean, boolean)} with the header's valve taking {@code header} kg/s of steam at most. */
    static Rig rig(double set, HeatUnit.Control control, boolean superheater, boolean shellFirst, double header) {
        var w = new EventPathWorld();
        w.boilers();
        w.runTo(100);
        var geometry = HeatSides.kettleShell(BUNDLE, TUBES);
        var boiler = new FluidDeviceSpec.Boiler(AREA, 0, FluidDeviceSpec.Heater.PROCESS, set - BoilerLaws.SET_GAP, set, TDS, true);
        long first = w.ledger.nextIdentity(), tubes = shellFirst ? first + 1 : first, shell = shellFirst ? first : first + 1;
        var tubeDevice = PhysicalFluidTopology.Device.builder(tubes, at(2, 10), Kind.HEAT_SIDE, PhysicalFluidTopology.Direction.NORTH, HeatSides.tubePassage(BUNDLE, TUBES), new FlowControl.Passive())
                .ports(List.of(new PhysicalFluidTopology.Port(at(2, 10), PhysicalFluidTopology.Direction.WEST, PassiveNetwork.PhasePort.BULK, PhysicalFluidTopology.ConnectionRole.INLET),
                        new PhysicalFluidTopology.Port(at(4, 10), PhysicalFluidTopology.Direction.EAST, PassiveNetwork.PhasePort.BULK, PhysicalFluidTopology.ConnectionRole.OUTLET)))
                .heat(new HeatUnit(HeatSides.Unit.KETTLE, HeatSides.Side.TUBE, AREA, shell).withControl(control)).build();
        var node = at(0, 0);
        var shellDevice = PhysicalFluidTopology.Device.builder(shell, node, Kind.RESERVOIR, PhysicalFluidTopology.Direction.NORTH, new PipeResistance.Geometry(1, .05, PipeResistance.DEFAULT_ROUGHNESS_METRES, 0), new FlowControl.Passive())
                .ports(List.of(new PhysicalFluidTopology.Port(node, PhysicalFluidTopology.Direction.WEST, PassiveNetwork.PhasePort.BULK),
                        new PhysicalFluidTopology.Port(node, PhysicalFluidTopology.Direction.NORTH, PassiveNetwork.PhasePort.VAPOR),
                        new PhysicalFluidTopology.Port(node, PhysicalFluidTopology.Direction.SOUTH, PassiveNetwork.PhasePort.LIQUID)))
                .heat(new HeatUnit(HeatSides.Unit.KETTLE, HeatSides.Side.SHELL, AREA, tubes)).build();
        var spec = new FluidDeviceSpec(geometry.capacity(), 298.15, 101325, FluidDeviceSpec.nitrogen(EventPathWorld.CATALOG).composition(), SlurryFeed.NONE, geometry.height(), false, geometry, null).withBoiler(boiler);
        w.registry.submit(List.of(new WorldTopologyLedger.Edit(tubes, new WorldTopologyLedger.Registration(tubeDevice, FluidDeviceSpec.nitrogen(EventPathWorld.CATALOG), 0)),
                new WorldTopologyLedger.Edit(shell, new WorldTopologyLedger.Registration(shellDevice, spec, 0))), first + 2, null);
        w.runTo(w.ledger.onlineTick() + 20);
        BoilerOperationTest.prefill(w, shell, geometry, set, TDS, 0);
        double[] water = water(w);
        // The tubes' line: hot water, the tube side, a mass-flow valve, a void.
        w.place(0, Y, 10, Kind.GENERATOR, PhysicalFluidTopology.Direction.NORTH, new FluidDeviceSpec(1, HOT, HOT_PRESSURE, water), .1);
        w.place(1, Y, 10, Kind.PIPE, PhysicalFluidTopology.Direction.EAST, .1);
        w.place(5, Y, 10, Kind.PIPE, PhysicalFluidTopology.Direction.EAST, .1);
        w.place(6, Y, 10, Kind.VALVE, PhysicalFluidTopology.Direction.EAST, new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW, HOT_FLOW, HOT_VALVE, 1), null, .1);
        w.place(7, Y, 10, Kind.PIPE, PhysicalFluidTopology.Direction.EAST, .1);
        w.place(8, Y, 10, Kind.VOID, PhysicalFluidTopology.Direction.EAST, new FluidDeviceSpec(1, 500, 110e5, water), .1);
        // The feedwater.
        w.place(-1, Y, 0, Kind.PIPE, PhysicalFluidTopology.Direction.NORTH, .05);
        w.place(-2, Y, 0, Kind.GENERATOR, PhysicalFluidTopology.Direction.NORTH, new FluidDeviceSpec(1, 378.15, 20e5, water)
                .withContents(Map.of("dissolved_salts", Map.of("Water", 110e-6), "hardness", Map.of("Water", 110e-6))), .05);
        // The steam: through the superheater's tube side where there is one, then the header's valve.
        w.place(0, Y, -1, Kind.PIPE, PhysicalFluidTopology.Direction.NORTH, .1);
        int z = -2;
        long steamSide = 0;
        if (superheater) {
            long a = w.ledger.nextIdentity(), b = a + 1;
            steamSide = a;
            var area = UnitRatings.tubeSurface(BUNDLE, TUBES);
            var sideA = PhysicalFluidTopology.Device.builder(a, at(0, -2), Kind.HEAT_SIDE, PhysicalFluidTopology.Direction.NORTH, ExchangerType.STANDARD.tubePassage(BUNDLE, TUBES), new FlowControl.Passive())
                    .ports(List.of(new PhysicalFluidTopology.Port(at(0, -2), PhysicalFluidTopology.Direction.SOUTH, PassiveNetwork.PhasePort.BULK, PhysicalFluidTopology.ConnectionRole.INLET),
                            new PhysicalFluidTopology.Port(at(0, -4), PhysicalFluidTopology.Direction.NORTH, PassiveNetwork.PhasePort.BULK, PhysicalFluidTopology.ConnectionRole.OUTLET)))
                    .heat(new HeatUnit(HeatSides.Unit.EXCHANGER, HeatSides.Side.TUBE, area, b)).build();
            var sideB = PhysicalFluidTopology.Device.builder(b, at(3, -20), Kind.HEAT_SIDE, PhysicalFluidTopology.Direction.NORTH, ExchangerType.STANDARD.shellPassage(BUNDLE, TUBES), new FlowControl.Passive())
                    .ports(List.of(new PhysicalFluidTopology.Port(at(3, -20), PhysicalFluidTopology.Direction.WEST, PassiveNetwork.PhasePort.BULK, PhysicalFluidTopology.ConnectionRole.INLET),
                            new PhysicalFluidTopology.Port(at(5, -20), PhysicalFluidTopology.Direction.EAST, PassiveNetwork.PhasePort.BULK, PhysicalFluidTopology.ConnectionRole.OUTLET)))
                    .heat(new HeatUnit(HeatSides.Unit.EXCHANGER, HeatSides.Side.SHELL, area, a)).build();
            w.registry.submit(List.of(new WorldTopologyLedger.Edit(a, new WorldTopologyLedger.Registration(sideA, FluidDeviceSpec.nitrogen(EventPathWorld.CATALOG), 0)),
                    new WorldTopologyLedger.Edit(b, new WorldTopologyLedger.Registration(sideB, FluidDeviceSpec.nitrogen(EventPathWorld.CATALOG), 0))), b + 1, null);
            w.place(1, Y, -20, Kind.GENERATOR, PhysicalFluidTopology.Direction.EAST, new FluidDeviceSpec(1, HOT, HOT_PRESSURE, water), .1);
            w.place(2, Y, -20, Kind.PIPE, PhysicalFluidTopology.Direction.EAST, .1);
            w.place(6, Y, -20, Kind.PIPE, PhysicalFluidTopology.Direction.EAST, .1);
            w.place(7, Y, -20, Kind.VALVE, PhysicalFluidTopology.Direction.EAST, new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW, 1, DUTY_VALVE, 1), null, .1);
            w.place(8, Y, -20, Kind.PIPE, PhysicalFluidTopology.Direction.EAST, .1);
            w.place(9, Y, -20, Kind.VOID, PhysicalFluidTopology.Direction.EAST, new FluidDeviceSpec(1, 500, 110e5, water), .1);
            z = -5;
            w.place(0, Y, z--, Kind.PIPE, PhysicalFluidTopology.Direction.NORTH, .1);
        }
        w.place(0, Y, z--, Kind.VALVE, PhysicalFluidTopology.Direction.NORTH, new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW, header, STEAM_VALVE, 1), null, .1);
        w.place(0, Y, z--, Kind.PIPE, PhysicalFluidTopology.Direction.NORTH, .1);
        w.place(0, Y, z, Kind.VOID, PhysicalFluidTopology.Direction.NORTH, new FluidDeviceSpec(1, 460, 5e5, water), .1);
        // The blowdown.
        double[] nitrogen = FluidDeviceSpec.nitrogen(EventPathWorld.CATALOG).composition();
        w.place(0, Y, 1, Kind.PIPE, PhysicalFluidTopology.Direction.NORTH, .05);
        w.place(0, Y, 2, Kind.VOID, PhysicalFluidTopology.Direction.NORTH, new FluidDeviceSpec(1, 298.15, 101325, nitrogen), .05);
        var rig = new Rig(w, shell, tubes);
        rig.superheater = steamSide;
        return rig;
    }

    /** Runs {@code cycles} boiler cycles, keeping each cycle's reading; asserts the transit as of every cycle's tick was all taken. */
    static void run(Rig rig, int cycles) {
        run(rig, cycles, () -> {});
    }

    /** {@link #run(Rig, int)}, calling {@code everyTick} after each tick. */
    static void run(Rig rig, int cycles, Runnable everyTick) {
        var op = rig.w.boilers.operation();
        long tubesConn = PhysicalFluidTopology.sideIdentity(rig.tubes), shellConn = PhysicalFluidTopology.sideIdentity(rig.shell);
        for (int c = 0; c < cycles; c++) {
            long next = op.nextCycle(rig.shell), stop = rig.w.ledger.onlineTick() + 4 * BoilerOperation.CYCLE_TICKS;
            while (op.nextCycle(rig.shell) == next && rig.w.ledger.onlineTick() < stop) {
                rig.w.tick();
                everyTick.run();
            }
            if (op.nextCycle(rig.shell) == next) fail("no cycle by tick " + rig.w.ledger.onlineTick() + ": " + rig.w.held);
            long cycled = op.nextCycle(rig.shell) - BoilerOperation.CYCLE_TICKS;
            double left = rig.w.coordinator.transitAsOf(tubesConn, shellConn, cycled);
            assertEquals(0, left, 1e-6 * Math.max(1, Math.abs(rig.w.coordinator.transits().getOrDefault(Math.min(tubesConn, shellConn), 0.))) + 1e-6,
                    "the cycle at " + cycled + " took the whole transit as of its tick");
            rig.readings.add(rig.reading());
        }
    }

    static double mean(List<BoilerOperation.Reading> readings, java.util.function.ToDoubleFunction<BoilerOperation.Reading> f) {
        return readings.stream().mapToDouble(f).average().orElse(Double.NaN);
    }

    static List<BoilerOperation.Reading> last(Rig rig, int n) {
        return rig.readings.subList(rig.readings.size() - n, rig.readings.size());
    }

    static BoilerTable table(EventPathWorld w) {
        return BoilerTable.of(w.model.on(List.of()));
    }

    /** The tube side's outlet over its island's last slice, K: its passage's downstream node. */
    static double tubeOutlet(Rig rig) {
        Long island = rig.tubeIsland();
        var r = rig.w.coordinator.lastResult(island).orElseThrow();
        for (var p : r.graph().pipes())
            if (p.id() == PhysicalFluidTopology.sideIdentity(rig.tubes)) return r.graph().reservoirs().get(p.second()).state().temperature();
        return Double.NaN;
    }

    /** Which of the kettle's islands are certified: its port islands and its tube island. */
    static String certified(Rig rig) {
        var sb = new StringBuilder();
        for (var n : BoilerCut.Nozzle.values()) {
            Long island = rig.w.registry.portOwner(BoilerCut.identity(rig.shell, n, true));
            if (island != null) sb.append(n).append(rig.w.coordinator.observe(island).certificate().isPresent() ? "=certified " : "=solving ");
        }
        Long tubes = rig.tubeIsland();
        return sb.append("TUBES").append(tubes != null && rig.w.coordinator.observe(tubes).certificate().isPresent() ? "=certified" : "=solving").toString();
    }

    static void sound(Rig rig, String label) {
        assertTrue(rig.w.held.isEmpty(), label + ": no hold: " + rig.w.held);
        assertEquals(0, rig.w.boilers.overdrawn(), label + ": no account overdrawn");
        assertEquals(0, rig.w.boilers.clamped(), label + ": no account's clamp made moles");
    }

    static String line(BoilerOperation.Reading r) {
        return String.format(Locale.ROOT, "P=%.0f T=%.2f liquid=%.4f level=%.4f steam=%.4f feed=%.4f blow=%.5f duty=%.0f tds=%.6f alarms=%s notices=%s",
                r.pressure(), r.temperature(), r.liquidVolume(), r.levelVolume(), r.steam(), r.feed(), r.blowdown(), r.firing(), r.tds(), r.alarms(), r.notices());
    }

    /** The dissolved salts the drum's liquid holds, kg per kg ({@code dissolved_salts} on its water over the liquid water). */
    static double salts(Rig rig, BoilerTable t) {
        var u = rig.w.ledger.boiler(rig.shell);
        var tm = rig.w.model.tagModel();
        var kg = AccountTags.onAxis(u.contents().tags(), tm).kg();
        var r = rig.reading();
        double liquid = r.liquidVolume() / t.liquidVolume(r.temperature());
        return kg[tm.indexOf("dissolved_salts")][rig.w.model.components().indexOf("Water")] / liquid;
    }

    /**
     * The kettle raises steam from the 300 °C stream with its level and its dissolved salts held: over the last 40 of 150
     * cycles the drum stands at its 1020 kPa set, the liquid within 5 % of its level, the salts within 5 % of 3000 mg/kg, the
     * steam the duty over (h_g - h_feed) less the blowdown's share, and the tube island certifies (the bath is restated only
     * outside 0.1 K and 1 %). Every cycle took the whole transit as of its tick: the heat the stream gave is the drum's.
     */
    @Test
    void aHotStreamRaisesSteamWithItsLevelAndSaltsHeld() {
        var rig = rig(10.2e5, HeatUnit.Control.OFF, false);
        var t = table(rig.w);
        long certified = -1;
        for (int c = 0; c < 150; c++) {
            run(rig, 1);
            Long island = rig.tubeIsland();
            if (c >= 60 && certified < 0 && island != null && rig.w.coordinator.observe(island).certificate().isPresent()) certified = rig.w.ledger.onlineTick();
        }
        var tail = last(rig, 40);
        var r = rig.reading();
        double duty = mean(tail, BoilerOperation.Reading::firing), steam = mean(tail, BoilerOperation.Reading::steam), blow = mean(tail, BoilerOperation.Reading::blowdown);
        double hg = t.vapourEnthalpy(t.saturationTemperature(10.2e5)), hf = t.liquidEnthalpy(t.saturationTemperature(10.2e5)), hfeed = t.liquidEnthalpy(BoilerLaws.FEED_TEMPERATURE);
        double expectedSteam = (duty - blow * (hf - hfeed)) / (hg - hfeed);
        double salts = salts(rig, t);
        var kettles = rig.w.boilers.operation().kettles();
        System.out.printf(Locale.ROOT, "KETTLE_STEAM duty=%.0f W steam=%.4f kg/s (duty balance %.4f) blow=%.5f salts=%.6f outlet=%.2f K certified=%d restated=%d woken=%d taken=%d refusal=%s %s%n",
                duty, steam, expectedSteam, blow, salts, tubeOutlet(rig), certified, kettles.restated(), kettles.woken(), kettles.taken(),
                rig.w.coordinator.certificationRefusal(rig.tubeIsland()), line(r));
        assertTrue(duty > 5e5, "the stream boils the drum: " + duty + " W");
        for (var x : tail) {
            assertEquals(10.2e5, x.pressure(), .1e5, "the drum stands at its set: " + line(x));
            assertEquals(x.levelVolume(), x.liquidVolume(), .05 * x.levelVolume(), "the level is held: " + line(x));
        }
        assertEquals(TDS, salts, .05 * TDS, "the dissolved salts are held at the target");
        assertEquals(expectedSteam, steam, .02 * expectedSteam, "the steam is the duty over (h_g - h_feed), less what heats the blowdown");
        assertTrue(certified > 0, "the tube island certifies at a steady load: " + rig.w.coordinator.certificationRefusal(rig.tubeIsland()));
        sound(rig, "a kettle raising steam");
    }

    /**
     * WP6: a kettle in steam service whose shell a column's pumparound serves takes its heat from the column's source
     * ({@link BoilerOperation#columns}), not from its tubes' transit: here a stand-in source gives 200 kW whatever is asked
     * (the stream sets the duty), and the drum's firing reads it. While the source has not cycled through ({@code through}
     * false) the drum's cycle waits; it resumes when the source has.
     */
    @Test
    void aKettleAColumnsPumparoundServesTakesItsHeatFromTheColumnsSource() {
        var rig = rig(10.2e5, HeatUnit.Control.OFF, false);
        var op = rig.w.boilers.operation();
        double duty = 2e5, seconds = rig.w.coordinator.time().seconds(BoilerOperation.CYCLE_TICKS);
        int[] gives = {0};
        boolean[] through = {true};
        op.columns(new BoilerOperation.Heat() {
            public double give(long unit, FluidDeviceSpec.Heater heater, double wanted, long tick) {
                assertEquals(rig.shell, unit);
                assertEquals(FluidDeviceSpec.Heater.PROCESS, heater);
                assertEquals(Double.POSITIVE_INFINITY, wanted, 0, "the stream sets the duty");
                gives[0]++;
                return duty * seconds;
            }
            public boolean through(long unit, FluidDeviceSpec.Heater heater, long tick) {
                return through[0];
            }
        }, unit -> unit == rig.shell);
        long takenBefore = op.kettles().taken();
        // A first cycle to start the drum on its plans (the unit's first cycle after the rig's fill gives nothing); then count.
        for (int c = 0; c < 21; c++) {
            if (c == 1) gives[0] = 0;
            long next = op.nextCycle(rig.shell), stop = rig.w.ledger.onlineTick() + 4 * BoilerOperation.CYCLE_TICKS;
            while (op.nextCycle(rig.shell) == next && rig.w.ledger.onlineTick() < stop) rig.w.tick();
            assertNotEquals(next, op.nextCycle(rig.shell), "a cycle by tick " + rig.w.ledger.onlineTick());
        }
        System.out.printf(Locale.ROOT, "WP6_KETTLE_SOURCE gives=%d firing=%.0f W kettle_takes=%d %s%n", gives[0], rig.reading().firing(), op.kettles().taken() - takenBefore, line(rig.reading()));
        assertEquals(20, gives[0], "one give a cycle");
        assertEquals(duty, rig.reading().firing(), 1e-9 * duty, "the drum's firing is the column's");
        assertEquals(0, op.kettles().taken() - takenBefore, "the tubes' transit is not taken");
        through[0] = false;
        long held = op.nextCycle(rig.shell);
        for (int k = 0; k < 3 * BoilerOperation.CYCLE_TICKS; k++) rig.w.tick();
        assertEquals(held, op.nextCycle(rig.shell), "the cycle waits for its source");
        through[0] = true;
        for (int k = 0; k < 2 * BoilerOperation.CYCLE_TICKS && op.nextCycle(rig.shell) == held; k++) rig.w.tick();
        assertTrue(op.nextCycle(rig.shell) > held, "and resumes when the source has cycled through");
    }

    /**
     * The drum's set moves the duty (plan section 0): the same stream against a 17 bar set and a 10 bar set. The tubes' area
     * pinches the stream's outlet at T_sat (NTU about 14), so the duty is the stream's enthalpy from 300 °C down to T_sat on
     * its own curve: the expected share is (h(300 °C) - h(T_sat,17)) / (h(300 °C) - h(T_sat,10)) at 120 bar, T_sat from the
     * game's steam table. The constant-heat-capacity form of the plan, (T_in - T_sat,17)/(T_in - T_sat,10), is printed beside it.
     */
    @Test
    void theDutyAtA17BarSetIsItsShareOfTheDutyAt10Bar() {
        var low = rig(10e5, HeatUnit.Control.OFF, false);
        var high = rig(17e5, HeatUnit.Control.OFF, false);
        run(low, 100);
        run(high, 100);
        var t = table(low.w);
        double t10 = t.saturationTemperature(10e5), t17 = t.saturationTemperature(17e5);
        var model = low.w.model;
        double[] n = water(low.w);
        double hIn = model.flashTP(HOT, HOT_PRESSURE, n, () -> {}).enthalpy(), h10 = model.flashTP(t10, HOT_PRESSURE, n, () -> {}).enthalpy(), h17 = model.flashTP(t17, HOT_PRESSURE, n, () -> {}).enthalpy();
        double share = (hIn - h17) / (hIn - h10), linear = (HOT - t17) / (HOT - t10);
        double d10 = mean(last(low, 30), BoilerOperation.Reading::firing), d17 = mean(last(high, 30), BoilerOperation.Reading::firing);
        System.out.printf(Locale.ROOT, "KETTLE_DUTY Tsat10=%.2f K Tsat17=%.2f K duty10=%.0f W duty17=%.0f W ratio=%.4f expected=%.4f linear=%.4f outlet10=%.2f outlet17=%.2f %s | %s%n",
                t10, t17, d10, d17, d17 / d10, share, linear, tubeOutlet(low), tubeOutlet(high), line(low.reading()), line(high.reading()));
        assertEquals(10e5, low.reading().pressure(), .1e5, "the 10 bar drum at its set");
        assertEquals(17e5, high.reading().pressure(), .1e5, "the 17 bar drum at its set");
        assertEquals(share, d17 / d10, .02 * share, "the duty's share at a 17 bar set");
        sound(low, "10 bar");
        sound(high, "17 bar");
    }

    /** The tube side's outlet control holds 250 °C through its bypass: the stream leaves at its set point, not at T_sat. */
    @Test
    void theBypassHoldsTheOutlet() {
        var rig = rig(10.2e5, new HeatUnit.Control(HeatUnit.Mode.OUTLET_TEMPERATURE, 523.15, 0, 0), false);
        run(rig, 80);
        double outlet = tubeOutlet(rig);
        System.out.printf(Locale.ROOT, "KETTLE_BYPASS outlet=%.2f K duty=%.0f W %s%n", outlet, mean(last(rig, 20), BoilerOperation.Reading::firing), line(rig.reading()));
        assertEquals(523.15, outlet, 1.0, "the bypass holds the outlet at 250 °C");
        assertTrue(rig.reading().firing() > 1e5, "the kettle still raises steam");
        sound(rig, "a held outlet");
    }

    /**
     * P7 (plan section 0, question 2): an exchanger superheats the kettle's steam. The steam leaves the drum near saturation
     * at 10 bar and passes the tube side of an exchanger whose shell side carries 1 kg/s of the 300 °C water: it leaves
     * the exchanger more than 50 K above its saturation temperature.
     */
    @Test
    void anExchangerSuperheatsTheSteam() {
        var rig = rig(10.2e5, HeatUnit.Control.OFF, true);
        run(rig, 80);
        long a = rig.superheater;
        var island = rig.w.registry.owner(a);
        var r = rig.w.coordinator.lastResult(island).orElseThrow();
        double outlet = Double.NaN, pressure = Double.NaN;
        for (var p : r.graph().pipes())
            if (p.id() == PhysicalFluidTopology.sideIdentity(a)) {
                var s = r.graph().reservoirs().get(p.second()).state();
                outlet = s.temperature();
                pressure = s.pressure();
            }
        double saturation = table(rig.w).saturationTemperature(pressure);
        System.out.printf(Locale.ROOT, "KETTLE_SUPERHEAT outlet=%.2f K at %.0f Pa, saturation %.2f K, superheat %.2f K %s%n", outlet, pressure, saturation, outlet - saturation, line(rig.reading()));
        assertTrue(rig.reading().steam() > .1, "the kettle raises steam: " + line(rig.reading()));
        assertTrue(outlet - saturation > 50, "the exchanger superheats the steam: " + (outlet - saturation) + " K");
        sound(rig, "a superheater");
    }

    /**
     * A save and a load, with the tubes' id the lower and with the shell's. The pair's heat in transit is saved only in the
     * lower-id side's {@code HeatUnit.transitJoule} ({@link WorldTopologyLedger.Snapshot#withHeatTransits}), keyed by that
     * side's identity; the shell keeps its heat unit as a boiler unit, so either side holds it. The save is taken as
     * {@code FluidWorldAuthority.capture} takes it (the islands first, then the facts with the transits) at a tick where the
     * tube side has booked past the drum's last cycle, so the transit is not 0; the load seeds it as the authority's load does
     * ({@code savedTopology.heatTransits()} into the coordinator). The loaded world reads the same transit, bit for bit, and
     * rebuilds the bath from the drum (the baths are state, not saved), at the temperature the drum's last cycle read.
     * Both worlds then run 30 cycles, each taking its whole transit: each cycle's duty agrees within 1e-5 (measured 2e-6).
     * The drum's facts and cycle state load exactly. The drums then agree within 1e-5, not bit for bit (measured on the batch
     * tip that saves the islands' certification streaks and port reads: water 5.4e-8 with the tubes' id lower, 1.4e-6 with
     * the shell's; before it, up to 5.0e-4). Seen beside it [candidate]: the islands still certify differently after the load,
     * and the world that saved reads the bath its cycles stated last, within the deadbands (0.1 K, 1 %), where the loaded
     * world reads the drum's state.
     */
    @Test
    void theTransitAndTheBathSurviveALoadWhicheverSideHasTheLowerId() {
        for (boolean shellFirst : new boolean[] {false, true}) {
            String label = shellFirst ? "shell's id lower" : "tubes' id lower";
            var rig = rig(10.2e5, HeatUnit.Control.OFF, false, shellFirst);
            assertEquals(shellFirst, rig.shell < rig.tubes, label);
            var w = rig.w;
            run(rig, 40);
            long tubesConn = PhysicalFluidTopology.sideIdentity(rig.tubes), shellConn = PhysicalFluidTopology.sideIdentity(rig.shell), pair = Math.min(tubesConn, shellConn);
            for (int i = 0; i < 200 && w.coordinator.transits().getOrDefault(pair, 0.) == 0; i++) w.tick();
            double transit = w.coordinator.transits().getOrDefault(pair, 0.);
            assertNotEquals(0, transit, label + ": the tube side has booked past the drum's last cycle");
            var entries = w.entries();
            var facts = w.ledger.snapshot().withHeatTransits(w.coordinator.transits());
            long lower = Math.min(rig.shell, rig.tubes), higher = Math.max(rig.shell, rig.tubes);
            var decoded = FluidCheckpointCodec.decodeTopology(FluidCheckpointCodec.encodeTopology(facts), w.ledger.onlineTick(), k -> w.model);
            assertEquals(transit, decoded.active().get(lower).device().heat().transitJoule(), 0, label + ": the lower-id side holds the transit");
            assertEquals(0, decoded.active().get(higher).device().heat().transitJoule(), 0, label + ": the other side holds none");
            assertEquals(Map.of(pair, transit), decoded.heatTransits(), label + ": the facts give the transit back by its pair");
            var store = FluidCheckpointStore.memory();
            store.commit(store.prepare(new FluidCheckpointCodec.Checkpoint(entries), java.util.Optional.of(facts), w.ledger.onlineTick(), key -> key.on(w.model)));
            var image = store.image();
            var loaded = FluidCheckpointStore.memory(image).load(image.core(), key -> key.on(w.model), EventPathWorld.CATALOG);
            assertEquals(FluidCheckpointStore.Route.EXACT, loaded.route(), label + ": " + loaded.reason());
            var world = loaded.world().orElseThrow();
            var again = new EventPathWorld(1, world, loaded.checkpoint().islands());
            again.boilers();
            world.heatTransits().forEach(again.coordinator::transit);
            var held = w.ledger.boiler(rig.shell);
            var back = again.ledger.boiler(rig.shell);
            BoilerCutTest.sameHoldings(held, back, label + ": the drum's facts load exactly");
            BoilerCutTest.sameState(held.state(), back.state(), label + ": the cycle state loads exactly");
            assertEquals(Double.doubleToLongBits(transit), Double.doubleToLongBits(again.coordinator.transits().getOrDefault(pair, 0.)), label + ": the loaded world reads the same transit");
            assertEquals(again.coordinator.transitAsOf(tubesConn, shellConn, w.boilers.operation().nextCycle(rig.shell)),
                    w.coordinator.transitAsOf(tubesConn, shellConn, w.boilers.operation().nextCycle(rig.shell)), 1e-9 * Math.abs(transit), label + ": and the same as of the next cycle");
            double before = rig.reading().temperature();
            var kettles = again.boilers.operation().kettles();
            for (int i = 0; i < 200 && kettles.rebuilt() == 0; i++) again.tick();
            double rebuiltAt = kettles.statedTemperature(rig.shell);
            assertEquals(before, rebuiltAt, 1e-9 * before, label + ": the bath rebuilt at the temperature the drum's last cycle read");
            var other = new Rig(again, rig.shell, rig.tubes);
            run(other, 30);
            run(rig, 30);
            var a = w.ledger.boiler(rig.shell).contents().account();
            var b = again.ledger.boiler(rig.shell).contents().account();
            int iw = w.model.components().indexOf("Water");
            double worstDuty = 0, worstBlow = 0;
            for (int c = 0; c < 30; c++) {
                var x = rig.readings.get(rig.readings.size() - 30 + c);
                var y = other.readings.get(c);
                worstDuty = Math.max(worstDuty, Math.abs(x.firing() - y.firing()) / Math.abs(x.firing()));
                worstBlow = Math.max(worstBlow, Math.abs(x.blowdown() - y.blowdown()));
            }
            System.out.printf(Locale.ROOT, "KETTLE_LOAD %s transit=%.1f J rebuilt=%d rebuiltAt=%.6f K before=%.6f K duty=%.3g blow=%.3g kg/s water=%.3g energy=%.3g outlet=%.4f/%.4f K islands %s | %s%n", label, transit,
                    kettles.rebuilt(), rebuiltAt, before, worstDuty, worstBlow, Math.abs(a.moles()[iw] / b.moles()[iw] - 1), Math.abs(a.energy() / b.energy() - 1), tubeOutlet(rig), tubeOutlet(other),
                    certified(rig), certified(other));
            assertEquals(1, kettles.rebuilt(), label + ": the loaded drum's bath is rebuilt once");
            assertTrue(worstDuty < 1e-5, label + " continuation: each cycle's duty, the heat the transit carried: " + worstDuty);
            assertEquals(a.moles()[iw], b.moles()[iw], 1e-5 * a.moles()[iw], label + " continuation: the drum's water");
            assertEquals(a.energy(), b.energy(), 1e-5 * Math.abs(a.energy()), label + " continuation: the drum's energy");
            assertEquals(tubeOutlet(rig), tubeOutlet(other), .5, label + " continuation: the tubes' outlet");
            sound(rig, label + ", the world that saved");
            sound(other, label + ", the loaded world");
        }
    }

    /**
     * The owner's choice C: a stream-heated drum's capacity is the duty it took, so the header, not a rating, holds its steam
     * back. Here the header's valve takes 0.2 kg/s, under the 0.48 kg/s the stream's 1.14 MW raises: the drum rises past its
     * 10.2 bar set to {@code P_high} (1.1 times the set), its bath is withdrawn there ({@code DRUM_PRESSURE_HIGH}: the tubes
     * move no heat) and comes back below it, so the drum stays near {@code P_high}, under 1.1 times it (measured 1.054: the
     * cycle that raises the alarm and the next still take the heat booked before the bath was withdrawn, about 1.5 cycles of
     * the duty, 2 K on the drum). Over the 60 cycles
     * the unit's water and energy close (its holdings change by what its port islands booked plus the heat it took, the sum
     * of each cycle's take), and each cycle took its whole transit.
     */
    @Test
    void aHeaderThatTakesLessHoldsTheDrumAtItsHighPressureWithItsTotalsExact() {
        var rig = rig(10.2e5, HeatUnit.Control.OFF, false, false, .2);
        run(rig, 5);
        var w = rig.w;
        var unit = new BoilerOperationTest.Rig(w, rig.shell, 0);
        int n = w.model.components().size(), width = n + 1 + w.model.tagModel().tagCount();
        var bookings = new BoilerOperationTest.Bookings(width);
        bookings.read(unit);
        java.util.Arrays.fill(bookings.in, 0);
        java.util.Arrays.fill(bookings.out, 0);
        double[] start = BoilerOperationTest.held(unit);
        int first = rig.readings.size();
        run(rig, 60, () -> bookings.read(unit));
        double[] end = BoilerOperationTest.held(unit);
        double seconds = w.coordinator.time().seconds(BoilerOperation.CYCLE_TICKS), given = 0, maxDuty = 0, minDuty = Double.POSITIVE_INFINITY, maxPressure = 0;
        int high = 0;
        var tail = rig.readings.subList(first, rig.readings.size());
        for (var x : tail) {
            given += x.firing() * seconds;
            maxDuty = Math.max(maxDuty, x.firing());
            minDuty = Math.min(minDuty, x.firing());
            maxPressure = Math.max(maxPressure, x.pressure());
            if (x.alarms().contains(EquipmentAlarm.DRUM_PRESSURE_HIGH)) high++;
        }
        int iw = w.model.components().indexOf("Water");
        double water = Math.abs(end[iw] - start[iw] - bookings.in[iw] + bookings.out[iw]) / bookings.in[iw];
        double energy = Math.abs(end[n] - start[n] - bookings.in[n] + bookings.out[n] - given) / Math.max(Math.abs(given), Math.abs(bookings.in[n]));
        double pHigh = BoilerLaws.high(10.2e5);
        System.out.printf(Locale.ROOT, "KETTLE_HEADER cycles=%d high=%d maxP=%.0f Pa (P_high %.0f) duty %.0f to %.0f W heat=%.4g J water=%.3g energy=%.3g %s%n",
                tail.size(), high, maxPressure, pHigh, minDuty, maxDuty, given, water, energy, line(rig.reading()));
        assertTrue(high > 0, "the drum reaches P_high");
        assertTrue(minDuty < .01 * maxDuty, "the bath is withdrawn above P_high: the tubes move no heat");
        assertTrue(maxPressure < 1.1 * pHigh, "the drum stays near P_high: " + maxPressure);
        assertTrue(water <= 1e-9, "the water closes: " + water);
        assertTrue(energy <= 1e-9, "the energy closes with the heat taken: " + energy);
        sound(rig, "a header that takes less");
    }
}
