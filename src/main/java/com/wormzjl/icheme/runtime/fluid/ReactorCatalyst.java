package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.registry.ModItems;
import com.wormzjl.icheme.science.catalyst.CatalystDesign;
import com.wormzjl.icheme.science.catalyst.CatalystState;
import com.wormzjl.icheme.science.catalyst.Pellet;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import com.wormzjl.icheme.world.item.CatalystItem;
import java.util.ArrayList;
import java.util.List;
import java.util.function.LongConsumer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;
import org.jetbrains.annotations.Nullable;

/**
 * The catalyst in a trickle-bed reactor's zones (batch 2026-12-11-catalyst-trickle-bed, W3.1; work plan 9.2): each zone a
 * bulk solid of one design and one state ({@link ReactorUnit.Zone}, the unit's facts), loaded and unloaded as whole items of
 * {@link CatalystItem#KILOGRAMS}. The owner's rules: whole items only, at most {@code floor(capacity / 100 kg)} a zone, the
 * capacity the zone's volume at the loaded design's bulk density; a zone unloads as one mixed kind at its state. The
 * main thread's rules: a zone takes items only while empty or holding the same design; a load's state is the mass-weighted
 * mean of the zone's and the items' ({@link CatalystState#mean}); loading and unloading only while the reactor is stopped,
 * cold and at low pressure ({@link #refusal}).
 *
 * <p>A zone's handler ({@link #zone}) has two slots: {@link #INPUT}, insert only, and {@link #OUTPUT}, extract only, showing
 * the zone's items as one stack of at most 64. A move writes the facts at once (the mass is a fact, written before the
 * menu's answer) and calls {@link #changed}. A removed reactor's catalyst leaves through {@link #takeAll}, whatever its
 * conditions.
 */
final class ReactorCatalyst {
    /** The zone handler's slots. */
    static final int INPUT = 0, OUTPUT = 1, SLOTS = 2;
    /** Loading's conditions (work plan W3.2): every thermowell under 60 °C, the outlet set under 2 bar absolute. */
    static final double COLD_KELVIN = 333.15, LOW_PASCAL = 2e5;

    /** Why a zone refuses a move: none, the last cycle took intake, a thermowell is hot, the outlet set is high. */
    enum Refusal { RUNNING, HOT, PRESSURE }

    private final java.util.function.Supplier<WorldTopologyLedger> topology;
    private final java.util.function.LongFunction<ReactorOperation.Shown> shown;
    private final java.util.function.LongFunction<ReactorUnit> units;
    private final LongConsumer saved;
    private LongConsumer changed = unit -> { };

    /**
     * Over the facts of {@code topology}, read through {@code units} (a reactor's unit, an empty one where none is booked yet:
     * {@code ReactorCut#unit}), the cycles' last readings {@code shown} (null for a reactor with none), and {@code saved},
     * called with the reactor after each write (the authority marks its save dirty).
     */
    ReactorCatalyst(java.util.function.Supplier<WorldTopologyLedger> topology, java.util.function.LongFunction<ReactorUnit> units,
                    java.util.function.LongFunction<ReactorOperation.Shown> shown, LongConsumer saved) {
        this.topology = topology;
        this.units = units;
        this.shown = shown;
        this.saved = saved;
    }

    /**
     * What a load or an unload calls with the reactor's identity, after its facts are written (the save marked dirty by the
     * authority). The reactor's cycle hooks its band here ({@code catalyst loaded}, work plan W3.2).
     */
    void changed(LongConsumer value) {
        changed = java.util.Objects.requireNonNull(value);
    }

    private @Nullable ReactorUnit unit(long reactor) {
        return spec(reactor) == null ? null : units.apply(reactor);
    }

    private FluidDeviceSpec.@Nullable Reactor spec(long reactor) {
        var r = topology.get().active().get(reactor);
        return r == null || !ReactorCut.cut(r) ? null : r.spec().reactor();
    }

    /** Reactor {@code reactor}'s zone count, 0 for none. */
    int zones(long reactor) {
        var u = unit(reactor);
        return u == null ? 0 : u.zones().size();
    }

    /** The items zone {@code zone} of reactor {@code reactor} holds, 0 for none. */
    int items(long reactor, int zone) {
        var u = unit(reactor);
        return u == null || zone < 0 || zone >= u.zones().size() ? 0 : items(u.zones().get(zone));
    }

    /** Zone {@code zone}'s items, whole (its mass over {@link CatalystItem#KILOGRAMS}). */
    static int items(ReactorUnit.Zone z) {
        return (int) Math.round(z.catalystKilograms() / CatalystItem.KILOGRAMS);
    }

    /**
     * The items zone {@code zone} of {@code reactor} holds at most of {@code design}: its volume (the reactor's diameter and the
     * zone's height) at the design's bulk density, over {@link CatalystItem#KILOGRAMS}, rounded down; 0 where the design
     * makes no pellet.
     */
    int capacity(long reactor, int zone, CatalystDesign design) {
        return capacity(spec(reactor), zone, design);
    }

    /** {@link #capacity(long, int, CatalystDesign)} on the reactor's facts {@code x} (null: none). */
    static int capacity(@Nullable FluidDeviceSpec.Reactor x, int zone, CatalystDesign design) {
        if (x == null || zone < 0 || zone >= x.zones()) return 0;
        double volume = Math.PI / 4 * x.diameter() * x.diameter() * x.zoneHeights()[zone];
        try {
            double bulk = Pellet.of(design, MaterialRuntime.active().catalysts()).bulkDensity();
            return (int) Math.floor(volume * bulk / CatalystItem.KILOGRAMS + 1e-9);
        } catch (IllegalArgumentException refused) {
            return 0;
        }
    }

    /**
     * Why reactor {@code reactor} refuses a move now, or null: its last cycle took feed or hydrogen ({@link Refusal#RUNNING}), a
     * thermowell read at or above {@link #COLD_KELVIN} ({@link Refusal#HOT}), its outlet set is at or above {@link #LOW_PASCAL}
     * ({@link Refusal#PRESSURE}). Read from the cycle's cached readings and the registration; a reactor with no cycle yet has
     * taken nothing and heated nothing.
     */
    @Nullable Refusal refusal(long reactor) {
        var shown = this.shown.apply(reactor);
        if (shown != null && (shown.feedKilogramsPerSecond() > 0 || shown.hydrogenKilogramsPerSecond() > 0)) return Refusal.RUNNING;
        if (shown != null && shown.readings() != null) for (double k : shown.readings().wellKelvin()) if (k >= COLD_KELVIN) return Refusal.HOT;
        var x = spec(reactor);
        if (x != null && x.outletSet() >= LOW_PASCAL) return Refusal.PRESSURE;
        return null;
    }

    /** Zone {@code zone} of reactor {@code reactor}: its input and output slots; null where the reactor or the zone is not. */
    @Nullable IItemHandler zone(long reactor, int zone) {
        var u = unit(reactor);
        return u == null || zone < 0 || zone >= u.zones().size() ? null : new Zone(reactor, zone);
    }

    private void put(ReactorUnit u, int zone, ReactorUnit.Zone value) {
        var zones = new ArrayList<>(u.zones());
        zones.set(zone, value);
        topology.get().reactor(u.withZones(zones));
        saved.accept(u.id());
        changed.accept(u.id());
    }

    /**
     * Every zone's catalyst of reactor {@code reactor} as items (stacks of 64 at each zone's state), the zones left empty: a
     * removed reactor's drop (W3.3), whatever its conditions. Empty for none.
     */
    List<ItemStack> takeAll(long reactor) {
        var u = unit(reactor);
        if (u == null) return List.of();
        var out = new ArrayList<ItemStack>();
        boolean any = false;
        for (var z : u.zones()) {
            int n = items(z);
            for (int left = n; left > 0; left -= 64) out.add(CatalystItem.stack(z.design(), z.state(), Math.min(64, left)));
            any |= z.holds();
        }
        if (any) {
            topology.get().reactor(u.withZones(java.util.Collections.nCopies(u.zones().size(), ReactorUnit.Zone.EMPTY)));
            saved.accept(reactor);
            changed.accept(reactor);
        }
        return out;
    }

    /** Zone {@code zone}'s capacity in items at the design it holds; 0 for an empty zone or none. */
    int capacity(long reactor, int zone) {
        var u = unit(reactor);
        if (u == null || zone < 0 || zone >= u.zones().size() || !u.zones().get(zone).holds()) return 0;
        return capacity(reactor, zone, u.zones().get(zone).design());
    }

    /** Whether zone {@code zone} of {@code reactor} takes {@code design}: it is empty or holds that design. */
    boolean accepts(long reactor, int zone, CatalystDesign design) {
        var u = unit(reactor);
        if (u == null || zone < 0 || zone >= u.zones().size() || design == null) return false;
        var z = u.zones().get(zone);
        return !z.holds() || z.design().equals(design);
    }

    /**
     * Loads up to {@code count} items of {@code design} at {@code state} into zone {@code zone} of {@code reactor}: as many as it
     * has room for ({@link #capacity}), while it {@link #accepts} the design and nothing refuses a move ({@link #refusal}).
     * The zone's state becomes the mass-weighted mean of its own and the items' ({@link CatalystState#mean}); an empty zone
     * takes the items' state as it is. The facts are written unless {@code simulate}. Returns the items taken.
     */
    int load(long reactor, int zone, CatalystDesign design, CatalystState state, int count, boolean simulate) {
        if (count <= 0 || state == null || !accepts(reactor, zone, design) || refusal(reactor) != null) return 0;
        var u = unit(reactor);
        var z = u.zones().get(zone);
        int n = Math.min(count, capacity(reactor, zone, design) - items(z));
        if (n <= 0) return 0;
        if (!simulate) {
            double kg = n * CatalystItem.KILOGRAMS;
            var mixed = z.holds() ? CatalystState.mean(List.of(z.state(), state), new double[]{z.catalystKilograms(), kg}) : state;
            put(u, zone, new ReactorUnit.Zone(z.catalystKilograms() + kg, z.holds() ? z.design() : CatalystDesigns.intern(design), mixed));
        }
        return n;
    }

    /**
     * Unloads up to {@code count} items from zone {@code zone} of {@code reactor}, at most a stack, while nothing refuses a move:
     * the zone keeps its state, and an emptied zone is {@link ReactorUnit.Zone#EMPTY}. The facts are written unless
     * {@code simulate}. Returns the items given (at the zone's design and state, read before the call).
     */
    int unload(long reactor, int zone, int count, boolean simulate) {
        var u = unit(reactor);
        if (count <= 0 || u == null || zone < 0 || zone >= u.zones().size() || refusal(reactor) != null) return 0;
        var z = u.zones().get(zone);
        if (!z.holds()) return 0;
        int n = Math.min(Math.min(count, 64), items(z));
        if (!simulate) {
            double left = (items(z) - n) * CatalystItem.KILOGRAMS;
            put(u, zone, left > 0 ? new ReactorUnit.Zone(left, z.design(), z.state()) : ReactorUnit.Zone.EMPTY);
        }
        return n;
    }

    /** One zone's two slots over the facts: each call reads the facts afresh. */
    private final class Zone implements IItemHandler {
        private final long reactor;
        private final int zone;

        Zone(long reactor, int zone) {
            this.reactor = reactor;
            this.zone = zone;
        }

        private ReactorUnit.@Nullable Zone held() {
            var u = unit(reactor);
            return u == null || zone >= u.zones().size() ? null : u.zones().get(zone);
        }

        @Override public int getSlots() {
            return SLOTS;
        }

        @Override public ItemStack getStackInSlot(int slot) {
            var z = held();
            if (slot != OUTPUT || z == null || !z.holds()) return ItemStack.EMPTY;
            return CatalystItem.stack(z.design(), z.state(), Math.min(64, items(z)));
        }

        @Override public int getSlotLimit(int slot) {
            return 64;
        }

        @Override public boolean isItemValid(int slot, ItemStack stack) {
            return slot == INPUT && CatalystItem.whole(stack) && accepts(reactor, zone, stack.get(ModItems.CATALYST_DESIGN.get()));
        }

        /** Takes as many whole items as the zone has room for, while the reactor may be loaded ({@link #load}); the rest is returned. */
        @Override public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
            if (stack.isEmpty() || !isItemValid(slot, stack)) return stack;
            int n = load(reactor, zone, stack.get(ModItems.CATALYST_DESIGN.get()), stack.get(ModItems.CATALYST_STATE.get()), stack.getCount(), simulate);
            return n == 0 ? stack : stack.getCount() == n ? ItemStack.EMPTY : stack.copyWithCount(stack.getCount() - n);
        }

        /** Gives up to {@code amount} items (at most a stack) at the zone's state, while the reactor may be unloaded ({@link #unload}). */
        @Override public ItemStack extractItem(int slot, int amount, boolean simulate) {
            var z = held();
            if (slot != OUTPUT || z == null || !z.holds()) return ItemStack.EMPTY;
            int n = unload(reactor, zone, amount, simulate);
            return n == 0 ? ItemStack.EMPTY : CatalystItem.stack(z.design(), z.state(), n);
        }
    }
}
