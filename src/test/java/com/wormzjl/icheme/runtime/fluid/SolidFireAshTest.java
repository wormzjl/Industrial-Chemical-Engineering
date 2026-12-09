package com.wormzjl.icheme.runtime.fluid;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.material.SolidFuelCatalog;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * A solid fire's ash and item slots (batch 2026-12-09-boiler-revision, plan section 2.3 and D7), with no game types: the
 * fuel records' ash, the pit's split (fly ash, items, remainder) and its mass balance, the refused take (ASH_FULL), and the
 * slots' facts round trip with the first stack's pitfall.
 */
class SolidFireAshTest {
    private static final double KG = 1e-9;

    /** Plan section 2.3: coal 10 %, coal block 10 %, charcoal 3 %, coke 10 %, logs 0.8 % as fired; no record 0.53 g/MJ. */
    @Test
    void eachFuelRecordStatesItsAsh() {
        var fuels = MaterialCatalog.bundled().fuels();
        assertEquals(.10 * 833 / 9, fuels.ash("minecraft:coal", Set.of(), 0), KG, "coal: 9.26 kg an item");
        assertEquals(.10 * 833, fuels.ash("minecraft:coal_block", Set.of(), 0), KG, "a block of coal: 83.3 kg");
        assertEquals(.03 * 220 / 9, fuels.ash("minecraft:charcoal", Set.of(), 0), KG, "charcoal: 0.73 kg");
        assertEquals(.10 * 450 / 9, fuels.ash("immersiveengineering:coal_coke", Set.of("c:coal_coke"), 0), KG, "coke: 5 kg");
        assertEquals(.008 * 550, fuels.ash("minecraft:oak_log", Set.of("minecraft:logs_that_burn"), 0), KG, "a log: 4.4 kg");
        assertEquals(3.48e9 * .008 / 15e6, fuels.ash("minecraft:blaze_rod", Set.of(), 3.48e9), KG, "no record: the wood rate, 1.86 kg of 3.48 GJ");
        assertEquals(0, fuels.ash("minecraft:stone", Set.of(), 0), "not a fuel");
        for (var fuel : fuels.fuels().values()) assertEquals("r2", fuel.revision(), fuel.id() + ": the ash bumps the revision");
        assertEquals(.53e-9, SolidFuelCatalog.UNKNOWN_ASH_PER_JOULE, .01e-9, "0.53 g/MJ");
    }

    /** A record's ash share is 0 to under 1, and required. */
    @Test
    void anAshShareIsValidated() {
        String record = "{\"schema_version\":1,\"id\":\"icheme:a\",\"revision\":\"r1\",\"item\":\"minecraft:coal\",\"bulk_density_kg_per_m3\":833,\"items_per_m3\":9,\"lower_heating_value_j_per_kg\":25e6%s}";
        assertThrows(IllegalArgumentException.class, () -> SolidFuelCatalog.parse(java.util.Map.of("data/icheme/materials/fuels/a.json", String.format(record, ""))), "required");
        assertThrows(IllegalArgumentException.class, () -> SolidFuelCatalog.parse(java.util.Map.of("data/icheme/materials/fuels/a.json", String.format(record, ",\"ash_fraction\":1"))), "under 1");
        assertThrows(IllegalArgumentException.class, () -> SolidFuelCatalog.parse(java.util.Map.of("data/icheme/materials/fuels/a.json", String.format(record, ",\"ash_fraction\":-0.1"))), "not below 0");
        assertEquals(0, SolidFuelCatalog.parse(java.util.Map.of("data/icheme/materials/fuels/a.json", String.format(record, ",\"ash_fraction\":0"))).fuels().get("icheme:a").ash(), "a fuel with no ash");
    }

    /** 10 % rises as fly ash, 90 % joins the pit; each 80 kg becomes an item; ash = fly + 80 × items + the remainder's rise. */
    @Test
    void theAshSplitsAndItsMassStaysExact() {
        double coal = .10 * 833 / 9;
        var first = AshPit.split(coal, 0, 128);
        assertFalse(first.blocked());
        assertEquals(.1 * coal, first.fly(), KG, "the fly ash");
        assertEquals(0, first.items(), "8.3 kg in the pit: no item yet");
        assertEquals(.9 * coal, first.remainder(), KG);
        // A pit 2 kg short of an item: the next coal item's 8.3 kg makes one and leaves 6.3 kg.
        var next = AshPit.split(coal, 78, 128);
        assertEquals(1, next.items());
        assertEquals(78 + .9 * coal - 80, next.remainder(), KG);
        assertEquals(coal, next.fly() + 80 * next.items() + next.remainder() - 78, KG, "ash = fly + items + the remainder's rise");
        // A coal block's 83.3 kg into a pit holding 10 kg: 8.33 kg up the stack, 74.97 kg down, one item and 4.97 kg kept.
        var block = AshPit.split(83.3, 10, 128);
        assertEquals(1, block.items());
        assertEquals(8.33, block.fly(), KG);
        assertEquals(10 + 83.3 - 8.33 - 80, block.remainder(), KG);
        // A thousand coal items through a pit with room: every kilogram is a fly, an item or the remainder.
        double rest = 0, fly = 0;int items = 0;
        for (int i = 0; i < 1000; i++) {var s = AshPit.split(coal, rest, 128);fly += s.fly();items += s.items();rest = s.remainder();assertTrue(rest >= 0 && rest < AshPit.ITEM_KG);}
        assertEquals(1000 * coal, fly + 80 * items + rest, 1e-6, "1000 coal items' ash, 9.26 t");
        assertEquals(104, items, "8.33 t in the pit is 104 items of 80 kg");
    }

    /** With the ash slots full, takes go on while the remainder stays under 80 kg; the take that would make an item is refused: nothing moves. */
    @Test
    void aFullPitRefusesTheTakeThatWouldOverfillIt() {
        double coal = .10 * 833 / 9;
        var fits = AshPit.split(coal, 70, 0);
        assertFalse(fits.blocked(), "70 + 8.3 kg stays under an item: the slots need no room");
        var refused = AshPit.split(coal, 75, 0);
        assertTrue(refused.blocked(), "75 + 8.3 kg would make an item the full slots cannot hold");
        assertEquals(0, refused.fly(), "a refused take burns nothing: no fly ash");
        assertEquals(0, refused.items());
        assertEquals(75, refused.remainder(), "the remainder as it was");
        assertTrue(AshPit.split(83.3 * 4, 0, 2).blocked(), "four blocks' ash, 300 kg in the pit, makes three items: two places are not enough");
        assertFalse(AshPit.split(83.3 * 4, 0, 3).blocked());
    }

    /** The slots validate: three fuel and two ash stacks, the remainder 0 to under one item. */
    @Test
    void slotsValidate() {
        assertThrows(IllegalArgumentException.class, () -> new ItemSlots(List.of("", ""), List.of("", ""), 0));
        assertThrows(IllegalArgumentException.class, () -> new ItemSlots(List.of("", "", ""), List.of(""), 0));
        assertThrows(IllegalArgumentException.class, () -> new ItemSlots(List.of("", "", ""), List.of("", ""), 80));
        assertThrows(IllegalArgumentException.class, () -> new ItemSlots(List.of("", "", ""), List.of("", ""), -1));
        assertNull(ItemSlots.of(null), "no stack: no slots");
        var s = ItemSlots.of("{id:\"minecraft:coal\",count:3}").withStack(4, "{id:\"icheme:ash\",count:2}").withAshKg(12.5);
        assertEquals("{id:\"minecraft:coal\",count:3}", s.first());
        assertEquals("{id:\"icheme:ash\",count:2}", s.ash().get(1));
        assertEquals("", s.stack(1));
    }

    /**
     * The slots round-trip through the facts (D7). The pitfall: the first stack is written only where the engine owns slots,
     * and a field after it needs it written, "" when empty, or the reader takes the second stack for the first.
     */
    @Test
    void slotsRoundTripThroughTheFactsWithAnEmptyFirstStack() {
        var slots = new ItemSlots(List.of("", "{id:\"minecraft:coal\",count:5}", ""), List.of("{id:\"icheme:ash\",count:2}", ""), 12.5);
        assertEquals(slots, roundTrip(slots), "an empty first stack is written, so the second reads as the second");
        var full = new ItemSlots(List.of("{id:\"minecraft:coal\",count:64}", "{id:\"minecraft:charcoal\",count:9}", "{id:\"minecraft:coal\",count:3}"),
                List.of("{id:\"icheme:ash\",count:64}", "{id:\"icheme:ash\",count:7}"), 79.5);
        assertEquals(full, roundTrip(full));
        assertNull(roundTrip(null), "no slots: nothing written, none read");
        // A record written before D7 ends after the first stack: the other slots read empty and the pit at 0.
        byte[] before = FluidFacts.section(f -> f.count(7).text("{id:\"minecraft:coal\",count:5}"));
        var old = FluidFacts.read(before, 0, before.length, "slots", r -> {r.count(0);return StillFacts.slots(r, "unit 7");});
        assertEquals(ItemSlots.of("{id:\"minecraft:coal\",count:5}"), old);
        // A remainder of one item or more refuses the record: a damaged facts section.
        byte[] damaged = FluidFacts.section(f -> f.count(7).text("").text("").text("").text("").text("").f64(80));
        assertThrows(IllegalArgumentException.class, () -> FluidFacts.read(damaged, 0, damaged.length, "slots", r -> {r.count(0);return StillFacts.slots(r, "unit 7");}));
    }

    private static ItemSlots roundTrip(ItemSlots slots) {
        byte[] data = FluidFacts.section(f -> {f.count(7);StillFacts.slots(f, slots);});
        return FluidFacts.read(data, 0, data.length, "slots", r -> {r.count(0);return StillFacts.slots(r, "unit 7");});
    }
}
