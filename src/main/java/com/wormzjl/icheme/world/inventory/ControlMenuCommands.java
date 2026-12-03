package com.wormzjl.icheme.world.inventory;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Request identity, results and the revisions produced by one control menu session. */
public final class ControlMenuCommands {
    public record Result(long sequence, long revision, String text) {}

    private record RevisionRange(long first, long last) {}

    private long lastRequest;
    private final List<Result> results = new ArrayList<>();
    private final Map<UUID, RevisionRange> revisions = new HashMap<>();

    public boolean begin(long request) {
        if (request <= lastRequest) return false;
        lastRequest = request;
        return true;
    }

    public long nextRequest() {
        return lastRequest + 1;
    }

    public void answer(long request, long revision, String text) {
        results.add(new Result(request, revision, text));
    }

    /**
     * A stale baseline remains valid only if this session made every intervening change to this target.
     */
    public boolean matches(UUID target, long expected, long current) {
        var own = revisions.get(target);
        return expected == current || own != null && own.last() == current
                && expected >= own.first() && expected < current;
    }

    public void advanced(UUID target, long before, long after) {
        var own = revisions.get(target);
        revisions.put(target, new RevisionRange(own != null && own.last() == before ? own.first() : before, after));
    }

    public List<Result> take() {
        var copy = List.copyOf(results);
        results.clear();
        return copy;
    }

    /** Whether no result waits to go out with the next view. */
    boolean idle() {
        return results.isEmpty();
    }

    void write(CompoundTag view) {
        if (results.isEmpty()) return;
        var list = new ListTag();
        for (var result : take()) {
            var tag = new CompoundTag();
            tag.putLong("sequence", result.sequence());
            tag.putLong("revision", result.revision());
            tag.putString("reply", result.text());
            list.add(tag);
        }
        view.put("commandReplies", list);
    }

    void receive(CompoundTag view) {
        var list = view.getList("commandReplies", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            var tag = list.getCompound(i);
            answer(tag.getLong("sequence"), tag.getLong("revision"), tag.getString("reply"));
        }
    }
}
