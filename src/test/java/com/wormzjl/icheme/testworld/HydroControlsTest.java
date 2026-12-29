package com.wormzjl.icheme.testworld;

import com.wormzjl.icheme.client.gui.control.ProgramDraft;
import com.wormzjl.icheme.runtime.control.ControlOutput;
import com.wormzjl.icheme.science.control.Block;
import com.wormzjl.icheme.science.control.Dimension;
import com.wormzjl.icheme.science.control.Program;
import com.wormzjl.icheme.science.control.ProgramCompiler;
import com.wormzjl.icheme.science.control.Scan;
import com.wormzjl.icheme.science.control.Signal;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** The programs of the reaction test world's controller boxes ({@link HydroControls}), scanned every 20 s of process time on tables of readings. */
final class HydroControlsTest {
    private static final long DRIVE = 7, VALVE = 9;
    private static final UUID FLOW = tag(1), DRUM = tag(2), COOL_WELL = tag(3), HOT_WELL = tag(4), AHEAD = tag(5), SECOND_OIL = tag(6), PASSES = tag(7);
    private static final HydroControls.Hydrogen HYDROGEN = new HydroControls.Hydrogen(FLOW, .9, .5);

    private static UUID tag(int n) {
        return new UUID(1, n);
    }

    private static ProgramDraft pump(HydroControls.Holds holds) {
        return HydroControls.permissive("P-1", DRIVE, HYDROGEN, new HydroControls.Drum("D-1", DRUM), new HydroControls.Bed("R-1", List.of(COOL_WELL, HOT_WELL), HydroControls.RESIDUE), holds);
    }

    /** A program scanned with its memory kept; a reading set to NaN gives none. */
    private static final class Box {
        private final ProgramDraft draft;
        private final ProgramCompiler.Compiled compiled;
        private Scan.Memory memory = Scan.Memory.EMPTY;
        private Scan.Result last;
        Scan.Regulator regulator = (block, pv, sp, cells, seconds) -> Scan.Regulated.of(sp);
        final Map<UUID, Double> read = new HashMap<>();

        Box(ProgramDraft draft) {
            this.draft = draft;
            compiled = compiled(draft);
        }

        Box with(UUID tag, double value) {
            read.put(tag, value);
            return this;
        }

        /** {@code scans} scans; what stood on the handle of {@code kind} after each, 1 or 0. */
        String runs(ControlOutput.Kind kind, int scans) {
            var out = new StringBuilder();
            for (int i = 0; i < scans; i++) out.append(scan(kind).on() ? 1 : 0);
            return out.toString();
        }

        /** The first handle of {@code kind}, or the one on its output {@code index}. */
        private UUID handle(ControlOutput.Kind kind, int... index) {
            return draft.nodes().stream().map(ProgramDraft.Node::handle).filter(h -> h != null && h.kind() == kind && (index.length == 0 || h.index() == index[0])).findFirst().orElseThrow().id();
        }

        Signal scan(ControlOutput.Kind kind, int... index) {
            last = Scan.run(compiled, new Scan.Inputs() {
                @Override
                public Signal tag(UUID asked, Dimension dimension) {
                    double value = read.getOrDefault(asked, Double.NaN);
                    return Double.isNaN(value) ? Signal.bad(dimension) : Signal.of(value, dimension);
                }

                @Override
                public Scan.Regulator regulator() {
                    return regulator;
                }
            }, memory, 20);
            memory = last.memory();
            return last.handles().get(handle(kind, index));
        }

        /** The texts of the alarms on after the last scan. */
        List<String> alarms() {
            return last.alarms().stream().map(Scan.Raised::text).toList();
        }
    }

    private static ProgramCompiler.Compiled compiled(ProgramDraft draft) {
        var handles = new HashMap<UUID, Dimension>();
        for (var node : draft.nodes()) if (node.handle() != null) assertNull(handles.put(node.handle().id(), node.handle().dimension()), "one handle twice");
        return ProgramCompiler.compile(draft.program(), new ProgramCompiler.Catalog() {
            @Override
            public Dimension tag(UUID tag, Dimension dimension) {
                return dimension;
            }

            @Override
            public Dimension handle(UUID handle) {
                return handles.get(handle);
            }
        });
    }

    private static Box running() {
        var box = new Box(pump(null)).with(FLOW, 1).with(DRUM, 25).with(COOL_WELL, 600).with(HOT_WELL, 650);
        assertEquals("0001", box.runs(ControlOutput.Kind.DRIVE_RUN, 4), "runs after 60 s of hydrogen");
        assertEquals(List.of(), box.alarms());
        return box;
    }

    @Test
    void thePumpWaitsForHydrogenAndAStartIsNoAlarm() {
        // The bed reads nothing before anything flows.
        var box = new Box(pump(null)).with(FLOW, 0).with(DRUM, 0);
        assertEquals("000", box.runs(ControlOutput.Kind.DRIVE_RUN, 3));
        assertEquals(List.of(), box.alarms());
        box.with(FLOW, .7).with(COOL_WELL, 600).with(HOT_WELL, 650);
        assertEquals("00000", box.runs(ControlOutput.Kind.DRIVE_RUN, 5), "between the marks");
        box.with(FLOW, .95);
        assertEquals("0001111", box.runs(ControlOutput.Kind.DRIVE_RUN, 7));
    }

    @Test
    void aMetersDirectionDoesNotMatter() {
        var box = new Box(pump(null)).with(FLOW, -1).with(DRUM, 25).with(COOL_WELL, 600).with(HOT_WELL, 650);
        assertEquals("0001", box.runs(ControlOutput.Kind.DRIVE_RUN, 4));
        box.with(FLOW, -.1);
        assertEquals("110", box.runs(ControlOutput.Kind.DRIVE_RUN, 3));
    }

    @Test
    void aSurgeLetsThePumpRunAndHydrogenThatIsGoneStopsIt() {
        var box = running().with(FLOW, .1);
        assertEquals("11", box.runs(ControlOutput.Kind.DRIVE_RUN, 2), "gone for one cycle, read at both its ends");
        box.with(FLOW, 1);
        assertEquals("11", box.runs(ControlOutput.Kind.DRIVE_RUN, 2));
        box.with(FLOW, .76);
        assertEquals("11111111", box.runs(ControlOutput.Kind.DRIVE_RUN, 8), "hot gas weighs less");
        box.with(FLOW, .7);
        assertEquals("111", box.runs(ControlOutput.Kind.DRIVE_RUN, 3), "short for three cycles");
        box.with(FLOW, 1);
        assertEquals("11", box.runs(ControlOutput.Kind.DRIVE_RUN, 2), "a surge under 60 s");
        box.with(FLOW, .7);
        assertEquals("1110", box.runs(ControlOutput.Kind.DRIVE_RUN, 4), "short for 60 s");
        assertEquals(List.of("OIL OFF: NO HYDROGEN (P-1)"), box.alarms());
        box.with(FLOW, 1);
        assertEquals("0001", box.runs(ControlOutput.Kind.DRIVE_RUN, 4), "back by itself");
        box.with(FLOW, .85);
        assertEquals("11", box.runs(ControlOutput.Kind.DRIVE_RUN, 2), "between the marks it runs on");
        assertEquals(List.of(), box.alarms());
        box.with(FLOW, 0);
        assertEquals("110", box.runs(ControlOutput.Kind.DRIVE_RUN, 3), "gone for 40 s");
    }

    @Test
    void aFullDrumStopsThePumpUntilItHasRoom() {
        var box = running().with(DRUM, 84);
        assertEquals("11", box.runs(ControlOutput.Kind.DRIVE_RUN, 2));
        box.with(DRUM, 86);
        assertEquals("0", box.runs(ControlOutput.Kind.DRIVE_RUN, 1));
        assertEquals(List.of("OIL OFF: DRUM HIGH (D-1)"), box.alarms());
        box.with(DRUM, 66);
        assertEquals("00", box.runs(ControlOutput.Kind.DRIVE_RUN, 2));
        box.with(DRUM, 64);
        assertEquals("1", box.runs(ControlOutput.Kind.DRIVE_RUN, 1));
        assertEquals(List.of(), box.alarms());
    }

    @Test
    void aHotBedStopsThePumpUntilItHasBeenCoolForTwoMinutes() {
        var box = running().with(HOT_WELL, 764);
        assertEquals("0", box.runs(ControlOutput.Kind.DRIVE_RUN, 1));
        assertEquals(List.of("OIL OFF: BED HOT (R-1)"), box.alarms());
        box.with(HOT_WELL, 700);
        assertEquals("0000001", box.runs(ControlOutput.Kind.DRIVE_RUN, 7));
        assertEquals(List.of(), box.alarms());
    }

    /** A pump whose oil cannot bring its reactor near the limit reads no reactor. */
    @Test
    void withNoBedThePumpHeedsTheHydrogenAndTheDrum() {
        var draft = HydroControls.permissive("P-1", DRIVE, HYDROGEN, new HydroControls.Drum("D-1", DRUM), null, null);
        assertEquals("0001", new Box(draft).with(FLOW, 1).with(DRUM, 25).runs(ControlOutput.Kind.DRIVE_RUN, 4));
        assertEquals("0000", new Box(draft).with(FLOW, 1).with(DRUM, 90).runs(ControlOutput.Kind.DRIVE_RUN, 4));
    }

    @Test
    void withNoReadingThePumpStands() {
        for (var lost : List.of(FLOW, DRUM, HOT_WELL)) {
            var signal = running().with(lost, Double.NaN).scan(ControlOutput.Kind.DRIVE_RUN);
            assertFalse(signal.on(), "no reading of " + lost);
        }
        // What a bad signal writes is the handle's own fail action: the pump stands.
        for (var node : pump(null).nodes())
            if (node.block() instanceof Block.Handle handle) {
                assertEquals(Block.Handle.Fail.VALUE, handle.fail());
                assertEquals(0, handle.failValue());
            }
    }

    @Test
    void aPumpsFlowHoldsTheDrumAheadOfItByTheEnginesOwnLaw() {
        for (var draft : List.of(pump(new HydroControls.Holds(AHEAD, 15, .04)), HydroControls.lowLevel("P-2", DRIVE, new HydroControls.Drum("D-2", AHEAD), new HydroControls.Holds(AHEAD, 10, .04)))) {
            compiled(draft);
            // A native pair: the reading straight into the hold, the hold straight into the handle.
            assertTrue(draft.wires().stream().anyMatch(w -> w.from().equals("held_level") && w.to().equals("hold_level")));
            assertTrue(draft.wires().stream().anyMatch(w -> w.from().equals("hold_level") && w.to().equals("pump_flow")));
        }
    }

    /** P-502 turned on its empty drum from the first hydrogen, drew gas into its suction and passed nothing for good. */
    @Test
    void anOilPumpThatHoldsALevelWaitsForTheOil() {
        var box = new Box(pump(new HydroControls.Holds(AHEAD, 15, .04))).with(FLOW, 1).with(DRUM, 25).with(COOL_WELL, 600).with(HOT_WELL, 650).with(AHEAD, 0);
        assertEquals("000000", box.runs(ControlOutput.Kind.DRIVE_RUN, 6));
        assertEquals(List.of(), box.alarms());
        for (double level : new double[]{6.1, 3.1}) assertEquals("1", box.with(AHEAD, level).runs(ControlOutput.Kind.DRIVE_RUN, 1));
        assertEquals("0", box.with(AHEAD, 2.9).runs(ControlOutput.Kind.DRIVE_RUN, 1));
        assertEquals(List.of("P-1 OFF: LOW LEVEL"), box.alarms());
    }

    @Test
    void theDistillatePumpRunsWhileItsDrumHoldsLiquid() {
        var box = new Box(HydroControls.lowLevel("P-2", DRIVE, new HydroControls.Drum("D-2", AHEAD), new HydroControls.Holds(AHEAD, 10, .04))).with(AHEAD, 0);
        assertEquals("0", box.runs(ControlOutput.Kind.DRIVE_RUN, 1));
        assertEquals(List.of(), box.alarms());
        for (double level : new double[]{4, 5.9}) assertEquals("0", box.with(AHEAD, level).runs(ControlOutput.Kind.DRIVE_RUN, 1));
        for (double level : new double[]{6.1, 5, 3.1}) assertEquals("1", box.with(AHEAD, level).runs(ControlOutput.Kind.DRIVE_RUN, 1));
        assertEquals("0", box.with(AHEAD, 2.9).runs(ControlOutput.Kind.DRIVE_RUN, 1));
        assertEquals(List.of("P-2 OFF: LOW LEVEL (D-2)"), box.alarms());
    }

    /** A wash pump runs while its header stands: from 2.5 bar at its suction down to 1.5, with an alarm once it was on. */
    @Test
    void aWashPumpStandsWithoutItsHeader() {
        var box = new Box(HydroControls.lowSuction("P-302", DRIVE, AHEAD, null)).with(AHEAD, 1e5);
        assertEquals("0", box.runs(ControlOutput.Kind.DRIVE_RUN, 1));
        assertEquals(List.of(), box.alarms(), "a start is no alarm");
        for (double bar : new double[]{1.6, 2.4}) assertEquals("0", box.with(AHEAD, bar * 1e5).runs(ControlOutput.Kind.DRIVE_RUN, 1));
        for (double bar : new double[]{2.6, 5, 1.6}) assertEquals("1", box.with(AHEAD, bar * 1e5).runs(ControlOutput.Kind.DRIVE_RUN, 1));
        assertEquals("0", box.with(AHEAD, 1.4e5).runs(ControlOutput.Kind.DRIVE_RUN, 1));
        assertEquals(List.of("P-302 OFF: LOW SUCTION PRESSURE"), box.alarms());
        assertEquals("1", box.with(AHEAD, 5e5).runs(ControlOutput.Kind.DRIVE_RUN, 1), "back by itself");
        assertFalse(box.with(AHEAD, Double.NaN).scan(ControlOutput.Kind.DRIVE_RUN).on(), "no reading");
    }

    /** U-500's: the oil's meter in kg/s, the water's drive in m³/s; no oil, no water, whatever the header has. */
    @Test
    void aWashPumpsFlowFollowsItsOil() {
        double share = 1.8 / 26.4, most = 1.8, density = 992.2;
        var box = new Box(HydroControls.lowSuction("P-503", DRIVE, AHEAD, new HydroControls.Follows(List.of(FLOW), share, most, density))).with(AHEAD, 5e5).with(FLOW, 0);
        assertEquals(0, box.scan(ControlOutput.Kind.DRIVE_FLOW).value());
        assertEquals(13.2 * share / density, box.with(FLOW, 13.2).scan(ControlOutput.Kind.DRIVE_FLOW).value(), 1e-15);
        assertEquals(most / density, box.with(FLOW, 40).scan(ControlOutput.Kind.DRIVE_FLOW).value(), 1e-15);
        assertTrue(box.scan(ControlOutput.Kind.DRIVE_RUN).on());
        assertFalse(box.with(AHEAD, 1e5).scan(ControlOutput.Kind.DRIVE_RUN).on());
    }

    /** A lean solvent pump holds its discharge pressure by its own page: its box gives it leave to run and writes no flow. */
    @Test
    void aPressurePumpsBoxWritesNoFlow() {
        var draft = HydroControls.lowLevel("P-602", DRIVE, new HydroControls.Drum("D-602", AHEAD), null);
        assertEquals(List.of(ControlOutput.Kind.DRIVE_RUN), draft.nodes().stream().filter(n -> n.handle() != null).map(n -> n.handle().kind()).toList());
        var box = new Box(draft).with(AHEAD, 5.9);
        assertEquals("0", box.runs(ControlOutput.Kind.DRIVE_RUN, 1));
        assertEquals("1", box.with(AHEAD, 6.1).runs(ControlOutput.Kind.DRIVE_RUN, 1));
        assertEquals("0", box.with(AHEAD, 2.9).runs(ControlOutput.Kind.DRIVE_RUN, 1));
        assertEquals(List.of("P-602 OFF: LOW LEVEL (D-602)"), box.alarms());
    }

    /** The rich flash drum's oil valve on its two levels, m: the body's from its bottom, the solvent's from its boot's bottom, 0.9 m lower. */
    @Test
    void theOilValveOpensOnALayerOfOilAlone() {
        double depth = .9;
        var box = new Box(HydroControls.skim(DRUM, AHEAD, depth, VALVE)).with(DRUM, 0).with(AHEAD, 0);
        assertEquals("0", box.runs(ControlOutput.Kind.VALVE_SWITCH, 1), "an empty drum reads 0 twice");
        assertEquals("0", box.with(DRUM, 1.2).with(AHEAD, 1.2 + depth).runs(ControlOutput.Kind.VALVE_SWITCH, 1), "solvent alone");
        assertEquals("0", box.with(AHEAD, 1.11 + depth).runs(ControlOutput.Kind.VALVE_SWITCH, 1), "9 cm of oil");
        assertEquals("1", box.with(AHEAD, 1.09 + depth).runs(ControlOutput.Kind.VALVE_SWITCH, 1), "11 cm");
        assertEquals("1", box.with(AHEAD, 1.14 + depth).runs(ControlOutput.Kind.VALVE_SWITCH, 1), "6 cm: down to 5");
        assertEquals("0", box.with(AHEAD, 1.16 + depth).runs(ControlOutput.Kind.VALVE_SWITCH, 1), "4 cm");
        assertEquals("1", box.with(AHEAD, 0).runs(ControlOutput.Kind.VALVE_SWITCH, 1), "oil alone");
        for (var lost : List.of(DRUM, AHEAD)) {
            double was = box.read.get(lost);
            assertFalse(box.with(lost, Double.NaN).scan(ControlOutput.Kind.VALVE_SWITCH).on(), "no reading");
            box.with(lost, was);
        }
    }

    /** 22 kg/s of solution at 45.4 % come back; the water holds them at 45 % by the search law, as the engine works a composition's hold. */
    @Test
    void theWaterHoldsTheSolutionsStrength() {
        double lean = 22, strong = .454, set = .45;
        var box = new Box(HydroControls.dilute(FLOW, VALVE, set, 1));
        box.regulator = com.wormzjl.icheme.science.control.SearchLaw.LAW;
        double water = 0;
        for (int i = 0; i < 60; i++) {
            water = box.with(FLOW, strong * lean / (lean + water)).scan(ControlOutput.Kind.VALVE_MASS_FLOW).value();
            assertTrue(water >= 0 && water <= 1, "water " + water);
        }
        assertEquals(set, strong * lean / (lean + water), 2e-4);
        assertEquals(lean * (strong / set - 1), water, .02);
        // With no reading the handle's own fail action shuts the water.
        for (var node : HydroControls.dilute(FLOW, VALVE, set, 1).nodes())
            if (node.block() instanceof Block.Handle handle) assertEquals(List.of(Block.Handle.Fail.VALUE, 0.0), List.of(handle.fail(), handle.failValue()));
    }

    @Test
    void theFuelFollowsTheOil() {
        var box = new Box(HydroControls.fuel(FLOW, VALVE, 13.05, 10.45)).with(FLOW, 0);
        assertEquals("0", box.runs(ControlOutput.Kind.VALVE_SWITCH, 1));
        assertEquals(List.of(), box.alarms());
        assertEquals("0", box.with(FLOW, 12).runs(ControlOutput.Kind.VALVE_SWITCH, 1));
        assertEquals("1", box.with(FLOW, -13.1).runs(ControlOutput.Kind.VALVE_SWITCH, 1));
        assertEquals("1", box.with(FLOW, 10.5).runs(ControlOutput.Kind.VALVE_SWITCH, 1));
        assertEquals("0", box.with(FLOW, 10.4).runs(ControlOutput.Kind.VALVE_SWITCH, 1), "at once");
        assertEquals(List.of("FUEL OFF: NO OIL"), box.alarms());
        assertEquals("1", box.with(FLOW, 26).runs(ControlOutput.Kind.VALVE_SWITCH, 1), "back by itself");
    }

    /**
     * The valve behind P-502 lets through its share of what T-501's outlet gives, at most the sheet's flow: while the sump fills that is less than the column makes. It starts on the make, as the meter of a standing pump reads
     * the bleed alone, and stands while the column makes none.
     */
    @Test
    void aPumpOnAColumnsBottomsTakesNoMoreThanItsOutletGives() {
        var takes = new HydroControls.Takes(PASSES, VALVE, SECOND_OIL, .98, 39.6, 11.9, 5.9, "BOTTOMS");
        var box = new Box(HydroControls.permissive("P-502", DRIVE, HYDROGEN, new HydroControls.Drum("D-501", DRUM), null, null, takes)).with(FLOW, 100).with(DRUM, 10).with(SECOND_OIL, 0).with(PASSES, 0);
        assertEquals("0".repeat(10), box.runs(ControlOutput.Kind.DRIVE_RUN, 10), "hydrogen stands, but the column makes nothing");
        assertEquals("1", box.with(SECOND_OIL, 29.3).with(PASSES, 3.6).runs(ControlOutput.Kind.DRIVE_RUN, 1), "the bleed alone passes, but the column makes oil");
        assertEquals(.98 * 22.8, box.with(PASSES, 22.8).scan(ControlOutput.Kind.VALVE_MASS_FLOW).value(), 1e-12, "the sump keeps the rest of the make");
        assertEquals(39.6, box.with(PASSES, 41).scan(ControlOutput.Kind.VALVE_MASS_FLOW).value(), 1e-12, "the set: the rest is the bleed");
        assertEquals("0", box.with(SECOND_OIL, 5).runs(ControlOutput.Kind.DRIVE_RUN, 1));
        assertEquals(List.of("P-502 OFF: NO BOTTOMS"), box.alarms());
        assertThrows(IllegalArgumentException.class, () -> HydroControls.permissive("P-502", DRIVE, HYDROGEN, new HydroControls.Drum("D-501", DRUM), null, new HydroControls.Holds(AHEAD, 15, .04), takes));
    }

    /** D-504's low-low switch: the column's feed and its heater's fuel stop on one drum's level, and come back by themselves. */
    @Test
    void aDrumThatRunsDryShutsBothItsValves() {
        var draft = HydroControls.lowLow(new HydroControls.Drum("D-504", DRUM), List.of(VALVE, VALVE + 1), "COLUMN FEED");
        assertEquals(List.of(ControlOutput.of(VALVE, ControlOutput.Kind.VALVE_SWITCH), ControlOutput.of(VALVE + 1, ControlOutput.Kind.VALVE_SWITCH)),
                draft.nodes().stream().filter(n -> n.handle() != null).map(n -> n.handle()).toList());
        assertEquals(2, draft.wires().stream().filter(w -> w.from().equals("holds_oil")).filter(w -> w.to().startsWith("valve_")).count(), "one switch works both");
        var box = new Box(draft).with(DRUM, 5.9);
        assertEquals("0", box.runs(ControlOutput.Kind.VALVE_SWITCH, 1));
        assertEquals("1", box.with(DRUM, 6.1).runs(ControlOutput.Kind.VALVE_SWITCH, 1));
        assertEquals("1", box.with(DRUM, 3.1).runs(ControlOutput.Kind.VALVE_SWITCH, 1));
        assertEquals("0", box.with(DRUM, 2.9).runs(ControlOutput.Kind.VALVE_SWITCH, 1));
        assertEquals(List.of("COLUMN FEED OFF: LOW LEVEL (D-504)"), box.alarms());
        assertEquals("1", box.with(DRUM, 25).runs(ControlOutput.Kind.VALVE_SWITCH, 1), "back by itself");
        assertFalse(box.with(DRUM, Double.NaN).scan(ControlOutput.Kind.VALVE_SWITCH).on(), "no reading");
    }

    @Test
    void theStripperSteamFollowsBothOils() {
        var box = new Box(HydroControls.ratio(List.of(FLOW, SECOND_OIL), VALVE, .0369, 1.081)).with(FLOW, 0).with(SECOND_OIL, 0);
        assertEquals(0, box.scan(ControlOutput.Kind.VALVE_MASS_FLOW).value());
        assertEquals(.0369 * 12, box.with(FLOW, -10).with(SECOND_OIL, 2).scan(ControlOutput.Kind.VALVE_MASS_FLOW).value(), 1e-12);
        assertEquals(1.081, box.with(FLOW, 60).scan(ControlOutput.Kind.VALVE_MASS_FLOW).value(), 1e-12);
    }

    /** The make-up is the pressure's own hold on the valve that feeds the loop, so the engine works it by the balance of the gas. */
    @Test
    void theMakeupHoldsThePressureWithinItsMost() {
        var box = new Box(HydroControls.fill(tag(8), VALVE, 138e5, .755, null)).with(tag(8), 137e5);
        box.regulator = (block, pv, sp, cells, seconds) -> {
            assertEquals(List.of(137e5, 138e5, 0., .755), List.of(pv.value(), sp.value(), block.low(), block.high()));
            return Scan.Regulated.of(Signal.of(.63, block.out()));
        };
        assertEquals(.63, box.scan(ControlOutput.Kind.VALVE_MASS_FLOW).value(), 1e-12);
        assertEquals(1, box.draft.wires().stream().filter(w -> w.from().equals("pressure")).filter(w -> w.to().equals("hold_pressure")).count(), "the tag goes straight to the hold");
    }

    /** The other half of the split range: the purge passes its purity flow up to 2 % over the loop's set, its most from 5 %, and nothing between takes a scan to come. */
    @Test
    void thePurgeOpensOnThePressureOverItsPurityFlow() {
        var box = new Box(HydroControls.fill(tag(8), VALVE, 138e5, .755, new HydroControls.Vent(VALVE + 1, .0368, .755)));
        box.regulator = (block, pv, sp, cells, seconds) -> Scan.Regulated.of(Signal.of(0, block.out()));
        var asked = new java.util.ArrayList<Double>();
        var purge = ControlOutput.of(VALVE + 1, ControlOutput.Kind.VALVE_MASS_FLOW).id();
        for (double share : new double[]{.97, 1, 1.02, 1.035, 1.05, 1.08}) {
            box.with(tag(8), share * 138e5).scan(ControlOutput.Kind.VALVE_MASS_FLOW);
            asked.add(box.last.handles().get(purge).value());
        }
        double[] expected = {.0368, .0368, .0368, .3775, .755, .755};
        for (int i = 0; i < expected.length; i++) assertEquals(expected[i], asked.get(i), 1e-9, "reading " + i);
        box.with(tag(8), Double.NaN).scan(ControlOutput.Kind.VALVE_MASS_FLOW);
        assertFalse(box.last.handles().get(purge).good(), "no reading: the valve stands");
    }

    /** The bypass follows the hot side's temperature by itself, the loop only trims it, and the whole stays in the valve's range. */
    @Test
    void theBypassFollowsTheEffluentAndTheLoopTrimsIt() {
        var box = new Box(HydroControls.cascade(COOL_WELL, HOT_WELL, VALVE, 547, new HydroControls.Ahead(655, 20, .2, 4), 10, 27));
        double[] trim = {0};
        box.regulator = (block, pv, sp, cells, seconds) -> {
            assertEquals(List.of(-4., 4., Block.Hold.Action.REVERSE), List.of(block.low(), block.high(), block.action()));
            return Scan.Regulated.of(Signal.of(trim[0], block.out()));
        };
        var kind = ControlOutput.Kind.VALVE_MASS_FLOW;
        assertEquals(22, box.with(COOL_WELL, 547).with(HOT_WELL, 665).scan(kind).value(), 1e-12);
        trim[0] = -3;
        assertEquals(19, box.scan(kind).value(), 1e-12);
        assertEquals(10, box.with(HOT_WELL, 560).scan(kind).value(), 1e-12);
        trim[0] = 4;
        assertEquals(27, box.with(HOT_WELL, 700).scan(kind).value(), 1e-12);
    }

    /**
     * Each quench valve passes what the bed above comes out over its temperature by, and its loop on the bed under it adds to that while the bed stands over its set and takes off it under it,
     * within the valve's range; a cool bed gets none, and where a thermowell reads nothing the valve stands as it stood.
     */
    @Test
    void theQuenchFollowsTheBedAboveAndTrimsTheBedUnderIt() {
        var box = new Box(HydroControls.quench(VALVE, List.of(tag(19), tag(22)), List.of(tag(20), tag(23)),
                List.of(new HydroControls.Quench(new HydroControls.Ahead(645, .1, .02, .05), 640, .25), new HydroControls.Quench(new HydroControls.Ahead(680, .8, .03, .4), 650, 1.6))))
                .with(tag(19), 645).with(tag(20), 641).with(tag(22), 680).with(tag(23), 652);
        double[] trim = {0};
        box.regulator = (block, pv, sp, cells, seconds) -> {
            boolean first = sp.value() == 640;
            assertEquals(first ? 641 : 652, pv.value(), "each valve reads the bed under it");
            assertEquals(first ? List.of(-.05, .05, Block.Hold.Action.REVERSE) : List.of(-.4, .4, Block.Hold.Action.REVERSE), List.of(block.low(), block.high(), block.action()));
            return Scan.Regulated.of(Signal.of(trim[0], block.out()));
        };
        var kind = ControlOutput.Kind.REACTOR_QUENCH;
        assertEquals(.1, box.scan(kind, 1).value(), 1e-12);
        assertEquals(.8, box.scan(kind, 2).value(), 1e-12);
        assertEquals(1.1, box.with(tag(22), 690).scan(kind, 2).value(), 1e-9, "10 K more from the bed above");
        trim[0] = .05;
        assertEquals(.15, box.scan(kind, 1).value(), 1e-12);
        assertEquals(1.6, box.with(tag(22), 720).scan(kind, 2).value(), 1e-12, "the valve's most");
        trim[0] = -.05;
        for (int i = 0; i < 12; i++) box.with(tag(22), 720).scan(kind, 2);
        assertEquals(1.6 - 20 * .8 / 200, box.with(tag(22), 640).scan(kind, 2).value(), 1e-3, "a cool bed: the valve closes slowly, its set in 200 s");
        for (int i = 0; i < 60; i++) box.scan(kind, 2);
        assertEquals(0, box.scan(kind, 2).value(), 1e-12, "and shuts");
        trim[0] = 0;
        assertFalse(box.with(tag(22), Double.NaN).scan(kind, 2).good(), "the bed above has no reading");
        assertTrue(box.with(tag(22), 680).scan(kind, 2).good());
        for (var node : box.draft.nodes()) if (node.block() instanceof Block.Handle handle) assertEquals(Block.Handle.Fail.HOLD, handle.fail());
    }

    /**
     * A bed above that swings by itself, two cycles up and two down, against a valve that sees it two cycles late: the bed under it never comes out hotter than the swing itself. A valve that closed as it
     * opens passed least when the bed came hottest, and the swing doubled.
     */
    @Test
    void aSwingDoesNotGrowOverAQuench() {
        var kind = ControlOutput.Kind.REACTOR_QUENCH;
        var box = new Box(HydroControls.quench(VALVE, List.of(tag(19)), List.of(tag(20)), List.of(new HydroControls.Quench(new HydroControls.Ahead(660, .5, .02, .25), 650, 1)))).with(tag(20), 650);
        box.regulator = (block, pv, sp, cells, seconds) -> Scan.Regulated.of(Signal.of(0, block.out()));
        double hottest = 0;
        for (int cycle = 0; cycle < 40; cycle++) {
            double comes = cycle / 2 % 2 == 0 ? 10 : -10, seen = cycle < 2 ? 0 : (cycle - 2) / 2 % 2 == 0 ? 10 : -10;
            double under = comes - (box.with(tag(19), 660 + seen).scan(kind, 1).value() - .5) / .02;
            if (cycle >= 12) hottest = Math.max(hottest, under);
        }
        assertTrue(hottest <= 10, "the bed under it at " + hottest + " K over its rest, for a swing of 10 K");
    }

    /** A bed that grows hot at its bottom is cooled whatever its top reads: the valve passes the larger of the two; at rest the bottom asks nothing. The first valve may stand in a line ahead of the reactor. */
    @Test
    void aBedsOwnBottomOverridesItsTop() {
        var kind = ControlOutput.Kind.REACTOR_QUENCH;
        var outs = List.of(ControlOutput.of(VALVE + 1, ControlOutput.Kind.VALVE_MASS_FLOW), ControlOutput.of(VALVE, kind, 1));
        var box = new Box(HydroControls.quench(outs, List.of(tag(19), tag(22)), List.of(tag(20), tag(23)), List.of(tag(22), tag(25)),
                List.of(new HydroControls.Quench(new HydroControls.Ahead(662, .4, .02, .2), 651, .8, 680.0), new HydroControls.Quench(new HydroControls.Ahead(670, .5, .03, .25), 661, 1, 683.0)), null))
                .with(tag(19), 662).with(tag(20), 651).with(tag(22), 670).with(tag(23), 661).with(tag(25), 673);
        box.regulator = (block, pv, sp, cells, seconds) -> Scan.Regulated.of(Signal.of(0, block.out()));
        assertEquals(.5, box.scan(kind, 1).value(), 1e-12, "at rest");
        assertEquals(.5, box.with(tag(25), 690).scan(kind, 1).value(), 1e-9, "7 K over asks .21, less than what it passes");
        assertEquals(.9, box.with(tag(25), 713).scan(kind, 1).value(), 1e-9, "30 K over");
        assertEquals(1, box.with(tag(25), 740).scan(kind, 1).value(), 1e-12, "the valve's most");
        assertThrows(IllegalArgumentException.class, () -> new HydroControls.Quench(new HydroControls.Ahead(662, .4, .02, .2), 651, .8, 650.0));
    }

    /** The quench is a share of the volume its compressor moves: on a gas half as heavy as the sheet's each valve passes half its kilograms; with no reading of the gas it stands as it stood. */
    @Test
    void theQuenchWeighsWhatItsGasWeighs() {
        var kind = ControlOutput.Kind.REACTOR_QUENCH;
        // The box reads one number on both of the compressor's channels, so the gas weighs 1 kg/m³: half of the sheet's 2.
        var box = new Box(HydroControls.quench(List.of(ControlOutput.of(VALVE, kind, 1)), List.of(tag(19)), List.of(tag(20)), List.of(),
                List.of(new HydroControls.Quench(new HydroControls.Ahead(645, .1, .02, .05), 640, .25)), new HydroControls.Loop(FLOW, 2)))
                .with(tag(19), 645).with(tag(20), 640).with(FLOW, 3);
        box.regulator = (block, pv, sp, cells, seconds) -> Scan.Regulated.of(Signal.of(0, block.out()));
        assertEquals(.05, box.scan(kind, 1).value(), 1e-12);
        assertEquals(.125, box.with(tag(19), 700).scan(kind, 1).value(), 1e-12, "the valve's most");
        assertFalse(box.with(FLOW, 0).scan(kind, 1).good(), "the compressor stands");
    }

    /** A separator's safety valve stands so far over its working pressure that this is nine tenths of its set over the air's. */
    @Test
    void theSafetyValvesStandOverTheirSeparators() {
        assertEquals(52.5e5, HydroUnitRig.relief(HydroUnit.SEPARATOR_PRESSURE), 1e-6);
        assertEquals(153.5e5, HydroUnitRig.relief(HydroResidueUnit.COLD_PRESSURE), 1e-6);
        assertEquals(145.5e5, HydroUnitRig.relief(HydroCrackerUnit.SEPARATOR_PRESSURE), 1e-6);
    }

    /** Every program as a box takes it: it compiles, within a box's blocks, its handles each once, its texts in what an alarm holds. */
    @Test
    void everyProgramIsWhatABoxTakes() {
        var holds = new HydroControls.Holds(AHEAD, 15, .04);
        var twelve = new HydroControls.Bed("R-501", java.util.stream.IntStream.range(20, 32).mapToObj(HydroControlsTest::tag).toList(), HydroControls.TREATING);
        var drafts = new LinkedHashMap<String, ProgramDraft>();
        drafts.put("permissive", HydroControls.permissive("P-502", DRIVE, HYDROGEN, new HydroControls.Drum("D-504", DRUM), twelve, holds));
        drafts.put("permissive on a column's bottoms", HydroControls.permissive("P-502", DRIVE, HYDROGEN, new HydroControls.Drum("D-501", DRUM), twelve, null, new HydroControls.Takes(PASSES, VALVE, SECOND_OIL, .98, 39.6, 11.9, 5.9, "BOTTOMS")));
        drafts.put("low level", HydroControls.lowLevel("P-402", DRIVE, new HydroControls.Drum("D-406", AHEAD), holds));
        drafts.put("low level alone", HydroControls.lowLevel("P-602", DRIVE, new HydroControls.Drum("D-602", AHEAD), null));
        drafts.put("low-low level", HydroControls.lowLow(new HydroControls.Drum("D-504", DRUM), List.of(VALVE, VALVE + 1), "COLUMN FEED"));
        drafts.put("low suction", HydroControls.lowSuction("P-302", DRIVE, AHEAD, null));
        drafts.put("low suction in ratio", HydroControls.lowSuction("P-503", DRIVE, AHEAD, new HydroControls.Follows(List.of(FLOW), .068, 1.8, 992.2)));
        drafts.put("skimming", HydroControls.skim(DRUM, AHEAD, .9, VALVE));
        drafts.put("strength", HydroControls.dilute(FLOW, VALVE, .45, 1));
        drafts.put("fuel", HydroControls.fuel(FLOW, VALVE, 13, 10));
        drafts.put("ratio", HydroControls.ratio(List.of(FLOW, SECOND_OIL), VALVE, .0369, 1.081));
        drafts.put("cascade", HydroControls.cascade(COOL_WELL, FLOW, VALVE, 500, 10, 27, false));
        drafts.put("cascade with its hot side ahead", HydroControls.cascade(COOL_WELL, HOT_WELL, VALVE, 547, new HydroControls.Ahead(655, 20, .2, 4), 10, 27));
        var ahead = new HydroControls.Ahead(655, .8, .03, .4);
        drafts.put("quench", HydroControls.quench(VALVE, List.of(tag(19), tag(22), tag(25)), List.of(tag(20), tag(23), tag(26)),
                List.of(new HydroControls.Quench(ahead, 613, .4), new HydroControls.Quench(ahead, 641, 1.6), new HydroControls.Quench(ahead, 646, 3))));
        var outs = java.util.stream.IntStream.rangeClosed(1, 3).mapToObj(i -> ControlOutput.of(VALVE, ControlOutput.Kind.REACTOR_QUENCH, i)).toList();
        drafts.put("quench on a compressor", HydroControls.quench(outs, List.of(tag(19), tag(22), tag(25)), List.of(tag(20), tag(23), tag(26)), List.of(tag(22), tag(25), tag(28)),
                List.of(new HydroControls.Quench(ahead, 613, .4, 690.), new HydroControls.Quench(ahead, 641, 1.6, 690.), new HydroControls.Quench(ahead, 646, 3, 690.)), new HydroControls.Loop(FLOW, 28)));
        drafts.put("make-up", HydroControls.fill(tag(8), VALVE, 138e5, .755, null));
        drafts.put("make-up and purge", HydroControls.fill(tag(8), VALVE, 138e5, .755, new HydroControls.Vent(VALVE + 1, .0368, .755)));
        drafts.put("board", HydroControls.board(java.util.stream.IntStream.range(0, 5).mapToObj(i -> new HydroControls.Drum("D-50" + i, tag(40 + i))).toList(), List.of(twelve, new HydroControls.Bed("R-502", twelve.wells(), HydroControls.TREATING)), List.of(new HydroControls.Treated("T-502", tag(50)))));
        drafts.forEach((name, draft) -> {
            assertDoesNotThrow(() -> compiled(draft), name);
            assertDoesNotThrow(() -> HydroControls.on(draft), name);
            assertTrue(draft.nodes().size() <= Program.LIMIT, name + " has " + draft.nodes().size() + " blocks");
            var cells = new HashSet<List<Integer>>();
            for (var node : draft.nodes()) assertTrue(cells.add(List.of(node.x(), node.y())), name + ": " + node.id() + " lies on another block");
        });
    }

    /** A loop that is given more than it uses vents the rest: the reviews' mark is met by a shut relief alone. */
    @Test
    void aReliefThatPassesGasAtRestIsAMiss() {
        assertEquals(List.of(), HydroUnitRig.vented("U-300", HydroUnitRig.RELIEF, 0));
        assertEquals(List.of(), HydroUnitRig.vented("U-300", HydroUnitRig.RELIEF, HydroUnitRig.VENTED_MOST));
        // U-300 on the pressure law of its compressor's suction, 2026-12-27.
        assertEquals(List.of("U-300's LOOP RELIEF vents 0.457 kg/s"), HydroUnitRig.vented("U-300", HydroUnitRig.RELIEF, .457));
        assertEquals(1, HydroUnitRig.vented("U-300", HydroUnitRig.RELIEF, Double.NaN).size());
        assertEquals(List.of(), HydroUnitRig.purged("U-400's purge", .0368, .036832));
        assertEquals(List.of("U-400's purge is 0.0 kg/s for 0.036832"), HydroUnitRig.purged("U-400's purge", 0, .036832), "a valve that faces backwards");
        assertEquals(1, HydroUnitRig.purged("U-400's purge", Double.NaN, .036832).size());
    }
}
