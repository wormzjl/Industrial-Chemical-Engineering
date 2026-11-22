package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.client.gui.common.DeviceMeters.PhaseRatioBasis;
import com.wormzjl.icheme.runtime.fluid.FluidView;
import com.wormzjl.icheme.runtime.instrument.Instrument;
import com.wormzjl.icheme.runtime.instrument.Sensor;
import com.wormzjl.icheme.science.display.DisplayUnit.FlowRateUnit;
import com.wormzjl.icheme.science.display.DisplayUnit.PressureUnit;
import com.wormzjl.icheme.science.display.DisplayUnit.TemperatureUnit;
import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The door column's meters, moved out of the device screen (finding C1, batch 2026-11-13-codebase-review): for a valve, a
 * tank and a driven pump, built from fixed views, the rows, their order and their texts are those the screen's code gave
 * for the same view. Each expected value is derived from that code in the comment above it: {@code Format.number} prints
 * one decimal ("%.3g" below 0.05), a pressure unit rounds to 0.1 Pa and prints its own decimals (kPa 4, bar 6). The class
 * names no Minecraft class.
 */
class DeviceMetersTest {
    /** A lang line's key, its arguments after it in brackets: the rows say which line they name and with which values. */
    private static final HeatControlColumn.Texts T = (key, args) -> args.length == 0 ? key : key + Arrays.toString(args);
    private static final List<String> AXIS = List.of("Hexane", "Water");
    private static final List<Double> WEIGHTS = List.of(0.086, 0.018);

    private static FluidView.State state(double pressure, double temperature, double volume, double mass, double[] volumes, double[][] moles, double capacity) {
        return new FluidView.State(pressure, temperature, volume, mass, volumes, moles, SolidInventory.EMPTY, capacity);
    }

    private static DeviceColumn.Meter meter(String key, String value, String unit, String hint) {
        return new DeviceColumn.Meter(key, value, unit, hint);
    }

    @Test
    void aValveReadsItsInletAndThroughputInKelvinAndKilopascal() {
        var state = state(200000, 300, 0.002, 2.0, new double[]{0.002, 0, 0}, new double[][]{{20, 5}, {0, 0}, {0, 0}}, 0.002);
        var view = new FluidView(1, 1, 0, 0, "STEADY: flowing", state, 2.0, List.of(), 50000.0, 1, List.of(), null, null, List.of(), null);
        var m = new DeviceMeters(new DeviceMeters.Data(Kind.VALVE, view, AXIS, WEIGHTS, true, null, false, List.of()), null, PhaseRatioBasis.VOLUME,
                TemperatureUnit.KELVIN, PressureUnit.KILOPASCAL, FlowRateUnit.PER_SECOND, false, T);
        // A valve's node: its temperature, 300 K; its inlet pressure, 200 kPa; its throughput by moles, 2 kg/s of 2 kg that
        // holds 25 mol: 2 · 25 / 2 / 1000 = 0.025 kmol/s; its pressure drop, 50 kPa. No tank, pipe, drive or instrument.
        assertEquals(List.of(meter("temperature", "300.0", "K", null), meter("inlet_pressure", "200.0000", "kPa", null),
                meter("throughput", "0.0250", "kmol/s", "throughput.hint"), meter("pressure_drop", "50.0000", "kPa", null)), m.meters());
        // The phases by volume, from the node's own contents; no aqueous liquid, so it is not named water.
        var phases = m.phases();
        assertEquals("volume", phases.basis());
        assertArrayEquals(new double[]{0.002, 0, 0, 0}, phases.amounts(), 1e-15);
        assertFalse(phases.customSolidsExcluded());
        assertEquals("phase_ratio.hint", phases.hint());
        assertNull(m.level());
        assertNull(m.suction());
        assertNull(m.drive());
        assertNull(m.power());
    }

    @Test
    void aTankReadsItsPressuresMassLevelAndMolarPhases() {
        var state = state(101325, 350, 1.0, 800, new double[]{0.6, 0.4, 0}, new double[][]{{100, 0}, {0, 50}, {0, 0}}, 4.0);
        var tank = new FluidView.Tank(2, false, 0, 0, 4.0, 101325.0, 120000.0);
        var view = new FluidView(2, 1, 0, 0, "FULL", state, 0, List.of(), null, 1, List.of(), null, null, List.of(), tank);
        var m = new DeviceMeters(new DeviceMeters.Data(Kind.RESERVOIR, view, AXIS, WEIGHTS, true, null, false, List.of()), null, PhaseRatioBasis.MOLAR,
                TemperatureUnit.KELVIN, PressureUnit.KILOPASCAL, FlowRateUnit.PER_HOUR, true, T);
        // A tank: its temperature, its top and bottom pressures (101.325 and 120 kPa), its mass, then its net flow by mass,
        // per hour: no outlets, 0.
        assertEquals(List.of(meter("temperature", "350.0", "K", null), meter("top_pressure", "101.3250", "kPa", "top_pressure.hint"),
                meter("bottom_pressure", "120.0000", "kPa", "bottom_pressure.hint"), meter("mass", "800.0", "kg", null),
                meter("net_flow", "0.0", "kg/h", "net_flow.hint")), m.meters());
        // Its Level: 1 m³ of 4 m³, 0.25; 1000 L of 4000 L.
        assertEquals(new DeviceColumn.Level(0.25, "1000.0", "4000.0"), m.level());
        // The phases by moles: 100 mol of oil, 50 mol of water; the molar hint after the tank's; the aqueous liquid is water.
        var phases = m.phases();
        assertEquals("mole", phases.basis());
        assertArrayEquals(new double[]{100, 50, 0, 0}, phases.amounts(), 1e-12);
        assertEquals("phase_ratio.tank_hint\nphase_ratio.mole_hint", phases.hint());
        assertNull(m.suction());
        assertNull(m.drive());
    }

    /** Batch 2026-11-17-three-phase-separator, package 4: one meter for each outlet the law acts on, percent by volume. */
    @Test
    void aVesselsCarryOverReadsInPercentForTheOutletsTheLawActsOn() {
        var tank = new FluidView.Tank(2, false, 0, 0, 4.0, 101325.0, 120000.0);
        var view = new FluidView(2, 1, 0, 0, "FULL", null, 0, List.of(), null, 1, List.of(), null, null, List.of(), tank);
        var m = new DeviceMeters(new DeviceMeters.Data(Kind.RESERVOIR, view, AXIS, WEIGHTS, true, null, false, List.of()), null, PhaseRatioBasis.MOLAR,
                TemperatureUnit.KELVIN, PressureUnit.KILOPASCAL, FlowRateUnit.PER_HOUR, true, T);
        // A lying drum with a boot and a gas outlet: its boot's water leaves with 39.5 % of oil.
        assertEquals(List.of(meter("carried_water", "0.0", "%", "carried_water.hint"), new DeviceColumn.Meter("carried_oil", "39.5", "%", "carried_oil.hint", true),
                meter("carried_liquid", "0.0", "%", "carried_liquid.hint")), m.carried(0.0, .395, 0.0));
        // A standing drum: one liquid outlet, so the gas's meter alone.
        assertEquals(List.of(new DeviceColumn.Meter("carried_liquid", "26.0", "%", "carried_liquid.hint", true)), m.carried(null, null, .26));
        assertTrue(m.carried(1e-8, null, null).getFirst().issue(), "even trace carry-over is an issue");
        // A vessel the law does not act on: no meter, so no group.
        assertEquals(List.of(), m.carried(null, null, null));
    }

    /** Batch 2026-11-17-dynamic-settling: one level of separation for each phase the vessel holds, in percent. */
    @Test
    void aVesselsLevelsOfSeparationReadInPercentForThePhasesItHolds() {
        var tank = new FluidView.Tank(2, false, 0, 0, 4.0, 101325.0, 120000.0);
        var view = new FluidView(2, 1, 0, 0, "FULL", null, 0, List.of(), null, 1, List.of(), null, null, List.of(), tank);
        var m = new DeviceMeters(new DeviceMeters.Data(Kind.RESERVOIR, view, AXIS, WEIGHTS, true, null, false, List.of()), null, PhaseRatioBasis.MOLAR,
                TemperatureUnit.KELVIN, PressureUnit.KILOPASCAL, FlowRateUnit.PER_HOUR, true, T);
        // A standing drum half settled: the gas clean, the oil and the water partly turbid.
        assertEquals(List.of(new DeviceColumn.Phase("separation_gas", 1.0, "100.0", "separation_gas.hint"), new DeviceColumn.Phase("separation_oil", .55, "55.0", "separation_oil.hint"),
                new DeviceColumn.Phase("separation_water", .40, "40.0", "separation_water.hint")), m.separation(1.0, .55, .40));
        // A drum without water: gas and oil.
        assertEquals(List.of(new DeviceColumn.Phase("separation_gas", .74, "74.0", "separation_gas.hint"), new DeviceColumn.Phase("separation_oil", 1.0, "100.0", "separation_oil.hint")),
                m.separation(.74, 1.0, null));
        // No phase: no gauge, so no group.
        assertEquals(List.of(), m.separation(null, null, null));
    }

    /** The Carry-over meters read off the view's tank (protocol icheme-7): the server's carry-over, none without it. */
    @Test
    void aVesselsCarryOverMetersReadTheViewsTank() {
        var geometry = com.wormzjl.icheme.science.fluid.network.VesselGeometry.prism(4.0, 2);
        java.util.function.Function<FluidView.Tank, DeviceMeters> meters = tank -> new DeviceMeters(new DeviceMeters.Data(Kind.RESERVOIR,
                new FluidView(2, 1, 0, 0, "FULL", null, 0, List.of(), null, 1, List.of(), null, null, List.of(), tank), AXIS, WEIGHTS, true, null, false, List.of()),
                null, PhaseRatioBasis.MOLAR, TemperatureUnit.KELVIN, PressureUnit.KILOPASCAL, FlowRateUnit.PER_HOUR, true, T);
        assertEquals(List.of(meter("carried_water", "0.0", "%", "carried_water.hint"), new DeviceColumn.Meter("carried_oil", "39.5", "%", "carried_oil.hint", true),
                meter("carried_liquid", "0.0", "%", "carried_liquid.hint")),
                meters.apply(new FluidView.Tank(2, false, 0, 0, 4.0, 101325.0, 120000.0, geometry, new FluidView.CarryOver(0.0, .395, 0.0))).carried());
        assertEquals(List.of(new DeviceColumn.Meter("carried_liquid", "26.0", "%", "carried_liquid.hint", true)),
                meters.apply(new FluidView.Tank(2, false, 0, 0, 4.0, 101325.0, 120000.0, geometry, new FluidView.CarryOver(null, null, .26))).carried());
        assertEquals(List.of(), meters.apply(new FluidView.Tank(2, false, 0, 0, 4.0, 101325.0, 120000.0)).carried());
        // A device that is no tank: no group.
        var pipe = new DeviceMeters(new DeviceMeters.Data(Kind.PIPE, new FluidView(2, 1, 0, 0, "FULL", null, 0, List.of()), AXIS, WEIGHTS, true, null, false, List.of()),
                null, PhaseRatioBasis.MOLAR, TemperatureUnit.KELVIN, PressureUnit.KILOPASCAL, FlowRateUnit.PER_HOUR, true, T);
        assertEquals(List.of(), pipe.carried());
    }

    /**
     * WP6 P4b: the four readings from the salt law's reading of a slice, on the Contents' own PTB (the chlorine of {@code salt}
     * and {@code hydrolysable_chloride} on the oil's standard volume). The design point: the medium crude, 91 mg/kg of chloride
     * with 0.1667 of it hydrolysable, through {@code Desalting.removal} at N 17.60 and W 4.96 %: in 45.7, out 4.5 PTB, 90.1 %
     * removed (the sheet's desalter, DesalterUnitTest). Nothing entered: empty meters, no NO WASH WATER. W 0.2 %: NO WASH WATER.
     */
    @Test
    void aDesaltersSaltReadingsComeFromTheSaltLawOnTheContentsPtb() {
        var axis = com.wormzjl.icheme.runtime.fluid.PresetContents.axis();
        var moles = com.wormzjl.icheme.runtime.fluid.PresetContents.moles("icheme:medium_crude");
        double oil = 0;
        for (int c = 0; c < moles.length; c++) if (axis.oil()[c]) oil += moles[c] * axis.tags().molarMassAt(c);
        double salt = oil * 91e-6 * (1 - .1667), hydrolysable = oil * 91e-6 * .1667;
        java.util.function.DoubleFunction<FluidView.Desalter> at = wash -> {
            var law = com.wormzjl.icheme.science.solute.Desalting.removal(17.60, 1, 1, wash);
            var reading = new com.wormzjl.icheme.science.fluid.network.SaltEntry.Reading(salt, law.salt() * salt, hydrolysable, law.hydrolysable() * hydrolysable, wash, moles);
            return com.wormzjl.icheme.runtime.fluid.DesalterStatus.readings(true, false, reading, axis);
        };
        var design = at.apply(.0496);
        System.out.printf(java.util.Locale.ROOT, "WP6 P4b design point: wash %.4f, salt in %.2f PTB, out %.2f PTB, removed %.2f %%%n", design.wash(), design.saltIn(), design.saltOut(), 100 * design.removed());
        assertEquals(45.74, design.saltIn(), .005, "the Contents' PTB of 91 mg/kg on the medium crude");
        assertEquals(4.53, design.saltOut(), .02, "the sheet's 4.53 at its unrounded N and W; here N 17.60 and W 4.96 % as printed");
        assertEquals(.901, design.removed(), .001);
        assertEquals(design.saltIn() * (1 - design.removed()), design.saltOut(), 1e-12, "out is in less the share removed");
        java.util.function.Function<FluidView.Desalter, DeviceMeters> meters = d -> new DeviceMeters(new DeviceMeters.Data(Kind.RESERVOIR,
                new FluidView(2, 1, 0, 0, "RUNNING", null, 0, List.of(), null, 1, List.of(), null, null, List.of(), new FluidView.Tank(2, false, 0, 0, 4.0, 101325.0, 120000.0).withDesalter(d)), AXIS, WEIGHTS, true, null, false, List.of()),
                null, PhaseRatioBasis.MOLAR, TemperatureUnit.KELVIN, PressureUnit.KILOPASCAL, FlowRateUnit.PER_HOUR, true, T);
        assertEquals(List.of(meter("desalt_wash", "5.0", "%", "desalt_wash.hint"), meter("desalt_salt_in", "45.7", "PTB", "desalt_salt_in.hint"),
                meter("desalt_salt_out", "4.5", "PTB", "desalt_salt_out.hint"), meter("desalt_removed", "90.1", "%", "desalt_removed.hint")), meters.apply(design).desalting());
        assertEquals("", com.wormzjl.icheme.runtime.fluid.DesalterStatus.clause(design), "it runs");
        // Nothing entered (the plan holds no entry here, or no oil moved in): four empty meters, and no NO WASH WATER.
        var none = com.wormzjl.icheme.runtime.fluid.DesalterStatus.readings(true, false, com.wormzjl.icheme.science.fluid.network.SaltEntry.Reading.NONE, axis);
        assertEquals(new FluidView.Desalter(true, false, null, null, null, null), none);
        assertTrue(meters.apply(none).desalting().stream().allMatch(m -> m.value().equals("—")));
        assertEquals("", com.wormzjl.icheme.runtime.fluid.DesalterStatus.clause(none));
        // 0.2 % wash water: said.
        assertEquals(com.wormzjl.icheme.runtime.fluid.DesalterStatus.NO_WASH_WATER, com.wormzjl.icheme.runtime.fluid.DesalterStatus.word(com.wormzjl.icheme.runtime.fluid.DesalterStatus.clause(at.apply(.002))));
    }

    /**
     * A desalter's Desalting meters (batch 2026-11-16-solute-reaction-system, WP6 P4) off the view's tank: the brief's running
     * desalter (5 % wash, 45.7 to 7.6 PTB, 83.4 % removed); a reading not known is empty (before the salt law, or nothing
     * entered); a vessel that is no desalter has none.
     */
    @Test
    void aDesaltersMetersReadTheViewsTankAndAreEmptyWhereNotKnown() {
        java.util.function.Function<FluidView.Tank, DeviceMeters> meters = tank -> new DeviceMeters(new DeviceMeters.Data(Kind.RESERVOIR,
                new FluidView(2, 1, 0, 0, "RUNNING", null, 0, List.of(), null, 1, List.of(), null, null, List.of(), tank), AXIS, WEIGHTS, true, null, false, List.of()),
                null, PhaseRatioBasis.MOLAR, TemperatureUnit.KELVIN, PressureUnit.KILOPASCAL, FlowRateUnit.PER_HOUR, true, T);
        var tank = new FluidView.Tank(2, false, 0, 0, 4.0, 101325.0, 120000.0);
        assertEquals(List.of(meter("desalt_wash", "5.0", "%", "desalt_wash.hint"), meter("desalt_salt_in", "45.7", "PTB", "desalt_salt_in.hint"),
                meter("desalt_salt_out", "7.6", "PTB", "desalt_salt_out.hint"), meter("desalt_removed", "83.4", "%", "desalt_removed.hint")),
                meters.apply(tank.withDesalter(new FluidView.Desalter(true, false, .05, 45.7, 7.6, .834))).desalting());
        assertEquals(List.of(meter("desalt_wash", "—", "%", "desalt_wash.hint"), meter("desalt_salt_in", "—", "PTB", "desalt_salt_in.hint"),
                meter("desalt_salt_out", "—", "PTB", "desalt_salt_out.hint"), meter("desalt_removed", "—", "%", "desalt_removed.hint")),
                meters.apply(tank.withDesalter(new FluidView.Desalter(false, false, null, null, null, null))).desalting());
        assertEquals(List.of(), meters.apply(tank).desalting());
    }

    /**
     * S5 of batch 2026-11-15-supercritical-fluids: contents that hold one dense fluid ({@link DeviceMeters#withDense}) name
     * its row in the phases, read "No interface" on a tank's level, and a pump's gas meter reads the head share M(α, p) on
     * the server's α at the suction pressure (carbon dioxide at 310 K, reduced density 0.6: α 0.896 at 74.05 bar, head share
     * 0.596); without the row it reads α as before.
     */
    @Test
    void denseContentsNameTheirRowLevelAndPumpHead() {
        var gas = state(7.405e6, 310, 1.0, 270, new double[]{0, 0, 1.0}, new double[][]{{0, 0}, {0, 0}, {6000, 0}}, 1.0);
        var tank = new FluidView.Tank(2, false, 0, 0, 1.0, 7.405e6, 7.41e6);
        var vessel = new DeviceMeters(new DeviceMeters.Data(Kind.RESERVOIR, new FluidView(2, 1, 0, 0, "FULL", gas, 0, List.of(), null, 1, List.of(), null, null, List.of(), tank), AXIS, WEIGHTS, true, null, false, List.of()),
                null, PhaseRatioBasis.VOLUME, TemperatureUnit.KELVIN, PressureUnit.KILOPASCAL, FlowRateUnit.PER_HOUR, true, T);
        assertFalse(vessel.level().dense());
        assertEquals(-1, vessel.phases().dense());
        assertTrue(vessel.withDense(2).level().dense(), "No interface");
        assertEquals(2, vessel.withDense(2).phases().dense());
        var pump = new FluidView.Pump(null, null, .896, 1, new FluidView.Curve(100 / 3600.0, 80, .70, 2950), null);
        var view = new FluidView(3, 1, 0, 0, "STEADY: flowing", gas, 5.0, List.of(), 2e5, 1, List.of(), null, null, List.of(), null, null, null, null, null, pump, null, null, null, null);
        var m = new DeviceMeters(new DeviceMeters.Data(Kind.PUMP, view, AXIS, WEIGHTS, true, null, false, List.of()), null, PhaseRatioBasis.MASS,
                TemperatureUnit.CELSIUS, PressureUnit.BAR, FlowRateUnit.PER_MINUTE, false, T);
        double head = com.wormzjl.icheme.science.machine.GasEntrainment.headShare(.896, 7.405e6);
        assertEquals(.596, head, .001);
        // Two-phase or unknown: the gas share, and with a centrifugal curve the head share beside it (P2 of batch
        // 2026-11-16-supercritical-followups, item 10; before P2 the page showed the gas share alone).
        assertEquals(new DeviceColumn.Suction("—", "—", "89.6", "100.0", "—", false, DeviceMeters.value(100 * head)), m.suction(), "two-phase or unknown: the gas share and the head share");
        assertEquals(new DeviceColumn.Suction("—", "—", DeviceMeters.value(100 * head), "100.0", "—", true), m.withDense(2).suction());
        // A pump with no centrifugal curve (a plunger pump, a set-flow pump) loses no head on one dense fluid: no reading (S8).
        var plunger = new FluidView.Pump(null, null, .896, 1, null, null);
        var other = new DeviceMeters(new DeviceMeters.Data(Kind.PUMP, new FluidView(3, 1, 0, 0, "STEADY: flowing", gas, 5.0, List.of(), 2e5, 1, List.of(), null, null, List.of(), null, null, null, null, null, plunger, null, null, null, null),
                AXIS, WEIGHTS, true, null, false, List.of()), null, PhaseRatioBasis.MASS, TemperatureUnit.CELSIUS, PressureUnit.BAR, FlowRateUnit.PER_MINUTE, false, T);
        assertEquals(new DeviceColumn.Suction("—", "—", "89.6", "100.0", "—"), other.suction(), "two-phase or unknown: the gas share, as before");
        assertEquals(new DeviceColumn.Suction("—", "—", "—", "100.0", "—"), other.withDense(2).suction());
    }

    /**
     * P2 of batch 2026-11-16-supercritical-followups, item 12: the "Dense" share's colour is the vapour's blended to the oil's
     * by the client's weight (0.648 at reduced density 0.8), the oil's own from 1; unknown weight or no dense row keeps the
     * row's colour; a pump on a gas-only or liquid-only supply shows no head share beside its gas.
     */
    @Test
    void theDenseSharesColourFollowsItsWeight() {
        var gas = state(7.405e6, 310, 1.0, 270, new double[]{0, 0, 1.0}, new double[][]{{6000, 0}, {0, 0}, {6000, 0}}, 1.0);
        var tank = new FluidView.Tank(2, false, 0, 0, 1.0, 7.405e6, 7.41e6);
        var vessel = new DeviceMeters(new DeviceMeters.Data(Kind.RESERVOIR, new FluidView(2, 1, 0, 0, "FULL", gas, 0, List.of(), null, 1, List.of(), null, null, List.of(), tank), AXIS, WEIGHTS, true, null, false, List.of()),
                null, PhaseRatioBasis.VOLUME, TemperatureUnit.KELVIN, PressureUnit.KILOPASCAL, FlowRateUnit.PER_HOUR, true, T);
        assertEquals(0, vessel.phases().denseColour(), "no dense row");
        assertEquals(0, vessel.withDense(2).phases().denseColour(), "a weight the client did not read");
        int vapour = DeviceColumn.PHASE_COLOURS[2], oil = DeviceColumn.PHASE_COLOURS[0];
        assertEquals(DenseLabel.blend(vapour, oil, .648), vessel.withDense(new DenseLabel.Reading(2, .648)).phases().denseColour());
        assertEquals(oil, vessel.withDense(new DenseLabel.Reading(0, 1)).phases().denseColour(), "from reduced density 1, the oil's own");
        var split = (com.wormzjl.icheme.client.gui.common.kit.Column.Split) ((com.wormzjl.icheme.client.gui.common.kit.Column.Group) DeviceColumn.phases(vessel.withDense(new DenseLabel.Reading(2, .648)).phases(), T)).rows().get(1);
        assertEquals(DenseLabel.blend(vapour, oil, .648), split.shares().get(2).colour(), "the share drawn");
        assertEquals(oil, split.shares().get(0).colour(), "the other rows keep theirs");
        for (double alpha : new double[]{0, 1}) {
            var pump = new FluidView.Pump(null, null, alpha, 1, new FluidView.Curve(100 / 3600.0, 80, .70, 2950), null);
            var view = new FluidView(3, 1, 0, 0, "STEADY: flowing", gas, 5.0, List.of(), 2e5, 1, List.of(), null, null, List.of(), null, null, null, null, null, pump, null, null, null, null);
            var m = new DeviceMeters(new DeviceMeters.Data(Kind.PUMP, view, AXIS, WEIGHTS, true, null, false, List.of()), null, PhaseRatioBasis.MASS,
                    TemperatureUnit.CELSIUS, PressureUnit.BAR, FlowRateUnit.PER_MINUTE, false, T);
            assertNull(m.suction().headShare(), "one phase at the suction (α " + alpha + "): no head share");
        }
    }

    @Test
    void aDrivenPumpReadsItsHeadEfficiencyInstrumentsSuctionAndDrive() {
        var state = state(150000, 323.15, 0.5, 500, new double[]{0, 0.5, 0}, new double[][]{{0, 0}, {0, 25000}, {0, 0}}, 0.5);
        var drive = new FluidView.Drive("MOTOR", 15000, 4, "RUNNING", 1480, false, 0.8, 10000);
        var pump = new FluidView.Pump(8.0, 3.0, null, 0.95, null, null);
        var view = new FluidView(3, 1, 0, 0, "STEADY: flowing", state, 5.0, List.of(), 300000.0, 1, List.of(), null, null, List.of(), null, null, null,
                drive, null, pump, null, null, null, null);
        var sensors = List.of(new Sensor.Reading(new UUID(0, 1), Sensor.Kind.PRESSURE, "pipe_sensor", 250000, 0, 0, 0, Instrument.Availability.AVAILABLE),
                new Sensor.Reading(new UUID(0, 2), Sensor.Kind.TEMPERATURE, "pipe_sensor", 320, 0, 0, 0, Instrument.Availability.UNAVAILABLE));
        var m = new DeviceMeters(new DeviceMeters.Data(Kind.PUMP, view, AXIS, WEIGHTS, true, null, false, sensors), null, PhaseRatioBasis.MASS,
                TemperatureUnit.CELSIUS, PressureUnit.BAR, FlowRateUnit.PER_MINUTE, false, T);
        // 323.15 K is 50.0 °C; the suction 1.5 bar; the throughput 5 kg/s of 500 kg holding 25 000 mol: 0.25 kmol/s, 15 kmol/min;
        // the pressure rise 3 bar. The drive's readings: the head 300 000 Pa / (1000 kg/m³ · 9.80665) = 30.59 m; the speed share
        // 80 %; the shaft power 10 kW; the efficiency, the fluid's 5 / 1000 · 300 000 = 1500 W over the shaft's 10 000 W, 15 %.
        // Then the instruments: a pressure probe at 2.5 bar, and a temperature probe that cannot read.
        assertEquals(List.of(meter("temperature", "50.0", "°C", null), meter("suction_pressure", "1.500000", "bar", null),
                meter("throughput", "15.0", "kmol/min", "throughput.hint"), meter("pressure_rise", "3.000000", "bar", null),
                meter("head", "30.6", "m", "head.hint"), meter("speed_share", "80.0", "%", null), meter("shaft_power", "10.0", "kW", null),
                meter("efficiency", "15.0", "%", "efficiency.hint"), meter("pressure_probe", "2.500000", "bar", null),
                meter("temperature_probe", "—", "", "reading.unavailable")), m.meters());
        // NPSH available 8 m and required 3 m, no gas read, 95 % health, no wear.
        assertEquals(new DeviceColumn.Suction("8.0", "3.0", "—", "95.0", "—"), m.suction());
        // The driver in one line with its rating, 15 kW, and its state with its speed.
        assertEquals(new DeviceColumn.Drive("drive_line[driver.motor, 15.0]", "drive_state[RUNNING, 1480]", true, false), m.drive());
        assertNull(m.power());
        assertNull(m.level());
        // The phases by mass: 25 000 mol of water at 0.018 kg/mol, 450 kg.
        var phases = m.phases();
        assertEquals("mass", phases.basis());
        assertArrayEquals(new double[]{0, 450, 0, 0}, phases.amounts(), 1e-9);
        assertEquals("phase_ratio.hint", phases.hint());
    }

    /** The meters are a builder's: no Minecraft class, and nothing of the screens. */
    @Test
    void aWallAndATrimReadAsTheirGroupsShowThem() {
        // Batch 2026-11-16-fouling-corrosion, WP4: a vessel at 72 % of its 3 mm allowance thinning at 0.4 mm/y by
        // sulfidation, 90 s of play left; a valve trim at 0.3 with 600 s of play left.
        var view = new FluidView(1, 1, 0, 0, "THIN WALL", null, 0, List.of())
                .withIntegrity(new FluidView.Integrity(.72, .4, "SULFIDATION", 90.0, "CHROME_STEEL"), new FluidView.Trim(.3, 600.0));
        var m = new DeviceMeters(new DeviceMeters.Data(Kind.RESERVOIR, view, AXIS, WEIGHTS, true, null, false, List.of()), null, PhaseRatioBasis.VOLUME,
                TemperatureUnit.KELVIN, PressureUnit.KILOPASCAL, FlowRateUnit.PER_SECOND, false, T);
        // Left: 100 (1 − 0.72) = 28.0 %; rate 0.4 mm/y; life 90 s / 60 = 1.5 min; the names from their lines under gui.icheme.
        assertEquals(new DeviceColumn.Wall("28.0", "0.4", "1.5", "mechanism.sulfidation", "metallurgy.chrome_steel"), m.wall(T));
        assertEquals(new DeviceColumn.Trim("30.0", "10.0"), m.trim());
        // While it does not thin: — for the life; a device with neither: no groups.
        var still = new FluidView(1, 1, 0, 0, "", null, 0, List.of()).withIntegrity(new FluidView.Integrity(0, 0, "", null, "CARBON_STEEL"), null);
        var s = new DeviceMeters(new DeviceMeters.Data(Kind.RESERVOIR, still, AXIS, WEIGHTS, true, null, false, List.of()), null, PhaseRatioBasis.VOLUME,
                TemperatureUnit.KELVIN, PressureUnit.KILOPASCAL, FlowRateUnit.PER_SECOND, false, T);
        assertEquals(new DeviceColumn.Wall("100.0", "0.0", "—", "—", "metallurgy.carbon_steel"), s.wall(T));
        assertNull(s.trim());
        var none = new DeviceMeters(new DeviceMeters.Data(Kind.RESERVOIR, new FluidView(1, 1, 0, 0, "", null, 0, List.of()), AXIS, WEIGHTS, true, null, false, List.of()),
                null, PhaseRatioBasis.VOLUME, TemperatureUnit.KELVIN, PressureUnit.KILOPASCAL, FlowRateUnit.PER_SECOND, false, T);
        assertNull(none.wall(T));
        assertNull(none.trim());
    }

    @Test
    void theWallAndTrimCrossInTheViewsJsonAndEveryNameHasItsLine() {
        var gson = new com.google.gson.Gson();
        var view = new FluidView(7, 2, 0, 0, "WEEPING", null, 0, List.of())
                .withIntegrity(new FluidView.Integrity(.93, 1.2, "SOUR_WATER", null, "STAINLESS_STEEL"), new FluidView.Trim(.5, 12.0));
        assertEquals(view, gson.fromJson(gson.toJson(view), FluidView.class));
        var plain = new FluidView(7, 2, 0, 0, "", null, 0, List.of());
        assertNull(gson.fromJson(gson.toJson(plain), FluidView.class).integrity());
        // Every mechanism and material has its name, and the groups their lines.
        var names = new HeatControlColumnTest.Recording("gui.icheme.");
        for (var mechanism : com.wormzjl.icheme.science.integrity.Mechanism.values()) names.get(DeviceMeters.mechanismKey(mechanism.name()));
        for (var material : com.wormzjl.icheme.science.integrity.Metallurgy.values()) names.get("metallurgy." + material.name().toLowerCase(java.util.Locale.ROOT));
        assertEquals(java.util.Set.of(), names.missing);
        var lines = new HeatControlColumnTest.Recording();
        DeviceColumn.integrity(new DeviceColumn.Wall("28.0", "0.4", "1.5", "Sulfidation", "Chrome steel"), lines);
        DeviceColumn.trim(new DeviceColumn.Trim("30.0", "10.0"), lines);
        assertEquals(java.util.Set.of(), lines.missing);
    }

    /**
     * Decision D16 of batch 2026-11-16-fouling-corrosion: a heat side's page reads the unit's overall UA right after its
     * duty, in kW/K (42 500 W/K: "42.5"), where the view carries one; none where it does not.
     */
    @Test
    void aHeatSideReadsItsUnitsUaAfterItsDuty() {
        var state = state(200000, 330, 0.002, 2.0, new double[]{0.002, 0, 0}, new double[][]{{20, 5}, {0, 0}, {0, 0}}, 0.002);
        var heat = new FluidView.Heat("EXCHANGER", "TUBE", true, 320, -1e6, null, null, null, null, null, .25);
        var view = new FluidView(1, 1, 0, 0, "STEADY: flowing", state, 2.0, List.of()).withHeat(heat.withFouling(2e-4).withConductance(42_500.0, 50_000.0));
        var meters = new DeviceMeters(new DeviceMeters.Data(Kind.HEAT_SIDE, view, AXIS, WEIGHTS, true, null, false, List.of()), null, PhaseRatioBasis.VOLUME,
                TemperatureUnit.KELVIN, PressureUnit.KILOPASCAL, FlowRateUnit.PER_SECOND, false, T).meters();
        var keys = meters.stream().map(DeviceColumn.Meter::key).toList();
        assertEquals(keys.indexOf("duty") + 1, keys.indexOf("ua"), "UA directly after Duty: " + keys);
        assertEquals(meter("ua", "42.5", "kW/K", "ua.hint"), meters.get(keys.indexOf("ua")));
        var none = new DeviceMeters(new DeviceMeters.Data(Kind.HEAT_SIDE, new FluidView(1, 1, 0, 0, "STEADY: flowing", state, 2.0, List.of()).withHeat(heat), AXIS, WEIGHTS, true, null, false, List.of()), null,
                PhaseRatioBasis.VOLUME, TemperatureUnit.KELVIN, PressureUnit.KILOPASCAL, FlowRateUnit.PER_SECOND, false, T).meters();
        assertTrue(none.stream().noneMatch(m -> m.key().equals("ua")), "no UA known, no meter");
    }

    /**
     * WP9 P2 of batch 2026-11-16-solute-reaction-system (owner's pick B): a vessel's Contents table from its view's contents,
     * in a fixed order with fixed units: the five oil rows, the pH with free water, an optional row only above 0. The key is
     * off where the vessel shows none (empty or gas alone) or a port's stream is shown; no tank, no key.
     */
    @Test
    void aVesselsContentsReadInFixedUnitsTheOptionalRowsOnlyAbove0() {
        java.util.function.BiFunction<FluidView.Contents, FluidView.Port, DeviceMeters> meters = (c, port) -> new DeviceMeters(new DeviceMeters.Data(Kind.RESERVOIR,
                new FluidView(2, 1, 0, 0, "FULL", null, 0, List.of(), null, 1, List.of(), null, null, List.of(), new FluidView.Tank(2, false, 0, 0, 4.0, 101325.0, 120000.0)).withContents(c),
                AXIS, WEIGHTS, true, null, false, List.of()), port, PhaseRatioBasis.MOLAR, TemperatureUnit.KELVIN, PressureUnit.KILOPASCAL, FlowRateUnit.PER_HOUR, true, T);
        // The medium crude with free water (WP9 P1's numbers): wt% to 0.01, mg/kg and PTB to 0.1, the pH to 0.01 with no unit;
        // resins 0 and no other optional row: none shown.
        var wet = meters.apply(new FluidView.Contents(1.5, 15.0, 40.0, 4.0, 0.0, null, null, null, null, 45.7, 2.56, true), null);
        assertEquals(List.of(meter("contents_sulfur", "1.50", "wt%", "contents_sulfur.hint"), meter("contents_nickel", "15.0", "mg/kg", "contents_nickel.hint"),
                meter("contents_vanadium", "40.0", "mg/kg", "contents_vanadium.hint"), meter("contents_asphaltenes", "4.00", "wt%", "contents_asphaltenes.hint"),
                meter("contents_salt", "45.7", "PTB", "contents_salt.hint"), meter("contents_ph", "2.56", "", "contents_ph.hint")), wet.contents());
        assertTrue(wet.contentsKey());
        assertNull(wet.contentsOff());
        assertTrue(wet.contentsStated());
        // Every optional row above 0, after the pH, in the table's order.
        var all = meters.apply(new FluidView.Contents(1.5, 15.0, 40.0, 4.0, 6.0, 0.4, 15.2, 0.8, 0.45, 45.7, 2.56, true), null).contents();
        assertEquals(List.of("contents_sulfur", "contents_nickel", "contents_vanadium", "contents_asphaltenes", "contents_salt", "contents_ph", "contents_resins",
                "contents_acid", "contents_hydrolysable", "contents_fines", "contents_cracked"), all.stream().map(DeviceColumn.Meter::key).toList());
        assertEquals(meter("contents_acid", "0.45", "mg/g", "contents_acid.hint"), all.get(7), "mg KOH per g, shown as mg/g");
        // A default-profile stock shows its numbers; the table says they are its defaults.
        var stock = meters.apply(new FluidView.Contents(1.5, 15.0, 40.0, 4.0, null, null, null, null, null, 45.7, null, false), null);
        assertEquals(5, stock.contents().size());
        assertFalse(stock.contentsStated());
        // Water alone: its pH alone.
        assertEquals(List.of(meter("contents_ph", "7.00", "", "contents_ph.hint")),
                meters.apply(new FluidView.Contents(null, null, null, null, null, null, null, null, null, null, 7.0, true), null).contents());
        // Empty or gas alone (no contents): the key off, saying why; a port's stream shown: off, saying where to read them.
        var empty = meters.apply(null, null);
        assertEquals(List.of(), empty.contents());
        assertEquals("contents.off", empty.contentsOff());
        var port = new FluidView.Port("INLET", 300.0, 101325.0, 1.0, new double[][]{{1, 0}, {0, 0}, {0, 0}}, new double[]{0.001, 0, 0});
        var shown = meters.apply(new FluidView.Contents(1.5, 15.0, 40.0, 4.0, null, null, null, null, null, 45.7, null, true), port);
        assertEquals(List.of(), shown.contents());
        assertEquals("contents.off_port", shown.contentsOff());
        // A generator (WP9 P4) has the key, with its own contents: the medium crude's assay; a generator of gas has it off.
        java.util.function.Function<FluidView.Contents, DeviceMeters> generator = c -> new DeviceMeters(new DeviceMeters.Data(Kind.GENERATOR,
                new FluidView(2, 1, 0, 0, "READY", null, 0, List.of()).withContents(c), AXIS, WEIGHTS, true, null, false, List.of()), null, PhaseRatioBasis.MOLAR,
                TemperatureUnit.KELVIN, PressureUnit.KILOPASCAL, FlowRateUnit.PER_HOUR, true, T);
        var crude = generator.apply(new FluidView.Contents(1.5, 15.0, 40.0, 4.0, null, null, null, null, null, 45.7, null, true));
        assertTrue(crude.contentsKey());
        assertNull(crude.contentsOff());
        assertEquals(List.of("1.50", "15.0", "40.0", "4.00", "45.7"), crude.contents().stream().map(DeviceColumn.Meter::value).toList());
        assertEquals("contents.off", generator.apply(null).contentsOff());
        // A device that is no tank has no key.
        var pipe = new DeviceMeters(new DeviceMeters.Data(Kind.PIPE, new FluidView(2, 1, 0, 0, "FULL", null, 0, List.of()), AXIS, WEIGHTS, true, null, false, List.of()),
                null, PhaseRatioBasis.MOLAR, TemperatureUnit.KELVIN, PressureUnit.KILOPASCAL, FlowRateUnit.PER_HOUR, true, T);
        assertFalse(pipe.contentsKey());
    }

    @Test
    void theMetersNameNoMinecraftClass() throws Exception {
        var source = Files.readString(Path.of("src/main/java/com/wormzjl/icheme/client/gui/common/DeviceMeters.java"));
        for (var word : List.of("net.minecraft", "com.mojang", "gui.screens", "FluidNetwork")) assertFalse(source.contains(word), word);
    }
}
