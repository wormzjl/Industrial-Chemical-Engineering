package com.wormzjl.icheme.runtime.control;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Device;
import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Direction;
import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Position;
import com.wormzjl.icheme.runtime.instrument.Sensor;
import com.wormzjl.icheme.science.control.Block;
import com.wormzjl.icheme.science.control.Dimension;
import com.wormzjl.icheme.science.control.Program;
import com.wormzjl.icheme.science.control.ProgramCompiler;
import com.wormzjl.icheme.science.control.Scan;
import com.wormzjl.icheme.science.control.Wire;
import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.fluid.network.PipeResistance;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;
import com.wormzjl.icheme.world.inventory.ControlMenuCommands;

import net.minecraft.nbt.TagParser;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * A box's program edit (batch 2026-12-01-control-system, brief 3 step 4): the live catalog's refusals in words, the claim
 * rule, the folding of a cadence's edits into one revision, the cells a new program keeps, and the simple form back after a
 * drop.
 */
class ProgramEditTest {
    private static final String DIM = "minecraft:overworld";
    private static final UUID BOX = new UUID(0, 2);
    private static final long VALVE = 12;
    private static final PipeResistance.Geometry PIPE = new PipeResistance.Geometry(1, .05, PipeResistance.DEFAULT_ROUGHNESS_METRES, 0);
    private static final Device CONTROL_VALVE = Device.builder(VALVE, new Position(DIM, 12, 64, 0), Kind.PIPE, Direction.EAST, PIPE,
            new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW, 2, new UUID(5, 1), 3)).build();
    private static final ControlOutput MASS = ControlOutput.of(VALVE, ControlOutput.Kind.VALVE_MASS_FLOW);
    private static final ControlOutput PRESSURE = ControlOutput.of(VALVE, ControlOutput.Kind.VALVE_PRESSURE);
    private static final ControlInput FLOW = ControlInput.builtIn(40, 40, "outlet_flow", Sensor.Kind.FLOW, "MOVER:OUTLET");

    /** The plant at Apply: what the box's cables reach and what each host offers. */
    private static final class Reach implements ProgramRun.Plant {
        final Set<Long> unwired = new HashSet<>();
        Device valve = CONTROL_VALVE;

        public boolean wired(UUID panel, long host) { return !unwired.contains(host); }
        public Device device(long host) { return host == VALVE ? valve : null; }
        public long columnLoop(long host) { return 0; }
        public boolean reserved(long host) { return false; }
        public List<ControlOutput> channels(long host) { return ControlOutputs.channels(host, device(host), false, false); }
        public boolean coupled(long source, long host) { return true; }
        public ControlSettings.Action action(long sensorHost, long host) { return null; }
        public Scan.Regulator nativeLaw(UUID key, ControlSettings s, ControlInput sensor, Sensor.Reading reading, ControlOutput output, long unit) {
            throw new AssertionError("no run at Apply");
        }
        public ProgramRun.Put inForce(ControlOutput output) { return null; }
        public double seconds() { return 5; }
    }

    private static ProgramFacts facts(List<Block> blocks, List<Wire> wires, Map<String, ControlOutput> handles) {
        var places = new HashMap<String, ProgramFacts.Place>();
        for (int i = 0; i < blocks.size(); i++) places.put(blocks.get(i).id(), new ProgramFacts.Place(0, 40 * i));
        return new ProgramFacts(true, new Program(blocks, wires), places, handles);
    }

    /** A flow tag in {@code dimension} straight to the valve's mass flow handle. */
    private static ProgramFacts direct(Dimension dimension) {
        return facts(List.of(new Block.Tag("pv", FLOW.instance(), dimension), new Block.Handle("out", MASS.id(), Block.Handle.Fail.HOLD, 0)),
                List.of(new Wire("pv", 0, "out", 0)), Map.of("out", MASS));
    }

    private static final Map<UUID, ControlInput> SENSORS = Map.of(FLOW.instance(), FLOW);

    @Test
    void eachReasonAnswersWithItsWordsAndBlock() {
        for (var reason : ProgramCompiler.Reason.values())
            assertEquals(reason.name().replace('_', ' '), ProgramRun.words(reason));
        var reach = new Reach();
        assertNull(ProgramRun.refusal(reach, BOX, direct(Dimension.MASS_FLOW), SENSORS));
        assertNull(ProgramRun.refusal(reach, BOX, direct(Dimension.NUMBER), SENSORS), "a plain number fits the flow");
        // A flowmeter offers its mass and its volume flow, no pressure: a pressure tag on it is refused by the live catalog.
        var volume = facts(List.of(new Block.Tag("pv", FLOW.instance(), Dimension.VOLUME_FLOW), new Block.Publish("pub", "v")),
                List.of(new Wire("pv", 0, "pub", 0)), Map.of());
        assertNull(ProgramRun.refusal(reach, BOX, volume, SENSORS));
        var pressure = facts(List.of(new Block.Tag("pv", FLOW.instance(), Dimension.PRESSURE), new Block.Publish("pub", "p")),
                List.of(new Wire("pv", 0, "pub", 0)), Map.of());
        assertEquals("DIMENSION pv", ProgramRun.refusal(reach, BOX, pressure, SENSORS), "a flowmeter offers no pressure");
        assertEquals("UNKNOWN TAG pv", ProgramRun.refusal(reach, BOX, direct(Dimension.MASS_FLOW), Map.of()), "no such input");
        reach.unwired.add(FLOW.host());
        assertEquals("UNKNOWN TAG pv", ProgramRun.refusal(reach, BOX, direct(Dimension.MASS_FLOW), SENSORS), "no cable to the meter");
        reach.unwired.clear();
        reach.unwired.add(VALVE);
        assertEquals("UNKNOWN HANDLE out", ProgramRun.refusal(reach, BOX, direct(Dimension.MASS_FLOW), SENSORS), "no cable to the valve");
        reach.unwired.clear();
        reach.valve = Device.builder(VALVE, new Position(DIM, 12, 64, 0), Kind.PIPE, Direction.EAST, PIPE, FlowControl.ControlValve.onOff()).build();
        assertEquals("UNKNOWN HANDLE out", ProgramRun.refusal(reach, BOX, direct(Dimension.MASS_FLOW), SENSORS), "the valve is a shutoff now");
    }

    @Test
    void aProgramThatClaimsAHostTwiceIsRefused() {
        var twice = facts(List.of(new Block.Constant("m", Dimension.MASS_FLOW, 1), new Block.Constant("p", Dimension.PRESSURE, 2e5),
                        new Block.Handle("flow", MASS.id(), Block.Handle.Fail.HOLD, 0), new Block.Handle("press", PRESSURE.id(), Block.Handle.Fail.HOLD, 0)),
                List.of(new Wire("m", 0, "flow", 0), new Wire("p", 0, "press", 0)), Map.of("flow", MASS, "press", PRESSURE));
        assertEquals(ProgramRun.OUTPUT_WRITTEN_TWICE + " press", ProgramRun.refusal(new Reach(), BOX, twice, SENSORS));
    }

    private static ControlFacts store() throws Exception {
        return ControlFacts.load(TagParser.parseTag(Files.readString(Path.of("src/test/resources/compat/control/control-7-program.snbt"))));
    }

    @Test
    void aCadencesEditsOfOneBoxFoldIntoOneRevision() throws Exception {
        var facts = store();
        var panel = facts.panel(BOX);
        long revision = panel.revision();
        var settings = new ControlSettings("FIC-9", false, FLOW.instance(), VALVE, Sensor.Unit.KILOGRAM_PER_SECOND, 1, ControlSettings.Action.OUTLET);
        var program = direct(Dimension.MASS_FLOW);
        var menu = new ControlMenuCommands();
        var batch = new ControlEditBatch<ControlService.Intent>();
        // A settings edit, then a program edit, of one box in one cadence: each answered, the intent keeps both.
        batch.accept(BOX, revision, menu, 1, ControlService.Intent.NONE.settings(settings));
        batch.accept(BOX, revision, menu, 2, batch.settings(BOX).program(program));
        var answers = menu.take();
        assertEquals(List.of(new ControlMenuCommands.Result(1, revision + 1, ColumnCommands.APPLIED),
                new ControlMenuCommands.Result(2, revision + 1, ColumnCommands.APPLIED)), answers);
        var applied = new ArrayList<ControlFacts.Panel>();
        batch.apply((id, intent) -> {
            assertTrue(intent.forgets(facts.panel(id)));
            facts.panel(intent.apply(facts.panel(id)));
            applied.add(facts.panel(id));
        });
        assertEquals(1, applied.size());
        var after = facts.panel(BOX);
        assertEquals(revision + 1, after.revision(), "one revision for the cadence");
        assertEquals(settings, after.settings());
        assertEquals(program, after.program());
        assertTrue(menu.matches(BOX, revision, after.revision()), "the session that edited owns the new revision");
    }

    @Test
    void theCellsOfKeptBlocksStayAndOfAChangedKindGo() throws Exception {
        var facts = store();
        var panel = facts.panel(BOX);
        var image = panel.program().program();
        // The compare's band changes (same kind: its cell stays); the latch becomes an and (no memory: its cell goes).
        var blocks = new ArrayList<Block>();
        for (var block : image.blocks())
            blocks.add(switch (block.id()) {
                case "cmp" -> new Block.Compare("cmp", Block.Compare.Mode.ABOVE, 2_000, false);
                case "lat" -> new Block.And("lat");
                default -> block;
            });
        var next = new ProgramFacts(true, new Program(blocks, image.wires()), panel.program().places(), panel.program().handles());
        facts.cells(BOX, Map.of("cmp", new double[] {1}, "lat", new double[] {1}));
        facts.panel(ControlService.Intent.NONE.program(next).apply(panel));
        assertEquals(Set.of("cmp"), facts.cells(BOX).keySet());
        assertArrayEquals(new double[] {1}, facts.cells(BOX).get("cmp"));
        // A settings edit keeps the program and its cells, and forgets nothing that runs.
        var settings = new ControlSettings("PDIC-2", true, FLOW.instance(), VALVE, Sensor.Unit.KILOGRAM_PER_SECOND, 1, ControlSettings.Action.OUTLET);
        var intent = ControlService.Intent.NONE.settings(settings);
        assertFalse(intent.forgets(facts.panel(BOX)));
        facts.panel(intent.apply(facts.panel(BOX)));
        assertEquals(next, facts.panel(BOX).program());
        assertEquals(Set.of("cmp"), facts.cells(BOX).keySet());
    }

    /**
     * A program that does not run leaves its output to another: its hold takes over anew when it runs again, and keeps its last output for
     * a start that finds no other. The other blocks remember. A hold on another handle starts from nothing.
     */
    @Test
    void aHoldThatDidNotRunStartsAnew() throws Exception {
        var facts = store();
        var hold = new Block.Hold("hold", 0, 2, Block.Hold.Action.AUTO, Dimension.MASS_FLOW);
        var on = facts(List.of(new Block.Tag("f", FLOW.instance(), Dimension.MASS_FLOW), new Block.Constant("sp", Dimension.MASS_FLOW, 1), hold,
                new Block.Compare("cmp", Block.Compare.Mode.ABOVE, 0, false), new Block.Handle("out", MASS.id(), Block.Handle.Fail.HOLD, 0)),
                List.of(new Wire("f", 0, "hold", 0), new Wire("sp", 0, "hold", 1), new Wire("f", 0, "cmp", 0), new Wire("sp", 0, "cmp", 1),
                        new Wire("hold", 0, "out", 0)), Map.of("out", MASS));
        var off = new ProgramFacts(false, on.program(), on.places(), on.handles());
        var stands = hold.initialCells();
        java.util.Arrays.fill(stands, 1);
        facts.panel(ControlService.Intent.NONE.program(on).apply(facts.panel(BOX)));
        facts.cells(BOX, Map.of("hold", stands, "cmp", new double[] {1}));
        facts.panel(ControlService.Intent.NONE.program(off).apply(facts.panel(BOX)));
        facts.stopped(BOX);
        facts.panel(ControlService.Intent.NONE.program(on).apply(facts.panel(BOX)));
        assertEquals(Set.of("hold", "cmp"), facts.cells(BOX).keySet());
        assertArrayEquals(new double[] {1}, facts.cells(BOX).get("cmp"));
        var cells = facts.cells(BOX).get("hold");
        assertTrue(com.wormzjl.icheme.science.control.SearchLaw.starts(cells));
        var signal = new com.wormzjl.icheme.science.control.Signal[] {signal(3), signal(1)};
        assertEquals(1.7, com.wormzjl.icheme.science.control.SearchLaw.LAW.hold(hold, signal[0], signal[1], cells.clone(), 5, 1.7).out().value(), "what stands now");
        assertEquals(1, com.wormzjl.icheme.science.control.SearchLaw.LAW.hold(hold, signal[0], signal[1], cells.clone(), 5, Double.NaN).out().value(), "else its last output");

        // Another handle while it runs.
        facts.cells(BOX, Map.of("hold", stands, "cmp", new double[] {1}));
        var other = ControlOutput.of(99, ControlOutput.Kind.VALVE_MASS_FLOW);
        var moved = new ProgramFacts(true, new Program(on.program().blocks().stream().map(b -> b instanceof Block.Handle ? new Block.Handle("out", other.id(), Block.Handle.Fail.HOLD, 0) : b).toList(),
                on.program().wires()), on.places(), Map.of("out", other));
        facts.panel(ControlService.Intent.NONE.program(moved).apply(facts.panel(BOX)));
        assertEquals(Set.of("cmp"), facts.cells(BOX).keySet());
    }

    private static com.wormzjl.icheme.science.control.Signal signal(double value) {
        return com.wormzjl.icheme.science.control.Signal.of(value, Dimension.MASS_FLOW);
    }

    @Test
    void droppingTheProgramMakesTheSettingsActAgain() throws Exception {
        var facts = store();
        var settings = new ControlSettings("FIC-9", true, FLOW.instance(), VALVE, Sensor.Unit.KILOGRAM_PER_SECOND, 1, ControlSettings.Action.OUTLET);
        var withProgram = facts.panel(BOX).edit(settings, direct(Dimension.MASS_FLOW));
        facts.panel(withProgram);
        // While the program runs, the box claims and holds its handles' host, never the settings' output alone.
        assertEquals(Set.of(new ControlService.Claim(VALVE, null)), ControlService.claims(withProgram, host -> false));
        facts.panel(withProgram.edit(new ControlSettings("FIC-9", true, FLOW.instance(), 99, Sensor.Unit.KILOGRAM_PER_SECOND, 1,
                ControlSettings.Action.OUTLET)));
        assertFalse(ControlFacts.holds(List.of(facts.panel(BOX)), Set.of(), 99), "the settings do not act");
        assertTrue(ControlFacts.holds(List.of(facts.panel(BOX)), Set.of(), VALVE));
        facts.cells(BOX, Map.of());
        var drop = ControlService.Intent.NONE.program(null);
        assertTrue(drop.forgets(facts.panel(BOX)));
        facts.panel(drop.apply(facts.panel(BOX)));
        var simple = facts.panel(BOX);
        assertNull(simple.program());
        assertEquals(Set.of(new ControlService.Claim(99, null)), ControlService.claims(simple, host -> false), "the settings claim again");
        assertTrue(ControlFacts.holds(List.of(simple), Set.of(), 99));
        assertTrue(facts.cells(BOX).isEmpty());
    }
}
