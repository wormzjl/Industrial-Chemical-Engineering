package com.wormzjl.icheme.client.gui.screens.inventory;

import com.wormzjl.icheme.client.ClientConfig;
import com.wormzjl.icheme.client.gui.common.AlarmColumns;
import com.wormzjl.icheme.client.gui.common.ControlColumns;
import com.wormzjl.icheme.client.gui.common.DialogColumns;
import com.wormzjl.icheme.client.gui.common.ProcessUi;
import com.wormzjl.icheme.client.gui.common.ScreenTours;
import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.DoorInput;
import com.wormzjl.icheme.client.gui.common.kit.GuiCanvas;
import com.wormzjl.icheme.client.gui.common.kit.KitDoor;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.common.kit.RotarySwitchWidget;
import com.wormzjl.icheme.client.gui.common.kit.Skin;
import com.wormzjl.icheme.client.gui.common.kit.SkinButton;
import com.wormzjl.icheme.client.gui.common.kit.SkinField;
import com.wormzjl.icheme.network.ControlNetwork;
import com.wormzjl.icheme.runtime.control.AlarmSettings;
import com.wormzjl.icheme.runtime.control.AlarmSound;
import com.wormzjl.icheme.runtime.control.ColumnCommands;
import com.wormzjl.icheme.runtime.instrument.Sensor;
import com.wormzjl.icheme.science.display.DisplayUnit;
import com.wormzjl.icheme.world.inventory.AlarmBeaconMenu;

import java.util.*;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

/**
 * An alarm beacon's settings (batch 2026-11-15-fluid-interfaces, W9, plan section 5.3) on a panel door, as a controller's:
 * Name, Off and On, the Source, the Condition and Threshold in the player's display unit, the Input chosen from the paged
 * inputs on its cable, the horn's Sound and the Status with the reading. Opening it replays the last published view (no view
 * yet: it waits for the next publication); Apply queues the settings as an engine event, answered at the next publication. A press
 * on a sound plays it once here, as a preview, and chooses it (owner jobs, 2026-12-04): the choice is part of the settings Apply
 * sends, amber until the published settings hold it.
 */
public final class AlarmBeaconScreen extends AbstractContainerScreen<AlarmBeaconMenu> {
    private static final int WIDTH = 246, HEIGHT = 300;

    /** The settings being edited: the published ones until the player changes one. */
    private static final class Draft {
        String name = "", threshold = "0";
        boolean enabled, anyAlarm, above = true;
        @Nullable UUID sensor;
        Sensor.Unit unit = Sensor.Unit.METRE;
        AlarmSound sound = AlarmSound.DEFAULT;
        long revision = -1;
    }

    /** A preview's volume: the horn is loud (130 dB at the beacon); a preview is heard as at a few blocks. */
    private static final float PREVIEW = .6f;

    private final KitDoor door = new KitDoor();
    private final com.wormzjl.icheme.client.gui.tutorial.TourHost tour =
            new com.wormzjl.icheme.client.gui.tutorial.TourHost(() -> ScreenTours.ALARM_BEACON, this::anchor);
    private Draft draft = new Draft();
    private CompoundTag view = new CompoundTag();
    private long sequence = -1, requestSequence, generation;
    private final Map<Long, Long> submitted = new LinkedHashMap<>();
    private int requestedPage;
    private AlarmSettings publishedSettings = AlarmSettings.EMPTY;
    private CompoundTag chosenInput;
    private boolean dirty, choosing;
    private String reply = "", signature = "";
    private @Nullable String hovered;
    /** The sound playing as a preview, stopped by the next press and at close. */
    private net.minecraft.client.resources.sounds.@Nullable SoundInstance preview;

    public AlarmBeaconScreen(AlarmBeaconMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = WIDTH;
        inventoryLabelY = 1000;
    }

    private static Skin skin() {
        return ClientConfig.skin();
    }

    private static String tr(String key, Object... args) {
        return Component.translatable("gui.icheme." + key, args).getString();
    }

    // ---- The player's display units: a sensor's SI unit shown as the client's pressure, temperature and flow units ----

    static DisplayUnit display(Sensor.Unit unit) {
        return switch (unit) {
            case ABSOLUTE_PASCAL -> ClientConfig.pressure();
            case KELVIN -> ClientConfig.temperature();
            case KILOGRAM_PER_SECOND, CUBIC_METRE_PER_SECOND -> ClientConfig.flowTime();
            // A power in kW, as a machine page prints it (control system, brief 2); the threshold crosses in W.
            case WATT -> new DisplayUnit() {
                public double display(double si) {
                    return si / 1000;
                }

                public double si(double displayed) {
                    return displayed * 1000;
                }
            };
            default -> new DisplayUnit() {
                public double display(double si) {
                    return si;
                }

                public double si(double displayed) {
                    return displayed;
                }
            };
        };
    }

    static String symbol(Sensor.Unit unit) {
        return switch (unit) {
            case ABSOLUTE_PASCAL -> ClientConfig.pressure().symbol() + "(a)";
            case KELVIN -> ClientConfig.temperature().symbol();
            case KILOGRAM_PER_SECOND -> ClientConfig.flowTime().unit("kg");
            case CUBIC_METRE_PER_SECOND -> ClientConfig.flowTime().unit("m³");
            case METRE -> "m";
            case HEIGHT_PERCENT -> "%";
            case REVOLUTIONS_PER_MINUTE -> "rpm";
            // A pollution monitor's hazard index is dimensionless (batch 2026-11-15-pollution-system, WP10).
            // A composition channel's fraction (brief 6): 0 to 1, no unit.
            case STATE, INDEX, FRACTION -> "";
            case WATT -> "kW";
        };
    }

    // ---- The published view ----

    private List<CompoundTag> inputs() {
        var out = new ArrayList<CompoundTag>();
        for (var t : view.getList("inputs", Tag.TAG_COMPOUND)) out.add((CompoundTag) t);
        return out;
    }

    private @Nullable CompoundTag input() {
        if (draft.sensor == null) return null;
        for (var t : inputs()) {
            if (t.getUUID("id").equals(draft.sensor)) {
                chosenInput = t;
                return t;
            }
        }
        return chosenInput != null && chosenInput.getUUID("id").equals(draft.sensor) ? chosenInput : null;
    }

    private boolean alarmChannel() {
        var in = input();
        return in != null && in.getString("kind").equals("ALARM");
    }

    /** Keeps unsent typing and the baseline it began at while accepting the latest readings and results. */
    private void receive() {
        if (sequence == menu.sequence()) return;
        sequence = menu.sequence();
        view = menu.snapshot();
        for (var result : menu.commands().take()) {
            Long sent = submitted.remove(result.sequence());
            if (sent == null) continue;
            boolean applied = ColumnCommands.APPLIED.equals(result.text());
            if (applied || ColumnCommands.CHANGED.equals(result.text()))
                draft.revision = Math.max(draft.revision, result.revision());
            if (!applied) reply = result.text();
            else if (requestSequence == result.sequence() && generation == sent) dirty = false;
        }
        if (!view.contains("settings")) return;
        publishedSettings = AlarmSettings.load(view.getCompound("settings"));
        if (!dirty && submitted.isEmpty()) draft = draft(publishedSettings, view.getLong("revision"));
    }

    private static Draft draft(AlarmSettings s, long revision) {
        var d = new Draft();
        d.name = s.name();
        d.enabled = s.enabled();
        d.anyAlarm = s.source() == AlarmSettings.Source.ANY_ALARM;
        d.sensor = s.sensor();
        d.unit = s.unit();
        d.above = s.comparison() == AlarmSettings.Comparison.ABOVE;
        d.threshold = ProcessUi.number(display(s.unit()).display(s.threshold()));
        d.sound = s.sound();
        d.revision = revision;
        return d;
    }

    private AlarmColumns.View doorView() {
        var in = input();
        String status = view.contains("status") ? view.getString("status") : "WAITING";
        var readingUnit = publishedSettings.unit();
        String reading = view.contains("value") ? ProcessUi.number(display(readingUnit).display(view.getDouble("value"))) : "";
        boolean channel = publishedSettings.source() == AlarmSettings.Source.ANY_ALARM || readingUnit == Sensor.Unit.STATE;
        return new AlarmColumns.View(draft.enabled, draft.anyAlarm, in == null ? "" : in.getString("label"), alarmChannel(), draft.above,
                symbol(draft.unit), status, reading, channel ? "" : symbol(readingUnit), view.getBoolean("onBus"), submitted.isEmpty() ? reply : "…",
                draft.sound, draft.sound != publishedSettings.sound());
    }

    private boolean canEdit() {
        return view.contains("settings") && menu.player().mayBuild();
    }

    private List<Column.Row> rows() {
        if (!choosing) return AlarmColumns.rows(doorView(), canEdit(), (k, a) -> tr(k, a));
        var choices = new ArrayList<ControlColumns.Choice>();
        for (var t : inputs())
            choices.add(new ControlColumns.Choice("sensor:" + t.getUUID("id"), t.getString("label"), t.getUUID("id").equals(draft.sensor)));
        return AlarmColumns.choices(choices, view.getInt("inputPage"), requestedPage, Math.max(1, view.getInt("inputPages")), (k, a) -> tr(k, a));
    }

    /** What the widgets show and where they stand: a change rebuilds them. */
    private String signature() {
        var v = doorView();
        return choosing + "|" + inputs().stream().map(t -> t.getUUID("id")).toList() + "|" + view.getInt("inputPage") + "|"
                + view.getInt("inputPages") + "|" + v.enabled() + v.anyAlarm() + v.alarmChannel() + v.above() + "|" + v.unit()
                + "|" + draft.sensor + "|" + view.getLong("revision") + "|" + submitted.isEmpty() + "|" + reply + "|" + !v.reading().isEmpty()
                + "|" + canEdit();
    }

    @Override
    protected void init() {
        receive();
        var m = GuiCanvas.measure(font);
        imageHeight = Math.min(HEIGHT, height - 8);
        super.init();
        var rows = rows();
        door.layout(new Rect(10, DialogColumns.TOP, WIDTH - 20, imageHeight - DialogColumns.TOP - DialogColumns.FOOTER), rows, m);
        door.place(rows, m);
        door.keep(this::field, (spec, slot) -> addRenderableWidget(SkinButton.of(spec, slot, this::act, AlarmBeaconScreen::skin)),
                (spec, slot) -> addRenderableWidget(RotarySwitchWidget.of(spec, slot, AlarmBeaconScreen::skin,
                        () -> !submitted.isEmpty(), this::act)));
        var footer = DialogColumns.footer(WIDTH, imageHeight, 1);
        var apply = addRenderableWidget(new SkinButton(leftPos + footer.get(0).x(), topPos + footer.get(0).y(), footer.get(0).w(), footer.get(0).h(),
                Component.literal(tr("alarm_beacon.apply")), b -> apply(), AlarmBeaconScreen::skin).primary(true));
        apply.active = canEdit();
        var help = tour.key(ScreenTours.help(imageWidth).moved(leftPos, topPos), AlarmBeaconScreen::skin);
        if (help != null) addRenderableWidget(help);
        door.place(leftPos, topPos);
        signature = signature();
    }

    /** A tour's anchor: the title or Apply, else a door row's widget or group. */
    private @Nullable Rect anchor(String key, boolean reveal) {
        var frame = ScreenTours.dialog(imageWidth, imageHeight, title.getString(), GuiCanvas.measure(font), List.of("apply"));
        return com.wormzjl.icheme.client.gui.tutorial.TourHost.resolve(frame.get(key), door, key, reveal, AlarmBeaconScreen::tr, leftPos, topPos);
    }

    /** The name's and the threshold's entries. */
    private AbstractWidget field(Column.Field f, Rect r) {
        boolean name = f.key().equals("name");
        var box = new SkinField(font, r.x(), r.y(), r.w(), r.h(), Component.literal(name ? tr("alarm_beacon.name") : f.label()), AlarmBeaconScreen::skin);
        box.setMaxLength(name ? 48 : 32);
        box.setValue(name ? draft.name : draft.threshold);
        box.setResponder(v -> {
            if (name) draft.name = v;
            else draft.threshold = v;
            changed();
        });
        if (f.hint() != null) box.setTooltip(Tooltip.create(Component.literal(f.hint())));
        return addRenderableWidget(box);
    }

    private void changed() {
        dirty = true;
        generation++;
    }

    private void act(String key) {
        if (key.equals("off") || key.equals("on")) {
            if (!canEdit()) return;
            changed();
            draft.enabled = key.equals("on");
        } else if (key.equals("input")) {
            choosing = true;
            door.reset();
        } else if (key.equals("back")) {
            choosing = false;
            door.reset();
        } else if (key.startsWith(AlarmColumns.SOUND)) {
            // A sound (2026-12-04): heard once at once; an editor's press chooses it for the next Apply.
            var sound = AlarmSound.named(key.substring(AlarmColumns.SOUND.length()));
            listen(sound);
            if (!canEdit() || sound == draft.sound) return;
            changed();
            draft.sound = sound;
        } else if (key.startsWith("inputs:")) {
            int lastPage = Math.max(0, view.getInt("inputPages") - 1);
            int direction = key.endsWith("next") ? 1 : -1;
            requestedPage = Math.clamp(Math.clamp(requestedPage, 0, lastPage) + direction, 0, lastPage);
            ControlNetwork.browse(menu.containerId, 0, requestedPage);
            rebuildWidgets();
            return;
        } else {
            changed();
            switch (key) {
                case "source:input" -> draft.anyAlarm = false;
                case "source:any" -> {
                    draft.anyAlarm = true;
                    draft.sensor = null;
                }
                case "above", "below" -> draft.above = key.equals("above");
                default -> {
                    if (key.startsWith("sensor:")) pick(UUID.fromString(key.substring(7)));
                }
            }
        }
        rebuildWidgets();
    }

    /** Plays {@code sound} once here, as a preview: the last preview stops first. Local only; nothing goes to the server. */
    private void listen(AlarmSound sound) {
        var manager = net.minecraft.client.Minecraft.getInstance().getSoundManager();
        if (preview != null) manager.stop(preview);
        preview = new net.minecraft.client.resources.sounds.SimpleSoundInstance(com.wormzjl.icheme.client.AlarmBeaconSounds.event(sound),
                net.minecraft.sounds.SoundSource.BLOCKS, PREVIEW, 1, net.minecraft.util.RandomSource.create(), false, 0,
                net.minecraft.client.resources.sounds.SoundInstance.Attenuation.NONE, 0, 0, 0, true);
        manager.play(preview);
    }

    @Override
    public void removed() {
        if (preview != null) net.minecraft.client.Minecraft.getInstance().getSoundManager().stop(preview);
        preview = null;
        super.removed();
    }

    /** Chooses an input: a level in % of its span, any other in its primary unit; the threshold starts at its reading. */
    private void pick(UUID id) {
        draft.sensor = id;
        choosing = false;
        door.reset();
        var in = input();
        if (in == null) return;
        boolean level = in.getString("kind").equals("LEVEL") && in.contains("secondUnit");
        try {
            draft.unit = Sensor.Unit.valueOf(in.getString(level ? "secondUnit" : "unit"));
        } catch (IllegalArgumentException unknown) {
            return;
        }
        if (in.contains("value")) draft.threshold = ProcessUi.number(display(draft.unit).display(in.getDouble(level ? "secondary" : "value")));
    }

    private void apply() {
        if (!canEdit()) return;
        if (draft.enabled && !draft.anyAlarm && draft.sensor == null) {
            reply = tr("alarm_beacon.no_inputs");
            rebuildWidgets();
            return;
        }
        try {
            double threshold = draft.anyAlarm ? 0 : display(draft.unit).si(Double.parseDouble(draft.threshold.replace(",", "").strip()));
            var settings = new AlarmSettings(draft.name, draft.enabled, draft.anyAlarm ? AlarmSettings.Source.ANY_ALARM : AlarmSettings.Source.INPUT,
                    draft.anyAlarm ? null : draft.sensor, draft.unit, draft.above ? AlarmSettings.Comparison.ABOVE : AlarmSettings.Comparison.BELOW, threshold,
                    draft.sound);
            long request = ++requestSequence;
            submitted.put(request, generation);
            reply = "";
            ControlNetwork.editAlarm(menu.containerId, request, menu.alarm(), draft.revision, settings);
        } catch (IllegalArgumentException invalid) {
            reply = tr("control.invalid");
        }
        rebuildWidgets();
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        receive();
        if (!signature.equals(signature())) door.rebuildKeepingEntry(this, this::rebuildWidgets);
    }

    @Override
    public void render(GuiGraphics g, int x, int y, float partial) {
        door.place(leftPos, topPos);
        int px = tour.pointer(x), py = tour.pointer(y);
        GuiCanvas.of(g, font).batch(() -> super.render(g, px, py, partial));
        DoorInput.overlay(this, g, font, tour, hovered, x, y);
    }

    @Override
    protected void renderBg(GuiGraphics g, float partial, int x, int y) {
        g.pose().pushPose();
        g.pose().translate(leftPos, topPos, 0);
        skin().page(new GuiCanvas(g, font, leftPos, topPos), new Rect(0, 0, imageWidth, imageHeight));
        g.pose().popPose();
    }

    @Override
    protected void renderLabels(GuiGraphics g, int x, int y) {
        var canvas = new GuiCanvas(g, font, leftPos, topPos);
        String id = view.getString("beaconId");
        skin().title(canvas, 10, 10, font.plainSubstrByWidth(id.isEmpty() ? title.getString() : title.getString() + " " + id, ScreenTours.titleRoom(imageWidth)));
        // Placed again for this frame's texts (the status and the reading follow the plant); the widgets keep their slots.
        door.place(rows(), GuiCanvas.measure(font));
        hovered = door.draw(canvas, skin(), x - leftPos, y - topPos);
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (tour.mouseClicked(font, width, height, x, y)) return true;
        SkinField.clickOutside(this, x, y);
        double rx = x - leftPos, ry = y - topPos;
        if (button == 0) {
            var action = door.action(rx, ry);
            if (action != null) {
                act(action);
                return true;
            }
        }
        return door.press(rx, ry, button) || super.mouseClicked(x, y, button);
    }

    @Override
    public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        return door.drag(y - topPos) || super.mouseDragged(x, y, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        door.release();
        return super.mouseReleased(x, y, button);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double h, double v) {
        return DoorInput.wheel(tour, door, x, y, leftPos, topPos, v) || super.mouseScrolled(x, y, h, v);
    }

    @Override
    public boolean charTyped(char c, int modifiers) {
        return tour.isOpen() || super.charTyped(c, modifiers);
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (tour.keyPressed(key)) return true;
        if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
            apply();
            return true;
        }
        return ProcessUi.textKeyPressed(this, key, scan, mods) || super.keyPressed(key, scan, mods);
    }
}
