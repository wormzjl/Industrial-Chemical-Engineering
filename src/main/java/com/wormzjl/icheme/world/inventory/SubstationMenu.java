package com.wormzjl.icheme.world.inventory;

import com.wormzjl.icheme.network.SubstationNetwork;
import com.wormzjl.icheme.registry.ModMenus;
import com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority;
import com.wormzjl.icheme.runtime.fluid.SubstationView;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * An electrical substation's own page (batch 2026-12-01-control-system, brief 18, step 6): buffer unit {@code unit}, its
 * structure at {@code origin}. On the server the menu is a session of the substation pages' presentation: opening it replays
 * the unit's last published view, the 100-tick buckets bring the next, closing it ends the session. On the client it holds
 * the last view delivered. The page sends nothing that changes the plant.
 */
public final class SubstationMenu extends AbstractContainerMenu {
    private final BlockPos origin;
    private final double reach;
    private final long unit;
    private final @Nullable ServerPlayer serverPlayer;
    private @Nullable SubstationView view;

    public SubstationMenu(int id, Inventory inventory, RegistryFriendlyByteBuf buffer) {
        this(id, inventory, buffer.readBlockPos(), buffer.readDouble(), buffer.readLong());
    }

    public SubstationMenu(int id, Inventory inventory, BlockPos origin, double reach, long unit) {
        super(ModMenus.SUBSTATION.get(), id);
        this.origin = origin.immutable();
        this.reach = reach;
        this.unit = unit;
        serverPlayer = inventory.player instanceof ServerPlayer p ? p : null;
    }

    /** What the opening packet carries, read back by the client's constructor. */
    public static void write(RegistryFriendlyByteBuf buffer, BlockPos origin, double reach, long unit) {
        buffer.writeBlockPos(origin);
        buffer.writeDouble(reach);
        buffer.writeLong(unit);
    }

    public BlockPos origin() {
        return origin;
    }

    public long unit() {
        return unit;
    }

    public @Nullable ServerPlayer serverPlayer() {
        return serverPlayer;
    }

    /** Client: the last view delivered, or null before the first publication. */
    public @Nullable SubstationView view() {
        return view;
    }

    public void accept(SubstationView view) {
        this.view = view;
    }

    @Override
    public boolean stillValid(Player player) {
        var level = player.level();
        if (!level.hasChunkAt(origin) || player.distanceToSqr(origin.getCenter()) > reach * reach) return false;
        if (!(player instanceof ServerPlayer server)) return true;
        // The substation still stands: a broken structure ends its page.
        return FluidWorldAuthority.find(server.server).map(world -> world.powerTopology().buffer(unit) != null).orElse(false);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        return ItemStack.EMPTY;
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        if (serverPlayer != null) SubstationNetwork.closed(this);
    }
}
