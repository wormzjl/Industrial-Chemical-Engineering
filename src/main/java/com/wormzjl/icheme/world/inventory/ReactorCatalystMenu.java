package com.wormzjl.icheme.world.inventory;

import com.wormzjl.icheme.registry.ModMenus;
import com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority;
import com.wormzjl.icheme.world.item.CatalystItem;
import java.util.function.IntFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.neoforged.neoforge.items.IItemHandler;
import org.jetbrains.annotations.Nullable;

/**
 * A trickle-bed reactor's catalyst (batch 2026-12-11-catalyst-trickle-bed, W3.2; work plan 9.2): the selected zone's input and
 * output slot, {@link BedSlotsMenu} over {@code FluidWorldAuthority#reactorCatalyst}. A menu button selects the zone; what waits
 * in the input goes into the zone selected. The data slots carry the selected zone, the zone count, the zone's items and
 * capacity, and whether the reactor runs (no move then), for the page that opens it (W4.6).
 */
public final class ReactorCatalystMenu extends BedSlotsMenu {
    /**
     * The data slots: the selected zone, the zone count, the selected zone's items, whether the reactor runs (1, else 0), and
     * the selected zone's capacity in items at the design it holds (0 for an empty zone).
     */
    public static final int DATA_ZONE = 0, DATA_ZONES = 1, DATA_ITEMS = 2, DATA_RUNNING = 3, DATA_CAPACITY = 4, DATA = 5;

    private final ContainerData data;

    /** The client's menu: stand-ins the game's container sync fills. */
    public ReactorCatalystMenu(int id, Inventory inventory, RegistryFriendlyByteBuf buffer) {
        this(id, inventory, buffer.readBlockPos(), buffer.readDouble(), buffer.readLong(), null, new SimpleContainerData(DATA));
    }

    /** The server's menu of reactor {@code unit}, its structure at {@code origin}, valid within {@code reach}, over the zones {@code zones} gives. */
    public ReactorCatalystMenu(int id, Inventory inventory, BlockPos origin, double reach, long unit, @Nullable IntFunction<IItemHandler> zones, ContainerData data) {
        super(ModMenus.REACTOR_CATALYST.get(), id, inventory, origin, reach, unit, zones == null ? null : () -> zones.apply(data.get(DATA_ZONE)), data, CatalystItem::whole);
        this.data = data;
    }

    /**
     * The server's menu of reactor {@code unit} in {@code world}, its data read from the engine at each broadcast (the zone's
     * items, whether the reactor runs), its slots the selected zone's.
     */
    public static ReactorCatalystMenu of(int id, Inventory inventory, BlockPos origin, double reach, long unit, FluidWorldAuthority world) {
        int[] zone = {0};
        var data = new ContainerData() {
            @Override public int get(int index) {
                return switch (index) {
                    case DATA_ZONE -> zone[0];
                    case DATA_ZONES -> world.reactorZones(unit);
                    case DATA_ITEMS -> world.reactorCatalystItems(unit, zone[0]);
                    case DATA_CAPACITY -> world.reactorCatalystCapacity(unit, zone[0]);
                    case DATA_RUNNING -> world.reactorRunning(unit) ? 1 : 0;
                    default -> 0;
                };
            }

            @Override public void set(int index, int value) {
                if (index == DATA_ZONE && value >= 0 && value < world.reactorZones(unit)) zone[0] = value;
            }

            @Override public int getCount() {
                return DATA;
            }
        };
        return new ReactorCatalystMenu(id, inventory, origin, reach, unit, z -> world.reactorCatalyst(unit, z), data);
    }

    /** A button selects zone {@code id} (from 0). */
    @Override public boolean clickMenuButton(Player player, int id) {
        if (id < 0 || id >= data.get(DATA_ZONES)) return false;
        data.set(DATA_ZONE, id);
        return true;
    }

    /** The selected zone, the zone count, its items, and whether the reactor runs (no move then): the page's reads. */
    public int zone() {
        return data.get(DATA_ZONE);
    }

    public int zones() {
        return data.get(DATA_ZONES);
    }

    public int items() {
        return data.get(DATA_ITEMS);
    }

    /** The selected zone's capacity in items at the design it holds; 0 for an empty zone (its capacity follows the first design loaded). */
    public int capacity() {
        return data.get(DATA_CAPACITY);
    }

    public boolean running() {
        return data.get(DATA_RUNNING) != 0;
    }

    @Override boolean stands(FluidWorldAuthority world) {
        return world.reactorZones(unit()) > 0;
    }
}
