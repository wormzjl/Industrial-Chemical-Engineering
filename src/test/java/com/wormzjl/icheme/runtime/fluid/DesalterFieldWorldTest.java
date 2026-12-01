package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.ShapeRasterizer;
import com.wormzjl.icheme.science.equipment.SocketGeometry;
import com.wormzjl.icheme.science.fluid.network.DesalterField;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * A desalter's field and its store in the engine (batch 2026-11-16-solute-reaction-system, WP6 P2; on the unit since batch
 * 2026-11-26-desalter-unit): the small desalter of {@link DesalterOperationTest}, fed pentane with 5 % water and its wash.
 * Each cycle a powered store gives the field its law's power at the table's temperature ({@link DesalterField#power}), and
 * the contents gain what the store loses, to one rounding of the store's content, also in the cycle the store runs short;
 * an empty store gives none; in a world whose machines need no power the field runs with no store. Gas in the contents
 * shorts the grids: {@link DesalterOperationTest}'s gate 8.
 */
class DesalterFieldWorldTest {
    static final EquipmentShape SMALL = DesalterOperationTest.SMALL;

    /** The small desalter placed, fed and drained in {@code w}, filled; its identity. */
    static long filled(EventPathWorld w) {
        w.runTo(100);
        long id = DesalterOperationTest.desalter(w, .05, 14e5, 20, .05, 14e5);
        w.runTo(20000);
        return id;
    }

    @Test
    void aPoweredStoreHeatsTheContentsByWhatItLoses() {
        var w = new EventPathWorld();
        var stores = w.separators(ElectricStores.Settings.DEFAULT);
        w.runTo(100);
        long id = DesalterOperationTest.desalter(w, .05, 14e5, 20, .05, 14e5);
        w.beforeSolves = () -> stores.receive(id, 1_000_000, false);
        w.runTo(20000);
        assertTrue(stores.powered(id));
        assertEquals(ElectricStores.Kind.DESALTER, stores.view(id).kind());
        // The refill off: each cycle the store's loss is the contents' gain, until the store runs short and stops.
        w.beforeSolves = () -> {};
        var operation = w.cut.operation();
        long cycle = operation.nextCycle(id);
        double joules = stores.fieldJoules(id), heat = operation.heated(id);
        int cycles = 0, short_ = 0;
        while (stores.powered(id) && cycles < 5000) {
            w.tick();
            long next = operation.nextCycle(id);
            if (next == cycle) continue;
            cycle = next;
            double now = stores.fieldJoules(id), heated = operation.heated(id), lost = joules - now, gained = heated - heat;
            var reading = operation.reading(id);
            double law = DesalterField.power(SMALL.gridArea(), reading.temperature()), power = reading.field();
            if (gained == 0) break;
            // To one rounding of the store's content and one of the unit's heat counter, which sums every cycle's heat (about
            // 1.2 MJ here, so its rounding is 2.3e-10 J).
            assertEquals(gained, lost, 4 * Math.ulp(joules) + 2 * Math.ulp(heated), "cycle " + cycles + ": the store's loss and the contents' gain");
            if (power < law * (1 - 1e-9)) short_++;
            else assertEquals(law, power, 1e-12 * law, "the law at the table's temperature");
            joules = now;
            heat = heated;
            cycles++;
        }
        System.out.println("FIELD_STORE cycles=" + cycles + " short=" + short_ + " power=" + operation.reading(id).field() + " T=" + operation.reading(id).temperature());
        assertTrue(cycles > 5, "cycles on the store: " + cycles);
        assertEquals(1, short_, "the cycle the store ran short");
        w.runTo(w.ledger.onlineTick() + 400);
        assertFalse(stores.powered(id));
        assertEquals("NO POWER", stores.view(id).status());
        assertEquals(0, operation.reading(id).field(), "no field on an empty store");
        w.assertKeptUp("a powered desalter");
    }

    @Test
    void anEmptyStoreGivesNoField() {
        var w = new EventPathWorld();
        var stores = w.separators(ElectricStores.Settings.DEFAULT);
        long id = filled(w);
        assertFalse(stores.powered(id));
        assertEquals(0, stores.view(id).power());
        assertEquals(0, w.cut.operation().reading(id).field());
        assertEquals(0, w.cut.operation().heated(id), "no heat on an empty store");
    }

    @Test
    void aWorldWhoseMachinesNeedNoPowerHoldsTheFieldWithNoStore() {
        var w = new EventPathWorld();
        var stores = w.separators(new ElectricStores.Settings(ElectricStores.Settings.DEFAULT.joulesPerFE(), false));
        long id = filled(w);
        var reading = w.cut.operation().reading(id);
        double law = DesalterField.power(SMALL.gridArea(), reading.temperature());
        assertEquals(law, reading.field(), 1e-12 * law);
        assertEquals(Double.POSITIVE_INFINITY, stores.fieldJoules(id), "it runs free");
    }

    /**
     * The terminal (WP6 P2; K-A, batch 2026-12-01-equipment-visual-refinements): one FE port on a desalter with one
     * transformer or two, the cell inside the service case behind its FE gland, an occupied cell of the structure. A port's
     * energy goes to the unit at the structure's fluid cell ({@code TerminalEnergy}), so the terminal feeds the one store, the
     * field's.
     */
    @Test
    void theTerminalCellIsAPortOfTheOneStore() {
        var one = EquipmentShape.unit(EquipmentShape.Kind.DESALTER, 3.5, 16, EquipmentShape.Heading.NORTH, 0);
        var two = EquipmentShape.unit(EquipmentShape.Kind.DESALTER, 3.5, 24, EquipmentShape.Heading.EAST, 0);
        for (var shape : List.of(one, two, SMALL)) {
            var layout = ShapeRasterizer.layout(shape);
            var occupied = new HashSet<>(layout.shell());
            occupied.addAll(layout.interior());
            var terminal = ShapeRasterizer.terminal(shape);
            assertNotNull(terminal, shape.toString());
            assertTrue(occupied.contains(terminal), shape + ": its terminal at " + terminal + ", a cell with a surface (a block)");
            var power = SocketGeometry.power(shape);
            var n = new int[][]{{0, -1, 0}, {0, 1, 0}, {0, 0, -1}, {0, 0, 1}, {-1, 0, 0}, {1, 0, 0}}[power.face()];
            assertEquals(terminal, new ShapeRasterizer.Cell((int) Math.floor(power.x() - .1 * n[0]), (int) Math.floor(power.y()), (int) Math.floor(power.z() - .1 * n[2])),
                    shape + ": the cell behind the FE gland");
        }
        var w = new EventPathWorld();
        var stores = w.separators(ElectricStores.Settings.DEFAULT);
        w.runTo(100);
        long id = DesalterOperationTest.desalter(w, .05, 14e5, 20, .05, 14e5);
        w.runTo(200);
        assertTrue(stores.receive(id, 1000, false) > 0, "the field's store takes FE");
        assertEquals(ElectricStores.Kind.DESALTER, stores.view(id).kind());
    }
}
