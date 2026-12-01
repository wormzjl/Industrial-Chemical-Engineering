package com.wormzjl.icheme.runtime.control;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Device;
import com.wormzjl.icheme.runtime.instrument.Sensor;
import com.wormzjl.icheme.science.control.Block;
import com.wormzjl.icheme.science.control.Dimension;
import com.wormzjl.icheme.science.control.Program;
import com.wormzjl.icheme.science.control.Scan;
import com.wormzjl.icheme.science.control.Signal;
import com.wormzjl.icheme.science.control.Wire;
import com.wormzjl.icheme.world.inventory.ControlMenuCommands;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * The server's side of the Program page (batch 2026-12-01-control-system, brief 5 step 1): a damaged program tag is answered,
 * a push block's press is pending for one scan, and the view carries a box's program, its last scan's values and who holds
 * each handle.
 */
class ProgramPageServerTest {
    private static final UUID BOX = new UUID(0, 2), OTHER = new UUID(0, 3);
    private static final long VALVE = 12;
    private static final ControlOutput MASS = ControlOutput.of(VALVE, ControlOutput.Kind.VALVE_MASS_FLOW);
    private static final ControlOutput PRESSURE = ControlOutput.of(VALVE, ControlOutput.Kind.VALVE_PRESSURE);

    /** A plant with no devices and no handles: a program of a push, a latch and a constant reads none of it. */
    private static final ProgramRun.Plant EMPTY = new ProgramRun.Plant() {
        public boolean wired(UUID panel, long host) { return true; }
        public Device device(long host) { return null; }
        public long columnLoop(long host) { return 0; }
        public boolean reserved(long host) { return false; }
        public List<ControlOutput> channels(long host) { return List.of(); }
        public boolean coupled(long source, long host) { return true; }
        public ControlSettings.Action action(long sensorHost, long host) { return null; }
        public Scan.Regulator nativeLaw(UUID key, ControlSettings s, ControlInput sensor, Sensor.Reading reading, ControlOutput output, long unit) {
            throw new AssertionError("no hold");
        }
        public ProgramRun.Put inForce(ControlOutput output) { return null; }
    };

    private static ProgramFacts facts(List<Block> blocks, List<Wire> wires, Map<String, ControlOutput> handles) {
        var places = new HashMap<String, ProgramFacts.Place>();
        for (int i = 0; i < blocks.size(); i++) places.put(blocks.get(i).id(), new ProgramFacts.Place(60 * i, 0));
        return new ProgramFacts(true, new Program(blocks, wires), places, handles);
    }

    /** A push that sets a latch, and a constant: no tag, no handle. */
    private static ProgramFacts pushed() {
        return facts(List.of(new Block.Push("rst"), new Block.Toggle("off"), new Block.Latch("lat"), new Block.Constant("k", Dimension.PRESSURE, 2e5)),
                List.of(new Wire("rst", 0, "lat", 0), new Wire("off", 0, "lat", 1)), Map.of());
    }

    private static ProgramRun.Result scan(ProgramFacts facts, Scan.Memory memory) {
        return ProgramRun.run(EMPTY, BOX, 1, facts, facts.compile(), Map.of(), Map.of(), memory, 5);
    }

    @Test
    void aDamagedProgramTagIsAnsweredNotThrown() {
        var commands = new ControlMenuCommands();
        var damaged = new CompoundTag();
        damaged.putString("blocks", "not a list");
        assertNull(ControlService.read(commands, 4, 9, damaged));
        assertEquals(List.of(new ControlMenuCommands.Result(4, 9, ControlService.DAMAGED_PROGRAM)), commands.take());
        // A program that does not compile is damaged too: ProgramFacts refuses it.
        var unwired = pushed().save();
        unwired.getList("wires", Tag.TAG_COMPOUND).clear();
        assertNull(ControlService.read(commands, 5, 9, unwired));
        assertEquals(ControlService.DAMAGED_PROGRAM, commands.take().getFirst().text());
        // A sound tag loads as the program it saves, and answers nothing.
        assertEquals(pushed(), ControlService.read(commands, 6, 9, pushed().save()));
        assertTrue(commands.take().isEmpty());
    }

    @Test
    void aPressIsOnForTheNextScanAndOffForTheOneAfter() {
        var facts = pushed();
        var memory = scan(facts, Scan.Memory.EMPTY).memory();
        assertNull(ProgramRun.press(facts, memory, "lat"), "a latch is no push button");
        assertNull(ProgramRun.press(facts, memory, "nope"), "no such block");
        var pressed = ProgramRun.press(facts, memory, "rst");
        assertArrayEquals(new double[] {1}, pressed.cells("rst"), "the press is pending in cell 0");
        var first = scan(facts, pressed);
        assertEquals(Signal.state(true), first.values().get("rst")[0], "the next scan reads it on");
        assertEquals(Signal.state(true), first.values().get("lat")[0], "and the latch took it");
        var second = scan(facts, first.memory());
        assertEquals(Signal.state(false), second.values().get("rst")[0], "the one after reads it off");
        assertEquals(Signal.state(true), second.values().get("lat")[0], "the latch keeps it");
        assertNull(ProgramRun.hold(EMPTY, facts, ProgramRun.OUTPUT_CONFLICT, first.memory()).values(), "a run that does not scan has no values");
    }

    @Test
    void theViewOfABoxWithAProgramHoldsItsSavedFormAndItsLastValues() {
        var facts = pushed();
        var panel = new ControlFacts.Panel(BOX, "minecraft:overworld", BlockPos.ZERO, false, 3, ControlSettings.EMPTY, facts);
        // The view's row is the box's saved record: its program's saved form under "program".
        assertEquals(facts.save(), panel.save().getCompound("program"));
        assertFalse(new ControlFacts.Panel(BOX, "minecraft:overworld", BlockPos.ZERO, false, 3, ControlSettings.EMPTY).save().contains("program"),
                "the simple form has none");
        var last = scan(facts, ProgramRun.press(facts, scan(facts, Scan.Memory.EMPTY).memory(), "rst")).values();
        var values = ControlPublication.values(last);
        var byBlock = new LinkedHashMap<String, CompoundTag>();
        for (var e : values) byBlock.put(((CompoundTag) e).getString("block"), (CompoundTag) e);
        assertEquals(Set.of("rst", "off", "lat", "k"), byBlock.keySet(), "every block with outputs");
        var k = byBlock.get("k").getList("out", Tag.TAG_COMPOUND).getCompound(0);
        assertEquals(2e5, k.getDouble("v"));
        assertTrue(k.getBoolean("good"));
        assertEquals("PRESSURE", k.getString("dimension"));
        var rst = byBlock.get("rst").getList("out", Tag.TAG_COMPOUND).getCompound(0);
        assertEquals(List.of(1.0, "STATE"), List.of(rst.getDouble("v"), rst.getString("dimension")));
    }

    @Test
    void aHandleAnotherBoxHoldsNamesItsHolder() {
        var holding = facts(List.of(new Block.Constant("m", Dimension.MASS_FLOW, 1), new Block.Handle("out", MASS.id(), Block.Handle.Fail.HOLD, 0)),
                List.of(new Wire("m", 0, "out", 0)), Map.of("out", MASS));
        var other = new ControlFacts.Panel(OTHER, "minecraft:overworld", BlockPos.ZERO, false, 1, ControlSettings.EMPTY, holding);
        var mine = new ControlFacts.Panel(BOX, "minecraft:overworld", BlockPos.ZERO, false, 1, ControlSettings.EMPTY);
        var holders = ControlPublication.holders(List.of(mine, other), Set.of(), host -> false);
        var handles = ControlPublication.handles(List.of(MASS, PRESSURE), holders);
        assertEquals(2, handles.size());
        var mass = handles.getCompound(0);
        assertEquals("VALVE_MASS_FLOW", mass.getString("kind"));
        assertEquals(OTHER, mass.getUUID("holder"));
        assertEquals(ControlPublication.controllerId(OTHER), mass.getString("holderName"), "a box without a name by its controller id");
        // The valve is one claim: its pressure handle is held by the same box.
        assertEquals(OTHER, handles.getCompound(1).getUUID("holder"));
        // A held box holds nothing; a box with a name is listed by it.
        assertFalse(ControlPublication.handles(List.of(MASS), ControlPublication.holders(List.of(other), Set.of(OTHER), host -> false))
                .getCompound(0).hasUUID("holder"));
        var named = new ControlFacts.Panel(OTHER, "minecraft:overworld", BlockPos.ZERO, false, 1,
                new ControlSettings("FIC-7", false, null, 0, Sensor.Unit.METRE, 0, ControlSettings.Action.OUTLET), holding);
        assertEquals("FIC-7", ControlPublication.handles(List.of(MASS), ControlPublication.holders(List.of(named), Set.of(), host -> false))
                .getCompound(0).getString("holderName"));
    }
}
