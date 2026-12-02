package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.runtime.PresentationMailbox;
import com.wormzjl.icheme.science.machine.ShaftNetwork;
import com.wormzjl.icheme.science.machine.ShaftTrain;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class MachinePresentationTest {
    private static final long BUCKET = PresentationMailbox.PERIOD;

    @Test
    void heldEditsRetainSeparateRepliesAndReopeningOnlyReplaysAPublishedReading() {
        var host = new Host();
        var presentation = new MachinePresentation<>(host);
        presentation.open("first", 1);
        assertEquals(0, host.reads);
        var drain = new ArrayList<Consumer<String>>();
        presentation.edit("first", 1, done -> {
            drain.add(done);
            return null;
        });
        presentation.edit("first", 2, done -> "the queue is full");
        presentation.edit("first", 3, done -> {
            drain.add(done);
            return null;
        });
        presentation.tick(BUCKET);
        assertEquals(List.of(new MachinePresentation.Reply(2, "the queue is full")), host.sent.getLast().replies());
        drain.getFirst().accept(null);
        drain.getLast().accept("nothing to reset");
        presentation.tick(2 * BUCKET);
        assertEquals(List.of(new MachinePresentation.Reply(1, ""), new MachinePresentation.Reply(3, "nothing to reset")),
                host.sent.getLast().replies());

        presentation.close("first");
        var published = host.view;
        host.view = machine(800);
        presentation.open("reopened", 2 * BUCKET + 1);
        assertEquals(2, host.reads);
        assertEquals(new Delivery(published, List.of()), host.sent.getLast());
        presentation.tick(3 * BUCKET);
        assertEquals(new Delivery(host.view, List.of()), host.sent.getLast());
    }

    private record Delivery(MachineView view, List<MachinePresentation.Reply> replies) {}

    private static final class Host implements MachinePresentation.Host<String, MachineView> {
        final List<Delivery> sent = new ArrayList<>();
        MachineView view = machine(500);
        int reads;

        public boolean valid(String viewer) { return true; }
        public long unit(String viewer) { return view.unit(); }
        public MachineView view(String viewer) {
            reads++;
            return view;
        }
        public void send(String viewer, MachineView view, List<MachinePresentation.Reply> replies) {
            sent.add(new Delivery(view, replies));
        }
    }

    private static MachineView machine(double speed) {
        return new MachineView(5, ShaftNetwork.Kind.CREATIVE_MOTOR, "RUNNING", speed, 0, 0, 0,
                ShaftUnit.Settings.DEFAULT, ShaftTrain.Trip.NONE, 0, 1_000, 0, true,
                Double.NaN, Double.NaN, "", 0, Double.NaN, Double.NaN, Double.NaN, null);
    }
}
