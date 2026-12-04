package com.wormzjl.icheme.science.flowsheet.sizing;

import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.ProcessUnit;
import com.wormzjl.icheme.science.equipment.UnitDesign;
import com.wormzjl.icheme.science.equipment.design.UnitRatings;
import com.wormzjl.icheme.science.machine.Npsh;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * S2's unit gate (batch 2026-11-02-process-simulator, {@code SIZING_PLAN.md} sections 3.4, 3.5 and 3.10), on loads by hand. Per class:
 * Auto's size holds, one step down fails, a Fixed size reads the same limits; each tile's proposal at both sides of its limit; what
 * the constructor refuses is red and no exception. {@link SheetSizingTest} holds the loads a run gives.
 */
final class UnitSizingTest {
    private static LineSizing.Carried liquid(double mass, double density, double viscosity) {
        return new LineSizing.Carried(mass, mass / density, density, viscosity, 100, null);
    }

    // ---- Pumps ----

    private static final PumpSizing.Load PUMP = new PumpSizing.Load(731, 71, 204.5, 80.4);

    /** Auto takes the smallest bore whose rated flow holds the design flow with its 20 % spare first: 877.2 m³/h for 731, so 0.35 m (0.30 m holds 763). */
    @Test void aPumpTakesTheSmallestDischargeWhoseRatedFlowFits() {
        var choice = PumpSizing.auto(PUMP);
        assertEquals(new PumpSizing.Size(.35), choice.size());
        assertEquals(Lamp.GREEN, choice.rating().lamp());
        assertEquals(PumpSizing.rate(PUMP, choice.size()), choice.rating(), "Fixed reads the same limits");
        var down = PumpSizing.rate(PUMP, new PumpSizing.Size(.25));
        assertEquals(Lamp.YELLOW, down.lamp(), "one step down");
        assertSame(Limit.PUMP_RATED, down.closest().limit());
    }

    /**
     * A sized pump is built with its duty (PUMP_DRIVE_FLOW_REVIEW.md, option B): rated at its bore's flow, at the head for which
     * its curve ({@link com.wormzjl.icheme.science.plant.machine.MachineRatings}) gives the design head at the design flow. The
     * bore stays the size's; no duty, or a design point outside the pump design's ranges, gives the bore-only shape.
     */
    @Test void aSizedPumpIsBuiltWithItsDuty() {
        var load = new PumpSizing.Load(731, 71, 204.5, 80.4, 850);
        for (double d : new double[]{.3, .35}) {
            var size = new PumpSizing.Size(d);
            var shape = PumpSizing.built(size, PumpSizing.Duty.of(PumpSizing.rate(load, size)));
            assertNotNull(shape);
            assertEquals(d, shape.diameter(), 1e-12, "the bore stays the size's");
            assertEquals(UnitRatings.pumpFlow(d), shape.duty().flow(), 1e-9, "rated at its bore's flow");
            var control = (com.wormzjl.icheme.science.fluid.network.FlowControl.Machine) com.wormzjl.icheme.science.plant.machine.MachineRatings.machineControl(shape);
            var law = (com.wormzjl.icheme.science.machine.CentrifugalPump) control.law();
            assertEquals(71, law.head(731 / 3600., 1), 1e-9, d + " m: the design head at the design flow");
        }
        var size = new PumpSizing.Size(.35);
        assertEquals(size.shape(), PumpSizing.built(size, null), "no duty: the bore-only shape");
        assertEquals(size.shape(), PumpSizing.built(size, new PumpSizing.Duty(731, 3400, Double.NaN, 3.3, Double.NaN)), "a head over the design's 3,000 m (rated 3,108 m): the bore-only shape");
        assertNotEquals(size.shape(), PumpSizing.built(size, new PumpSizing.Duty(731, 400, Double.NaN, 3.3, Double.NaN)), "400 m: two stages, built (before WP7 step 2, over 300 m: the bore-only shape)");
        assertEquals(size.shape(), PumpSizing.built(size, new PumpSizing.Duty(731, 2, Double.NaN, 3.3, Double.NaN)), "a head under the design's 5 m: the bore-only shape");
    }

    /**
     * The PUMP_HEAD row is the casing's own range (WP7 of batch 2026-11-27-port-lines-and-desalter-unit): the design head against
     * the casing's top rated head times its curve's share at the design flow. So it is green exactly where the pump is built
     * rated for that head, and red exactly where the built shape falls back to the bore only.
     */
    @Test void aPumpsHeadRowIsTheCasingsRange() {
        for (double d : new double[]{.1, .35, .6})
            for (double q : new double[]{.7, 1, 1.2}) {
                var size = new PumpSizing.Size(d);
                double flow = q * UnitRatings.pumpFlow(d), share = PumpSizing.share(size, flow), top = UnitRatings.PUMP_MAX_HEAD * share;
                String at = d + " m at q " + q;
                var under = PumpSizing.rate(new PumpSizing.Load(flow, top * (1 - 1e-6), 204.5, null, 850), size);
                assertTrue(under.reading(Limit.PUMP_HEAD).met(), at + ": just under the casing's top");
                assertEquals(top, under.reading(Limit.PUMP_HEAD).high(), 1e-9, at + ": the bound is the top times the curve's share");
                var built = PumpSizing.built(size, PumpSizing.Duty.of(under));
                assertNotEquals(size.shape(), built, at + ": built with its duty");
                assertEquals(UnitRatings.PUMP_MAX_HEAD * (1 - 1e-6), built.duty().head(), 1e-6, at + ": rated just under 3,000 m");
                var over = PumpSizing.rate(new PumpSizing.Load(flow, top * (1 + 1e-6), 204.5, null, 850), size);
                assertFalse(over.reading(Limit.PUMP_HEAD).met(), at + ": just over the casing's top");
                assertEquals(Lamp.RED, over.lamp(), at);
                assertEquals(size.shape(), PumpSizing.built(size, PumpSizing.Duty.of(over)), at + ": the bore-only shape");
            }
        assertEquals(1.0945, PumpSizing.share(new PumpSizing.Size(.35), .7 * UnitRatings.pumpFlow(.35)), 1e-9, "the curve's share at q = 0.7");
        assertEquals(1.0938, PumpSizing.share(new PumpSizing.Size(.35), 730), 1e-4, "the charge pump's 730 of 1,039 m³/h");
        assertEquals(.922, PumpSizing.share(new PumpSizing.Size(.35), 1.2 * UnitRatings.pumpFlow(.35)), 1e-9, "the curve's share at q = 1.2");
    }

    /**
     * Auto's type still reads the bare in-line pump's 2 MPa as head of the reference liquid through {@link PumpSizing.Load#of}:
     * the PUMP_HEAD row's value is metres since WP7 of batch 2026-11-27-port-lines-and-desalter-unit, and a load that read it
     * as pascals would stand at 0.03 m and take a plunger pump at every small flow.
     */
    @Test void aLoadsMostHeadIsTheBarePumpsRiseAsHead() {
        var catalog = com.wormzjl.icheme.science.material.MaterialCatalog.bundled();
        String pack = com.wormzjl.icheme.science.fluid.thermo.FluidMaterialCatalog.NETWORK_PACKAGE;
        var model = com.wormzjl.icheme.science.material.MaterialRuntime.with(catalog, pack, () -> com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics.forNetwork(catalog, pack));
        var thermo = new com.wormzjl.icheme.science.flowsheet.FlowThermo(model, catalog, pack, () -> {
        });
        double[] water = new double[model.components().size()];
        water[water.length - 1] = 1;
        var liquid = thermo.atTemperature(300, 2e5, water, com.wormzjl.icheme.science.fluid.state.SolidInventory.EMPTY);
        double g = com.wormzjl.icheme.science.fluid.network.PassiveStepSolver.GRAVITY, density = 1000;
        for (double[] at : new double[][]{{10, 300}, {50, 80}}) {
            var suction = new LineSizing.Line(null, at[0] / 3600 * density, at[0] / 3600, density, 1e-3, 2e5, 10, .05, 3, null);
            var load = PumpSizing.Load.of(suction, new LineSizing.Size(.05, 1), liquid, at[1] * density * g, null, thermo);
            assertEquals(2e6 / (model.pumpReferenceDensity() * g), load.mostHead(), 1e-9, "204.5 m: the 2 MPa of the reference liquid");
            assertEquals(at[1], load.head(), 1e-9);
            assertSame(at[1] > 204.5 ? UnitType.PLUNGER : UnitType.CENTRIFUGAL_PUMP, PumpSizing.type(load), at[0] + " m³/h at " + at[1] + " m");
        }
    }

    /** A bore's rated flow gives the same bore back on every grid size: the built shape keeps its size's discharge. */
    @Test void everyPumpBoreIsTheBoreOfItsRatedFlow() {
        for (double d : UnitSize.grid(EquipmentShape.Kind.PUMP))
            assertEquals(d, UnitRatings.pumpDischarge(UnitRatings.pumpFlow(d)), 1e-12, d + " m");
    }

    /**
     * The 65 and 80 mm discharges (batch 2026-12-04-test-world-pump-control, owner P2): the test world's wash duty, 31.7 m³/h,
     * takes 65 mm at 88.5 % of its 35.8 m³/h (50 mm ran it at 149 %, 100 mm at 37 %). Every duty from 15 to 159 m³/h (125 mm, owner D2, closes 101.8 to 133.6) now finds a
     * casing inside API 610's 70 to 120 %; the boundaries of 65 and 80 mm fall where their bands and the 20 % spare put them.
     */
    @Test void theIntermediateBoresKeepEverySmallDutyInsideItsRatedBand() {
        var wash = PumpSizing.auto(new PumpSizing.Load(31.7, 71, 204.5, null));
        assertEquals(new PumpSizing.Size(.065), wash.size());
        assertEquals(Lamp.GREEN, wash.rating().lamp());
        assertEquals(88.5, wash.rating().reading(Limit.PUMP_RATED).value(), .1);
        // flow, m³/h -> the bore Auto takes: 50 mm to 25 m³/h, 65 mm from 26 (with its spare) to 36, 80 mm from 40 to 55, 100 mm from 60.
        double[][] picks = {{22, .05}, {25, .05}, {26, .065}, {36, .065}, {38, .065}, {40, .08}, {50, .08}, {55, .08}, {60, .1}, {90, .1}, {95, .125}, {130, .125}, {135, .15}};
        for (var pick : picks)
            assertEquals(new PumpSizing.Size(pick[1]), PumpSizing.auto(new PumpSizing.Load(pick[0], 71, 204.5, null)).size(), pick[0] + " m³/h");
        for (double flow = 15; flow <= 159; flow += .5) {
            var choice = PumpSizing.auto(new PumpSizing.Load(flow, 71, 204.5, null));
            assertEquals(Lamp.GREEN, choice.rating().lamp(), flow + " m³/h at " + choice.size());
            assertTrue(choice.rating().reading(Limit.PUMP_RATED).met(), flow + " m³/h at " + choice.size());
        }
    }

    @Test void aPumpsWorldLimitsAreRed() {
        var size = new PumpSizing.Size(.3);
        // At 52 times its rated flow the pump's NPSH3 is the closest row; the world's flow row is red too.
        assertFalse(PumpSizing.rate(new PumpSizing.Load(40000, 71, 204.5, 80.), size).reading(Limit.PUMP_FLOW).met());
        assertEquals(Lamp.RED, PumpSizing.rate(new PumpSizing.Load(40000, 71, 204.5, 80.), size).lamp());
        // Over the casing's 3,000 m times its curve's 1.0149 at 731 of 763 m³/h, 3,044.7 m (WP7 step 2: 304.5 m at a 300 m top,
        // where 320 m was red): 210 m was red against 204.5 m before WP7 of batch 2026-11-27-port-lines-and-desalter-unit, and
        // 320 m, two stages, is met now.
        assertEquals(Lamp.RED, PumpSizing.rate(new PumpSizing.Load(731, 3100, 204.5, 80.), size).lamp());
        assertTrue(PumpSizing.rate(new PumpSizing.Load(731, 320, 204.5, 80.), size).reading(Limit.PUMP_HEAD).met(), "320 m: under 3,044.7 m");
        assertTrue(PumpSizing.rate(new PumpSizing.Load(731, 210, 204.5, 80.), size).reading(Limit.PUMP_HEAD).met(), "210 m: under 3,044.7 m");
        // Owner decision D21 and option O4: the pump built at 0.3 m (763 m³/h at 1000 rpm, NPSH3_r 3.04 m) needs 2.89 m at 731 m³/h,
        // so it starves under 0.85 of that and the margin row asks for 1 m more.
        double required = PumpSizing.requiredNpsh(size, 731, 71);
        assertEquals(2.889, required, .005);
        assertEquals(Lamp.RED, PumpSizing.rate(new PumpSizing.Load(731, 71, 204.5, 0.), size).lamp(), "NPSH on 0 misses");
        assertEquals(Lamp.RED, PumpSizing.rate(new PumpSizing.Load(731, 71, 204.5, .85 * required - .01), size).lamp(), "under the world's floor");
        assertEquals(Lamp.YELLOW, PumpSizing.rate(new PumpSizing.Load(731, 71, 204.5, .85 * required + .01), size).lamp(), "over the floor, under the margin");
        assertEquals(Lamp.YELLOW, PumpSizing.rate(new PumpSizing.Load(731, 71, 204.5, required + .99), size).lamp());
        assertEquals(Lamp.GREEN, PumpSizing.rate(new PumpSizing.Load(731, 71, 204.5, required + 1), size).lamp(), "NPSH3 plus 1 m meets it");
        var small = new PumpSizing.Size(.05);
        assertEquals(Npsh.rated(UnitRatings.pumpFlow(.05) / 3600, 2950, 1).required(20 / 3600.), PumpSizing.requiredNpsh(small, 20, 71), 1e-12,
                "a small pump at the 2-pole speed, as before");
    }

    /**
     * A sized pump is built at its design speed (owner decision D21; PUMP_SPEED_SHUT_VALVE_REVIEW.md): the duty speed that keeps its
     * rated NPSH3 at most 3.3 m, rounded down to the constructor's 100 rpm grid, a base speed only below the 2-pole speed. The
     * world's law of the built shape has that speed and that NPSH3, and the sizer's NPSH rows read the same law at the design flow.
     */
    /**
     * A pump of more than one stage is built at 2 poles with no base speed (owner, 2026-11-27, "2-pole speed"; WP7 step 2), and
     * its NPSH3 is its law's there: the hydrotreater's charge, 300 m³/h at 2,719 m in the 0.25 m bore (rated 2,411 m, 9 stages),
     * needs 10.09 m at its rated flow where one stage at 1,200 rpm needs 3.04 m. One stage keeps D21.
     */
    @Test void aPumpOfMoreThanOneStageIsBuiltAtTwoPoles() {
        var size = new PumpSizing.Size(.25);
        double share = PumpSizing.share(size, 300), rated = 2719.2 / share;
        assertEquals(2410.6, rated, .5, "the rated head");
        assertEquals(9, UnitRatings.stages(rated));
        var shape = PumpSizing.built(size, new PumpSizing.Duty(300, 2719.2, Double.NaN, 3.3, Double.NaN));
        assertNotEquals(size.shape(), shape, "built with its duty");
        assertEquals(2, shape.duty().poles());
        assertEquals(0, shape.duty().baseSpeed(), 0, "no base speed");
        assertEquals(2950, com.wormzjl.icheme.science.equipment.UnitDesign.designSpeed(shape), 0);
        double ratedFlow = UnitRatings.pumpFlow(.25) / 3600;
        assertEquals(10.09, Npsh.rated(ratedFlow, 2950), .01);
        assertEquals(Npsh.rated(ratedFlow, 2950, 1).required(300 / 3600.), PumpSizing.requiredNpsh(size, 300, 2719.2), 1e-12, "the law's NPSH3 at 2 poles");
        assertEquals(Npsh.rated(ratedFlow, 1200, 1).required(300 / 3600.), PumpSizing.requiredNpsh(size, 300, 200), 1e-12, "one stage at 1,200 rpm (D21)");
        assertEquals(1, UnitRatings.stages(300), "300 m: one stage");
        assertEquals(2, UnitRatings.stages(300.001));
        assertEquals(10, UnitRatings.stages(3000));
        // Above the largest motor (20 MW) the sizer does not throw: its motor reads NaN.
        var big = new PumpSizing.Size(.6);
        var duty = PumpSizing.duty(new PumpSizing.Load(.9 * UnitRatings.pumpFlow(.6), 2900, 204.5, null, 850), big);
        System.out.printf(java.util.Locale.ROOT, "MULTISTAGE_MOTOR 0.6 m at 2,900 m: shaft %.0f kW, motor %s%n", duty.shaft() / 1e3, duty.motor());
        assertTrue(Double.isNaN(duty.motor()), "no motor above 20 MW");
    }

    /**
     * The hydrotreater's charge as the sheet sizes it (WP7 step 3 of batch 2026-11-27-port-lines-and-desalter-unit): 300 m³/h of a
     * 750.7 kg/m³ liquid raised 20.0 MPa, its load taken from its stream and its rise by {@link PumpSizing.Load#of}, through Auto to the
     * built shape. The stream is water at 300 K (the load reads its density from the suction line, 750.7 kg/m³, and its head from the
     * rise); its 15 m of NPSH available is set on the load, since {@code Load.of} reads it from the stream's vapour pressure.
     * Auto picks the 0.20 m bore, not step 2's 0.25 m: 300 m³/h is 56.6 % of the 0.25 m bore's 530 m³/h, under PUMP_RATED's 70 % (a SHOULD
     * row, its only miss), so the spare-first search settles on the 0.20 m bore at 88.4 % of its 339 m³/h. There every MUST row is met and
     * it builds: 9 stages at 2 poles, the barrel. At 80 m³/h a plunger pump.
     */
    @Test void theHydrotreaterChargeIsSizedFromItsStreamToABarrel() {
        var catalog = com.wormzjl.icheme.science.material.MaterialCatalog.bundled();
        String pack = com.wormzjl.icheme.science.fluid.thermo.FluidMaterialCatalog.NETWORK_PACKAGE;
        var model = com.wormzjl.icheme.science.material.MaterialRuntime.with(catalog, pack, () -> com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics.forNetwork(catalog, pack));
        var thermo = new com.wormzjl.icheme.science.flowsheet.FlowThermo(model, catalog, pack, () -> {
        });
        double[] water = new double[model.components().size()];
        water[water.length - 1] = 1;
        var liquid = thermo.atTemperature(300, 2e5, water, com.wormzjl.icheme.science.fluid.state.SolidInventory.EMPTY);
        double density = 750.7, g = com.wormzjl.icheme.science.fluid.network.PassiveStepSolver.GRAVITY;
        var suction = new LineSizing.Line(null, 300 / 3600. * density, 300 / 3600., density, 1e-3, 2e5, 10, .05, 3, null);
        var streams = PumpSizing.Load.of(suction, new LineSizing.Size(.2, 1), liquid, 20.0e6, null, thermo);
        assertEquals(300, streams.flow(), 1e-9);
        assertEquals(20.0e6 / (density * g), streams.head(), 1e-9, "2,716.7 m");
        assertEquals(204.5, streams.mostHead(), .05);
        var load = new PumpSizing.Load(streams.flow(), streams.head(), streams.mostHead(), 15., density);
        assertSame(UnitType.CENTRIFUGAL_PUMP, PumpSizing.type(load), "300 m³/h: over the plunger models' 100 m³/h");
        var choice = PumpSizing.auto(load);
        var spared = PumpSizing.rate(load, new PumpSizing.Size(.25));
        for (var reading : spared.readings())
            assertEquals(reading.limit() != Limit.PUMP_RATED, reading.met(), "0.25 m misses only PUMP_RATED: " + reading);
        assertEquals(new PumpSizing.Size(.2), choice.size(), "the 0.20 m bore, at 88.4 % of its rated flow");
        assertTrue(choice.rating().settled(), "every row met at 0.20 m");
        for (var reading : choice.rating().readings())
            if (reading.limit().kind() == Limit.Kind.MUST) assertTrue(reading.met(), "a MUST row met: " + reading);
        var size = choice.size();
        double share = PumpSizing.share(size, 300);
        var head = choice.rating().reading(Limit.PUMP_HEAD);
        assertTrue(head.met());
        assertEquals(load.head(), head.value(), 1e-9);
        assertEquals(3000 * share, head.high(), 1e-9, "the casing's 3,000 m times its curve's share");
        double required = PumpSizing.requiredNpsh(size, 300, load.head());
        assertEquals(Npsh.rated(UnitRatings.pumpFlow(.2) / 3600, 2950, 1).required(300 / 3600.), required, 1e-12, "the 2-pole NPSH3 at 300 m³/h");
        var npsh = choice.rating().reading(Limit.PUMP_NPSH);
        assertEquals(15, npsh.value(), 0);
        assertEquals(required + Limit.PUMP_NPSH.value(), npsh.low(), 1e-12);
        assertTrue(npsh.met(), "15 m against " + npsh.low());
        var starved = PumpSizing.rate(new PumpSizing.Load(load.flow(), load.head(), load.mostHead(), 5., density), size);
        assertEquals(Lamp.RED, starved.lamp(), "5 m available");
        var duty = PumpSizing.Duty.of(choice.rating());
        assertNotNull(duty);
        var shape = PumpSizing.built(size, duty);
        assertNotNull(shape);
        assertNotEquals(size.shape(), shape, "built with its duty");
        assertEquals(2, shape.duty().poles());
        assertEquals(0, shape.duty().baseSpeed(), 0, "no base speed");
        assertEquals(2950, UnitDesign.designSpeed(shape), 0);
        assertEquals(load.head() / share, shape.duty().head(), 1e-9);
        assertEquals(9, UnitRatings.stages(shape.duty().head()));
        assertEquals(".barrel", UnitDesign.of(EquipmentShape.Kind.PUMP).variant(shape));
        // The sizer's shaft is rho g Q H over the best efficiency at 300 m3/h; step 2's 2,283 kW is the world law's at the design point.
        assertTrue(Double.isFinite(duty.motor()) && duty.motor() >= Math.max(duty.shaft(), 2283e3), "a motor at or above both shafts: " + duty.motor());
        System.out.printf(java.util.Locale.ROOT, "WP7_3_SHEET bore=%.2f m head=%.1f m share=%.4f rated=%.1f m stages=%d stage=%.1f m npsh3=%.3f m floor=%.3f m shaft=%.0f kW motor=%.0f kW lamp=%s starved=%s%n",
                size.discharge(), load.head(), share, shape.duty().head(), UnitRatings.stages(shape.duty().head()), shape.duty().head() / 9, required, Npsh.BREAKDOWN * required,
                duty.shaft() / 1e3, duty.motor() / 1e3, choice.rating().lamp(), starved.closest());
        var small = new PumpSizing.Load(80, load.head(), load.mostHead(), 15., density);
        assertSame(UnitType.PLUNGER, PumpSizing.type(small), "80 m³/h: within the plunger models, over the casing's 204.5 m");
    }

    @Test void aSizedPumpIsBuiltAtItsDesignSpeed() {
        assertEquals(1000, PumpSizing.builtSpeed(.203), 0, "0.203 m³/s: duty speed 1086 rpm, built at 1000");
        assertEquals(1086.8, Npsh.dutySpeed(.203, 2950), .1);
        assertEquals(2.95, Npsh.rated(.203, 1000), .01, "its rated NPSH3");
        assertEquals(2950, PumpSizing.builtSpeed(.01), 0, "a small pump keeps the 2-pole speed");
        for (double d : UnitSize.grid(EquipmentShape.Kind.PUMP)) {
            var size = new PumpSizing.Size(d);
            double rated = UnitRatings.pumpFlow(d), design = .9 * rated;
            var load = new PumpSizing.Load(design, 60, 204.5, 50., 850);
            var rating = PumpSizing.rate(load, size);
            var shape = PumpSizing.built(size, PumpSizing.Duty.of(rating));
            if (shape == null || shape.equals(size.shape())) continue;
            double speed = com.wormzjl.icheme.science.equipment.UnitDesign.designSpeed(shape);
            assertEquals(PumpSizing.builtSpeed(rated / 3600), speed, 0, d + " m: built at its design speed");
            assertEquals(speed < 2950 ? speed : 0, shape.duty().baseSpeed(), 0, d + " m: a base speed only below the 2-pole speed");
            assertEquals(0, speed % 100 == 0 || speed == 2950 ? 0 : 1, d + " m: on the constructor's grid, " + speed);
            var law = (com.wormzjl.icheme.science.machine.CentrifugalPump) ((com.wormzjl.icheme.science.fluid.network.FlowControl.Machine)
                    com.wormzjl.icheme.science.plant.machine.MachineRatings.machineControl(shape)).law();
            assertEquals(speed, law.ratedSpeed(), 0, d + " m: the world's law turns at it");
            assertTrue(law.npsh(1).ratedNpsh3() <= Npsh.DUTY_NPSH3 + 1e-9, d + " m: rated NPSH3 " + law.npsh(1).ratedNpsh3());
            assertEquals(60, law.head(design / 3600, 1), 1e-9, d + " m: the design head at the design flow");
            assertEquals(law.npsh(1).required(design / 3600), PumpSizing.Duty.of(rating).npsh(), 1e-12, d + " m: the duty's NPSH3 is the law's");
            assertEquals(law.npsh(1).required(design / 3600) + Limit.PUMP_NPSH.value(), rating.reading(Limit.PUMP_NPSH).low(), 1e-12,
                    d + " m: the PUMP_NPSH row reads the law's NPSH3");
            assertEquals(Npsh.BREAKDOWN * law.npsh(1).required(design / 3600), rating.reading(Limit.PUMP_NPSH_WORLD).low(), 1e-12,
                    d + " m: the world's row reads the law's breakdown NPSH");
        }
    }

    /**
     * S5 of batch 2026-11-15-supercritical-fluids (owner 2026-11-16, decision 3): a pump on a dense suction reads its reduced
     * density against 0.86, a SHOULD row (pumps run carbon dioxide down to 400 kg/m³); any other suction reads no such row, so
     * its sheet is unchanged.
     */
    @Test void aPumpOnADenseSuctionReadsItsDensity() {
        var size = new PumpSizing.Size(.3);
        assertNull(PumpSizing.rate(PUMP, size).reading(Limit.PUMP_DENSITY), "no row on a liquid");
        var light = PumpSizing.rate(new PumpSizing.Load(731, 71, 204.5, 80.4, Double.NaN, Double.POSITIVE_INFINITY, true, .8), size);
        assertEquals(Lamp.YELLOW, light.lamp(), "lighter than a pump's range");
        assertSame(Limit.PUMP_DENSITY, light.closest().limit());
        assertEquals(.8, light.reading(Limit.PUMP_DENSITY).value(), 0);
        var dense = PumpSizing.rate(new PumpSizing.Load(731, 71, 204.5, 80.4, Double.NaN, Double.POSITIVE_INFINITY, true, 1.2), size);
        assertEquals(Lamp.GREEN, dense.lamp());
        assertTrue(dense.reading(Limit.PUMP_DENSITY).met());
        assertEquals(Limit.Kind.SHOULD, Limit.PUMP_DENSITY.kind());
        assertEquals(.86, Limit.PUMP_DENSITY.value(), 0);
    }

    /** W8 (batch 2026-11-03-rotating-machinery, D43): the duty a column's door reads, the plan's worked example: 100 m³/h of water at 80 m. */
    @Test void aPumpsRatingCarriesItsDuty() {
        var load = new PumpSizing.Load(100, 80, 204.5, null, 1000);
        var duty = PumpSizing.Duty.of(PumpSizing.rate(load, new PumpSizing.Size(.1)));
        assertNotNull(duty);
        assertEquals(100, duty.flow(), 0);
        assertEquals(80, duty.head(), 0);
        assertEquals(31.1e3, duty.shaft(), .1e3, "21.8 kW hydraulic at Corripio's 0.70");
        assertEquals(3.668, duty.npsh(), .001, "the 0.1 m pump (84.8 m³/h at 2950 rpm, NPSH3_r 2.97 m) at 118 % of its rated flow");
        assertEquals(45e3, duty.motor(), 0, "1.2 × 31.1 kW = 37.4 kW: the next standard motor is 45 kW");
        var dry = PumpSizing.Duty.of(PumpSizing.rate(PUMP, new PumpSizing.Size(.3)));
        assertNotNull(dry);
        assertTrue(Double.isNaN(dry.shaft()) && Double.isNaN(dry.motor()), "no density, no shaft power");
        assertNull(PumpSizing.Duty.of(Rating.NONE));
    }

    @Test void aPumpWithNoHeightReadsNoNpshAtAll() {
        var rating = PumpSizing.rate(new PumpSizing.Load(731, 71, 204.5, null), new PumpSizing.Size(.3));
        assertNull(rating.reading(Limit.PUMP_NPSH));
        assertNull(rating.reading(Limit.PUMP_NPSH_WORLD));
    }

    @Test void aSizeTheConstructorRefusesIsRedAndNoException() {
        var rating = PumpSizing.rate(PUMP, new PumpSizing.Size(.33));
        assertEquals(Lamp.RED, rating.lamp());
        assertSame(Limit.UNIT_SHAPE, rating.closest().limit());
        assertFalse(rating.reading(Limit.PUMP_RATED).limit().rank() == Limit.Rank.QUIET, "its other rows still read");
    }

    @Test void noFlowNoSizeNoLamp() {
        assertNull(PumpSizing.auto(PumpSizing.Load.NONE).size());
        assertEquals(Lamp.NONE, PumpSizing.rate(PumpSizing.Load.NONE, new PumpSizing.Size(.3)).lamp());
        assertNull(DrumSizing.auto(DrumSizing.Load.NONE, null).size());
        assertNull(TankSizing.auto(TankSizing.Load.NONE, null).size());
        assertNull(CompressorSizing.auto(CompressorSizing.Load.NONE, null).size());
        assertNull(HeaterSizing.auto(new HeaterSizing.Load(0, null), null).size());
        assertNull(ExchangerSizing.auto(null).size());
        assertNull(AirCoolerSizing.auto(null).size());
    }

    // ---- Exchangers ----

    private static ExchangerSizing.Load exchanger(double needed, LineSizing.Carried tube, LineSizing.Carried shell, Limit shellDrop) {
        return new ExchangerSizing.Load(false, tube, shell, Limit.EXCHANGER_DROP_LIQUID, shellDrop, needed, 2e7, 80, 45, 45, null, null);
    }

    private static List<ExchangerSizing.Size> exchangers() {
        var sizes = new ArrayList<ExchangerSizing.Size>();
        for (int shells = 1; shells <= 6; shells++)
            for (double shell = .5; shell <= 2.5; shell += .25)
                for (int tubes = Math.max(2, (int) Math.ceil(3 * shell - 1e-9)); tubes <= 12; tubes++) sizes.add(new ExchangerSizing.Size(false, shells, shell, tubes));
        return sizes;
    }

    private static final ExchangerSizing.Load E_101 = exchanger(440, liquid(180, 760, 3e-4), liquid(100, 720, 8e-4), Limit.EXCHANGER_DROP_LIQUID);

    @Test void anExchangerTakesTheFewestShellsThenTheLeastSurface() {
        var choice = ExchangerSizing.auto(E_101);
        var size = choice.size();
        assertEquals(Lamp.GREEN, choice.rating().lamp());
        assertEquals(ExchangerSizing.rate(E_101, size), choice.rating(), "Fixed reads the same limits");
        for (var other : exchangers()) {
            boolean smaller = other.shells() < size.shells() || other.shells() == size.shells() && other.surface() < size.surface();
            if (smaller && other.surface() >= SPARE * E_101.needed()) assertNotEquals(Lamp.GREEN, ExchangerSizing.rate(E_101, other).lamp(), other.toString());
        }
    }

    @Test void underTheNeedFailsItsSurface() {
        var size = exchangers().stream().filter(other -> other.surface() < E_101.needed() && ExchangerSizing.rate(E_101, other).reading(Limit.UNIT_SHAPE).met())
                .max(java.util.Comparator.comparingDouble(ExchangerSizing.Size::surface)).orElseThrow();
        var down = ExchangerSizing.rate(E_101, size);
        assertEquals(Lamp.RED, down.lamp());
        assertSame(Limit.EXCHANGER_SURFACE, down.closest().limit());
    }

    /** A gas shell needs a wide bundle: enlarge it before paying for parallel shells, even past the surface advisory. */
    @Test void excessSurfaceDoesNotForceParallelShells() {
        var tube = liquid(100, 900, 1e-3);
        var shell = liquid(50, 12, 1.5e-5);
        var noCap = exchanger(1, tube, shell, Limit.EXCHANGER_DROP_GAS);
        double least = exchangers().stream().filter(size -> size.shells() == 1 && ExchangerSizing.rate(noCap, size).readings().stream().filter(reading -> reading.limit() != Limit.EXCHANGER_OVER_NEED).allMatch(Reading::met)).mapToDouble(ExchangerSizing.Size::surface).min().orElseThrow();
        var load = exchanger(least / 2.2, tube, shell, Limit.EXCHANGER_DROP_GAS);
        var choice = ExchangerSizing.auto(load);
        assertEquals(Lamp.YELLOW, choice.rating().lamp());
        assertEquals(1, choice.size().shells());
        assertTrue(choice.size().surface() > 2 * load.needed());
        assertTrue(choice.rating().reading(Limit.EXCHANGER_DROP_GAS).met());
        assertFalse(choice.rating().reading(Limit.EXCHANGER_OVER_NEED).met(), "excess stays visible");
        var tight = new ExchangerSizing.Load(false, tube, shell, load.tubeDrop(), load.shellDrop(), load.needed(), load.duty(), 8, 6, 6, 46., null);
        assertEquals(choice.size(), ExchangerSizing.auto(tight).size(), "unchangeable temperature notices must not favor extra shells");
    }

    @Test void parallelShellsStartWhenOneCannotHoldTheSpare() {
        double largest = exchangers().stream().filter(size -> size.shells() == 1 && UnitSize.built(size) != null).mapToDouble(ExchangerSizing.Size::surface).max().orElseThrow();
        var load = exchanger(largest, liquid(1, 900, 1e-3), liquid(1, 800, 1e-3), Limit.EXCHANGER_DROP_LIQUID);
        var choice = ExchangerSizing.auto(load);
        assertEquals(2, choice.size().shells());
        assertTrue(choice.size().surface() >= SPARE * largest);
    }

    @Test void curvesThatTouchAreRedAndAutoStillAnswers() {
        var load = new ExchangerSizing.Load(false, E_101.tube(), E_101.shell(), Limit.EXCHANGER_DROP_LIQUID, Limit.EXCHANGER_DROP_LIQUID, Double.POSITIVE_INFINITY, 2e7, 5, -3, -3, null, null);
        var choice = ExchangerSizing.auto(load);
        assertEquals(Lamp.RED, choice.rating().lamp());
        assertNotNull(choice.size());
        assertFalse(choice.rating().reading(Limit.EXCHANGER_SURFACE).met());
        assertFalse(choice.rating().reading(Limit.EXCHANGER_COLD_END).met());
    }

    @Test void aSmallApproachIsYellowAndHidesNothingASizeCanChange() {
        var tight = new ExchangerSizing.Load(false, E_101.tube(), E_101.shell(), Limit.EXCHANGER_DROP_LIQUID, Limit.EXCHANGER_DROP_LIQUID, 440, 2e7, 8, 6, 6, null, null);
        var choice = ExchangerSizing.auto(tight);
        assertEquals(Lamp.YELLOW, choice.rating().lamp());
        assertSame(Limit.EXCHANGER_APPROACH, choice.rating().closest().limit());
        assertEquals(ExchangerSizing.auto(E_101).size(), choice.size(), "what no size moves leaves the choice alone");
    }

    @Test void coolingWaterOutReadsOnlyOnWater() {
        var water = new ExchangerSizing.Load(false, E_101.tube(), E_101.shell(), Limit.EXCHANGER_DROP_LIQUID, Limit.EXCHANGER_DROP_LIQUID, 440, 2e7, 80, 45, 45, 46., null);
        var size = ExchangerSizing.auto(E_101).size();
        assertEquals(Lamp.YELLOW, ExchangerSizing.rate(water, size).lamp());
        assertNull(ExchangerSizing.rate(E_101, size).reading(Limit.EXCHANGER_WATER_OUT));
    }

    @Test void aKettleHasNoShellDropAndReadsItsFlux() {
        var steam = liquid(10, 4, 1.5e-5);
        var load = new ExchangerSizing.Load(true, steam, null, Limit.EXCHANGER_DROP_GAS, null, 100, 6e6, 40, 30, 30, null, null);
        var choice = ExchangerSizing.auto(load);
        assertEquals(Lamp.YELLOW, choice.rating().lamp());
        assertTrue(choice.size().kettle());
        assertEquals(1, choice.size().shells());
        assertNull(choice.rating().reading(Limit.EXCHANGER_DROP_LIQUID));
        assertTrue(choice.rating().reading(Limit.KETTLE_FLUX).met(), "the flux asks more surface than the duty's need");
        assertTrue(choice.size().surface() >= 6e3 / 38);
        var tight = ExchangerSizing.rate(load, new ExchangerSizing.Size(true, 1, .5, 3));
        assertFalse(tight.reading(Limit.KETTLE_FLUX).met());
        assertEquals(Lamp.RED, ExchangerSizing.rate(load, new ExchangerSizing.Size(true, 1, 2.5, 8)).lamp(), "the constructor's kettle stops at 2 m");
    }

    // ---- Air coolers ----

    private static final AirCoolerSizing.Load E_102 = new AirCoolerSizing.Load(liquid(60, 800, 2e-3), 724, 45, null, 0);

    private static List<AirCoolerSizing.Size> banks() {
        var sizes = new ArrayList<AirCoolerSizing.Size>();
        for (double width : UnitDesign.of(EquipmentShape.Kind.AIR_COOLER).sizes())
            for (int parallel = 1; parallel <= 6; parallel++) for (int series = 1; series <= 4; series++)
                sizes.add(new AirCoolerSizing.Size(width, (int) Math.round(2 * width), new ProcessUnit.Bank(parallel, series), 1));
        return sizes;
    }

    @Test void anAirCoolerTakesTheLeastFaceWithinItsDrop() {
        var choice = AirCoolerSizing.auto(E_102);
        var size = choice.size();
        assertEquals(2 * size.width(), size.length());
        assertEquals(Lamp.GREEN, choice.rating().lamp());
        assertEquals(AirCoolerSizing.rate(E_102, size), choice.rating(), "Fixed reads the same limits");
        for (var other : banks()) {
            assertNotNull(UnitSize.built(other), other.toString());
            if (other.surface() < SPARE * E_102.needed()) continue;
            if (other.face() < size.face()) assertNotEquals(Lamp.GREEN, AirCoolerSizing.rate(E_102, other).lamp(), other.toString());
            if (other.face() == size.face()) assertTrue(other.bank().bays() >= size.bank().bays(), "its fewest bays");
        }
    }

    @Test void oneStepDownFailsItsSurfaceAndAThickLiquidItsDrop() {
        var down = AirCoolerSizing.rate(E_102, new AirCoolerSizing.Size(2, new ProcessUnit.Bank(5, 4), 1));
        assertEquals(Lamp.RED, down.lamp());
        assertSame(Limit.AIR_COOLER_SURFACE, down.closest().limit());
        var thick = new AirCoolerSizing.Load(liquid(150, 800, .2), 400, 45, null, 0);
        var choice = AirCoolerSizing.auto(thick);
        assertTrue(choice.rating().reading(Limit.AIR_COOLER_DROP).met());
        assertTrue(choice.size().bank().parallel() > 1, "trains in parallel carry it");
    }

    /** S3b: a duty past the largest bank takes identical banks in parallel, the fewest first; each carries its share, so the drop falls. */
    @Test void aDutyPastTheLargestBankTakesBanksInParallel() {
        double largest = banks().stream().mapToDouble(AirCoolerSizing.Size::surface).max().orElseThrow();
        var big = new AirCoolerSizing.Load(E_102.mean(), 1.5 * largest, 45, null, 0);
        var choice = AirCoolerSizing.auto(big);
        assertEquals(Lamp.GREEN, choice.rating().lamp(), choice.rating().toString());
        assertEquals(2, choice.size().banks());
        assertEquals(2, choice.size().count());
        assertEquals(2 * choice.size().withBanks(1).surface(), choice.size().surface(), 1e-9);
        assertEquals(Lamp.RED, AirCoolerSizing.rate(big, choice.size().withBanks(1)).lamp(), "one of them is short");
        assertTrue(AirCoolerSizing.drop(big, choice.size()) <= AirCoolerSizing.drop(big, choice.size().withBanks(1)) / 2 * (1 + 1e-9),
                "half the flow each: half the drop where the flow is laminar, less where it is turbulent");
        assertEquals(1, AirCoolerSizing.auto(E_102).size().banks(), "a duty one bank holds keeps one");
        assertThrows(IllegalArgumentException.class, () -> choice.size().withBanks(com.wormzjl.icheme.science.equipment.ColumnComponents.MAX_UNITS + 1));
    }

    @Test void anOutletTooCloseToTheAirIsYellowAndHidesNothingASizeCanChange() {
        var close = new AirCoolerSizing.Load(E_102.mean(), 724, 10, null, 0);
        var choice = AirCoolerSizing.auto(close);
        assertEquals(Lamp.YELLOW, choice.rating().lamp());
        assertEquals(AirCoolerSizing.auto(E_102).size(), choice.size());
    }

    // ---- Heaters ----

    /** S4c: a vertical while the largest holds the duty with Auto's spare. */
    @Test void aHeaterIsVerticalWhileTheLargestHoldsIt() {
        double largest = Limit.HEATER_VERTICAL.value();
        assertEquals(UnitType.VERTICAL_HEATER, HeaterSizing.type(new HeaterSizing.Load(largest / SPARE - 1e-9, null)), "on the edge, short of the product's last bit");
        assertEquals(UnitType.CABIN_HEATER, HeaterSizing.type(new HeaterSizing.Load(largest / SPARE + .01, null)));
    }

    @Test void aHeaterTakesTheLeastDutyThatHoldsTheSpare() {
        var load = new HeaterSizing.Load(86.2, null);
        var choice = HeaterSizing.auto(load, null);
        assertEquals(new HeaterSizing.Size(UnitType.CABIN_HEATER, 1, 12, 48), choice.size(), "11 × 45 m does not hold the spare");
        assertTrue(choice.size().held() >= SPARE * load.duty());
        assertEquals(Lamp.GREEN, choice.rating().lamp());
        assertEquals(HeaterSizing.rate(load, choice.size()), choice.rating(), "Fixed reads the same limits");
        var down = HeaterSizing.rate(load, new HeaterSizing.Size(UnitType.CABIN_HEATER, 1, 10));
        assertEquals(Lamp.RED, down.lamp(), "one step under the bare need's least");
        assertSame(Limit.HEATER_DUTY, down.closest().limit());
    }

    @Test void aHeaterPastTheLargestCabinTakesACount() {
        double largest = Limit.TYPE_CABIN_LARGEST.value();
        var one = HeaterSizing.auto(new HeaterSizing.Load(largest / SPARE - 1e-9, null), null);
        assertEquals(1, one.size().count());
        assertEquals(Lamp.GREEN, one.rating().lamp());
        var two = HeaterSizing.auto(new HeaterSizing.Load(largest / SPARE + 1, null), null);
        assertEquals(2, two.size().count());
        assertEquals(Lamp.GREEN, two.rating().lamp());
        assertTrue(two.size().held() < 2 * largest, "the count shares the duty");
    }

    @Test void aKeptTypeReadsItsOwnLimits() {
        var vertical = HeaterSizing.auto(new HeaterSizing.Load(86, null), UnitType.VERTICAL_HEATER);
        assertEquals(Lamp.RED, vertical.rating().lamp(), "over the largest vertical");
        assertNotNull(vertical.rating().reading(Limit.HEATER_VERTICAL));
        var cabin = HeaterSizing.auto(new HeaterSizing.Load(20, null), UnitType.CABIN_HEATER);
        assertEquals(Lamp.YELLOW, cabin.rating().lamp(), "a cabin under its usual duty");
        assertSame(Limit.HEATER_CABIN, cabin.rating().closest().limit());
    }

    @Test void aHeaterReadsItsSpareOnlyOnceThePathGivesIt() {
        var size = new HeaterSizing.Size(UnitType.CABIN_HEATER, 1, 11);
        assertNull(HeaterSizing.rate(new HeaterSizing.Load(86.2, null), size).reading(Limit.HEATER_SPARE));
        assertEquals(Lamp.RED, HeaterSizing.rate(new HeaterSizing.Load(86.2, -.1), size).lamp());
        assertEquals(Lamp.GREEN, HeaterSizing.rate(new HeaterSizing.Load(86.2, 0.), size).lamp());
    }

    @Test void aHeaterTheConstructorRefusesIsRed() {
        var rating = HeaterSizing.rate(new HeaterSizing.Load(86.2, null), new HeaterSizing.Size(UnitType.CABIN_HEATER, 1, 11.5));
        assertEquals(Lamp.RED, rating.lamp());
        assertSame(Limit.UNIT_SHAPE, rating.closest().limit());
    }

    // ---- Auto's spare, S4c ----

    private static final double SPARE = 1 + Limit.AUTO_SPARE.value() / 100;

    /** S4c: Auto proposes the equipment to build, the first size in its order that holds the need with the spare; the Musts read the bare need. */
    @Test void autoHoldsTheSpareWhereASizeCan() {
        assertEquals(1.2, SPARE, 1e-12, "the owner's 20 %, 2026-11-03");
        var exchanger = ExchangerSizing.auto(E_101);
        assertEquals(Lamp.GREEN, exchanger.rating().lamp());
        assertTrue(exchanger.size().surface() >= SPARE * E_101.needed(), exchanger.size().toString());
        assertEquals(E_101.needed(), exchanger.rating().reading(Limit.EXCHANGER_SURFACE).low(), 1e-9, "the Must reads the bare need");
        var cooler = AirCoolerSizing.auto(E_102);
        assertEquals(Lamp.GREEN, cooler.rating().lamp());
        assertTrue(cooler.size().surface() >= SPARE * E_102.needed(), cooler.size().toString());
        assertEquals(E_102.needed(), cooler.rating().reading(Limit.AIR_COOLER_SURFACE).low(), 1e-9);
        var heater = HeaterSizing.auto(new HeaterSizing.Load(86.2, null), null);
        assertEquals(Lamp.GREEN, heater.rating().lamp());
        assertTrue(heater.size().held() >= SPARE * 86.2, heater.size().toString());
        assertEquals(86.2, heater.rating().reading(Limit.HEATER_DUTY).low(), 1e-9);
    }

    /** My call, S4c: the bank count is part of Auto's order, so where one bank holds the need but not the spare, it takes two. */
    @Test void theSpareTakesOneMoreBankWhereOneCannotHoldIt() {
        double largest = banks().stream().mapToDouble(AirCoolerSizing.Size::surface).max().orElseThrow();
        var load = new AirCoolerSizing.Load(E_102.mean(), .9 * largest, 45, null, 0);
        var choice = AirCoolerSizing.auto(load);
        assertEquals(Lamp.GREEN, choice.rating().lamp());
        assertEquals(2, choice.size().banks());
        assertTrue(choice.size().surface() >= SPARE * load.needed());
    }

    /** Where no size holds the spare, today's search over every size decides: the least that holds the bare need. A held type stays the player's. */
    @Test void whereNoSizeHoldsTheSpareAutoFallsBack() {
        double largest = Limit.HEATER_VERTICAL.value();
        var load = new HeaterSizing.Load(largest / 1.1, null);
        var choice = HeaterSizing.auto(load, UnitType.VERTICAL_HEATER);
        assertEquals(UnitType.VERTICAL_HEATER, choice.size().type());
        assertEquals(Lamp.GREEN, choice.rating().lamp());
        assertTrue(choice.size().held() < SPARE * load.duty(), "no vertical holds the spare");
        var plain = Selection.smallest(verticals(), size -> HeaterSizing.rate(load, size));
        assertEquals(plain.size(), choice.size(), "today's least duty that holds");
    }

    /**
     * The orchestrator's reading of the owner's "always have enough excess" (S4c): the type and the count of cabins follow the
     * duty with the spare; the lamps read the bare duty.
     */
    @Test void theHeatersTypeAndCountFollowTheSparedDuty() {
        double vertical = Limit.HEATER_VERTICAL.value();
        var cabin = HeaterSizing.auto(new HeaterSizing.Load(vertical / 1.1, null), null);
        assertEquals(UnitType.CABIN_HEATER, cabin.size().type(), "the largest vertical holds the duty, not its spare");
        assertTrue(cabin.size().held() >= SPARE * vertical / 1.1);
        assertEquals(Lamp.GREEN, cabin.rating().lamp());
        double largest = Limit.TYPE_CABIN_LARGEST.value();
        var two = HeaterSizing.auto(new HeaterSizing.Load(largest, null), null);
        assertEquals(2, two.size().count(), "one cabin holds the duty, not its spare");
        assertTrue(two.size().held() >= SPARE * largest);
        assertEquals(Lamp.GREEN, two.rating().lamp());
        assertEquals(largest, two.rating().reading(Limit.HEATER_DUTY).low(), 1e-9, "the Must reads the bare duty");
    }

    /** S4c: a compressor's frames that hold the flow with the spare come first; its type stays on the design flow. */
    @Test void aCompressorHoldsTheSpareWithinItsType() {
        var load = gas(10000, 3);
        var choice = CompressorSizing.auto(load, null);
        assertEquals(UnitType.PISTON, choice.size().type());
        assertEquals(Lamp.GREEN, choice.rating().lamp());
        assertTrue(choice.size().displacement(choice.size().stages(3)) >= SPARE * 10000, choice.size().toString());
        assertEquals(10000, choice.rating().reading(Limit.COMPRESSOR_DISPLACEMENT).low(), 1e-9, "the Should reads the bare flow");
        assertEquals(UnitType.PISTON, CompressorSizing.type(gas(14000, 3)), "a piston at 14000 m³/h, though its spare is 16800");
    }

    private static PressurePath setPath(double spare, String taker) {
        return new PressurePath("P", 10, 0, "D", 9 - spare, true, taker, List.of(new PressurePath.Step("S", PressurePath.Step.LINE, 1, 0)));
    }

    /** S4c: a set path with no valve at its end reads its spare over its losses, at least 20 %; a valve's path keeps the valve's rows. */
    @Test void aSetPathWithNoValveKeepsTwentyPercentOverItsLosses() {
        assertEquals(Lamp.RED, setPath(-.05, null).rating().lamp(), "below 0 the Must");
        assertEquals(Lamp.YELLOW, setPath(.1, null).rating().lamp(), "10 % of its 1 bar");
        assertEquals(Lamp.YELLOW, setPath(0, null).rating().lamp());
        assertEquals(Lamp.GREEN, setPath(.2, null).rating().lamp(), "on 20 %");
        assertEquals(Lamp.GREEN, setPath(.5, null).rating().lamp());
        assertEquals(10, setPath(.1, null).rating().reading(Limit.PATH_EXCESS).value(), 1e-9);
        var valve = setPath(.1, "V").rating();
        assertNull(valve.reading(Limit.PATH_EXCESS), "a valve's path reads the valve's share instead");
        assertEquals(Lamp.GREEN, valve.lamp());
        assertEquals(Rating.NONE, new PressurePath("P", 10, 0, "PRODUCT", 9.1, false, null, List.of(new PressurePath.Step("S", PressurePath.Step.LINE, 1, 0))).rating(), "an end the sheet does not set");
    }

    /** A Fixed size between the need and the spare holds the need, so its lamp is green; the spare is only Auto's order. */
    @Test void aFixedSizeBetweenTheNeedAndTheSpareIsGreen() {
        var heater = new HeaterSizing.Size(UnitType.CABIN_HEATER, 1, 11);
        assertTrue(heater.held() >= 86.2 && heater.held() < SPARE * 86.2);
        assertEquals(Lamp.GREEN, HeaterSizing.rate(new HeaterSizing.Load(86.2, null), heater).lamp());
        var between = exchangers().stream().filter(size -> size.surface() >= E_101.needed() && size.surface() < SPARE * E_101.needed() && ExchangerSizing.rate(E_101, size).lamp() == Lamp.GREEN).findFirst();
        assertTrue(between.isPresent(), "a size under the spare that meets every limit");
        assertTrue(ExchangerSizing.rate(E_101, between.get()).reading(Limit.EXCHANGER_SURFACE).met());
    }

    private static List<HeaterSizing.Size> verticals() {
        var sizes = new ArrayList<HeaterSizing.Size>();
        for (double size : UnitSize.grid(EquipmentShape.Kind.VERTICAL_HEATER))
            sizes.add(new HeaterSizing.Size(UnitType.VERTICAL_HEATER, 1, size));
        sizes.sort(java.util.Comparator.comparingDouble(HeaterSizing.Size::held));
        return sizes;
    }

    // ---- Compressors ----

    private static CompressorSizing.Load gas(double flow, double ratio) {
        return new CompressorSizing.Load(flow, ratio, 0, 310, .25, 0);
    }

    @Test void aCompressorIsAPistonToItsFlowThenATurbo() {
        assertEquals(UnitType.PISTON, CompressorSizing.type(gas(15000, 3)));
        assertEquals(UnitType.TURBO, CompressorSizing.type(gas(15001, 3)));
        assertEquals(UnitType.PISTON, CompressorSizing.type(gas(100, 3)), "under the smallest frame no turbo exists");
    }

    @Test void aCompressorTakesItsTypesSmallestFrame() {
        var load = gas(10000, 3);
        var choice = CompressorSizing.auto(load, null);
        var size = choice.size();
        assertEquals(UnitType.PISTON, size.type());
        assertEquals(Lamp.GREEN, choice.rating().lamp());
        assertEquals(CompressorSizing.rate(load, size), choice.rating(), "Fixed reads the same limits");
        assertTrue(size.frame() >= 10000);
        double bore = size.size();
        while (new CompressorSizing.Size(UnitType.PISTON, bore, size.length()).displacement(1) >= 10000) bore = Math.round((bore - .05) * 100) / 100.;
        var down = CompressorSizing.rate(load, new CompressorSizing.Size(UnitType.PISTON, bore, size.length()));
        assertEquals(Lamp.YELLOW, down.lamp(), "a step under the flow");
        assertSame(Limit.COMPRESSOR_DISPLACEMENT, down.closest().limit());
        var turbo = gas(20000, 8);
        var impellers = CompressorSizing.auto(turbo, null);
        assertEquals(new CompressorSizing.Size(UnitType.TURBO, .6, 2), impellers.size(), "0.5 m takes 19500 m³/h; two impellers hold 2.8 a stage");
        assertEquals(Lamp.GREEN, impellers.rating().lamp());
    }

    @Test void aPistonSharesItsPairsAmongTheStagesItsRatioAsks() {
        var size = new CompressorSizing.Size(UnitType.PISTON, .5, 4);
        assertEquals(1, size.stages(3));
        assertEquals(2, size.stages(8), "2.8 a stage");
        assertEquals(UnitRatings.displacement(.5, 4), size.displacement(1), 0);
        assertEquals(UnitRatings.displacement(.5, 2), size.displacement(2), 0, "its first stage has half the throws");
        assertEquals(Math.sqrt(8), CompressorSizing.rate(gas(1000, 8), size).reading(Limit.COMPRESSOR_STAGE_PISTON).value(), 1e-12);
        assertEquals(8, CompressorSizing.rate(gas(1000, 8), new CompressorSizing.Size(UnitType.PISTON, .5, 2)).reading(Limit.COMPRESSOR_STAGE_PISTON).value(), 1e-12, "one pair is one stage");
    }

    @Test void aCompressorsWorldLimitsAreRed() {
        var size = new CompressorSizing.Size(UnitType.PISTON, .5, 4);
        assertEquals(Lamp.RED, CompressorSizing.rate(gas(1000, 11), size).lamp());
        // The world compresses a wet suction since request 11 of batch 2026-11-03-rotating-machinery (W10a), so a wet suction
        // is a SHOULD row; W10b's liquid knock trips a piston machine and makes it the world's (red) again.
        assertEquals(Lamp.YELLOW, CompressorSizing.rate(new CompressorSizing.Load(1000, 3, 2, 310, .25, 0), size).lamp(), "wet at the suction");
        var small = CompressorSizing.rate(gas(6000, 3), new CompressorSizing.Size(UnitType.TURBO, .3, 2));
        assertEquals(Lamp.RED, small.lamp(), "under the smallest frame");
        assertSame(Limit.TYPE_TURBO, small.closest().limit());
        var large = CompressorSizing.rate(gas(20000, 3), new CompressorSizing.Size(UnitType.PISTON, 1.2, 10));
        assertEquals(Lamp.YELLOW, large.lamp(), "a piston past its flow");
        assertSame(Limit.TYPE_PISTON, large.closest().limit());
    }

    @Test void hydrogenTakesItsOwnDischargeRow() {
        var size = new CompressorSizing.Size(UnitType.PISTON, .5, 4);
        var air = new CompressorSizing.Load(1000, 3, 0, 320, .25, 0);
        var rich = new CompressorSizing.Load(1000, 3, 0, 320, .25, 60);
        assertTrue(CompressorSizing.rate(air, size).reading(Limit.COMPRESSOR_DISCHARGE).met());
        assertNull(CompressorSizing.rate(air, size).reading(Limit.COMPRESSOR_DISCHARGE_HYDROGEN));
        assertFalse(CompressorSizing.rate(rich, size).reading(Limit.COMPRESSOR_DISCHARGE_HYDROGEN).met());
        assertNull(CompressorSizing.rate(rich, size).reading(Limit.COMPRESSOR_DISCHARGE));
    }

    // ---- Drums ----

    /** Gas 0.5 m³/s between 5 and 700 kg/m³ wants D 1.5 m standing, and at D 1.5 m L/D 5 holds 13.3 m³ to half full. */
    private static DrumSizing.Load drum(double oil) {
        return new DrumSizing.Load(.5, oil, 0, 5, 700, 5);
    }

    @Test void aDrumStandsWhileItsHoldNeedsNoMoreThanItsSlenderness() {
        assertEquals(UnitType.STANDING_DRUM, DrumSizing.type(drum(.0215)));
        assertEquals(UnitType.LYING_DRUM, DrumSizing.type(drum(.024)));
        assertEquals(UnitType.LYING_DRUM, DrumSizing.type(new DrumSizing.Load(.5, .02, .001, 5, 700, 5)), "a second liquid takes a boot");
    }

    @Test void aDrumTakesItsTypesLeastVolume() {
        var load = drum(.0215);
        var choice = DrumSizing.auto(load, null);
        var size = choice.size();
        assertEquals(new DrumSizing.Size(UnitType.STANDING_DRUM, 1.5, 7, false), size);
        assertEquals(Lamp.GREEN, choice.rating().lamp());
        assertEquals(DrumSizing.rate(load, size), choice.rating(), "Fixed reads the same limits");
        var shorter = DrumSizing.rate(load, new DrumSizing.Size(UnitType.STANDING_DRUM, 1.5, 6, false));
        assertEquals(Lamp.YELLOW, shorter.lamp(), "one step down");
        assertSame(Limit.DRUM_HOLD, shorter.closest().limit());
        var narrower = DrumSizing.rate(load, new DrumSizing.Size(UnitType.STANDING_DRUM, 1, 15, false));
        assertFalse(narrower.reading(Limit.DRUM_GAS_STANDING).met());
    }

    @Test void aLyingDrumTakesAHarderGasLimitOnHalfItsSection() {
        var size = new DrumSizing.Size(UnitType.LYING_DRUM, 2, 6, false);
        var reading = DrumSizing.rate(drum(.024), size).reading(Limit.DRUM_GAS_LYING);
        assertEquals(.5 / (Math.PI * 4 / 8), reading.value(), 1e-12);
        assertEquals(1.25 * .107 / 2 * Math.sqrt(695 / 5.), reading.high(), 1e-12);
    }

    @Test void aSecondLiquidTakesABootAndItsOwnHold() {
        var load = new DrumSizing.Load(.2, .05, .002, 5, 700, 5);
        var choice = DrumSizing.auto(load, null);
        var size = choice.size();
        assertEquals(UnitType.LYING_DRUM, size.type());
        assertTrue(size.boot());
        assertEquals(Lamp.GREEN, choice.rating().lamp());
        var boot = choice.rating().reading(Limit.DRUM_BOOT_HOLD);
        var shape = size.shape();
        var bare = new DrumSizing.Size(UnitType.LYING_DRUM, size.diameter(), size.length(), false).shape();
        assertEquals((shape.volume() - bare.volume()) / .002 / 60, boot.value(), 1e-9, "what the boot adds to the drum");
        assertEquals(bare.volume() / 2 / .05 / 60, choice.rating().reading(Limit.DRUM_HOLD).value(), 1e-9, "the oil holds the drum, heads and all");
    }

    @Test void aBootWithNoRoomIsRedAndNoException() {
        var rating = DrumSizing.rate(new DrumSizing.Load(.2, .05, .002, 5, 700, 5), new DrumSizing.Size(UnitType.LYING_DRUM, .5, 3, true));
        assertEquals(Lamp.RED, rating.lamp());
        assertFalse(rating.reading(Limit.DRUM_BOOT).met());
        assertEquals(Lamp.RED, DrumSizing.rate(drum(.02), new DrumSizing.Size(UnitType.STANDING_DRUM, .75, 4, false)).lamp(), "off the constructor's grid");
        assertEquals(Lamp.RED, DrumSizing.rate(drum(.02), new DrumSizing.Size(UnitType.STANDING_DRUM, 11, 4, false)).lamp(), "over its diameter");
    }

    @Test void aDrumsEntryMovesItsHold() {
        var size = DrumSizing.auto(drum(.0215), null).size();
        var longer = new DrumSizing.Load(.5, .0215, 0, 5, 700, 10);
        assertFalse(DrumSizing.rate(longer, size).reading(Limit.DRUM_HOLD).met());
        assertTrue(DrumSizing.auto(longer, null).size().shape().volume() > size.shape().volume());
    }

    /**
     * W3B_NETWORK_PLAN.md section 44: the world's row reads the greater of the clean zone's edge and 0.85 NPSH3, both as heads
     * over the liquid's vapour pressure. A liquid with no vapour pressure has the edge alone; one with neither has no row.
     */
    @Test void aPumpsWorldRowReadsTheGreaterOfTheCleanZonesEdgeAndItsBreakdown() {
        var size = new PumpSizing.Size(.3);
        var gassy = PumpSizing.rate(new PumpSizing.Load(731, 71, 204.5, 25., 850, 21.6, true), size);
        assertEquals(21.6, gassy.reading(Limit.PUMP_NPSH_WORLD).low(), 1e-12, "a drum liquid saturated with gas: the edge");
        assertEquals(Lamp.GREEN, gassy.reading(Limit.PUMP_NPSH_WORLD).lamp());
        assertEquals(Lamp.GREEN, gassy.reading(Limit.PUMP_NPSH).lamp(), "the margin row reads the same NPSH available");
        assertEquals(Lamp.RED, PumpSizing.rate(new PumpSizing.Load(731, 71, 204.5, 21.5, 850, 21.6, true), size).lamp(), "under the edge the world starves it");
        assertEquals(.85 * PumpSizing.requiredNpsh(size, 731, 71), PumpSizing.rate(new PumpSizing.Load(731, 71, 204.5, 25., 850, 1., true), size).reading(Limit.PUMP_NPSH_WORLD).low(), 1e-9, "an edge under the breakdown: 0.85 NPSH3");
        assertEquals(12, PumpSizing.rate(new PumpSizing.Load(731, 71, 204.5, 30., 850, 12., false), size).reading(Limit.PUMP_NPSH_WORLD).low(), 1e-12, "no vapour pressure: the edge alone, over zero pressure");
        var dead = PumpSizing.rate(new PumpSizing.Load(731, 71, 204.5, 30., 850, Double.POSITIVE_INFINITY, false), size);
        assertNull(dead.reading(Limit.PUMP_NPSH_WORLD), "neither: the world has no limit");
        assertNotNull(dead.reading(Limit.PUMP_NPSH));
    }

    // ---- Tanks ----

    /**
     * W3B_NETWORK_PLAN.md section 44: the type and a roof's rows read the storage pressure (equal vapour and liquid volumes),
     * whatever the bubble pressure; a sphere holds its liquid unflashed and is designed on the bubble pressure.
     */
    @Test void aTanksTypeReadsItsStoragePressureAndASpheresDesignItsBubblePressure() {
        double limit = Limit.ROOF_BUBBLE.value();
        assertEquals(.766, limit, 0);
        assertEquals(UnitType.FLOATING_ROOF, TankSizing.type(new TankSizing.Load(100, 3, 24, limit)), "water from a 3 bar drum: its gas pushes the first bubble, not the roof");
        assertEquals(UnitType.SPHERE, TankSizing.type(new TankSizing.Load(100, 3, 24, limit + .001)));
        var roof = TankSizing.rate(new TankSizing.Load(100, 3, 24, .3), new TankSizing.Size(UnitType.FLOATING_ROOF, 1, 19, 11));
        assertEquals(.3, roof.reading(Limit.ROOF_BUBBLE).value(), 0);
        assertEquals(.3, roof.reading(Limit.ROOF_BUBBLE_WORLD).value(), 0);
        assertEquals(Lamp.GREEN, roof.lamp());
        var sphere = TankSizing.auto(new TankSizing.Load(100, 3, 24, 1.05), null);
        assertEquals(UnitType.SPHERE, sphere.size().type());
        assertEquals(3.3, sphere.rating().reading(Limit.SPHERE_DESIGN).value(), 1e-9, "1.1 times its bubble pressure");
        assertEquals(1.1, new TankSizing.Load(100, 1.1, 24).storage(), 0, "a liquid given by its bubble pressure alone boils as a whole");
    }

    @Test void aTankIsAFloatingRoofToItsBubblePressureThenASphere() {
        double limit = Limit.ROOF_BUBBLE.value();
        assertEquals(UnitType.FLOATING_ROOF, TankSizing.type(new TankSizing.Load(100, limit, 24)));
        assertEquals(UnitType.SPHERE, TankSizing.type(new TankSizing.Load(100, limit + .001, 24)));
    }

    @Test void aTankTakesTheFewestVesselsThenTheLeastVolume() {
        var load = new TankSizing.Load(100, .1, 24);
        var choice = TankSizing.auto(load, null);
        var size = choice.size();
        assertEquals(new TankSizing.Size(UnitType.FLOATING_ROOF, 1, 19, 11), size);
        assertEquals(Lamp.GREEN, choice.rating().lamp());
        assertEquals(TankSizing.rate(load, size), choice.rating(), "Fixed reads the same limits");
        var down = TankSizing.rate(load, new TankSizing.Size(UnitType.FLOATING_ROOF, 1, 18, 11));
        assertEquals(Lamp.YELLOW, down.lamp(), "one step down");
        assertSame(Limit.TANK_WORKING, down.closest().limit());
    }

    @Test void aLargeHoldTakesACount() {
        var choice = TankSizing.auto(new TankSizing.Load(3000, .1, 24), null);
        assertEquals(3, choice.size().count());
        assertEquals(40, choice.size().diameter(), 0);
        assertEquals(Lamp.GREEN, choice.rating().lamp());
    }

    @Test void aRoofOverAmbientIsRedAndASphereReadsItsDesignPressure() {
        var hot = new TankSizing.Load(100, 1.1, 24);
        var roof = TankSizing.rate(hot, new TankSizing.Size(UnitType.FLOATING_ROOF, 1, 19, 11));
        assertEquals(Lamp.RED, roof.lamp());
        assertSame(Limit.ROOF_BUBBLE_WORLD, roof.closest().limit());
        var warm = new TankSizing.Load(100, .9, 24);
        assertEquals(Lamp.YELLOW, TankSizing.rate(warm, new TankSizing.Size(UnitType.FLOATING_ROOF, 1, 19, 11)).lamp());
        var sphere = TankSizing.auto(new TankSizing.Load(100, 19, 24), null);
        assertEquals(Lamp.YELLOW, sphere.rating().lamp(), "1.1 times 19 bar");
        assertEquals(20.9, sphere.rating().reading(Limit.SPHERE_DESIGN).value(), 1e-9);
    }

    @Test void aTanksEntryMovesItsHold() {
        var day = TankSizing.auto(new TankSizing.Load(100, .1, 24), null).size();
        var two = TankSizing.auto(new TankSizing.Load(100, .1, 48), null).size();
        assertTrue(two.diameter() > day.diameter());
    }

    @Test void aTankTheConstructorRefusesIsRed() {
        var rating = TankSizing.rate(new TankSizing.Load(100, .1, 24), new TankSizing.Size(UnitType.FLOATING_ROOF, 1, 19.5, 11));
        assertEquals(Lamp.RED, rating.lamp());
        assertSame(Limit.UNIT_SHAPE, rating.closest().limit());
    }

    // ---- Valves ----

    @Test void aValveReadsItsDropAndItsShareOnceThePathGivesIt() {
        assertEquals(Lamp.GREEN, ValveSizing.rate(new ValveSizing.Load(2.28, null)).lamp());
        assertNull(ValveSizing.rate(new ValveSizing.Load(2.28, null)).reading(Limit.VALVE_SHARE));
        assertEquals(Lamp.YELLOW, ValveSizing.rate(new ValveSizing.Load(.5, null)).lamp());
        var share = ValveSizing.rate(new ValveSizing.Load(2.28, 20.));
        assertEquals(Lamp.YELLOW, share.lamp());
        assertEquals(11.4, share.reading(Limit.VALVE_SHARE).value(), 1e-9);
        assertNull(new ValveSizing.Size(.7).shape(), "the constructor has no valve");
    }

    // ---- Every shape stands ----

    @Test void everySizeAutoGivesIsAShapeTheConstructorBuilds() {
        var sizes = new ArrayList<UnitSize>();
        sizes.add(PumpSizing.auto(PUMP).size());
        sizes.add(ExchangerSizing.auto(E_101).size());
        sizes.add(AirCoolerSizing.auto(E_102).size());
        sizes.add(HeaterSizing.auto(new HeaterSizing.Load(86.2, null), null).size());
        sizes.add(HeaterSizing.auto(new HeaterSizing.Load(10, null), null).size());
        sizes.add(CompressorSizing.auto(gas(10000, 3), null).size());
        sizes.add(CompressorSizing.auto(gas(20000, 8), null).size());
        sizes.add(DrumSizing.auto(drum(.0215), null).size());
        sizes.add(DrumSizing.auto(new DrumSizing.Load(.2, .05, .002, 5, 700, 5), null).size());
        sizes.add(TankSizing.auto(new TankSizing.Load(100, .1, 24), null).size());
        sizes.add(TankSizing.auto(new TankSizing.Load(100, 2, 24), null).size());
        for (var size : sizes) {
            assertNotNull(size);
            assertTrue(size.shape() instanceof EquipmentShape, size.toString());
        }
    }
}
