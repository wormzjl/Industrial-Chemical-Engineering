package com.wormzjl.icheme.client.gui.screens.inventory;

import com.wormzjl.icheme.client.gui.common.AdsorberChargeLayout;
import com.wormzjl.icheme.client.gui.common.ScreenTours;
import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.network.FluidNetwork;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import com.wormzjl.icheme.world.inventory.AdsorberChargeMenu;
import com.wormzjl.icheme.world.item.AdsorbentItem;
import java.util.List;
import java.util.Objects;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * An adsorber set's adsorbent (batch 2026-12-25-pressure-swing-adsorption, W1): {@link BedSlotsScreen} with the set's slots, the
 * processes its adsorbent serves under them, and the adsorbent, the items held and the items that fill the set
 * ({@link AdsorberChargeLayout}).
 */
public final class AdsorberChargeScreen extends BedSlotsScreen<AdsorberChargeMenu> {
    /**
     * Client: the adsorber set of the open device page in container {@code container} opens its adsorbent menu in place of the
     * page. The server checks the page, the set and the player's place.
     */
    public static void request(int container) {
        PacketDistributor.sendToServer(new FluidNetwork.AdsorberChargeOpen(container));
    }

    public AdsorberChargeScreen(AdsorberChargeMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, AdsorberChargeLayout.KEY, ScreenTours.ADSORBER_CHARGE, AdsorberChargeLayout.tourFrame());
    }

    /** What the door shows now: the menu's data, and the adsorbents in its two slots. */
    private AdsorberChargeLayout.Input input() {
        var catalog = MaterialRuntime.active().adsorbents();
        String held = menu.items() > 0 ? AdsorbentItem.id(menu.getSlot(AdsorberChargeMenu.OUTPUT).getItem()) : "";
        String waiting = AdsorbentItem.id(menu.getSlot(AdsorberChargeMenu.INPUT).getItem());
        return new AdsorberChargeLayout.Input(held.isEmpty() ? null : AdsorbentItem.name(held).getString(),
                AdsorbentItem.processes(held, catalog).stream().map(Component::getString).toList(), menu.items(), menu.capacity(),
                AdsorberChargeLayout.message(menu.running(), waiting, catalog.adsorbents().containsKey(waiting), held, menu.items(), menu.capacity()));
    }

    @Override List<Column.Row> rows() {
        return AdsorberChargeLayout.rows(input(), BedSlotsScreen::tr);
    }

    @Override Column fixed(int x, int y, Measure m) {
        return AdsorberChargeLayout.placeProcesses(input(), BedSlotsScreen::tr, x, y, m);
    }

    @Override String message() {
        return AdsorberChargeLayout.message(input(), BedSlotsScreen::tr);
    }

    @Override String messageHint() {
        return AdsorberChargeLayout.messageHint(input(), BedSlotsScreen::tr);
    }

    @Override int messageTone() {
        return AdsorberChargeLayout.messageTone(input());
    }

    /** The adsorbent's name sets the column's height. */
    @Override long signature() {
        return Integer.toUnsignedLong(Objects.hashCode(input().adsorbent()));
    }
}
