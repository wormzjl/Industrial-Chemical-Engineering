package com.wormzjl.icheme.runtime.control;

import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/** Brief 20 step 6: the display wall's feed to its watchers. */
class WallFeedTest {
    record Sent(UUID player, UUID wall, CompoundTag view) {}

    /** No station snapshot published yet. */
    private static final java.util.function.Function<UUID, CompoundTag> NONE = w -> null;

    private static CompoundTag view(int n) {
        var t = new CompoundTag();
        t.putInt("n", n);
        return t;
    }

    @Test
    void aNewWatcherGetsTheCachedViewAtOnceAndEveryWatcherOneACadence() {
        var feed = new WallFeed();
        var sent = new ArrayList<Sent>();
        WallFeed.Sender sender = (p, w, v) -> sent.add(new Sent(p, w, v));
        UUID a = new UUID(0, 1), b = new UUID(0, 2), wall = new UUID(1, 1);
        assertTrue(feed.watch(a, wall, NONE, sender));
        assertTrue(sent.isEmpty(), "no view cached yet: nothing at the watch");
        var built = new AtomicInteger();
        feed.publish(w -> false, w -> view(built.incrementAndGet()), sender);
        assertEquals(1, sent.size());
        assertTrue(feed.watch(b, wall, NONE, sender));
        assertEquals(2, sent.size());
        assertEquals(b, sent.get(1).player());
        assertEquals(1, sent.get(1).view().getInt("n"), "the cached view, not a new build");
        feed.publish(w -> false, w -> view(built.incrementAndGet()), sender);
        assertEquals(2, built.get(), "built once a wall a cadence, however many watch it");
        assertEquals(4, sent.size());
    }

    @Test
    void anEqualViewIsNotSentAgainButANewWatcherAndAClientAskingAgainGetIt() {
        var feed = new WallFeed();
        var sent = new ArrayList<Sent>();
        WallFeed.Sender sender = (p, w, v) -> sent.add(new Sent(p, w, v));
        UUID a = new UUID(0, 1), b = new UUID(0, 2), wall = new UUID(1, 1);
        feed.watch(a, wall, NONE, sender);
        feed.publish(w -> false, w -> view(7), sender);
        assertEquals(1, sent.size());
        feed.publish(w -> false, w -> view(7), sender);
        assertEquals(1, sent.size(), "the same view again: its watcher holds it");
        feed.watch(b, wall, NONE, sender);
        assertEquals(2, sent.size(), "a new watcher gets the cached view at its watch");
        feed.publish(w -> false, w -> view(7), sender);
        assertEquals(2, sent.size(), "both hold it");
        // a's client had no view after 40 ticks and asks again: it gets the cached view at once, once a cadence.
        feed.watch(a, wall, NONE, sender);
        assertEquals(3, sent.size());
        assertEquals(a, sent.get(2).player(), "only the client that asked again");
        feed.watch(a, wall, NONE, sender);
        assertEquals(3, sent.size(), "at most once a cadence");
        // Asked again in that cadence, it holds nothing the server knows of: the next cadence sends the view again.
        feed.publish(w -> false, w -> view(7), sender);
        assertEquals(4, sent.size());
        assertEquals(a, sent.get(3).player());
        feed.publish(w -> false, w -> view(8), sender);
        assertEquals(6, sent.size(), "a changed view goes to every watcher");
    }

    @Test
    void noWatcherBuildsNothing() {
        var feed = new WallFeed();
        var built = new AtomicInteger();
        feed.publish(w -> false, w -> view(built.incrementAndGet()), (p, w, v) -> fail("nobody watches"));
        assertEquals(0, built.get());
        UUID a = new UUID(0, 1), wall = new UUID(1, 1);
        feed.watch(a, wall, NONE, (p, w, v) -> {});
        feed.unwatch(a, wall);
        assertTrue(feed.idle());
        feed.publish(w -> false, w -> view(built.incrementAndGet()), (p, w, v) -> fail("nobody watches"));
        assertEquals(0, built.get());
    }

    @Test
    void aPlayerWatchesAtMostEightWalls() {
        var feed = new WallFeed();
        UUID a = new UUID(0, 1);
        for (int i = 0; i < WallFeed.MAX; i++) assertTrue(feed.watch(a, new UUID(1, i), NONE, (p, w, v) -> {}));
        assertFalse(feed.watch(a, new UUID(1, 99), NONE, (p, w, v) -> {}));
        assertTrue(feed.watch(a, new UUID(1, 0), NONE, (p, w, v) -> {}), "a wall already watched is no new one");
        assertEquals(WallFeed.MAX, feed.walls().size());
    }

    @Test
    void aGoneWallAndARefusedWatcherAreDropped() {
        var feed = new WallFeed();
        UUID a = new UUID(0, 1), b = new UUID(0, 2), w1 = new UUID(1, 1), w2 = new UUID(1, 2);
        feed.watch(a, w1, NONE, (p, w, v) -> {});
        feed.watch(b, w2, NONE, (p, w, v) -> {});
        feed.retain((p, w) -> !p.equals(b));
        assertEquals(List.of(w1), List.copyOf(feed.walls()));
        var built = new ArrayList<UUID>();
        feed.publish(w1::equals, w -> { built.add(w); return view(0); }, (p, w, v) -> fail("the wall is gone"));
        assertTrue(built.isEmpty());
        assertTrue(feed.idle());
    }

    @Test
    void theFirstWatcherGetsTheViewOfTheStationsLastSnapshotAtOnce() {
        var feed = new WallFeed();
        var sent = new ArrayList<Sent>();
        UUID a = new UUID(0, 1), wall = new UUID(1, 1);
        assertTrue(feed.watch(a, wall, w -> view(7), (p, w, v) -> sent.add(new Sent(p, w, v))));
        assertEquals(1, sent.size());
        assertEquals(7, sent.getFirst().view().getInt("n"));
    }

    @Test
    void aPlayerGetsAWallsViewAtMostOnceACadence() {
        var feed = new WallFeed();
        var sent = new ArrayList<Sent>();
        WallFeed.Sender sender = (p, w, v) -> sent.add(new Sent(p, w, v));
        UUID a = new UUID(0, 1), wall = new UUID(1, 1);
        var reads = new AtomicInteger();
        java.util.function.Function<UUID, CompoundTag> latest = w -> view(reads.incrementAndGet());
        // Drop and watch every tick: one view, and one read of the snapshot.
        for (int i = 0; i < 5; i++) {
            feed.watch(a, wall, latest, sender);
            feed.unwatch(a, wall);
        }
        assertEquals(1, sent.size());
        assertEquals(1, reads.get());
        // The next cadence: watched again, the view goes again.
        feed.publish(w -> false, w -> view(0), sender);
        feed.watch(a, wall, latest, sender);
        assertEquals(2, sent.size());
    }
}
