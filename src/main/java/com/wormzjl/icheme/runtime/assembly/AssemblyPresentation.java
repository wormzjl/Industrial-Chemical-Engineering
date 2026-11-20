package com.wormzjl.icheme.runtime.assembly;

import com.wormzjl.icheme.runtime.PresentationMailbox;
import com.wormzjl.icheme.science.assembly.AssemblyView;
import org.jetbrains.annotations.Nullable;

import java.util.*;

/**
 * The column GUIs' sessions (batch 2026-10-26-multi-machine-framework, plan section 6; AGENTS.md "Engine schedule and
 * player-facing updates"). Opening a GUI replays its master's stored view at once, a cached read that walks nothing; the
 * session then gets the view on the engine's presentation buckets, when it changed or a column command was answered.
 * Nothing is sent to a viewer without an open session.
 *
 * @param <V> a session's key: a player's open menu on the server, any value in tests
 */
public final class AssemblyPresentation<V> {
    /** The world a presentation reads and the viewers it answers. */
    public interface Host<V> {
        /** Whether the session is still open. */
        boolean valid(V viewer);

        /** The master the session shows. */
        Object master(V viewer);

        /** Builds the view for the next scheduled publication; null when the master is gone. */
        @Nullable AssemblyView view(V viewer);

        void send(V viewer, AssemblyView view);
    }

    private final Host<V> host;
    private final PresentationMailbox<V> mailbox = new PresentationMailbox<>();
    private final Map<V, AssemblyView> sent = new HashMap<>();
    private final Set<Object> answered = new HashSet<>();
    private final Map<Object, AssemblyView> published = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Object, AssemblyView> eldest) {
            return size() > 512;
        }
    };

    public AssemblyPresentation(Host<V> host) {
        this.host = host;
    }

    /** A GUI opened: the session subscribes and gets its master's stored view now, if there is one. */
    public void open(V viewer, long now) {
        mailbox.subscribe(viewer, now);
        var view = published.get(host.master(viewer));
        if (view == null) return;
        host.send(viewer, view);
        sent.put(viewer, view);
    }

    /** Publish the command's answer and the column view in the scheduled bucket, even when the view is equal. */
    public void changed(V viewer) {
        if (mailbox.size() > 0) answered.add(host.master(viewer));
    }

    /** A GUI closed: the session ends. Accepted commands belong to the column queue. */
    public void close(V viewer) {
        mailbox.remove(viewer);
        sent.remove(viewer);
    }

    /** The engine's tick: on a bucket, runs the queued commands, then sends each session its view if it changed. */
    public void tick(long now) {
        if (now < mailbox.nextTick()) return;
        mailbox.tick(now, viewer -> {
            if (host.valid(viewer)) return true;
            sent.remove(viewer);
            return false;
        }, viewer -> {
            var view = host.view(viewer);
            // Every open GUI of a master a command reached in this bucket gets the answer, changed or not.
            if (view == null) return;
            var master = host.master(viewer);
            published.put(master, view);
            if (!answered.contains(master) && view.equals(sent.get(viewer))) return;
            host.send(viewer, view);
            sent.put(viewer, view);
        });
        answered.clear();
    }

    /** Open sessions. */
    public int sessions() {
        return mailbox.size();
    }
}
