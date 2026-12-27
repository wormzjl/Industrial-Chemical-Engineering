package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.equipment.AdsorberBeds;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import com.wormzjl.icheme.world.item.AdsorbentItem;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.LongConsumer;
import java.util.function.LongFunction;
import java.util.function.Supplier;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;
import org.jetbrains.annotations.Nullable;

/**
 * The adsorbent in an adsorber set's beds (batch 2026-12-25-pressure-swing-adsorption, W1; plan section 8), in the form of
 * {@link ReactorCatalyst} with the whole set as its one zone: a fact of the unit ({@link PurifierUnit.Charge}), moved as whole
 * items of {@link AdsorbentItem#KILOGRAMS}, at most what the beds hold at the adsorbent's bulk density. A set holds one
 * adsorbent: it takes another only when empty. Items move only while the set takes no feed ({@link #running}).
 *
 * <p>The set's handler ({@link #handler}) has two slots: {@link #INPUT}, insert only, and {@link #OUTPUT}, extract only, showing
 * what the set holds as one stack of at most 64. A move writes the facts at once and calls {@link #changed}. A removed set's
 * charge leaves through {@link #takeAll}, whatever its conditions.
 */
final class AdsorberCharge {
    /** The handler's slots. */
    static final int INPUT = 0, OUTPUT = 1, SLOTS = 2;

    /** A set's beds: each one's inside diameter, m, and their number. */
    record Size(double diameter, int beds) {
        /** The beds of the adsorber set {@code shape} draws; null for another shape or none. */
        static @Nullable Size of(@Nullable EquipmentShape shape) {
            return shape == null || shape.kind() != EquipmentShape.Kind.ADSORBER ? null : new Size(shape.diameter(), (int) shape.tangentLength());
        }
    }

    private final Supplier<WorldTopologyLedger> topology;
    private final LongFunction<PurifierUnit> units;
    private final LongFunction<PurifierOperation.Shown> shown;
    private final LongFunction<Size> sizes;
    private final LongConsumer saved;
    private LongConsumer changed = set -> { };

    /**
     * Over the facts of {@code topology}, read through {@code units} (a set's unit, an empty one where none is booked yet), the
     * cycles' last readings {@code shown} (null for a set with none), each set's beds ({@code sizes}, null where its structure
     * is not known), and {@code saved}, called with the set after each write.
     */
    AdsorberCharge(Supplier<WorldTopologyLedger> topology, LongFunction<PurifierUnit> units, LongFunction<PurifierOperation.Shown> shown, LongFunction<Size> sizes, LongConsumer saved) {
        this.topology = topology;
        this.units = units;
        this.shown = shown;
        this.sizes = sizes;
        this.saved = saved;
    }

    /** What a load or an unload calls with the set's identity, after its facts are written; nothing until it is set. */
    void changed(LongConsumer value) {
        changed = Objects.requireNonNull(value);
    }

    private @Nullable PurifierUnit unit(long set) {
        return PurifierCut.cut(topology.get().active().get(set)) ? units.apply(set) : null;
    }

    /** What set {@code set} holds; {@link PurifierUnit.Charge#NONE} for an uncharged set or none. */
    PurifierUnit.Charge charge(long set) {
        var u = unit(set);
        return u == null ? PurifierUnit.Charge.NONE : u.charge();
    }

    /** The whole items set {@code set} holds, 0 for none. */
    int items(long set) {
        return items(charge(set));
    }

    private static int items(PurifierUnit.Charge charge) {
        return (int) Math.floor(charge.kilograms() / AdsorbentItem.KILOGRAMS);
    }

    /** {@code charge}'s whole items, in stacks of at most 64. */
    static List<ItemStack> stacks(PurifierUnit.Charge charge) {
        var out = new ArrayList<ItemStack>();
        for (int left = items(charge); left > 0; left -= 64) out.add(AdsorbentItem.stack(charge.adsorbent(), Math.min(64, left)));
        return out;
    }

    /** The items of {@code adsorbent} that fill set {@code set}; 0 for an adsorbent with no record and for a set whose beds are not known. */
    int capacityItems(long set, String adsorbent) {
        return unit(set) == null ? 0 : capacityItems(sizes.apply(set), adsorbent);
    }

    /** {@link #capacityItems(long, String)} of beds {@code size} (null: none): their volume at the adsorbent's bulk density, rounded down to whole items. */
    static int capacityItems(@Nullable Size size, String adsorbent) {
        var record = MaterialRuntime.active().adsorbents().adsorbents().get(adsorbent);
        if (size == null || record == null) return 0;
        double volume = size.beds() * Math.PI / 4 * size.diameter() * size.diameter() * AdsorberBeds.depth(size.diameter());
        return (int) Math.floor(volume * record.bulkDensity() / AdsorbentItem.KILOGRAMS + 1e-9);
    }

    /** The items that fill set {@code set} of the adsorbent it holds; 0 for an uncharged set. */
    int capacityItems(long set) {
        var charge = charge(set);
        return charge.holds() ? capacityItems(set, charge.adsorbent()) : 0;
    }

    /**
     * Whether set {@code set} runs, and so refuses a move: its last cycle took feed. One with no cycle yet has taken nothing; one
     * loaded from a save with a cycle's state has no reading until its next cycle, and counts as running till then.
     */
    boolean running(long set) {
        var last = shown.apply(set);
        if (last != null) return last.feed() > 0;
        var u = unit(set);
        return u != null && u.state() != null;
    }

    /** Whether set {@code set} takes {@code adsorbent}: it has a record, and the set is empty or holds it. */
    boolean accepts(long set, String adsorbent) {
        var u = unit(set);
        return u != null && MaterialRuntime.active().adsorbents().adsorbents().containsKey(adsorbent) && (!u.charge().holds() || u.charge().adsorbent().equals(adsorbent));
    }

    private void put(PurifierUnit u, PurifierUnit.Charge value) {
        topology.get().purifier(u.withCharge(value));
        saved.accept(u.id());
        changed.accept(u.id());
    }

    /**
     * Loads up to {@code count} items of {@code adsorbent} into set {@code set}: as many as it has room for, while it
     * {@link #accepts} the adsorbent and is not {@link #running}. A set whose removal is queued takes nothing: its charge has
     * dropped. The facts are written unless {@code simulate}. Returns the items taken.
     */
    int load(long set, String adsorbent, int count, boolean simulate) {
        if (count <= 0 || !accepts(set, adsorbent) || running(set) || !topology.get().latest().containsKey(set)) return 0;
        var u = unit(set);
        int n = Math.min(count, capacityItems(set, adsorbent) - items(u.charge()));
        if (n <= 0) return 0;
        if (!simulate) put(u, new PurifierUnit.Charge(adsorbent, u.charge().kilograms() + n * AdsorbentItem.KILOGRAMS));
        return n;
    }

    /** Unloads up to {@code count} items from set {@code set}, at most a stack, while it is not {@link #running}. The facts are written unless {@code simulate}. Returns the items given. */
    int unload(long set, int count, boolean simulate) {
        var u = unit(set);
        if (count <= 0 || u == null || running(set)) return 0;
        int n = Math.min(Math.min(count, 64), items(u.charge()));
        if (n <= 0) return 0;
        if (!simulate) {
            double left = u.charge().kilograms() - n * AdsorbentItem.KILOGRAMS;
            put(u, left > 0 ? new PurifierUnit.Charge(u.charge().adsorbent(), left) : PurifierUnit.Charge.NONE);
        }
        return n;
    }

    /** Set {@code set}'s whole charge as items, the set left uncharged: a removed set's drop, whatever its conditions. Empty for none. */
    List<ItemStack> takeAll(long set) {
        var u = unit(set);
        if (u == null || !u.charge().holds()) return List.of();
        var out = stacks(u.charge());
        put(u, PurifierUnit.Charge.NONE);
        return out;
    }

    /** Set {@code set}'s input and output slots; null where it is no adsorber set. */
    @Nullable IItemHandler handler(long set) {
        return unit(set) == null ? null : new Handler(set);
    }

    /** The set's two slots over the facts: each call reads the facts afresh. */
    private final class Handler implements IItemHandler {
        private final long set;

        Handler(long set) {
            this.set = set;
        }

        @Override public int getSlots() {
            return SLOTS;
        }

        @Override public ItemStack getStackInSlot(int slot) {
            var charge = charge(set);
            int n = items(charge);
            return slot != OUTPUT || n == 0 ? ItemStack.EMPTY : AdsorbentItem.stack(charge.adsorbent(), Math.min(64, n));
        }

        @Override public int getSlotLimit(int slot) {
            return 64;
        }

        @Override public boolean isItemValid(int slot, ItemStack stack) {
            return slot == INPUT && accepts(set, AdsorbentItem.id(stack));
        }

        @Override public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
            if (stack.isEmpty() || !isItemValid(slot, stack)) return stack;
            int n = load(set, AdsorbentItem.id(stack), stack.getCount(), simulate);
            return n == 0 ? stack : stack.getCount() == n ? ItemStack.EMPTY : stack.copyWithCount(stack.getCount() - n);
        }

        @Override public ItemStack extractItem(int slot, int amount, boolean simulate) {
            if (slot != OUTPUT) return ItemStack.EMPTY;
            String adsorbent = charge(set).adsorbent();
            int n = unload(set, amount, simulate);
            return n == 0 ? ItemStack.EMPTY : AdsorbentItem.stack(adsorbent, n);
        }
    }
}
