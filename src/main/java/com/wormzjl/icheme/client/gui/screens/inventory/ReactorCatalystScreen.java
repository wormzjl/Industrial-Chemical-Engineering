package com.wormzjl.icheme.client.gui.screens.inventory;

import com.wormzjl.icheme.client.gui.common.ReactorCatalystLayout;
import com.wormzjl.icheme.client.gui.common.ScreenTours;
import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.network.FluidNetwork;
import com.wormzjl.icheme.registry.ModItems;
import com.wormzjl.icheme.world.inventory.ReactorCatalystMenu;
import java.util.List;
import java.util.Objects;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * A trickle-bed reactor's catalyst (batch 2026-12-11-catalyst-trickle-bed, W3.2's screen): {@link BedSlotsScreen} with the
 * selected zone's slots, the zone selector under them, and the zone's design, items held and capacity
 * ({@link ReactorCatalystLayout}). A zone key selects the zone (a menu button).
 */
public final class ReactorCatalystScreen extends BedSlotsScreen<ReactorCatalystMenu> {
    /**
     * Client: the reactor of the open device page in container {@code container} opens its catalyst menu in place of the
     * page (the reactor page's Catalyst key, W4.6). The server checks the page, the reactor and the player's place.
     */
    public static void request(int container) {
        PacketDistributor.sendToServer(new FluidNetwork.ReactorCatalystOpen(container));
    }

    public ReactorCatalystScreen(ReactorCatalystMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, ReactorCatalystLayout.KEY, ScreenTours.REACTOR_CATALYST, ReactorCatalystLayout.tourFrame());
    }

    /** What the door shows now: the menu's data and the output slot's design. */
    private ReactorCatalystLayout.Input input() {
        var shown = menu.getSlot(ReactorCatalystMenu.OUTPUT).getItem();
        var design = shown.isEmpty() ? null : shown.get(ModItems.CATALYST_DESIGN.get());
        if (menu.items() <= 0) design = null;
        var waiting = menu.getSlot(ReactorCatalystMenu.INPUT).getItem().get(ModItems.CATALYST_DESIGN.get());
        return new ReactorCatalystLayout.Input(menu.zone(), menu.zones(), design == null ? null : design.name(), menu.items(), menu.capacity(),
                ReactorCatalystLayout.message(menu.running(), waiting, design, menu.items(), menu.capacity()));
    }

    @Override List<Column.Row> rows() {
        return ReactorCatalystLayout.rows(input(), BedSlotsScreen::tr);
    }

    @Override Column fixed(int x, int y, Measure m) {
        return ReactorCatalystLayout.placeZones(input(), BedSlotsScreen::tr, x, y, m);
    }

    @Override String message() {
        return ReactorCatalystLayout.message(input(), BedSlotsScreen::tr);
    }

    @Override String messageHint() {
        return ReactorCatalystLayout.messageHint(input(), BedSlotsScreen::tr);
    }

    @Override int messageTone() {
        return ReactorCatalystLayout.messageTone(input());
    }

    @Override long signature() {
        var in = input();
        // The Catalyst column's height follows the design's name: a new name lays the door out again.
        return ((long) in.zones() << 16 | in.zone()) ^ (long) Objects.hashCode(in.design()) << 24;
    }

    /** A zone key: the menu's button for that zone. */
    @Override void act(String key) {
        int zone = ReactorCatalystLayout.zone(key);
        if (zone < 0 || zone == menu.zone() || minecraft == null || minecraft.gameMode == null) return;
        minecraft.gameMode.handleInventoryButtonClick(menu.containerId, zone);
    }
}
