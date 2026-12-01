package com.wormzjl.icheme.runtime.control;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.world.level.block.RegistryRealignment;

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
    void aHostedPanelLeavesWithItsHostAndTheHostsSocketStays() throws Exception {
        var facts = image();
        var socket = facts.ports().values().stream().filter(p -> p.host() == VALVE).findFirst().orElseThrow();
        facts.removePanel(ControlFacts.hosted(VALVE));
        assertNull(facts.panel(ControlFacts.hosted(VALVE)));
        assertEquals(socket, facts.port(socket.id()), "the host's equipment port is not the panel's");
        assertNotNull(facts.panel(new UUID(0, 2)), "the box stays");
    }
}
