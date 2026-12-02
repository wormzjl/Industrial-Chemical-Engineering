package com.wormzjl.icheme.runtime.control;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology;
import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Device;
import com.wormzjl.icheme.runtime.fluid.ShaftUnit;
import com.wormzjl.icheme.runtime.instrument.Instrument;
import com.wormzjl.icheme.runtime.instrument.Sensor;
import com.wormzjl.icheme.science.control.Scan;
import com.wormzjl.icheme.science.equipment.MachineDuty;
import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.machine.ShaftNetwork;
import com.wormzjl.icheme.science.machine.ShaftTrain;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

/**
 * A manual output in Hand (batch 2026-12-01-control-system, brief 15 step 3), on a fake plant: the capture at a switch to Hand
 * with {@code holdOutput}, a typed hand value and Release, the refusals of a hand value, the write a held value makes for each
 * kind of handle, the claims (a built-in controller yields, two holders conflict), and when a Hand panel scans.
 */
class HandRunTest {
    private static final String DIM = "minecraft:overworld";
    private static final long VALVE = ControlOutputsTest.HOST, MOTOR = 100;
    private static final UUID SENSOR = new UUID(0, 3), BOX = new UUID(0, 2), OTHER = new UUID(0, 4);
    private static final FlowControl.ControlValve OWN = new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW, 2e5, 30, .05, new UUID(5, 1), 3);
    private static final ControlOutput MASS = ControlOutput.of(VALVE, ControlOutput.Kind.VALVE_MASS_FLOW);

    /** A plant of one device or shaft unit, wired unless told otherwise. */
    private static final class Fake implements ProgramRun.Plant {
        final Device device;
        final ShaftUnit shaft;
        final Set<Long> unwired = new HashSet<>(), reserved = new HashSet<>();

        Fake(Device device) {
            this(device, null);
        }

        Fake(Device device, ShaftUnit shaft) {
            this.device = device;
            this.shaft = shaft;
        }

        public boolean wired(UUID panel, long host) { return !unwired.contains(host); }
        public Device device(long host) { return device != null && device.id() == host ? device : null; }
        public ShaftUnit shaft(long host) { return shaft != null && shaft.id() == host ? shaft : null; }
        public long columnLoop(long host) { return 0; }
        public boolean reserved(long host) { return reserved.contains(host); }

        public List<ControlOutput> channels(long host) {
            if (shaft != null && shaft.id() == host) return ControlOutputs.drive(host, shaft.kind());
            var d = device(host);
            return d == null ? List.of() : ControlOutputs.channels(host, d, d.stillPot(), false);
        }

        public boolean coupled(long source, long host) { return true; }
        public ControlSettings.Action action(long sensorHost, long host) { return null; }
        public Scan.Regulator nativeLaw(UUID key, ControlSettings settings, ControlInput sensor, Sensor.Reading reading, ControlOutput output, long unit) {
            throw new AssertionError("a hand value runs no law");
        }
        public ProgramRun.Put inForce(ControlOutput output) { return null; }
    }

    private static Device valve(FlowControl.ControlValve law) {
        return Device.builder(VALVE, new PhysicalFluidTopology.Position(DIM, 0, 64, 0), com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind.PIPE,
                PhysicalFluidTopology.Direction.EAST, new com.wormzjl.icheme.science.fluid.network.PipeResistance.Geometry(1, .05, com.wormzjl.icheme.science.fluid.network.PipeResistance.DEFAULT_ROUGHNESS_METRES, 0), law).build();
    }

    private static ControlSettings flow(boolean enabled, ControlSettings.Hand hand) {
        return new ControlSettings("FIC-0101", enabled, SENSOR, VALVE, Sensor.Unit.KILOGRAM_PER_SECOND, 42, ControlSettings.Action.OUTLET, hand);
    }

    private static ControlFacts.Panel box(UUID id, ControlSettings settings) {
        return new ControlFacts.Panel(id, DIM, BlockPos.ZERO, false, 5, settings);
    }

    private static ControlSettings.Hand hand(ControlOutput.Kind kind, double value) {
        return new ControlSettings.Hand(kind, value);
    }

    // ---- the capture and Release ------------------------------------------------------------------------------------------

    @Test
    void aSwitchToHandWithHoldOutputKeepsTheLastWriteAndWithoutItHoldsNothing() {
        var fake = new Fake(valve(OWN));
        var auto = box(BOX, flow(true, null));
        // The loop's last write: a mass target of 42.0 kg/s on the valve.
        var last = Map.<ControlOutput, HandleWrite>of(MASS, new HandleWrite.Valve(OWN.withMassTarget(42)));
        var captured = ControlService.capture(auto, flow(false, null), last);
        assertEquals(hand(ControlOutput.Kind.VALVE_MASS_FLOW, 42), captured);
        var held = box(BOX, flow(false, captured));
        assertTrue(held.holdsHand());
        var decision = ControlLaw.hand(fake, held);
        assertEquals("HAND", decision.status());
        assertEquals(MASS, decision.output());
        assertEquals(42, ((HandleWrite.Valve) decision.write()).law().massTarget());
        assertEquals(OWN.targetPressure(), ((HandleWrite.Valve) decision.write()).law().targetPressure(), "the valve's other targets stay its own");
        // Without holdOutput the edit is sent as it is: no hand value, the loop holds nothing (OFF, its plan dropped).
        assertFalse(box(BOX, flow(false, null)).holdsHand());
    }

    @Test
    void aTypedOutputMovesTheHeldValueAndReleaseHoldsNothing() {
        var fake = new Fake(valve(OWN));
        var typed = box(BOX, flow(false, hand(ControlOutput.Kind.VALVE_MASS_FLOW, 45)));
        assertNull(ControlService.handRefusal(fake, typed, typed.settings()));
        assertEquals(45, ((HandleWrite.Valve) ControlLaw.hand(fake, typed).write()).law().massTarget());
        var released = box(BOX, typed.settings().withHand(null));
        assertFalse(released.holdsHand());
        assertFalse(ControlDue.running(released, false), "released: OFF, no plan");
    }

    @Test
    void aSwitchWithNoWriteInForceOrToAnotherOutputCapturesNothing() {
        var auto = box(BOX, flow(true, null));
        assertNull(ControlService.capture(auto, flow(false, null), null), "no write in force");
        assertNull(ControlService.capture(auto, flow(false, null), Map.of()), "no write in force");
        var moved = new ControlSettings("FIC-0101", false, SENSOR, VALVE + 1, Sensor.Unit.KILOGRAM_PER_SECOND, 42, ControlSettings.Action.OUTLET);
        assertNull(ControlService.capture(auto, moved, Map.of(MASS, new HandleWrite.Valve(OWN.withMassTarget(42)))), "another output: the write was the old one's");
        assertNull(ControlService.capture(box(BOX, flow(false, null)), flow(false, null), Map.of(MASS, new HandleWrite.Valve(OWN.withMassTarget(42)))),
                "a released loop stays released");
    }

    // ---- holdOutput keeps the output (review of steps 2 to 4) -------------------------------------------------------------

    private static final Map<ControlOutput, HandleWrite> LAST_42 = Map.of(MASS, new HandleWrite.Valve(OWN.withMassTarget(42)));

    /** {@code panel} after one cadence's settings edits, each with its {@code holdOutput}, folded as {@code applyEdits} folds them. */
    private static ControlFacts.Panel cadence(ControlFacts.Panel panel, List<ControlSettings> forms, List<Boolean> holdOutput) {
        var batch = new ControlEditBatch<ControlService.Intent>();
        var menu = new com.wormzjl.icheme.world.inventory.ControlMenuCommands();
        for (int i = 0; i < forms.size(); i++) {
            var prior = batch.settings(panel.id());
            if (prior == null) prior = ControlService.Intent.NONE;
            var after = ControlService.keepOutput(prior.apply(panel), forms.get(i), holdOutput.get(i), LAST_42);
            batch.accept(panel.id(), panel.revision(), menu, i + 1, prior.settings(after));
        }
        var out = new ControlFacts.Panel[] {panel};
        batch.apply((id, intent) -> out[0] = intent.apply(panel));
        return out[0];
    }

    private static ControlSettings target(double target) {
        return new ControlSettings("FIC-0101", false, SENSOR, VALVE, Sensor.Unit.KILOGRAM_PER_SECOND, target, ControlSettings.Action.OUTLET);
    }

    @Test
    void aSecondEditInTheSameCadenceKeepsTheCapturedOutput() {
        // A switch to Hand, then another target before the view returns, both with holdOutput: 42.0 held, the target changed.
        var after = cadence(box(BOX, flow(true, null)), List.of(target(42), target(50)), List.of(true, true));
        assertEquals(50, after.settings().target());
        assertEquals(hand(ControlOutput.Kind.VALVE_MASS_FLOW, 42), after.settings().hand());
        assertEquals("HAND", ControlLaw.hand(new Fake(valve(OWN)), after).status());
    }

    @Test
    void aSecondEditOneCadenceLaterKeepsTheHeldOutput() {
        var held = cadence(box(BOX, flow(true, null)), List.of(target(42)), List.of(true));
        assertEquals(hand(ControlOutput.Kind.VALVE_MASS_FLOW, 42), held.settings().hand());
        var after = cadence(held, List.of(target(50)), List.of(true));
        assertEquals(50, after.settings().target());
        assertEquals(hand(ControlOutput.Kind.VALVE_MASS_FLOW, 42), after.settings().hand(), "the held value, not a new capture");
    }

    @Test
    void aReleasedLoopEditedWithHoldOutputStaysReleased() {
        var after = cadence(box(BOX, flow(false, null)), List.of(target(50)), List.of(true));
        assertNull(after.settings().hand());
        assertFalse(after.holdsHand());
        assertFalse(ControlDue.running(after, false), "OFF, no plan");
    }

    @Test
    void releaseAfterATypedValueReleases() {
        var typed = cadence(box(BOX, flow(false, null)), List.of(target(42).withHand(hand(ControlOutput.Kind.VALVE_MASS_FLOW, 45))), List.of(false));
        assertEquals(hand(ControlOutput.Kind.VALVE_MASS_FLOW, 45), typed.settings().hand());
        // Release goes without holdOutput and without a hand value.
        var released = cadence(typed, List.of(target(42)), List.of(false));
        assertNull(released.settings().hand());
        assertFalse(ControlDue.running(released, false), "OFF, no plan");
    }

    // ---- the refusals ----------------------------------------------------------------------------------------------------

    @Test
    void aHandValueIsRefusedOnAHandleTheHostDoesNotOfferBelowZeroOrWithNoCable() {
        var fake = new Fake(valve(OWN));
        var noSuch = box(BOX, flow(false, hand(ControlOutput.Kind.VALVE_SWITCH, 1)));
        assertEquals(ProgramRun.NO_SUCH_HANDLE, ControlService.handRefusal(fake, noSuch, noSuch.settings()));
        var negative = box(BOX, flow(false, hand(ControlOutput.Kind.VALVE_MASS_FLOW, -1)));
        assertEquals(ProgramRun.INVALID_SETTINGS, ControlService.handRefusal(fake, negative, negative.settings()));
        fake.unwired.add(VALVE);
        var good = box(BOX, flow(false, hand(ControlOutput.Kind.VALVE_MASS_FLOW, 45)));
        assertEquals(ProgramRun.NO_DATA_LINK, ControlService.handRefusal(fake, good, good.settings()));
        assertEquals(ProgramRun.NO_DATA_LINK, ControlLaw.hand(fake, good).status(), "a cable cut later: the closure's word");
        // A panel with a program does not act on a hand value.
        var blocks = List.<com.wormzjl.icheme.science.control.Block>of(new com.wormzjl.icheme.science.control.Block.Constant("k", com.wormzjl.icheme.science.control.Dimension.MASS_FLOW, 1),
                new com.wormzjl.icheme.science.control.Block.Handle("out", MASS.id(), com.wormzjl.icheme.science.control.Block.Handle.Fail.HOLD, 0));
        var facts = new ProgramFacts(true, new com.wormzjl.icheme.science.control.Program(blocks, List.of(new com.wormzjl.icheme.science.control.Wire("k", 0, "out", 0))),
                Map.of("k", new ProgramFacts.Place(0, 0), "out", new ProgramFacts.Place(60, 0)), Map.of("out", MASS));
        var program = new ControlFacts.Panel(BOX, DIM, BlockPos.ZERO, false, 5, good.settings(), facts);
        assertFalse(program.holdsHand());
        assertEquals(ProgramRun.INVALID_SETTINGS, ControlService.handRefusal(new Fake(valve(OWN)), program, good.settings()));
    }

    // ---- the writes, by handle -------------------------------------------------------------------------------------------

    @Test
    void aHeldValueWritesEveryKindOfHandle() {
        // A heat outlet (a kettle's tubes, through their bypass).
        var heater = new Fake(ControlOutputsTest.KETTLE_TUBES);
        var outlet = box(BOX, new ControlSettings("TIC", false, SENSOR, VALVE, Sensor.Unit.KELVIN, 600, ControlSettings.Action.OUTLET,
                hand(ControlOutput.Kind.HEAT_OUTLET, 620)));
        var d = ControlLaw.hand(heater, outlet);
        assertEquals("HAND", d.status());
        assertEquals(new HandleWrite.Value(620), d.write());
        // A still's reflux closed.
        var pot = new Fake(ControlOutputsTest.POT);
        var reflux = box(BOX, new ControlSettings("FIC", false, SENSOR, VALVE, Sensor.Unit.KILOGRAM_PER_SECOND, 1, ControlSettings.Action.OUTLET,
                hand(ControlOutput.Kind.STILL_REFLUX, Double.POSITIVE_INFINITY)));
        assertEquals(new HandleWrite.Value(Double.POSITIVE_INFINITY), ControlLaw.hand(pot, reflux).write());
        // A shutoff valve, closed and open.
        var shutoff = new Fake(ControlOutputsTest.SHUTOFF);
        for (int position : new int[] {0, 1}) {
            var s = box(BOX, new ControlSettings("LS", false, SENSOR, VALVE, Sensor.Unit.METRE, 1, ControlSettings.Action.OUTLET,
                    hand(ControlOutput.Kind.VALVE_SWITCH, position)));
            var w = (HandleWrite.Valve) ControlLaw.hand(shutoff, s).write();
            assertEquals(position, w.law().massTarget(), "shutoff valve at " + position);
        }
        // A drive's run.
        var motor = new ShaftUnit(MOTOR, ShaftNetwork.Kind.MOTOR, new PhysicalFluidTopology.Position(DIM, 1, 64, 0), 0,
                List.of(new ShaftUnit.End(new PhysicalFluidTopology.Position(DIM, 1, 64, 0), 1, 0, 0, true)), 0,
                11e3, 2950, 2, MachineDuty.Drive.VARIABLE, ShaftUnit.Settings.DEFAULT, ShaftTrain.Trip.NONE, null);
        var drive = new Fake(null, motor);
        var run = box(BOX, new ControlSettings("SIC", false, SENSOR, MOTOR, Sensor.Unit.METRE, 1, ControlSettings.Action.OUTLET,
                hand(ControlOutput.Kind.DRIVE_RUN, 1)));
        var r = ControlLaw.hand(drive, run);
        assertEquals(ControlOutput.of(MOTOR, ControlOutput.Kind.DRIVE_RUN), r.output());
        assertEquals(new HandleWrite.Value(1), r.write());
    }

    // ---- the claims ------------------------------------------------------------------------------------------------------

    @Test
    void aBuiltInControllerYieldsToABoxInHandAndTwoHoldersConflict() {
        var held = box(BOX, flow(false, hand(ControlOutput.Kind.VALVE_MASS_FLOW, 42)));
        var own = new ControlFacts.Panel(ControlFacts.hosted(VALVE), DIM, BlockPos.ZERO, false, 1, flow(true, null), null, VALVE);
        assertEquals(Set.of(new ControlService.Claim(VALVE, null)), ControlService.claims(held, host -> false));
        assertEquals(BOX, ControlService.yielding(List.of(held, own), Set.of(), host -> false).get(own.id()).id(), "HELD BY the box");
        var second = box(OTHER, flow(false, hand(ControlOutput.Kind.VALVE_MASS_FLOW, 10)));
        assertEquals(2, ControlService.claimCounts(List.of(held, second), Set.of(), host -> false).get(new ControlService.Claim(VALVE, null)),
                "two holders: OUTPUT CONFLICT");
        assertTrue(ControlFacts.holds(List.of(held), Set.of(), VALVE), "a hand at the valve is refused while a loop holds it");
        assertTrue(ControlService.claims(box(BOX, flow(false, null)), host -> false).isEmpty(), "Off holds nothing");
        // A still's two handles are two claims: a hand on its firing claims the INLET handle.
        var firing = box(BOX, new ControlSettings("FIC", false, SENSOR, VALVE, Sensor.Unit.KILOGRAM_PER_SECOND, 1, ControlSettings.Action.OUTLET,
                hand(ControlOutput.Kind.STILL_FIRING, .5)));
        assertEquals(Set.of(new ControlService.Claim(VALVE, ControlSettings.Action.INLET)), ControlService.claims(firing, host -> true));
    }

    @Test
    void theEditCarriesItsHandValueAndHoldOutput() {
        var buf = new net.minecraft.network.RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(), net.minecraft.core.RegistryAccess.EMPTY);
        var sent = new com.wormzjl.icheme.network.ControlNetwork.Edit(7, 42, BOX, 5, flow(false, hand(ControlOutput.Kind.STILL_REFLUX, Double.POSITIVE_INFINITY)), true);
        com.wormzjl.icheme.network.ControlNetwork.Edit.CODEC.encode(buf, sent);
        assertEquals(sent, com.wormzjl.icheme.network.ControlNetwork.Edit.CODEC.decode(buf));
    }

    // ---- when it scans ---------------------------------------------------------------------------------------------------

    @Test
    void aHandPanelIsNotDueAtACommitNorOnTheHeartbeatButIsWhereTheFactsChanged() {
        var held = box(BOX, flow(false, hand(ControlOutput.Kind.VALVE_MASS_FLOW, 42)));
        var plant = new ControlDue.Plant() {
            public Long owner(long device) { return 1L; }
            public boolean diverter(long host) { return false; }
        };
        var input = ControlInput.builtIn(VALVE, VALVE, "outlet_flow", Sensor.Kind.FLOW, "MOVER:OUTLET");
        var inputs = Map.of(SENSOR, input);
        assertTrue(ControlDue.running(held, false));
        assertEquals(Set.of(VALVE), ControlDue.devices(held, inputs), "its output's host only");
        assertTrue(ControlDue.atCommit(List.of(held), Set.of(), inputs, Set.of(1L), plant).isEmpty(), "never due at a commit");
        assertTrue(ControlDue.atCadence(List.of(held), Set.of(), inputs, Map.of(BOX, "HAND"), false, plant).isEmpty(), "settled at HAND");
        assertEquals(List.of(held), ControlDue.atCadence(List.of(held), Set.of(), inputs, Map.of(BOX, "NO DATA LINK"), false, plant), "unsettled");
        assertEquals(List.of(held), ControlDue.atCadence(List.of(held), Set.of(), inputs, Map.of(BOX, "HAND"), true, plant), "the facts changed");
        assertTrue(ControlDue.SETTLED.contains("HAND"));
    }
}
