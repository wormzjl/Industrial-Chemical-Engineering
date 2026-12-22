package com.wormzjl.icheme.science.flowsheet;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.wormzjl.icheme.science.flowsheet.unit.TrickleBedUnit;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.reactor.BedSolve;
import com.wormzjl.icheme.science.reactor.EngineBedThermo;
import com.wormzjl.icheme.science.solute.TagModel;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The trickle bed on a sheet (batch 2026-12-11-catalyst-trickle-bed, S1.1): a straight-run diesel and its hydrogen through one zone
 * of the reference catalyst at 60 bar. The bed removes sulfur, takes hydrogen and heats its effluent; mass closes to the bit's
 * order and the energy closes on the reactions' heat the unit books; an aged catalyst leaves more sulfur; an unwired hydrogen
 * inlet refuses the sheet; a quench with no injecting distributor refuses the door.
 */
final class TrickleBedUnitTest {
    private static final MaterialCatalog CATALOG = MaterialCatalog.bundled();
    private static final String NETWORK = CATALOG.presets().network().packageId();
    private static final FluidThermodynamics MODEL = FluidThermodynamics.forNetwork(CATALOG, NETWORK);
    private static final List<String> AXIS = MODEL.components();
    private static final TagModel TAGS = MODEL.tagModel();
    /** The feed's and the gas's temperature, K (335 °C), and pressure, Pa. */
    private static final double HOT = 608.15, INLET = 65e5;
    /** The diesel's cuts: the network's petroleum fractions boiling from 200 to 370 °C. */
    private static final double LIGHTEST = 473.15, HEAVIEST = 643.15;

    /** 1 kg/s of diesel, equal masses of each cut in its range, with the default crude's contents. */
    private static Flowsheet.Feed diesel() {
        return diesel(HOT);
    }

    /** {@link #diesel()} at {@code kelvin}. */
    private static Flowsheet.Feed diesel(double kelvin) {
        var axis = new EngineBedThermo(MODEL).axis(TAGS.tags());
        var cuts = BedSolve.Cuts.of(CATALOG, NETWORK, axis);
        var picked = new ArrayList<Integer>();
        for (int i = 0; i < AXIS.size(); i++)
            if (axis.cut()[i] && CATALOG.name(AXIS.get(i)).kind().equals("petroleum_fraction") && cuts.boilingKelvin()[i] >= LIGHTEST && cuts.boilingKelvin()[i] <= HEAVIEST)
                picked.add(i);
        assertTrue(!picked.isEmpty(), "the network holds diesel cuts");
        var amounts = new LinkedHashMap<String, Double>();
        for (int i : picked) amounts.put(AXIS.get(i), 1. / picked.size() / axis.molarMass()[i]);
        return new Flowsheet.Feed(kelvin, INLET, amounts, List.of(), new JsonObject(), new Flowsheet.Crude("diesel", Map.of(), new JsonObject(), Map.of()));
    }

    /** About 300 normal m³ of hydrogen a m³ of the diesel. */
    private static Flowsheet.Feed hydrogen() {
        return new Flowsheet.Feed(HOT, INLET, Map.of("Hydrogen", 15.), List.of());
    }

    private static String door(double age) {
        return "{\"diameter\": 1, \"pressure\": 6e6, \"age_hours\": " + age + ", \"zones\": [{\"height\": 3, \"catalyst\": \"" + TrickleBedUnit.REFERENCE_CATALYST
                + "\"}], \"quench\": [], \"thermowells\": []}";
    }

    private static Flowsheet sheet(String door, boolean wired, @org.jetbrains.annotations.Nullable Flowsheet.Feed quench) {
        var units = List.of(new Flowsheet.Unit("R", TrickleBedUnit.TYPE, "R-101", 0, 0, new Params(JsonParser.parseString(door).getAsJsonObject())));
        var streams = new ArrayList<Flowsheet.Stream>();
        streams.add(new Flowsheet.Stream("F", "diesel", null, new Flowsheet.End("R", TrickleBedUnit.FEED), diesel()));
        if (wired) streams.add(new Flowsheet.Stream("H", "hydrogen", null, new Flowsheet.End("R", TrickleBedUnit.HYDROGEN), hydrogen()));
        if (quench != null) streams.add(new Flowsheet.Stream("Q", "quench", null, new Flowsheet.End("R", TrickleBedUnit.QUENCH), quench));
        streams.add(new Flowsheet.Stream("P", "effluent", new Flowsheet.End("R", TrickleBedUnit.EFFLUENT), null, null));
        var record = CATALOG.catalysts().designs().get(TrickleBedUnit.REFERENCE_CATALYST);
        return new Flowsheet(new Flowsheet.Basis(NETWORK, "test", AXIS), units, streams, FlowsheetSolver.Settings.DEFAULT, com.wormzjl.icheme.science.flowsheet.sizing.SizingFacts.NONE, new JsonObject(),
                List.of(new Flowsheet.Catalyst(TrickleBedUnit.REFERENCE_CATALYST, record.design())));
    }

    private static FlowsheetRun run(Flowsheet sheet) {
        return FlowsheetRuns.run(sheet, CATALOG, () -> {
        });
    }

    private static FlowsheetRun steady(String door) {
        var run = run(sheet(door, true, null));
        assertEquals(FlowsheetRun.Status.STEADY, run.status(), () -> "log " + run.log());
        return run;
    }

    private static java.util.stream.Stream<Note> notes(FlowsheetRun run) {
        return java.util.stream.Stream.concat(run.log().stream(), run.reports().values().stream().flatMap(report -> report.notes().stream()));
    }

    private static double sulfur(FlowStream stream) {
        int t = TAGS.indexOf("sulfur");
        return stream.tags() == null ? 0 : stream.tags().total(t);
    }

    @Test void aDieselLosesItsSulfurAndTheBalancesClose() {
        var run = steady(door(0));
        var r = run.reports().get("R").readings();
        var feed = run.streams().get("F");
        var gas = run.streams().get("H");
        var out = run.streams().get("P");
        double sulfurIn = sulfur(feed) / feed.mass(), sulfurOut = r.get(TrickleBedUnit.SULFUR_OUT);
        System.out.printf(Locale.ROOT, "BAND trickle bed diesel: sulfur %.1f -> %.1f mg/kg, hydrogen %.4f kg/s, mixed inlet %.1f K, outlet %.1f K, drop %.0f Pa, least wetting %.3f%n",
                sulfurIn * 1e6, sulfurOut * 1e6, r.get(TrickleBedUnit.HYDROGEN_CONSUMED), r.get(TrickleBedUnit.MIXED_INLET_TEMPERATURE), out.temperature(),
                r.get(TrickleBedUnit.PRESSURE_DROP), r.getOrDefault(TrickleBedUnit.LEAST_WETTING, Double.NaN));
        assertTrue(sulfurIn > 0, "the default crude's contents give the diesel its sulfur");
        assertTrue(sulfurOut < sulfurIn, "the bed removes sulfur");
        assertTrue(r.get(TrickleBedUnit.HYDROGEN_CONSUMED) > 0, "and takes hydrogen");
        assertTrue(r.get(TrickleBedUnit.REACTION_HEAT) > 0, "its reactions give heat");
        assertTrue(out.temperature() > r.get(TrickleBedUnit.MIXED_INLET_TEMPERATURE), "the effluent leaves hotter than the mixed inlet");
        assertEquals(6e6, out.pressure(), 1e-6, "at the outlet's set");
        assertTrue(r.get(TrickleBedUnit.PRESSURE_DROP) > 0);
        // Mass closes exactly; the energy closes on the booked heat, to the flash's own tolerance (FlowThermo's enthalpy share).
        double massIn = feed.mass() + gas.mass();
        assertEquals(massIn, out.mass(), 1e-9 * massIn, "mass, with the tags the cycle books on its account rows");
        double heatIn = feed.enthalpy() + gas.enthalpy() + r.get(TrickleBedUnit.REACTION_HEAT), scale = Math.abs(feed.enthalpy()) + Math.abs(gas.enthalpy()) + Math.abs(out.enthalpy());
        assertEquals(heatIn, out.enthalpy(), 1e-7 * scale, "energy");
        assertEquals(0, run.reports().get("R").duty(), 0, "the bed is adiabatic");
    }

    /**
     * The sizing stage (S1.5): the reactor's size is its door's setup, rated on the run's readings, Size all leaves the door as
     * it is, and Send to block carries the setup with the trickle bed it builds.
     */
    @Test void theBedIsRatedAsItsDoorSetsItAndSentWithItsSetup() {
        var sheet = sheet(door(0), true, null);
        var run = run(sheet);
        assertEquals(FlowsheetRun.Status.STEADY, run.status(), () -> "log " + run.log());
        var thermo = new FlowThermo(MODEL, CATALOG, NETWORK, () -> {
        });
        var all = com.wormzjl.icheme.science.material.MaterialRuntime.with(CATALOG, NETWORK, () -> FlowsheetRuns.sizeAll(sheet, run, thermo));
        var sized = all.sized().units().get("R");
        var size = assertInstanceOf(com.wormzjl.icheme.science.flowsheet.sizing.ReactorSizing.Size.class, sized.size());
        assertEquals(1, size.diameter(), 0);
        assertEquals(List.of(3.), size.zoneHeights());
        assertTrue(sized.rating().readings().stream().anyMatch(r -> r.limit() == com.wormzjl.icheme.science.flowsheet.sizing.Limit.REACTOR_CRUSH), () -> "rows " + sized.rating().readings());
        assertEquals(sheet.units().getFirst().params(), all.sheet().units().getFirst().params(), "Size all leaves the reactor's door as it is");
        var sent = com.wormzjl.icheme.science.flowsheet.sizing.SheetSizing.designs(all.sheet(), all.sized()).stream()
                .filter(d -> d.shape().kind() == com.wormzjl.icheme.science.equipment.EquipmentShape.Kind.TRICKLE_BED_REACTOR).toList();
        assertEquals(1, sent.size(), () -> "sent " + sent);
        assertEquals(size.design(), sent.getFirst().reactor(), "Send to block carries the setup");
    }

    /**
     * The package's done criterion (S1): a fired heater brings the diesel from 250 to 335 °C, the trickle bed treats it with its
     * hydrogen and a drum parts the effluent's gas from its oil. The sheet solves and sizes, and Send to block lands the reactor's
     * design on a constructor's draft, which builds the shape it was sent with.
     */
    @Test void aHeaterBedAndDrumSheetSolvesSizesAndLandsItsReactor() {
        var heater = new Params(JsonParser.parseString("{\"temperature\": " + HOT + "}").getAsJsonObject());
        var units = List.of(new Flowsheet.Unit("H", "fired_heater", "H-101", 0, 0, heater),
                new Flowsheet.Unit("R", TrickleBedUnit.TYPE, "R-101", 100, 0, new Params(JsonParser.parseString(door(0)).getAsJsonObject())),
                new Flowsheet.Unit("D", "drum", "V-101", 200, 0, Params.none()));
        var streams = List.of(new Flowsheet.Stream("F", "diesel", null, new Flowsheet.End("H", "a"), diesel(523.15)),
                new Flowsheet.Stream("FH", "hot diesel", new Flowsheet.End("H", "b"), new Flowsheet.End("R", TrickleBedUnit.FEED), null),
                new Flowsheet.Stream("G", "hydrogen", null, new Flowsheet.End("R", TrickleBedUnit.HYDROGEN), hydrogen()),
                new Flowsheet.Stream("P", "effluent", new Flowsheet.End("R", TrickleBedUnit.EFFLUENT), new Flowsheet.End("D", "in"), null),
                new Flowsheet.Stream("V", "gas", new Flowsheet.End("D", "gas"), null, null),
                new Flowsheet.Stream("L", "oil", new Flowsheet.End("D", "oil"), null, null),
                new Flowsheet.Stream("W", "water", new Flowsheet.End("D", "water"), null, null));
        var record = CATALOG.catalysts().designs().get(TrickleBedUnit.REFERENCE_CATALYST);
        var sheet = new Flowsheet(new Flowsheet.Basis(NETWORK, "test", AXIS), units, streams, FlowsheetSolver.Settings.DEFAULT,
                com.wormzjl.icheme.science.flowsheet.sizing.SizingFacts.NONE, new JsonObject(), List.of(new Flowsheet.Catalyst(TrickleBedUnit.REFERENCE_CATALYST, record.design())));
        var run = run(sheet);
        assertEquals(FlowsheetRun.Status.STEADY, run.status(), () -> "log " + run.log());
        var r = run.reports().get("R").readings();
        var feed = run.streams().get("F");
        double sulfurIn = sulfur(feed) / feed.mass(), sulfurOut = r.get(TrickleBedUnit.SULFUR_OUT);
        var outlets = new ArrayList<String>();
        for (int z = 0; r.containsKey(TrickleBedUnit.zone(z, TrickleBedUnit.OUTLET)); z++)
            outlets.add(String.format(Locale.ROOT, "%.1f", r.get(TrickleBedUnit.zone(z, TrickleBedUnit.OUTLET))));
        System.out.printf(Locale.ROOT, "BAND trickle bed sheet (heater, bed, drum): heater outlet %.1f K, sulfur %.1f -> %.1f mg/kg, zone outlets %s K, drum gas %.4f kg/s, oil %.4f kg/s%n",
                run.streams().get("FH").temperature(), sulfurIn * 1e6, sulfurOut * 1e6, String.join(", ", outlets), run.streams().get("V").mass(), run.streams().get("L").mass());
        assertTrue(run.streams().get("FH").temperature() > feed.temperature(), "the heater brings the diesel towards the bed's inlet");
        assertTrue(run.reports().get("H").duty() > 0, "by firing");
        assertTrue(sulfurOut < sulfurIn, "the bed removes sulfur");
        assertTrue(!outlets.isEmpty(), () -> "zone outlets in " + r.keySet());
        assertTrue(run.streams().get("V").mass() > 0 && run.streams().get("L").mass() > 0, "the drum parts gas from oil");
        // Sizes: every unit has a size.
        var thermo = new FlowThermo(MODEL, CATALOG, NETWORK, () -> {
        });
        var all = com.wormzjl.icheme.science.material.MaterialRuntime.with(CATALOG, NETWORK, () -> FlowsheetRuns.sizeAll(sheet, run, thermo));
        for (var id : List.of("H", "R", "D"))
            assertTrue(all.sized().units().get(id) != null && all.sized().units().get(id).size() != null, () -> id + " sized: " + all.sized().units().get(id));
        // Send to block: the reactor's design lands on a constructor's draft, which builds the sent shape.
        var sent = com.wormzjl.icheme.science.flowsheet.sizing.SheetSizing.designs(all.sheet(), all.sized()).stream()
                .filter(d -> d.shape().kind() == com.wormzjl.icheme.science.equipment.EquipmentShape.Kind.TRICKLE_BED_REACTOR).toList();
        assertEquals(1, sent.size(), () -> "sent " + sent);
        var reactor = sent.getFirst();
        assertTrue(reactor.reactor() != null, "the sent trickle bed carries its design");
        var draft = com.wormzjl.icheme.world.level.block.entity.EquipmentConstructorBlockEntity.Design.DEFAULT.landed(reactor);
        assertEquals(reactor.reactor(), draft.reactor());
        // A constructor facing south builds a structure heading north, as a sent design's shape heads.
        var built = draft.shape(net.minecraft.core.Direction.SOUTH);
        assertEquals(reactor.shape(), built);
        assertTrue(com.wormzjl.icheme.science.equipment.ReactorLayout.builds(reactor.reactor(), built), "the draft builds the reactor's design");
    }

    @Test void anAgedCatalystLeavesMoreSulfur() {
        double fresh = steady(door(0)).reports().get("R").readings().get(TrickleBedUnit.SULFUR_OUT);
        double aged = steady(door(4000)).reports().get("R").readings().get(TrickleBedUnit.SULFUR_OUT);
        assertTrue(aged > fresh, () -> "aged " + aged + ", fresh " + fresh);
    }

    @Test void aBedWithoutItsHydrogenDoesNotRun() {
        var run = run(sheet(door(0), false, null));
        assertTrue(notes(run).anyMatch(note -> note.key().equals("unit.free_inlet") && note.arguments().equals(List.of(TrickleBedUnit.HYDROGEN))), () -> "log " + run.log());
    }

    /** FR-32: a bed with nothing to wear says which: no zone holds catalyst, or no feed reaches it. Neither solves a bed. */
    @Test void aBedWithNoLifeSaysWhy() {
        var none = life(door(0).replace(TrickleBedUnit.REFERENCE_CATALYST, ""), FlowStream.empty(AXIS.size()));
        assertEquals(TrickleBedUnit.Life.None.NO_CATALYST, none.none());
        var dry = life(door(0), FlowStream.empty(AXIS.size()));
        assertEquals(TrickleBedUnit.Life.None.NO_FEED, dry.none());
        for (var life : List.of(none, dry)) assertTrue(life.steps().isEmpty() && Double.isNaN(life.stoppedHours()) && life.stoppedWhy().isEmpty());
    }

    private static TrickleBedUnit.Life life(String door, FlowStream feed) {
        var empty = FlowStream.empty(AXIS.size());
        return TrickleBedUnit.life(new Params(JsonParser.parseString(door).getAsJsonObject()), name -> CATALOG.catalysts().designs().get(name).design(), new FlowThermo(MODEL, CATALOG, NETWORK, () -> {
        }), feed, empty, empty);
    }

    /** FR-36: a quench set above 0 with no stream on the quench inlet takes nothing, and the unit says so; a set of 0 asks for nothing. */
    @Test void aQuenchSetWithNoStreamIsNoted() {
        String door = "{\"diameter\": 1, \"pressure\": 6e6, \"zones\": [{\"height\": 1, \"catalyst\": \"" + TrickleBedUnit.REFERENCE_CATALYST + "\"}, {\"height\": 1, \"catalyst\": \""
                + TrickleBedUnit.REFERENCE_CATALYST + "\"}], \"quench\": [{\"on\": \"on\", \"flow\": 0.5, \"capacity\": 2}], \"thermowells\": []}";
        var run = steady(door);
        assertTrue(notes(run).anyMatch(note -> note.key().equals("trickle_bed.quench_unwired") && note.severity() == Note.Severity.WARNING), () -> "log " + run.log());
        assertEquals(0, run.reports().get("R").readings().get(TrickleBedUnit.quenchFlow(0)), "it takes nothing");
        var shut = steady(door.replace("0.5", "0"));
        assertTrue(notes(shut).noneMatch(note -> note.key().equals("trickle_bed.quench_unwired")));
    }

    @Test void aQuenchNeedsADistributorThatInjects() {
        String door = "{\"diameter\": 1, \"pressure\": 6e6, \"zones\": [{\"height\": 3, \"catalyst\": \"" + TrickleBedUnit.REFERENCE_CATALYST + "\"}, {\"height\": 3, \"catalyst\": \""
                + TrickleBedUnit.REFERENCE_CATALYST + "\"}], \"quench\": [{\"on\": \"off\"}], \"thermowells\": []}";
        var run = run(sheet(door, true, new Flowsheet.Feed(353.15, INLET, Map.of("Hydrogen", 2.), List.of())));
        assertTrue(notes(run).anyMatch(note -> note.key().equals("unit.setting") && note.arguments().equals(List.of("quench"))), () -> "log " + run.log());
    }
}
