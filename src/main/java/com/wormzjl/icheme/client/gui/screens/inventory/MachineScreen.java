package com.wormzjl.icheme.client.gui.screens.inventory;

import com.wormzjl.icheme.client.ClientConfig;
import com.wormzjl.icheme.client.gui.common.DeviceColumn;
import com.wormzjl.icheme.client.gui.common.FluidGuiLayout;
import com.wormzjl.icheme.client.gui.common.MachineColumn;
import com.wormzjl.icheme.client.gui.common.MachineOverview;
import com.wormzjl.icheme.client.gui.common.ProcessUi;
import com.wormzjl.icheme.client.gui.common.ScreenTours;
import com.wormzjl.icheme.client.gui.common.TitleStrip;
import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.DoorInput;
import com.wormzjl.icheme.client.gui.common.kit.Format;
import com.wormzjl.icheme.client.gui.common.kit.GuiCanvas;
import com.wormzjl.icheme.client.gui.common.kit.KitDoor;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.common.kit.RotarySwitchWidget;
import com.wormzjl.icheme.client.gui.common.kit.ScrollView;
import com.wormzjl.icheme.client.gui.common.kit.Skin;
import com.wormzjl.icheme.client.gui.common.kit.SkinButton;
import com.wormzjl.icheme.client.gui.common.kit.SkinField;
import com.wormzjl.icheme.network.MachineNetwork;
import com.wormzjl.icheme.runtime.fluid.MachineView;
import com.wormzjl.icheme.runtime.fluid.ShaftUnit;
import com.wormzjl.icheme.world.inventory.MachineMenu;
import com.wormzjl.icheme.world.level.block.EquipmentStructure;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

/**
 * A machine's own page (batch 2026-11-03-rotating-machinery, W7, owner decision D31: option A): the device page's frame
 * ({@link FluidGuiLayout}: the title strip with the device's name, one tab, the message display, the door column, the HMI
 * glass, the footer), the door column from {@link MachineColumn}, and the shaft schematic and details from
 * {@link MachineOverview}. It shows the view its session last received. Apply and Reset send an edit; the page says it waits until the
 * bucket that answers it, and a refusal's reason goes on the message display (reading A87).
 */
public final class MachineScreen extends AbstractContainerScreen<MachineMenu> implements com.wormzjl.icheme.client.gui.control.ConsoleReturn.Keeps {
    /** A machine's page keeps the console it was opened from (brief 14, 6.3). */
    @Override
    public boolean keepsConsoleReturn() {
        return true;
    }

    private final KitDoor door = new KitDoor();
    private final ScrollView overviewScroll = new ScrollView();
    private MachineOverview.Layout layout;
    /** The drafts: the switch's position, what a driver regulates, the entries as typed; taken from the view until edited. */
    private boolean running = true;
    private MachineColumn.Mode mode = MachineColumn.Mode.SPEED;
    private String speed = "", limit = "", ratio = "", nameDraft, message = "";
    private int sequence;
    private int latestApply;
    private long draftRevision, savedRevision;
    private @Nullable MachineView followedView;
    private record Pending(MachineNetwork.Action action, long draftRevision) {}
    private final Map<Integer, Pending> pending = new LinkedHashMap<>();
    private @Nullable String hovered;
    private String signature = "";
    /** The page's help tour (batch 2026-11-12-tutorial-system, P6), opened by the ? key left of the theme key. */
    private final com.wormzjl.icheme.client.gui.tutorial.TourHost tour = new com.wormzjl.icheme.client.gui.tutorial.TourHost(() -> ScreenTours.MACHINE, this::anchor);

    /** A tour's anchor on the screen: the title, the tab, the display, the glass, the footer's keys, else a door row's widget or group (ScreenTours.machine). */
    private @Nullable Rect anchor(String key, boolean reveal) {
        if (key.equals("title")) return strip().plate().moved(leftPos, topPos);
        var frame = ScreenTours.machine(imageWidth, imageHeight, menu.datasheet(), canEdit() && kind().settable());
        return com.wormzjl.icheme.client.gui.tutorial.TourHost.resolve(frame.get(key), door, key, reveal, MachineScreen::tr, leftPos, topPos);
    }

    public MachineScreen(MachineMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        inventoryLabelY = 1000;
    }

    private static Skin skin() {
        return ClientConfig.skin();
    }

    private static String tr(String key, Object... args) {
        return Component.translatable("gui.icheme." + key, args).getString();
    }

    private static String mt(String key, Object... args) {
        return tr(MachineColumn.KEY + key, args);
    }

    private boolean canEdit() {
        return menu.view() != null && minecraft != null && minecraft.player != null && minecraft.player.mayBuild();
    }

    /** Whether an edit awaits its answer. */
    private boolean waiting() {
        return !pending.isEmpty();
    }

    private boolean settingsPending() {
        return pending.values().stream().anyMatch(request -> request.action() == MachineNetwork.Action.APPLY);
    }

    private MachineColumn.Kind kind() {
        return Objects.requireNonNull(MachineColumn.Kind.of(menu.kind()));
    }

    /**
     * The installed sensors' identities, gathered at init and each tick before the signature is checked, not on every frame
     * (finding C5, batch 2026-11-13-codebase-review): a change shows at the next tick, as it rebuilt the widgets there before.
     */
    private List<String> instrumentIds = List.of();

    private void gatherIds() {
        instrumentIds = com.wormzjl.icheme.client.InstrumentRenderer.identities(minecraft.level, menu.origin());
    }

    /** The page's rows: the view with the drafts, or, before the first view, the kind's rows with nothing read yet. */
    private List<Column.Row> rows() {
        var v = menu.view();
        if (v == null) return MachineColumn.rows(new MachineColumn.Input(kind(), false, running, true, mode, false, null, List.of(), List.of()), MachineScreen::tr);
        var rows = new ArrayList<>(MachineColumn.rows(MachineColumn.input(v, canEdit(), running, mode, MachineScreen::tr), MachineScreen::tr));
        rows.addAll(DeviceColumn.instrumentIds(instrumentIds, (key, args) -> tr("fluid." + key, args)));
        return List.copyOf(rows);
    }

    /** The structure's name, as its cells hold it (empty for a creative motor or none). */
    private String currentName() {
        return minecraft == null || minecraft.level == null || !menu.datasheet() ? "" : EquipmentStructure.name(minecraft.level, menu.origin());
    }

    private TitleStrip.Strip strip() {
        return TitleStrip.placeKeys(imageWidth, 2, title.getString(), GuiCanvas.measure(font));
    }

    @Override
    protected void init() {
        imageWidth = FluidGuiLayout.imageWidth(width);
        imageHeight = FluidGuiLayout.imageHeight(height);
        super.init();
        titleLabelY = -1000;
        if (nameDraft == null) nameDraft = currentName();
        follow();
        gatherIds();
        var m = GuiCanvas.measure(font);
        var rows = rows();
        layout = MachineOverview.layout(imageWidth, imageHeight);
        door.layout(layout.door(), rows, m);
        overviewScroll.layout(layout.viewport(), layout.barX(), layout.contentHeight());
        door.keep(this::box, (spec, slot) -> addRenderableWidget(SkinButton.of(spec, slot, this::act, MachineScreen::skin)),
                (spec, slot) -> addRenderableWidget(RotarySwitchWidget.of(spec, slot, MachineScreen::skin, this::settingsPending, this::act)));
        signature = signature(rows);
        // The Overview tab, latched; a drive's or a generator's Control and Program (brief 8) open its own controller
        // (control_host), off with their hover while it may hold none (held, or a running column works its train); the theme key.
        boolean hosts = com.wormzjl.icheme.runtime.control.BuiltInHosts.drive(menu.kind());
        var tabs = FluidGuiLayout.tabs(imageWidth, hosts ? 1 + com.wormzjl.icheme.client.gui.common.DeviceTour.DOORS.size() : 1);
        var tab = tabs.getFirst();
        var overview = push(tr("fluid.overview"), new Rect(tab.x(), 29, tab.width(), 18), () -> {}).latched(true);
        overview.active = false;
        if (hosts) for (int i = 0; i < com.wormzjl.icheme.client.gui.common.DeviceTour.DOORS.size(); i++) {
            var slot = tabs.get(i + 1);
            var door = push(tr("fluid." + com.wormzjl.icheme.client.gui.common.DeviceTour.DOORS.get(i)), new Rect(slot.x(), 29, slot.width(), 18),
                    () -> com.wormzjl.icheme.network.ControlNetwork.openHost(menu.containerId, menu.unit(), false));
            door.active = hostable();
            door.setTooltip(Tooltip.create(Component.translatable(hostable() ? "gui.icheme.fluid." + com.wormzjl.icheme.client.gui.common.DeviceTour.DOORS.get(i) + ".hint"
                    : "gui.icheme.machine.control_reserved")));
        }
        String theme = tr(ClientConfig.theme() == ClientConfig.Theme.DARK ? "fluid.theme.dark" : "fluid.theme.light");
        // The title strip's keys from the shared frame layout (finding C9): the theme key at (width - 28, 5), 18 px.
        var titleKeys = FluidGuiLayout.titleKeys(imageWidth, true);
        push(theme, titleKeys.get(0), () -> {
            ClientConfig.toggleTheme();
            rebuildWidgets();
        }).icon(Skin.Icon.THEME).setTooltip(Tooltip.create(Component.literal(theme + "\n").append(Component.translatable("gui.icheme.fluid.theme.hint"))));
        // The help key left of the theme key (P6): a sign, not a word (panel rule 7).
        var help = tour.key(titleKeys.get(1).moved(leftPos, topPos), MachineScreen::skin);
        if (help != null) addRenderableWidget(help);
        var place = strip().name();
        if (place != null && menu.datasheet() && canEdit()) nameBox(place);
        // Close, the Datasheet push button (A89) and Apply, the confirm key, under the footer's divider; a coupling has no Apply (W6b).
        int x = 10, by = imageHeight - 27;
        push(tr("fluid.close"), new Rect(x, by, 50, 18), this::onClose);
        x += 56;
        if (menu.datasheet()) {
            push(tr("fluid.datasheet"), new Rect(x, by, 60, 18), () -> MachineNetwork.datasheet(menu.containerId))
                    .setTooltip(Tooltip.create(Component.translatable("gui.icheme.fluid.datasheet.hint")));
            x += 66;
        }
        if (canEdit() && kind().settable()) {
            push(tr("fluid.apply"), new Rect(x, by, 60, 18), this::apply).primary(true);
            x += 66;
        }
        // Back to console (brief 14, 6.3): right of the push buttons where it fits, else on the row above.
        var consoleAt = com.wormzjl.icheme.client.gui.control.ConsoleReturn.console();
        if (consoleAt != null) {
            String text = Component.translatable("gui.icheme.control.console.back").getString();
            var at = com.wormzjl.icheme.client.gui.common.FluidGuiLayout.back(imageWidth, imageHeight, x, imageWidth - 10, font.width(text));
            push(text, at, () -> com.wormzjl.icheme.network.ControlNetwork.consoleBack(consoleAt))
                    .setTooltip(Tooltip.create(Component.translatable("gui.icheme.control.console.back.hint")));
        }
        door.place(leftPos, topPos);
    }

    private SkinButton push(String text, Rect at, Runnable run) {
        return addRenderableWidget(new SkinButton(leftPos + at.x(), topPos + at.y(), at.w(), at.h(), Component.literal(text), b -> run.run(), MachineScreen::skin));
    }

    private void nameBox(Rect slot) {
        var box = new SkinField(font, leftPos + slot.x(), topPos + slot.y(), slot.w(), slot.h(), Component.literal(tr("fluid.name")), MachineScreen::skin);
        box.setMaxLength(com.wormzjl.icheme.science.equipment.DeviceName.MAX);
        box.setValue(nameDraft);
        box.setResponder(v -> nameDraft = v);
        box.setHint(Component.literal(tr("fluid.name")));
        box.setTooltip(Tooltip.create(Component.literal(tr("fluid.name") + "\n" + tr("fluid.name.hint"))));
        addRenderableWidget(box);
    }

    /** An entry of the door column: its draft's text. */
    private AbstractWidget box(Column.Field f, Rect slot) {
        var box = new SkinField(font, slot.x(), slot.y(), slot.w(), slot.h(), Component.literal(f.label()), MachineScreen::skin);
        box.setMaxLength(24);
        box.setValue(switch (f.key()) {
            case "speed" -> speed;
            case "powerLimit" -> limit;
            default -> ratio;
        });
        box.setResponder(text -> {
            draftRevision++;
            switch (f.key()) {
                case "speed" -> speed = text;
                case "powerLimit" -> limit = text;
                default -> ratio = text;
            }
        });
        box.setTooltip(Tooltip.create(Component.literal(f.hint() == null ? f.label() : f.label() + "\n" + f.hint())));
        return addRenderableWidget(box);
    }

    /** Follows published settings while the form is clean. Returns whether the kept text fields need new values. */
    private boolean follow() {
        var v = menu.view();
        if (v == null || v == followedView || draftRevision != savedRevision || settingsPending()) return false;
        followedView = v;
        running = v.settings().running();
        mode = MachineColumn.Mode.of(v.settings().mode());
        String nextSpeed = String.format(Locale.ROOT, "%.0f", MachineColumn.speedEntry(v));
        String nextLimit = v.settings().powerLimit() > 0 ? Format.number(v.settings().powerLimit() / 1000) : "";
        String nextRatio = v.settings().ratio() > 0 ? String.format(Locale.ROOT, "%.2f", v.settings().ratio()) : "0";
        boolean changed = !speed.equals(nextSpeed) || !limit.equals(nextLimit) || !ratio.equals(nextRatio);
        speed = nextSpeed;
        limit = nextLimit;
        ratio = nextRatio;
        return changed;
    }

    private void act(String key) {
        message = "";
        if (!key.equals("reset")) draftRevision++;
        if (key.equals("power:off") || key.equals("power:on")) running = key.equals("power:on");
        else if(key.equals("mode:manual"))mode=MachineColumn.Mode.SPEED;
        else if(key.equals("mode:auto")&&mode==MachineColumn.Mode.SPEED)mode=MachineColumn.Mode.FLOW;
        else if (key.startsWith("regulate:")) mode = MachineColumn.Mode.valueOf(key.substring(9).toUpperCase(Locale.ROOT));
        else if (key.equals("reset")) send(MachineNetwork.Action.RESET, Objects.requireNonNull(menu.view()).settings());
        rebuildWidgets();
    }

    /** Apply: the drafts in the engine's terms, and the name typed in the title strip. */
    private void apply() {
        var v = menu.view();
        if (v == null) return;
        if (menu.datasheet() && nameDraft != null && !com.wormzjl.icheme.science.equipment.DeviceName.clean(nameDraft).equals(currentName()))
            com.wormzjl.icheme.network.EquipmentNetwork.rename(menu.origin(), nameDraft);
        try {
            double setPoint = v.settings().setPoint(), power = v.settings().powerLimit(), gear = v.settings().ratio();
            if (mode == MachineColumn.Mode.SPEED && kind().driver() && (kind() != MachineColumn.Kind.MOTOR || v.variable()))
                setPoint = MachineColumn.setPoint(kind(), number(speed), v.designSpeed());
            if (kind() == MachineColumn.Kind.MOTOR || kind() == MachineColumn.Kind.CREATIVE_MOTOR || kind() == MachineColumn.Kind.GENERATOR) power = limit.isBlank() ? 0 : 1000 * number(limit);
            if (kind() == MachineColumn.Kind.GEARBOX) gear = number(ratio);
            send(MachineNetwork.Action.APPLY, new ShaftUnit.Settings(running, mode.engine(), setPoint, power, gear));
        } catch (IllegalArgumentException invalid) {
            message = mt("invalid");
        }
    }

    private static double number(String text) {
        try {
            double value = Double.parseDouble(text.trim());
            if (!Double.isFinite(value) || value < 0) throw new IllegalArgumentException("Not a number");
            return value;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Not a number");
        }
    }

    private void send(MachineNetwork.Action action, ShaftUnit.Settings settings) {
        int sent = ++sequence;
        pending.put(sent, new Pending(action, draftRevision));
        if (action == MachineNetwork.Action.APPLY) latestApply = sent;
        message = "";
        MachineNetwork.edit(menu.containerId, sent, action, settings);
    }

    /** What the widgets show and where they stand: the screen rebuilds them only when this changes. */
    /** Whether the part may hold its own controller now, as its last view says (brief 8); false before the first. */
    private boolean hostable() {
        return menu.view() != null && menu.view().hostable();
    }

    private String signature(List<Column.Row> rows) {
        var out = new StringBuilder().append(menu.view() != null).append(canEdit()).append(hostable());
        var area = layout.door();
        for (var p : Column.place(rows, area.x(), area.y(), area.w(), GuiCanvas.measure(font), Column.Metrics.COMPACT).rows()) {
            if (p.row() instanceof Column.Buttons b)
                for (var spec : b.buttons()) out.append('|').append(spec.key()).append(spec.active()).append(spec.latched()).append(p.slots().get(spec.key()));
            if (p.row() instanceof Column.Selector s) out.append('|').append(s.key()).append(s.on().latched()).append(p.slots().get(s.key()));
            if (p.row() instanceof Column.Field f) out.append('|').append(f.key()).append(p.slots().get(f.key()));
        }
        return out.toString();
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        for (var reply : menu.takeReplies()) {
            var sent = pending.remove(reply.sequence());
            if (sent == null) continue;
            if (!reply.refusal().isEmpty()) {
                var notice = Component.translatable("gui.icheme." + MachineColumn.KEY + "refused", reply.refusal());
                message = notice.getString();
                if (minecraft != null && minecraft.player != null) minecraft.player.sendSystemMessage(notice);
            } else if (sent.action() == MachineNetwork.Action.APPLY && latestApply == reply.sequence()
                    && sent.draftRevision() == draftRevision) {
                savedRevision = sent.draftRevision();
                followedView = null;
            }
        }
        boolean fieldsChanged = follow();
        gatherIds();
        if (fieldsChanged || !signature(rows()).equals(signature)) rebuildWidgets();
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        door.place(leftPos, topPos);
        hovered = null;
        // An open tour takes the pointer: the page under it shows no hover.
        int px = tour.pointer(mouseX), py = tour.pointer(mouseY);
        // The whole frame, widgets too, in one batch, as the simulator draws its own (finding C4): its fills go out in runs.
        GuiCanvas.of(g, font).batch(() -> super.render(g, px, py, partialTick));
        DoorInput.overlay(this, g, font, tour, hovered, mouseX, mouseY);
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        var canvas = new GuiCanvas(g, font, leftPos, topPos);
        g.pose().pushPose();
        g.pose().translate(leftPos, topPos, 0);
        skin().page(canvas, new Rect(0, 0, imageWidth, imageHeight));
        skin().well(canvas, layout.glass());
        g.pose().popPose();
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        var skin = skin();
        var canvas = new GuiCanvas(g, font, leftPos, topPos);
        int hx = mouseX - leftPos, hy = mouseY - topPos;
        var strip = strip();
        skin.title(canvas, TitleStrip.TITLE_X, TitleStrip.TITLE_Y, strip.kind());
        if (strip.name() != null && !(menu.datasheet() && canEdit())) {
            String name = currentName();
            int[] at = TitleStrip.textAt(strip.name());
            skin.text(canvas, TitleStrip.text(name, strip.name(), GuiCanvas.measure(font)), at[0], at[1], Palette.TEXT);
        }
        // The status, once, on the message display: waiting, a refusal, or the part's own word.
        var v = menu.view();
        String status;
        int tone = Palette.MUTED;
        if (v == null) status = mt("waiting_first");
        else if (waiting()) {
            status = tr("fluid.pending_count", pending.size());
            tone = Palette.WARN;
        }
        else if (!message.isEmpty()) {
            status = message;
            tone = Palette.WARN;
        } else {
            // An order in force (brief 8): who holds it, before the part's own word.
            status = v.holder().isEmpty() ? v.status() : mt("held", v.holder(), v.status());
            if (MachineColumn.warns(v.status())) tone = Palette.WARN;
        }
        int width = imageWidth - 20;
        String shown = font.plainSubstrByWidth(status, width);
        skin.status(canvas, new Rect(10, 59, width, 9), shown, tone);
        if (hx >= 10 && hx < 10 + width && hy >= 55 && hy < 69 && shown.length() < status.length()) hovered = status;
        skin.vDivider(canvas, layout.glass().x() - 2, FluidGuiLayout.DOOR_TOP, imageHeight - FluidGuiLayout.DOOR_FOOT);
        skin.hDivider(canvas, 8, imageWidth - 8, imageHeight - 35);
        // The door column, placed again for this frame's texts; the widgets keep their slots.
        door.place(rows(), GuiCanvas.measure(font));
        String hint = door.draw(canvas, skin, hx, hy);
        if (hint != null) hovered = hint;
        overviewScroll.shown(v != null);
        MachineOverview.draw(canvas, layout, overviewScroll.offset(), menu.kind(), v, MachineScreen::tr);
        overviewScroll.drawBar(canvas, skin);
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        return DoorInput.press(this, font, tour, door, x, y, leftPos, topPos, button)
                || overviewScroll.press(x - leftPos, y - topPos, button) || super.mouseClicked(x, y, button);
    }

    @Override
    public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        return door.drag(y - topPos) || overviewScroll.drag(y - topPos) || super.mouseDragged(x, y, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        door.release();
        overviewScroll.release();
        return super.mouseReleased(x, y, button);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        return DoorInput.wheel(tour, door, x, y, leftPos, topPos, vertical)
                || overviewScroll.wheel(x - leftPos, y - topPos, vertical) || super.mouseScrolled(x, y, horizontal, vertical);
    }

    @Override
    public boolean charTyped(char c, int modifiers) {
        return tour.isOpen() || super.charTyped(c, modifiers);
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (tour.keyPressed(key)) return true;
        if ((key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) && canEdit() && kind().settable()) {
            apply();
            return true;
        }
        if (ProcessUi.textKeyPressed(this, key, scan, modifiers)) return true;
        return super.keyPressed(key, scan, modifiers);
    }
}
