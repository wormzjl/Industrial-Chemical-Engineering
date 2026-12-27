package com.wormzjl.icheme.world.inventory;

import com.wormzjl.icheme.registry.ModMenus;
import com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority;
import com.wormzjl.icheme.world.item.AdsorbentItem;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.neoforged.neoforge.items.IItemHandler;
import org.jetbrains.annotations.Nullable;

/**
 * An adsorber set's adsorbent (batch 2026-12-25-pressure-swing-adsorption, W1): the whole set's input and output slot,
 * {@link BedSlotsMenu} over {@code FluidWorldAuthority#adsorberCharge}. The input takes any adsorbent item that is not blank; the
 * set takes from it what it may. The data slots carry the items held, the items that fill the set and whether it runs (no move
 * then).
 */
public final class AdsorberChargeMenu extends BedSlotsMenu {
    /** The data slots: the items held, the items that fill the set of the adsorbent it holds (0 for an uncharged set), and whether the set runs (1, else 0). */
    public static final int DATA_ITEMS = 0, DATA_CAPACITY = 1, DATA_RUNNING = 2, DATA = 3;

    private final ContainerData data;

    /** The client's menu: stand-ins the game's container sync fills. */
    public AdsorberChargeMenu(int id, Inventory inventory, RegistryFriendlyByteBuf buffer) {
        this(id, inventory, buffer.readBlockPos(), buffer.readDouble(), buffer.readLong(), null, new SimpleContainerData(DATA));
    }

    private AdsorberChargeMenu(int id, Inventory inventory, BlockPos origin, double reach, long unit, @Nullable Supplier<IItemHandler> set, ContainerData data) {
        super(ModMenus.ADSORBER_CHARGE.get(), id, inventory, origin, reach, unit, set, data, stack -> !AdsorbentItem.id(stack).isEmpty());
        this.data = data;
    }

    /** The server's menu of adsorber set {@code unit} in {@code world}, its data read from the engine at each broadcast. */
    public static AdsorberChargeMenu of(int id, Inventory inventory, BlockPos origin, double reach, long unit, FluidWorldAuthority world) {
        var data = new ContainerData() {
            @Override public int get(int index) {
                return switch (index) {
                    case DATA_ITEMS -> world.adsorberChargeItems(unit);
                    case DATA_CAPACITY -> world.adsorberChargeCapacity(unit);
                    case DATA_RUNNING -> world.adsorberRunning(unit) ? 1 : 0;
                    default -> 0;
                };
            }

            @Override public void set(int index, int value) {
            }

            @Override public int getCount() {
                return DATA;
            }
        };
        return new AdsorberChargeMenu(id, inventory, origin, reach, unit, () -> world.adsorberCharge(unit), data);
    }

    public int items() {
        return data.get(DATA_ITEMS);
    }

    /** The items that fill the set of the adsorbent it holds; 0 for an uncharged set. */
    public int capacity() {
        return data.get(DATA_CAPACITY);
    }

    public boolean running() {
        return data.get(DATA_RUNNING) != 0;
    }

    @Override boolean stands(FluidWorldAuthority world) {
        return world.adsorberCharge(unit()) != null;
    }
}
