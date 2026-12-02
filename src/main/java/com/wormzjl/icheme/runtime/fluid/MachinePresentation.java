package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.runtime.PresentationMailbox;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;
import org.jetbrains.annotations.Nullable;

/**
 * Machine pages replay their last publication. Each edit finishes independently at the shaft drain. {@code V} is a page's
 * viewer, {@code W} its view (a machine's {@link MachineView}, a substation's {@link SubstationView}, which sends no edit).
 */
public final class MachinePresentation<V, W> {
    public record Reply(int sequence, String refusal) {}

    public interface Host<V, W> {
        boolean valid(V viewer);
        long unit(V viewer);
        @Nullable W view(V viewer);
        void send(V viewer, W view, List<Reply> replies);
    }

    private final class Session {
        int received;
        @Nullable W sent;
        final List<Reply> ready = new ArrayList<>();
    }

    private final Host<V, W> host;
    private final PresentationMailbox<V> mailbox = new PresentationMailbox<>();
    private final Map<V, Session> sessions = new HashMap<>();
    private final Map<Long, W> published = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Long, W> eldest) {
            return size() > 512;
        }
    };

    public MachinePresentation(Host<V, W> host) {
        this.host = host;
    }

    public void open(V viewer, long now) {
        mailbox.subscribe(viewer, now);
        var session = new Session();
        sessions.put(viewer, session);
        var view = published.get(host.unit(viewer));
        if (view != null) {
            session.sent = view;
            host.send(viewer, view, List.of());
        }
    }

    public void edit(V viewer, int sequence, Function<Consumer<String>, String> queue) {
        var session = sessions.get(viewer);
        if (session == null || sequence <= session.received) return;
        session.received = sequence;
        Consumer<String> complete = refusal -> {
            if (sessions.get(viewer) == session) {
                session.ready.add(new Reply(sequence, refusal == null ? "" : refusal));
            }
        };
        var refusal = queue.apply(complete);
        if (refusal != null) complete.accept(refusal);
    }

    public void close(V viewer) {
        mailbox.remove(viewer);
        sessions.remove(viewer);
    }

    public void tick(long now) {
        if (now < mailbox.nextTick()) return;
        mailbox.tick(now, viewer -> {
            if (host.valid(viewer)) return true;
            sessions.remove(viewer);
            return false;
        }, viewer -> {
            var session = sessions.get(viewer);
            var view = host.view(viewer);
            if (view == null) return;
            published.put(host.unit(viewer), view);
            if (session.ready.isEmpty() && view.equals(session.sent)) return;
            host.send(viewer, view, List.copyOf(session.ready));
            session.sent = view;
            session.ready.clear();
        });
    }

    public int sessions() {
        return mailbox.size();
    }
}
