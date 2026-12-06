package com.wormzjl.icheme.runtime.control;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.world.level.block.RegistryRealignment;
import com.wormzjl.icheme.runtime.fluid.HeatUnit;
import com.wormzjl.icheme.runtime.instrument.Sensor;
import com.wormzjl.icheme.science.equipment.HeatSides;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * A built-in controller is a panel its equipment hosts (batch 2026-12-01-control-system, brief 7, step 1): its identity, its
 * saved form under format 7, a record without {@code host} read as a box, never held by the realignment, gone with its host
 * while the host's socket stays.
 */
class HostedPanelTest {
    private static final long VALVE = 20;
    private static final String WORLD = "minecraft:overworld";

    @Test
    void anAirCoolerControllerUsesTemperatureUntilItsInputIsSelected() {
        var target = new HeatUnit.Control(HeatUnit.Mode.OUTLET_TEMPERATURE, 320.0, 0, .5);
        var cooler = new HeatUnit(HeatSides.Unit.AIR_COOLER, HeatSides.Side.TUBE, 10, 0, target, 0);
        var displayed = ControlPublication.displaySettings(ControlSettings.EMPTY, cooler);
        assertEquals(Sensor.Unit.KELVIN, displayed.unit());
        assertEquals(320.0, displayed.target());
        var level = new ControlSettings("", false, UUID.randomUUID(), 12, Sensor.Unit.METRE, 2, ControlSettings.Action.OUTLET);
        assertSame(level, ControlPublication.displaySettings(level, cooler));
    }

    @Test
    void anAirCoolerOutOfOutletTemperatureModeShowsNoInventedTarget() {
        // D10: a cooler on its manual fans holds no temperature target, so its controller shows its own settings, not 313.15 K.
        var manual = new HeatUnit(HeatSides.Unit.AIR_COOLER, HeatSides.Side.TUBE, 10, 0, new HeatUnit.Control(HeatUnit.Mode.OFF, 0, 0, .5), 0);
        assertSame(ControlSettings.EMPTY, ControlPublication.displaySettings(ControlSettings.EMPTY, manual));
    }

    private static ControlFacts image() throws Exception {
        return ControlFacts.load(TagParser.parseTag(Files.readString(Path.of("src/test/resources/compat/control/control-7-hosted.snbt"))));
    }

    @Test
    void aHostedPanelRoundTripsAndItsIdentityIsItsHosts() {
        var id = ControlFacts.hosted(VALVE);
        assertEquals(id, ControlFacts.hosted(VALVE), "the same in every world");
        assertNotEquals(id, ControlFacts.hosted(VALVE + 1));
        var panel = new ControlFacts.Panel(id, WORLD, new BlockPos(4, 1, 0), false, 2, ControlSettings.EMPTY, null, VALVE);
        assertTrue(panel.hosted());
        var saved = panel.save();
        assertEquals(VALVE, saved.getLong("host"));
        assertEquals(panel, ControlFacts.Panel.load(saved));
        assertEquals(VALVE, panel.edit(ControlSettings.EMPTY).host(), "an edit keeps the host");
        // One a host: another identity, a console, or a negative host is refused.
        assertThrows(IllegalArgumentException.class, () -> new ControlFacts.Panel(UUID.randomUUID(), WORLD, BlockPos.ZERO, false, 0, ControlSettings.EMPTY, null, VALVE));
        assertThrows(IllegalArgumentException.class, () -> new ControlFacts.Panel(id, WORLD, BlockPos.ZERO, true, 0, ControlSettings.EMPTY, null, VALVE));
        assertThrows(IllegalArgumentException.class, () -> new ControlFacts.Panel(id, WORLD, BlockPos.ZERO, false, 0, ControlSettings.EMPTY, null, -VALVE));
    }

    @Test
    void aRecordWithoutHostIsABox() {
        var box = new ControlFacts.Panel(new UUID(0, 2), WORLD, BlockPos.ZERO, false, 3, ControlSettings.EMPTY);
        var saved = box.save();
        assertFalse(saved.contains("host"), "written only where not 0");
        var read = ControlFacts.Panel.load(saved);
        assertEquals(0, read.host());
        assertFalse(read.hosted());
        var damaged = saved.copy();
        damaged.putString("host", "20");
        assertThrows(IllegalArgumentException.class, () -> ControlFacts.Panel.load(damaged));
    }

    @Test
    void theCorpusImageHoldsABoxAndAValvesOwnControllerWithNoSocketOfItsOwn() throws Exception {
        var facts = image();
        var hosted = facts.panel(ControlFacts.hosted(VALVE));
        assertNotNull(hosted);
        assertEquals(VALVE, hosted.host());
        assertTrue(hosted.settings().enabled());
        assertNull(facts.port(hosted.id()), "its endpoint is its host's equipment port");
        assertFalse(facts.panel(new UUID(0, 2)).hosted());
        // The same store with the hosted panel's host taken out reads as a box: refused, it would need a socket of its own.
        var tag = TagParser.parseTag(Files.readString(Path.of("src/test/resources/compat/control/control-7-hosted.snbt")));
        var record = (CompoundTag) tag.getList("panels", 10).get(1);
        record.remove("host");
        assertThrows(IllegalArgumentException.class, () -> ControlFacts.load(tag));
    }

    @Test
    void theRealignmentNeverHoldsAHostedPanel() throws Exception {
        var facts = image();
        assertFalse(RegistryRealignment.realigns(facts.panel(ControlFacts.hosted(VALVE))), "no block of its own to check");
        assertTrue(RegistryRealignment.realigns(facts.panel(new UUID(0, 2))));
        assertFalse(RegistryRealignment.realigns(null));
    }

    /**
     * The hosted image with its box's socket turned into host 30's equipment socket on the same cable as host 10's (step 2): a
     * valve's own controller on host 10 is one cable from host 30; host 20's socket has no cable; host 40 has no socket.
     */
    private static ControlFacts bus() throws Exception {
        var tag = TagParser.parseTag(Files.readString(Path.of("src/test/resources/compat/control/control-7-hosted.snbt")));
        var socket = (CompoundTag) tag.getList("ports", 10).get(1);
        socket.putString("kind", "ACTUATOR");
        socket.putLong("host", 30);
        tag.getList("panels", 10).remove(0);
        var facts = ControlFacts.load(tag);
        for (long host : new long[] {10, 40})
            facts.panel(new ControlFacts.Panel(ControlFacts.hosted(host), WORLD, BlockPos.ZERO.east((int) host), false, 0, ControlSettings.EMPTY, null, host));
        return facts;
    }

    @Test
    void aHostedPanelReachesItsOwnHostAlwaysAndWhatItsHostsCableReaches() throws Exception {
        var facts = bus();
        var hosts = new ControlHosts(null, facts);
        var ten = ControlFacts.hosted(10);
        var twenty = ControlFacts.hosted(VALVE);
        var forty = ControlFacts.hosted(40);
        // One cable away: host 10's controller reaches host 30 through its host's socket, and its own host.
        assertEquals(facts.ports().values().stream().filter(p -> p.host() == 10).findFirst().orElseThrow().id(), hosts.endpoint(ten));
        assertTrue(hosts.wired(ten, 10));
        assertTrue(hosts.wired(ten, 30));
        assertFalse(hosts.wired(ten, VALVE));
        assertEquals(Set.of(10L, 30L), hosts.visibleHosts(ten));
        // No cable: its own host only.
        assertTrue(hosts.wired(twenty, VALVE));
        assertFalse(hosts.wired(twenty, 10));
        assertEquals(Set.of(VALVE), hosts.visibleHosts(twenty));
        // No socket: no endpoint, its own host still.
        assertNull(hosts.endpoint(forty));
        assertTrue(hosts.wired(forty, 40));
        assertFalse(hosts.wired(forty, 10));
        assertEquals(Set.of(40L), hosts.visibleHosts(forty));
        assertEquals(Set.of(), hosts.reached(forty));
        // A box's endpoint is its own id, and an id that is no panel (an alarm beacon) is its own too.
        var other = new UUID(7, 7);
        assertEquals(other, hosts.endpoint(other));
    }

    @Test
    void aDcsReachesABoxByItsSocketAndAHostedPanelByItsHostsSocket() throws Exception {
        var facts = bus();
        var hosts = new ControlHosts(null, facts);
        // Host 30's socket stands where the box's stood: the hosted panel on host 10 reaches it, and it reaches back.
        var socket30 = facts.ports().values().stream().filter(p -> p.host() == 30).findFirst().orElseThrow().id();
        assertTrue(hosts.reached(ControlFacts.hosted(10)).contains(socket30));
        assertFalse(hosts.reaches(ControlFacts.hosted(10), ControlFacts.hosted(40)), "no endpoint: reached by nothing");
        assertFalse(hosts.reaches(ControlFacts.hosted(10), ControlFacts.hosted(VALVE)), "host 20's socket has no cable");
    }

    @Test
    void aDcsWiredToNothingDoesNotListAHostedPanelWhoseHostHasNoSocket() throws Exception {
        var facts = bus();
        var hosts = new ControlHosts(null, facts);
        // A socket in no component reaches itself alone, an immutable set that refuses a lookup of null.
        var dcs = new UUID(8, 8);
        var connected = hosts.reached(dcs);
        assertEquals(Set.of(dcs), connected);
        assertThrows(NullPointerException.class, () -> connected.contains(null));
        // The view's filter (ControlPublication.snapshot): host 40 has no socket, so no endpoint, and is not listed.
        assertFalse(hosts.within(connected, ControlFacts.hosted(40)));
        assertFalse(hosts.within(connected, ControlFacts.hosted(VALVE)));
        assertTrue(hosts.within(hosts.reached(ControlFacts.hosted(10)), ControlFacts.hosted(10)), "its own endpoint");
    }

    // ---- step 3: modes by who holds the claim ---------------------------------------------------------------------------

    private static final ControlOutput FLOW = ControlOutput.of(12, ControlOutput.Kind.VALVE_MASS_FLOW);

    /** A loop on {@code output}, enabled or not. */
    private static ControlSettings loop(String name, boolean enabled, long output) {
        return new ControlSettings(name, enabled, new UUID(5, 5), output, com.wormzjl.icheme.runtime.instrument.Sensor.Unit.METRE, 1, ControlSettings.Action.OUTLET);
    }

    private static ControlFacts.Panel own(long host, boolean enabled, long output) {
        return new ControlFacts.Panel(ControlFacts.hosted(host), WORLD, BlockPos.ZERO, false, 1, loop("", enabled, output), null, host);
    }

    private static ControlFacts.Panel box(long n, String name, boolean enabled, long output) {
        return new ControlFacts.Panel(new UUID(1, n), WORLD, new BlockPos((int) n, 0, 0), false, 1, loop(name, enabled, output));
    }

    /** The mode the view shows for the valve's flow handle among {@code panels}, none held. */
    private static String mode(java.util.List<ControlFacts.Panel> panels) {
        var stopped = ControlService.stopped(panels, Set.of(), host -> false);
        var holders = ControlPublication.holders(panels, stopped, host -> false);
        return ControlPublication.mode(FLOW, holders.get(ControlService.Claim.of(FLOW)));
    }

    @Test
    void handAutoAndRemoteAreWhoHoldsTheValvesHandle() {
        var off = own(12, false, 12);
        var on = own(12, true, 12);
        var remote = box(1, "FIC-7", true, 12);
        assertEquals("HAND", mode(java.util.List.of(off)), "no enabled panel claims it: the registry setting acts");
        assertEquals("AUTO", mode(java.util.List.of(on)));
        assertEquals("REMOTE", mode(java.util.List.of(on, remote)), "a box wins");
        assertEquals("REMOTE", mode(java.util.List.of(own(13, true, 12))), "another host's built-in controller is a box there");
        var view = ControlPublication.handles(java.util.List.of(FLOW), ControlPublication.holders(java.util.List.of(on), Set.of(), host -> false));
        assertEquals("AUTO", view.getCompound(0).getString("mode"));
    }

    @Test
    void aBoxTakesTheHandleTheBuiltInControllerReadsHeldByAndResumesWhenTheBoxLetsGo() {
        var on = own(12, true, 12);
        var remote = box(1, "FIC-7", true, 12);
        var yielding = ControlService.yielding(java.util.List.of(on, remote), Set.of(), host -> false);
        assertEquals(java.util.Map.of(on.id(), remote), yielding);
        assertEquals("HELD BY FIC-7", ControlService.heldBy(remote));
        assertTrue(ControlService.heldBy(box(2, "", true, 12)).startsWith("HELD BY "), "an unnamed box by its controller id");
        // The box yields no conflict: the built-in controller is left out of the counts.
        var counts = ControlService.claimCounts(java.util.List.of(on, remote), ControlService.stopped(java.util.List.of(on, remote), Set.of(), host -> false), host -> false);
        assertEquals(1, counts.get(ControlService.Claim.of(FLOW)));
        // The box disabled, or held: the built-in controller runs again.
        assertTrue(ControlService.yielding(java.util.List.of(on, box(1, "FIC-7", false, 12)), Set.of(), host -> false).isEmpty());
        assertTrue(ControlService.yielding(java.util.List.of(on, remote), Set.of(remote.id()), host -> false).isEmpty());
        // A box on another handle takes nothing.
        assertTrue(ControlService.yielding(java.util.List.of(on, box(1, "FIC-8", true, 14)), Set.of(), host -> false).isEmpty());
    }

    @Test
    void twoBoxesOrTwoHostsOwnControllersOnOneHandleStillConflict() {
        var a = box(1, "A", true, 12);
        var b = box(2, "B", true, 12);
        var panels = java.util.List.of(own(12, true, 12), a, b);
        var counts = ControlService.claimCounts(panels, ControlService.stopped(panels, Set.of(), host -> false), host -> false);
        assertEquals(2, counts.get(ControlService.Claim.of(FLOW)), "two boxes");
        var hosts = java.util.List.of(own(13, true, 12), own(14, true, 12));
        assertTrue(ControlService.yielding(hosts, Set.of(), host -> false).isEmpty(), "neither is on its own host");
        assertEquals(2, ControlService.claimCounts(hosts, ControlService.stopped(hosts, Set.of(), host -> false), host -> false).get(ControlService.Claim.of(FLOW)));
    }

    @Test
    void aBuiltInControllerWhoseHostMayNoLongerHoldOneDoesNotRunHoldsNoClaimAndRunsAgainAfter() {
        var on = own(12, true, 12);
        var box = box(1, "FIC-7", true, 14);
        var panels = java.util.List.of(on, box);
        // Host 12 became a running column's boundary valve (or its equipment came to work it): reserved, out of the counts.
        java.util.function.LongPredicate worked = host -> host != 12;
        assertEquals(Set.of(on.id()), ControlService.reserved(panels, Set.of(), worked));
        var stopped = ControlService.stopped(panels, Set.of(), host -> false, worked);
        assertEquals(Set.of(on.id()), stopped);
        assertNull(ControlService.claimCounts(panels, stopped, host -> false).get(ControlService.Claim.of(FLOW)), "it holds no claim");
        assertEquals("HAND", ControlPublication.mode(FLOW, ControlPublication.holders(panels, stopped, host -> false).get(ControlService.Claim.of(FLOW))),
                "nobody holds the valve's handle: its own law, or the column, acts");
        // A held one stays held, not reserved; a box is never reserved.
        assertEquals(Set.of(), ControlService.reserved(panels, Set.of(on.id()), worked));
        assertEquals(Set.of(), ControlService.reserved(java.util.List.of(box(2, "B", true, 12)), Set.of(), host -> false));
        // The host may hold one again: it runs and holds its claim.
        var again = ControlService.stopped(panels, Set.of(), host -> false, host -> true);
        assertEquals(Set.of(), again);
        assertEquals(1, ControlService.claimCounts(panels, again, host -> false).get(ControlService.Claim.of(FLOW)));
    }

    // ---- step 4: 32 blocks a built-in controller ------------------------------------------------------------------------

    /** A plant with nothing on it: a program of constants reads none of it. */
    private static final ProgramRun.Plant NOTHING = new ProgramRun.Plant() {
        public boolean wired(UUID panel, long host) { return true; }
        public com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Device device(long host) { return null; }
        public long columnLoop(long host) { return 0; }
        public boolean reserved(long host) { return false; }
        public java.util.List<ControlOutput> channels(long host) { return java.util.List.of(); }
        public boolean coupled(long source, long host) { return true; }
        public ControlSettings.Action action(long sensorHost, long host) { return null; }
        public com.wormzjl.icheme.science.control.Scan.Regulator nativeLaw(UUID key, ControlSettings s, ControlInput sensor,
                com.wormzjl.icheme.runtime.instrument.Sensor.Reading reading, ControlOutput output, long unit) {
            throw new AssertionError("no hold");
        }
        public ProgramRun.Put inForce(ControlOutput output) { return null; }
    };

    /** {@code n} constants. */
    private static ProgramFacts constants(int n) {
        var blocks = new java.util.ArrayList<com.wormzjl.icheme.science.control.Block>();
        var places = new java.util.HashMap<String, ProgramFacts.Place>();
        for (int i = 0; i < n; i++) {
            blocks.add(new com.wormzjl.icheme.science.control.Block.Constant("c" + i, com.wormzjl.icheme.science.control.Dimension.NUMBER, i));
            places.put("c" + i, new ProgramFacts.Place(0, 20 * i));
        }
        return new ProgramFacts(true, new com.wormzjl.icheme.science.control.Program(blocks, java.util.List.of()), places, java.util.Map.of());
    }

    @Test
    void aBuiltInControllerHoldsThirtyTwoBlocksAndABoxKeepsItsHundredAndTwentyEight() {
        var hosted = own(12, false, 12);
        var box = box(1, "B", false, 12);
        assertEquals(32, hosted.blockLimit());
        assertEquals(com.wormzjl.icheme.science.control.Program.LIMIT, box.blockLimit());
        assertNull(ProgramRun.refusal(NOTHING, hosted.id(), constants(32), java.util.Map.of(), hosted.blockLimit()), "32 accepted");
        assertEquals("TOO MANY BLOCKS c32", ProgramRun.refusal(NOTHING, hosted.id(), constants(33), java.util.Map.of(), hosted.blockLimit()),
                "the 33rd block named, as the compiler names one over its own limit");
        assertNull(ProgramRun.refusal(NOTHING, box.id(), constants(com.wormzjl.icheme.science.control.Program.LIMIT), java.util.Map.of(), box.blockLimit()));
    }

    // ---- step 5: which hosts, and the first open ---------------------------------------------------------------------

    @Test
    void aControlValveNoEquipmentWorksAndAnAutomatedShutoffValveMayHoldAController() {
        var source = com.wormzjl.icheme.science.fluid.network.FlowControl.ValveSource.class;
        var sensor = new UUID(3, 3);
        assertTrue(ControlHosts.hostsController(new com.wormzjl.icheme.science.fluid.network.FlowControl.ControlValve(
                Enum.valueOf(source, "PRESSURE"), 200000, sensor, 0)));
        assertTrue(ControlHosts.hostsController(new com.wormzjl.icheme.science.fluid.network.FlowControl.ControlValve(
                Enum.valueOf(source, "MASS_FLOW"), 2, sensor, 0)));
        assertTrue(ControlHosts.hostsController(com.wormzjl.icheme.science.fluid.network.FlowControl.ControlValve.onOff()));
        assertFalse(ControlHosts.hostsController(new com.wormzjl.icheme.science.fluid.network.FlowControl.ControlValve(
                Enum.valueOf(source, "BURNER"), 2, sensor, 0)), "a valve its equipment works");
        assertFalse(ControlHosts.hostsController(new com.wormzjl.icheme.science.fluid.network.FlowControl.ControlValve(
                Enum.valueOf(source, "MASS_FLOW"), 2, com.wormzjl.icheme.science.fluid.network.PortPlan.COLUMN_SENSOR, 0)), "a column's");
        assertFalse(ControlHosts.hostsController((Object) null));
        assertFalse(ControlHosts.hostsController("a pump"));
    }

    @Test
    void theValvesScreenAndTheServerAgreeOnWhichValveHostsAController() {
        var sensor = new UUID(3, 3);
        for (var source : com.wormzjl.icheme.science.fluid.network.FlowControl.ValveSource.values())
            for (var s : java.util.Arrays.asList(sensor, null, com.wormzjl.icheme.science.fluid.network.PortPlan.COLUMN_SENSOR)) {
                if (source == com.wormzjl.icheme.science.fluid.network.FlowControl.ValveSource.NONE && s != null) continue; // no such valve
                assertEquals(ControlHosts.hostsController(new com.wormzjl.icheme.science.fluid.network.FlowControl.ControlValve(source, 1, s, 0)),
                        BuiltInHosts.valve(source, s), source + " " + s);
            }
        assertFalse(BuiltInHosts.valve(null, sensor));
    }

    @Test
    void theFirstOpenMakesTheHostsControllerAndASecondKeepsIt() throws Exception {
        var facts = image();
        var valve = com.wormzjl.icheme.science.fluid.network.FlowControl.ControlValve.onOff();
        assertNull(ControlService.hostedPanel(facts, 77, "a pump", WORLD, BlockPos.ZERO), "a host that may not hold one");
        assertNull(facts.panel(ControlFacts.hosted(77)));
        var made = ControlService.hostedPanel(facts, 77, valve, WORLD, new BlockPos(7, 7, 7));
        assertEquals(ControlFacts.hosted(77), made.id());
        assertEquals(77, made.host());
        assertEquals(0, made.revision());
        assertFalse(made.settings().enabled());
        assertEquals(77, made.settings().output(), "it acts on its host");
        assertNull(made.program());
        assertEquals(new BlockPos(7, 7, 7), made.position());
        facts.panel(made.edit(made.settings()));
        var again = ControlService.hostedPanel(facts, 77, valve, WORLD, BlockPos.ZERO);
        assertEquals(1, again.revision(), "a second open keeps it");
        assertEquals(new BlockPos(7, 7, 7), again.position());
    }

    /** Brief 8: a drive and a generator host one; a shaft, a gearbox, a casing and a Create coupling none. */
    @Test
    void aDriveOrAGeneratorHostsOneAtItsCellAndNoOtherShaftPartDoes() throws Exception {
        var hosts = java.util.EnumSet.of(com.wormzjl.icheme.science.machine.ShaftNetwork.Kind.MOTOR, com.wormzjl.icheme.science.machine.ShaftNetwork.Kind.CREATIVE_MOTOR,
                com.wormzjl.icheme.science.machine.ShaftNetwork.Kind.STEAM_TURBINE, com.wormzjl.icheme.science.machine.ShaftNetwork.Kind.COMBUSTION_ENGINE,
                com.wormzjl.icheme.science.machine.ShaftNetwork.Kind.GAS_TURBINE, com.wormzjl.icheme.science.machine.ShaftNetwork.Kind.GENERATOR);
        for (var kind : com.wormzjl.icheme.science.machine.ShaftNetwork.Kind.values())
            assertEquals(hosts.contains(kind), BuiltInHosts.drive(kind), kind.name());
        var facts = image();
        assertNull(ControlService.hostedPanel(facts, 88, false, WORLD, BlockPos.ZERO), "held, or a running column works its train");
        var made = ControlService.hostedPanel(facts, 88, true, WORLD, new BlockPos(3, 64, 0));
        assertEquals(ControlFacts.hosted(88), made.id());
        assertEquals(88, made.settings().output(), "it acts on its unit");
        assertEquals(new BlockPos(3, 64, 0), made.position(), "at the unit's cell");
    }

    @Test
    void aHostedPanelLeavesWithItsHostAndTheHostsSocketStays() throws Exception {
        var facts = image();
        var socket = facts.ports().values().stream().filter(p -> p.host() == VALVE).findFirst().orElseThrow();
        facts.removePanel(ControlFacts.hosted(VALVE));
        assertNull(facts.panel(ControlFacts.hosted(VALVE)));
        assertEquals(socket, facts.port(socket.id()), "the host's equipment port is not the panel's");
        assertNotNull(facts.panel(new UUID(0, 2)), "the box stays");
    }

    private static com.wormzjl.icheme.runtime.fluid.ShaftUnit unit(long id, com.wormzjl.icheme.science.machine.ShaftNetwork.Kind kind) {
        var at = new com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Position(WORLD, 3, 64, -2);
        return new com.wormzjl.icheme.runtime.fluid.ShaftUnit(id, kind, at, 0,
                java.util.List.of(new com.wormzjl.icheme.runtime.fluid.ShaftUnit.End(at, 1, 0, 0, true)),
                kind == com.wormzjl.icheme.science.machine.ShaftNetwork.Kind.STEAM_TURBINE || kind.primeMover() ? id + 100 : 0, 11e3, 2950, 2,
                com.wormzjl.icheme.science.equipment.MachineDuty.Drive.VARIABLE, com.wormzjl.icheme.runtime.fluid.ShaftUnit.Settings.DEFAULT,
                com.wormzjl.icheme.science.machine.ShaftTrain.Trip.NONE, null);
    }

    @Test
    void aDrivesBuiltInControllerIsNamedAndTitledByItsUnit() {
        // Brief 8, step 6: an unnamed drive's or generator's controller shows its unit's label; the screen's title follows the kind.
        assertEquals("M-0031", ControlPublication.unitLabel(com.wormzjl.icheme.science.machine.ShaftNetwork.Kind.MOTOR, 31));
        assertEquals("CM-0002", ControlPublication.unitLabel(com.wormzjl.icheme.science.machine.ShaftNetwork.Kind.CREATIVE_MOTOR, 2));
        assertEquals("ST-0007", ControlPublication.unitLabel(com.wormzjl.icheme.science.machine.ShaftNetwork.Kind.STEAM_TURBINE, 7));
        assertEquals("CE-0008", ControlPublication.unitLabel(com.wormzjl.icheme.science.machine.ShaftNetwork.Kind.COMBUSTION_ENGINE, 8));
        assertEquals("GT-0009", ControlPublication.unitLabel(com.wormzjl.icheme.science.machine.ShaftNetwork.Kind.GAS_TURBINE, 9));
        assertEquals("G-0040", ControlPublication.unitLabel(com.wormzjl.icheme.science.machine.ShaftNetwork.Kind.GENERATOR, 40));
        assertEquals("gui.icheme.control.built_in", ControlService.titleKey(null), "a valve's");
        assertEquals("gui.icheme.control.built_in.motor", ControlService.titleKey(unit(5, com.wormzjl.icheme.science.machine.ShaftNetwork.Kind.MOTOR)));
        assertEquals("gui.icheme.control.built_in.turbine", ControlService.titleKey(unit(6, com.wormzjl.icheme.science.machine.ShaftNetwork.Kind.STEAM_TURBINE)));
        assertEquals("gui.icheme.control.built_in.turbine", ControlService.titleKey(unit(7, com.wormzjl.icheme.science.machine.ShaftNetwork.Kind.GAS_TURBINE)));
        assertEquals("gui.icheme.control.built_in.engine", ControlService.titleKey(unit(8, com.wormzjl.icheme.science.machine.ShaftNetwork.Kind.COMBUSTION_ENGINE)));
        assertEquals("gui.icheme.control.built_in.generator", ControlService.titleKey(unit(9, com.wormzjl.icheme.science.machine.ShaftNetwork.Kind.GENERATOR)));
    }

    @Test
    void aHandleNamesItsHolderByTheNamesGiven() {
        // A built-in controller holds its own unit (every handle of a host is one claim): AUTO, its name from the function (the
        // host's label in the snapshot); another unit's handle stays HAND.
        long motor = 31;
        var own = new ControlFacts.Panel(ControlFacts.hosted(motor), WORLD, new BlockPos(3, 64, -2), false, 2, ControlSettings.EMPTY, null, motor);
        var speed = ControlOutput.of(motor, ControlOutput.Kind.DRIVE_SPEED);
        var other = ControlOutput.of(motor + 1, ControlOutput.Kind.DRIVE_RUN);
        var holders = java.util.Map.of(ControlService.Claim.of(speed), own);
        var list = ControlPublication.handles(java.util.List.of(speed, other), holders, p -> "M-0031");
        assertEquals("M-0031", list.getCompound(0).getString("holderName"));
        assertEquals("AUTO", list.getCompound(0).getString("mode"));
        assertEquals("HAND", list.getCompound(1).getString("mode"));
        assertFalse(list.getCompound(1).contains("holderName"));
        var plain = ControlPublication.handles(java.util.List.of(speed), holders);
        assertEquals(ControlPublication.controllerId(own.id()), plain.getCompound(0).getString("holderName"), "the default names a box's way");
    }
}
