package com.wormzjl.icheme.runtime.control;

import com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority;
import com.wormzjl.icheme.world.level.block.EquipmentShellBlock;
import com.wormzjl.icheme.world.level.block.EquipmentStructure;
import com.wormzjl.icheme.world.level.block.entity.EquipmentShellBlockEntity;
import com.wormzjl.icheme.world.level.block.entity.FluidDeviceBlockEntity;
import java.util.function.LongPredicate;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;

/**
 * An equipment's own page from the console (batch 2026-12-01-control-system, brief 14, 6.2): what a console's Open page opens,
 * checked against the plant sheet the console last published, and Back to the console. Only what the sheet draws opens; what
 * opens is what the equipment's own block opens (its cell's page, a shaft part's machine page, a structure's datasheet), never a
 * column's assembly screen.
 */
public final class ConsoleOpens {
    private ConsoleOpens() {}

    /** The refusals, each a line on the console's status line (language keys under {@code gui.icheme.}). */
    public static final String UNLOADED = "control.console.unloaded", GONE = "control.console.gone", NO_PAGE = "control.console.no_page";

    /** What Open page opens: the device whose page it is, or a refusal. */
    public record Target(long device, @Nullable String refusal) {
        static Target refused(String why) {
            return new Target(0, why);
        }
    }

    /**
     * The device whose page tile {@code key} (with {@code part}, a column tile's slot as 7a names it, or empty) of {@code sheet}
     * opens: a part's member (its unit {@code unit}, as the panel's Previous and Next show it), else the tile's first host. A tile or part the sheet does not draw is gone; a
     * column or converter tile ({@code ownPage}: one of its hosts has the console's own page) and a placeholder with no host have
     * no page here.
     */
    public static Target target(@Nullable PlantSheet sheet, String key, String part, int unit, LongPredicate ownPage) {
        if (sheet == null || key == null || key.isEmpty() || key.startsWith(PlantSheet.TEE)) return Target.refused(GONE);
        PlantSheet.Tile tile = null;
        for (var t : sheet.tiles()) if (t.key().equals(key)) tile = t;
        if (tile == null) return Target.refused(GONE);
        if (part != null && !part.isEmpty()) {
            for (var p : tile.parts())
                if ((p.part() + ":" + p.index()).equals(part)) {
                    if (p.devices().isEmpty()) return Target.refused(NO_PAGE);
                    // A unit the sheet no longer has (the column changed since the console drew it) is gone.
                    return unit < 0 || unit >= p.devices().size() ? Target.refused(GONE) : new Target(p.devices().get(unit), null);
                }
            return Target.refused(GONE);
        }
        if (tile.hosts().isEmpty()) return Target.refused(NO_PAGE);
        for (long h : tile.hosts()) if (ownPage.test(h)) return Target.refused(NO_PAGE);
        return new Target(tile.hosts().getFirst(), null);
    }

    /** The refusals of Add controller. */
    public static final String NOT_EDITOR = "control.console.not_editor", NO_CONTROLLER = "control.console.no_controller";

    /**
     * The refusal of Add controller on host {@code host} (brief 14, 6.4), checked as Open page is: one of a drawn tile's hosts or a
     * drawn part's devices, an editor's press ({@code editor}), a host that may hold a controller ({@code hostable}); else null.
     */
    public static @Nullable String controller(@Nullable PlantSheet sheet, long host, boolean editor, boolean hostable) {
        if (!drawn(sheet, host)) return GONE;
        if (!editor) return NOT_EDITOR;
        return hostable ? null : NO_CONTROLLER;
    }

    /** Whether {@code host} is one of {@code sheet}'s tiles' hosts or parts' devices. */
    static boolean drawn(@Nullable PlantSheet sheet, long host) {
        if (sheet == null || host <= 0) return false;
        for (var t : sheet.tiles()) {
            if (t.hosts().contains(host)) return true;
            for (var p : t.parts()) if (p.devices().contains(host)) return true;
        }
        return false;
    }

    /** The refusal of a page at a place: another dimension or an unloaded cell; else null. */
    public static @Nullable String place(boolean sameDimension, boolean loaded) {
        return sameDimension && loaded ? null : UNLOADED;
    }

    /** Whether Back opens the console: its cell loaded and within the console's own reach. */
    public static boolean back(boolean loaded, boolean inReach) {
        return loaded && inReach;
    }

    /**
     * Opens device {@code device}'s own page for {@code player}, as its block opens it; the refusal where it opens nothing. Checked
     * first, then opened: {@code openMenu} closes the console's menu, so a refusal leaves the console open with its answer.
     */
    static @Nullable String open(FluidWorldAuthority world, ServerPlayer player, long device) {
        var level = player.serverLevel();
        String dimension = level.dimension().location().toString();
        var record = world.registrations().get(device);
        if (record != null) {
            var p = record.device().position();
            var pos = new BlockPos(p.x(), p.y(), p.z());
            String refusal = place(p.dimension().equals(dimension), level.isLoaded(pos));
            if (refusal != null) return refusal;
            var entity = level.getBlockEntity(pos);
            if (entity instanceof EquipmentShellBlockEntity) {
                var vessel = EquipmentStructure.find(level, pos);
                if (vessel == null) return GONE;
                EquipmentShellBlock.openOwn(player, vessel, pos, false);
                return null;
            }
            if (entity instanceof FluidDeviceBlockEntity block && block.fluidIdentity() == device) {
                block.open(player, false);
                return null;
            }
            return GONE;
        }
        // A shaft unit with no fluid device (a creative motor, a motor's structure): its machine page.
        var unit = world.shafts().unit(device);
        if (unit == null) return GONE;
        var p = unit.position();
        var pos = new BlockPos(p.x(), p.y(), p.z());
        String refusal = place(p.dimension().equals(dimension), level.isLoaded(pos));
        if (refusal != null) return refusal;
        com.wormzjl.icheme.network.MachineNetwork.openUnit(player, unit);
        return null;
    }
}
