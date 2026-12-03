package com.wormzjl.icheme.runtime.control;

import java.util.Comparator;
import java.util.UUID;
import java.util.function.Function;

/**
 * The control system's one order of ids: a UUID's text order ({@link UUID#toString}), read off its bits. The text is the most
 * significant 64 bits then the least significant 64 bits, each as fixed-width lower-case hex with the dashes at fixed places,
 * so comparing the texts is comparing the two halves as unsigned numbers (brief 23: no string a comparison).
 */
final class IdOrder {
    /** UUIDs as their texts sort: the most significant bits unsigned, then the least significant bits unsigned. */
    static final Comparator<UUID> UUIDS = (a, b) -> {
        int c = Long.compareUnsigned(a.getMostSignificantBits(), b.getMostSignificantBits());
        return c != 0 ? c : Long.compareUnsigned(a.getLeastSignificantBits(), b.getLeastSignificantBits());
    };

    private IdOrder() {}

    /** Records by their id {@code id} in {@link #UUIDS} order. */
    static <T> Comparator<T> by(Function<? super T, UUID> id) {
        return (a, b) -> UUIDS.compare(id.apply(a), id.apply(b));
    }
}
