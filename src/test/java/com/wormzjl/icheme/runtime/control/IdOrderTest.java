package com.wormzjl.icheme.runtime.control;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

import java.util.*;

/** {@link IdOrder} orders UUIDs exactly as their texts do (brief 23), the halves' high bits set and clear. */
class IdOrderTest {
    @Test
    void ordersAsTheTextsDo() {
        var random = new Random(23);
        var ids = new ArrayList<UUID>();
        for (int i = 0; i < 4000; i++) {
            long most = random.nextLong(), least = random.nextLong();
            // Each half's sign bit set and clear in every combination, and equal halves, so an unsigned slip shows.
            switch (i % 6) {
                case 0 -> most &= Long.MAX_VALUE;
                case 1 -> most |= Long.MIN_VALUE;
                case 2 -> least &= Long.MAX_VALUE;
                case 3 -> least |= Long.MIN_VALUE;
                case 4 -> most = ids.isEmpty() ? most : ids.get(random.nextInt(ids.size())).getMostSignificantBits();
                default -> {
                }
            }
            ids.add(new UUID(most, least));
        }
        ids.add(UUID.randomUUID());
        ids.add(new UUID(0, 0));
        ids.add(new UUID(-1, -1));
        ids.add(new UUID(Long.MIN_VALUE, Long.MAX_VALUE));
        ids.add(new UUID(Long.MAX_VALUE, Long.MIN_VALUE));
        for (int i = 0; i < 200_000; i++) {
            var a = ids.get(random.nextInt(ids.size()));
            var b = ids.get(random.nextInt(ids.size()));
            assertEquals(Integer.signum(a.toString().compareTo(b.toString())), Integer.signum(IdOrder.UUIDS.compare(a, b)), a + " against " + b);
        }
        var byText = new ArrayList<>(ids);
        byText.sort(Comparator.comparing(UUID::toString));
        var byBits = new ArrayList<>(ids);
        byBits.sort(IdOrder.UUIDS);
        assertEquals(byText, byBits);
    }
}
