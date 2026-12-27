package com.wormzjl.icheme.client.gui.screens.inventory;

import com.wormzjl.icheme.client.ClientConfig;
import com.wormzjl.icheme.client.gui.common.AdsorbentShopColumn;
import com.wormzjl.icheme.client.gui.common.AdsorbentTestRunner;
import com.wormzjl.icheme.client.gui.common.CatalystShopColumn;
import com.wormzjl.icheme.client.gui.common.CatalystShopDraft;
import com.wormzjl.icheme.client.gui.common.CatalystTestRunner;
import com.wormzjl.icheme.client.gui.common.FluidGuiLayout;
import com.wormzjl.icheme.client.gui.common.IsothermGlass;
import com.wormzjl.icheme.client.gui.common.PelletGlass;
import com.wormzjl.icheme.client.gui.common.ProcessUi;
import com.wormzjl.icheme.client.gui.common.ScreenTours;
import com.wormzjl.icheme.client.gui.common.TitleStrip;
import com.wormzjl.icheme.client.gui.common.TourAnchors;
import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.DoorInput;
import com.wormzjl.icheme.client.gui.common.kit.GuiCanvas;
import com.wormzjl.icheme.client.gui.common.kit.KitDoor;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.common.kit.RotarySwitchWidget;
import com.wormzjl.icheme.client.gui.common.kit.ScrollView;
import com.wormzjl.icheme.client.gui.common.kit.Skin;
import com.wormzjl.icheme.client.gui.common.kit.SkinButton;
import com.wormzjl.icheme.client.gui.common.kit.SkinField;
import com.wormzjl.icheme.client.gui.tutorial.TourHost;
import com.wormzjl.icheme.network.CatalystShopNetwork;
import com.wormzjl.icheme.registry.ModItems;
import com.wormzjl.icheme.science.adsorption.Adsorbent;
import com.wormzjl.icheme.science.adsorption.AdsorbentTrial;
import com.wormzjl.icheme.science.adsorption.AdsorptionProcess;
import com.wormzjl.icheme.science.catalyst.CatalystCatalog;
import com.wormzjl.icheme.science.catalyst.CatalystDesign;
import com.wormzjl.icheme.science.catalyst.Pellet;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import com.wormzjl.icheme.science.reactor.CatalystTrial;
import com.wormzjl.icheme.world.inventory.CatalystShopGeometry;
import com.wormzjl.icheme.world.inventory.CatalystShopMenu;
import com.wormzjl.icheme.world.item.CatalystItem;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import org.jetbrains.annotations.Nullable;

/**
 * The catalyst shop's screen (batch 2026-12-12-catalyst-item-shop, C2; CATALYST_SCREENS_PLAN.md 3, option A): the title strip,
 * the tabs Design, Test, Make and Regenerate, and each page's door column from {@link CatalystShopColumn}. Design edits a
 * draft ({@link CatalystShopDraft}) beside the pellet's glass ({@link PelletGlass}); Test runs the draft on the three standard
 * feeds on its own thread ({@link CatalystTestRunner}), any edit stopping the run; Make and Regenerate show the shop's two
 * slots and the player's inventory, and send C1.5's packets. A press waits, shown on the message display (on the column's
 * last row where the page has none), until the shop's answer reaches the menu. Two keys in the title strip choose the product:
 * for an adsorbent (batch 2026-12-25-pressure-swing-adsorption, C) the pages Design, Test and Make are
 * {@link AdsorbentShopColumn}'s, their glass {@link IsothermGlass} and their run {@link AdsorbentTestRunner}'s. The draft, the
 * product and the process outlive the screen: a shop opened again in the same game shows them as they were left.
 */
public final class CatalystShopScreen extends AbstractContainerScreen<CatalystShopMenu> {
    /** The draft of the last shop screen closed, what the next one opens with; null before the first. */
    private static @Nullable CatalystShopDraft left;

    /** The product and the adsorption process (empty: the catalog's first) of the last shop screen closed. */
    private static CatalystShopColumn.Product leftProduct = CatalystShopColumn.Product.CATALYST;
    private static String leftProcess = "";

    private CatalystShopColumn.Product product = leftProduct;
    private String processId = leftProcess;
    private final AdsorbentTestRunner trials = new AdsorbentTestRunner(MaterialRuntime::active);
    private CatalystShopColumn.Page page = CatalystShopColumn.Page.DESIGN;
    private final KitDoor door = new KitDoor();
    private final ScrollView glassScroll = new ScrollView();
    private final CatalystShopDraft draft;
    private final CatalystTestRunner runner = new CatalystTestRunner(MaterialRuntime::active);
    private CatalystTrial.Feed feed = CatalystTrial.Feed.DIESEL;
    private boolean pickingSupport, pickingMetal, pickingAdditive;
    /** On a compact screen: whether the pane shows the glass rather than the door's entries. */
    private boolean showGlass;
    /** Whether the next layout scrolls the door to its end: a press or an answer on a page whose last row says it. */
    private boolean toEnd;
    /** Each page's help tour, opened by the ? key left of the theme key. */
    private final TourHost tour = new TourHost(() -> ScreenTours.catalystShop(product, page), this::anchor);
    private String count = "1";
    /** The draft read and checked, or its refusal; the last valid design's pellet for the glass. */
    private @Nullable CatalystDesign valid;
    private String refusal = "";
    private @Nullable Pellet pellet;
    /** A press waiting for its answer: the answer the menu held at the press; the answer's line once it came. */
    private boolean waiting;
    private @Nullable CatalystShopNetwork.Answer seen;
    private String answer = "";
    private boolean refused;
    /** The adsorbent's Design glass and the process it is of, computed once a process. */
    private @Nullable IsothermGlass.Design isotherms;
    private @Nullable AdsorptionProcess isothermsOf;
    private @Nullable String hovered;
    private String signature = "";

    public CatalystShopScreen(CatalystShopMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        var designs = catalog().designs();
        var start = designs.get(CatalystItem.REFERENCE) != null ? designs.get(CatalystItem.REFERENCE) : designs.values().iterator().next();
        draft = left != null ? left : CatalystShopDraft.of(start.design());
        seen = menu.answer();
        check();
    }

    private static CatalystCatalog catalog() {
        return MaterialRuntime.active().catalysts();
    }

    private boolean adsorbent() {
        return product == CatalystShopColumn.Product.ADSORBENT;
    }

    /** The chosen process, or the catalog's first where it has none of that id. */
    private AdsorptionProcess process() {
        var all = MaterialRuntime.active().adsorbents().processes();
        var chosen = all.get(processId);
        return chosen != null ? chosen : all.values().iterator().next();
    }

    private static Adsorbent adsorbent(AdsorptionProcess process) {
        return MaterialRuntime.active().adsorbents().adsorbents().get(process.adsorbent());
    }

    private static String gas(String id) {
        return ProcessUi.materialName(MaterialRuntime.active().name(id));
    }

    private static Skin skin() {
        return ClientConfig.skin();
    }

    private static String tr(String key, Object... args) {
        return Component.translatable("gui.icheme." + key, args).getString();
    }

    private boolean canEdit() {
        return minecraft != null && minecraft.player != null && minecraft.player.mayBuild();
    }

    /** Reads the draft: the design or its refusal; the glass keeps the last valid pellet. */
    private void check() {
        try {
            valid = draft.design(catalog());
            refusal = "";
            pellet = Pellet.of(valid, catalog());
        } catch (CatalystShopDraft.Refusal r) {
            valid = null;
            refusal = r.text(CatalystShopScreen::tr);
        } catch (IllegalArgumentException | IllegalStateException e) {
            valid = null;
            refusal = tr(CatalystShopColumn.KEY + "refusal", String.valueOf(e.getMessage()));
        }
    }

    private List<CatalystShopColumn.Entry> entries(java.util.Collection<String> ids, String prefix) {
        var out = new ArrayList<CatalystShopColumn.Entry>();
        for (String id : ids) out.add(new CatalystShopColumn.Entry(id, tr(CatalystShopColumn.KEY + prefix + id)));
        return out;
    }

    private CatalystShopColumn.Shown shown() {
        var t = (com.wormzjl.icheme.client.gui.common.HeatControlColumn.Texts) CatalystShopScreen::tr;
        if (adsorbent()) {
            var process = process();
            return switch (page) {
                case DESIGN -> AdsorbentShopColumn.design(List.copyOf(MaterialRuntime.active().adsorbents().processes().keySet()), process, adsorbent(process), CatalystShopScreen::gas, t);
                case TEST -> AdsorbentShopColumn.test(process, !trials.running(), t);
                case MAKE, REGENERATE -> AdsorbentShopColumn.make(new AdsorbentShopColumn.Make(process.id(), process.adsorbent(), count, canEdit(),
                        waiting ? tr(CatalystShopColumn.KEY + "waiting") : answer, waiting, refused), t);
            };
        }
        var c = catalog();
        return switch (page) {
            case DESIGN -> {
                var addableMetals = new ArrayList<String>(c.phases().keySet());
                addableMetals.removeAll(draft.metals);
                var addableAdditives = new ArrayList<>(CatalystShopDraft.ADDITIVES);
                addableAdditives.removeAll(draft.additives);
                String support = draft.support.map(s -> tr(CatalystShopColumn.KEY + "support." + s)).orElse(tr(CatalystShopColumn.KEY + "support.none"));
                boolean zeolite = draft.support.map(s -> c.supports().get(s)).map(s -> s.zeolite()).orElse(false);
                var supports = new ArrayList<CatalystShopColumn.Entry>();
                supports.add(new CatalystShopColumn.Entry("none", tr(CatalystShopColumn.KEY + "support.none")));
                supports.addAll(entries(c.supports().keySet(), "support."));
                yield CatalystShopColumn.design(new CatalystShopColumn.Design(draft.form, support, pickingSupport, supports, zeolite,
                        draft.texture == CatalystDesign.Texture.FINISHED, entries(draft.metals, "phase."), pickingMetal, entries(addableMetals, "phase."),
                        entries(draft.additives, "additive."), pickingAdditive, entries(addableAdditives, "additive."), draft.preparation, draft.delivery, valid != null,
                        canEdit(), draft.text("name").trim()), menu.designs().stream().map(d -> d.name()).toList(),
                        c.designs().entrySet().stream().map(d -> new CatalystShopColumn.Entry(d.getKey(), d.getValue().design().name())).toList(), t);
            }
            case TEST -> CatalystShopColumn.test(new CatalystShopColumn.Test(feed, valid != null && !runner.running()), t);
            case MAKE -> CatalystShopColumn.make(new CatalystShopColumn.Make(valid == null ? "" : valid.name(), count, draft.delivery,
                    canEdit(), canEdit() && valid != null, waiting ? tr(CatalystShopColumn.KEY + "waiting") : answer, waiting, refused), t);
            case REGENERATE -> {
                var stack = menu.getSlot(0).getItem();
                var design = stack.get(ModItems.CATALYST_DESIGN.get());
                String input = stack.isEmpty() ? tr(CatalystShopColumn.KEY + "regenerate.empty")
                        : design == null ? tr(CatalystShopColumn.KEY + "regenerate.blank") : design.name();
                yield CatalystShopColumn.regenerate(new CatalystShopColumn.Regenerate(input, design != null, canEdit() && design != null,
                        waiting ? tr(CatalystShopColumn.KEY + "waiting") : answer, waiting, refused), t);
            }
        };
    }

    /** The message display's line on the Design and Test pages, and whether it warns. */
    private record Message(String text, boolean warns) {
    }

    /** What the display says: a press that waits, why the draft is refused, the last answer, else how far the test is or that the design is ready. */
    private Message message() {
        if (waiting) return new Message(tr(CatalystShopColumn.KEY + "waiting"), true);
        if (adsorbent()) return trialMessage();
        if (valid == null) return new Message(refusal, true);
        if (!answer.isEmpty()) return new Message(answer, refused);
        if (page == CatalystShopColumn.Page.DESIGN) return new Message(tr(CatalystShopColumn.KEY + "ready", valid.name()), false);
        var r = runner.results();
        if (r == null || !r.design().equals(valid)) return new Message(tr(CatalystShopColumn.KEY + "test.none"), false);
        if (r.running()) {
            int done = (int) r.outcomes().stream().filter(o -> o != null).count();
            return new Message(tr(CatalystShopColumn.KEY + "test.running", done + 1, CatalystTrial.Feed.values().length), true);
        }
        return r.broken().isEmpty() ? new Message(tr(CatalystShopColumn.KEY + "test.done"), false) : new Message(tr(CatalystShopColumn.KEY + "test.broken", r.broken()), true);
    }

    /** The adsorbent's {@link #message}: the last answer, else that it is ready, or how far its trial is. */
    private Message trialMessage() {
        if (!answer.isEmpty()) return new Message(answer, refused);
        var process = process();
        if (page == CatalystShopColumn.Page.DESIGN) return new Message(tr(CatalystShopColumn.KEY + "ready", tr(AdsorbentShopColumn.ADSORBENT + process.adsorbent())), false);
        var r = trials.results();
        if (r == null || !r.process().equals(process)) return new Message(tr(CatalystShopColumn.KEY + "test.none"), false);
        if (r.running()) {
            int done = (int) r.outcomes().stream().filter(o -> o != null).count();
            return new Message(tr(AdsorbentShopColumn.KEY + "test.running", done + 1, AdsorbentTrial.STEP_SCALES.size()), true);
        }
        return r.broken().isEmpty() ? new Message(tr(CatalystShopColumn.KEY + "test.done"), false) : new Message(tr(CatalystShopColumn.KEY + "test.broken", r.broken()), true);
    }

    /** Whether the door shows its rows: always, but on a compact screen's Design and Test pages only while the glass is not shown. */
    private boolean doorShown() {
        return page.slots() || !CatalystShopColumn.compact(imageWidth) || !showGlass;
    }

    /** Whether the glass shows: beside the door, or in its place on a compact screen while chosen. */
    private boolean glassShown() {
        return !page.slots() && (!CatalystShopColumn.compact(imageWidth) || showGlass);
    }

    /** The door's rows as drawn: none while a compact screen shows the glass. */
    private List<Column.Row> doorRows(CatalystShopColumn.Shown shown) {
        return doorShown() ? shown.rows() : List.of();
    }

    /**
     * A tour's anchor on the screen: the page's frame ({@link ScreenTours#catalystShop}), else the door's rows. A compact
     * screen's glass and entries share one pane: showing a stop brings its side forward.
     */
    private @Nullable Rect anchor(String key, boolean reveal) {
        var m = GuiCanvas.measure(font);
        var shown = shown();
        boolean paned = !page.slots() && CatalystShopColumn.compact(imageWidth);
        var at = ScreenTours.catalystShop(product, page, imageWidth, imageHeight, strip().plate(), CatalystShopColumn.productKeys(imageWidth, strip().plate(), CatalystShopScreen::tr, m), shown, m).get(key);
        if (at == null && paned && showGlass) {
            var area = CatalystShopColumn.area(page, imageWidth, imageHeight);
            var r = TourAnchors.find(key, Column.place(shown.rows(), area.x(), area.y(), CatalystShopColumn.width(area), m, Column.Metrics.COMPACT), k -> tr(k));
            if (r == null || !reveal) return r == null ? null : r.moved(leftPos, topPos);
        }
        boolean glass = key.equals("glass");
        if (reveal && paned && (glass || at == null) && showGlass != glass) {
            showGlass = glass;
            rebuildWidgets();
        }
        return TourHost.resolve(at, door, key, reveal, k -> tr(k), leftPos, topPos);
    }

    private TitleStrip.Strip strip() {
        return TitleStrip.placeKeys(imageWidth, 2, title.getString(), GuiCanvas.measure(font));
    }

    @Override
    protected void init() {
        imageWidth = CatalystShopColumn.imageWidth(width);
        imageHeight = CatalystShopColumn.imageHeight(height);
        super.init();
        titleLabelY = -1000;
        inventoryLabelY = -1000;
        menu.showSlots(page.slots());
        var m = GuiCanvas.measure(font);
        var shown = shown();
        var area = CatalystShopColumn.area(page, imageWidth, imageHeight);
        door.layout(area, CatalystShopColumn.tallest(doorRows(shown), area), m);
        // A press or an answer on Make or Regenerate brings the column's last row, where it is said, into view.
        if (toEnd) door.view().scrollTo(door.view().max());
        toEnd = false;
        door.keep(this::box, (spec, slot) -> addRenderableWidget(SkinButton.of(spec, slot, this::act, CatalystShopScreen::skin)),
                (spec, slot) -> addRenderableWidget(RotarySwitchWidget.of(spec, slot, CatalystShopScreen::skin, () -> false, this::act)));
        signature = signature(shown);
        var products = CatalystShopColumn.productKeys(imageWidth, strip().plate(), CatalystShopScreen::tr, m);
        for (var p : CatalystShopColumn.Product.values()) {
            var key = push(tr(CatalystShopColumn.KEY + "product." + p.key()), products.get(p.ordinal()), () -> {
                product = p;
                if (!p.pages().contains(page)) page = CatalystShopColumn.Page.DESIGN;
                fresh();
            }).latched(p == product);
            key.active = p != product;
            key.setTooltip(Tooltip.create(Component.translatable("gui.icheme." + CatalystShopColumn.KEY + "product." + p.key() + ".hint")));
        }
        var pages = product.pages();
        var tabs = FluidGuiLayout.tabs(imageWidth, pages.size());
        for (int i = 0; i < pages.size(); i++) {
            var p = pages.get(i);
            var slot = tabs.get(i);
            var tab = push(tr(CatalystShopColumn.KEY + "page." + p.key()), new Rect(slot.x(), 29, slot.width(), 18), () -> {
                page = p;
                fresh();
            }).latched(p == page);
            tab.active = p != page;
            tab.setTooltip(Tooltip.create(Component.translatable("gui.icheme." + (adsorbent() ? AdsorbentShopColumn.KEY : CatalystShopColumn.KEY) + "page." + p.key() + ".hint")));
        }
        if (!page.slots() && CatalystShopColumn.compact(imageWidth)) {
            var keys = CatalystShopColumn.showKeys(imageWidth);
            String glassKey = page != CatalystShopColumn.Page.DESIGN ? "show.results" : adsorbent() ? "show.isotherms" : "show.pellet";
            for (int i = 0; i < 2; i++) {
                boolean glass = i == 1;
                String k = glass ? glassKey : "show.entries";
                var key = push(tr(CatalystShopColumn.KEY + k), keys.get(i), () -> {
                    showGlass = glass;
                    rebuildWidgets();
                }).latched(showGlass == glass);
                key.active = showGlass != glass;
                key.setTooltip(Tooltip.create(Component.translatable("gui.icheme." + CatalystShopColumn.KEY + k + ".hint")));
            }
        }
        String theme = tr(ClientConfig.theme() == ClientConfig.Theme.DARK ? "fluid.theme.dark" : "fluid.theme.light");
        var keys = FluidGuiLayout.titleKeys(imageWidth, true);
        push(theme, keys.get(0), () -> {
            ClientConfig.toggleTheme();
            rebuildWidgets();
        }).icon(Skin.Icon.THEME).setTooltip(Tooltip.create(Component.literal(theme + "\n").append(Component.translatable("gui.icheme.fluid.theme.hint"))));
        var help = tour.key(keys.get(1).moved(leftPos, topPos), CatalystShopScreen::skin);
        if (help != null) addRenderableWidget(help);
        var footer = CatalystShopColumn.footer(shown, imageHeight, m);
        for (int i = 0; i < footer.size(); i++) {
            var spec = shown.footer().get(i);
            var b = push(spec.text(), footer.get(i), () -> act(spec.key()));
            b.active = spec.active();
            if (spec.key().equals(shown.primary())) b.primary(true);
            if (spec.hint() != null) b.setTooltip(Tooltip.create(Component.literal(spec.hint())));
        }
        door.place(leftPos, topPos);
    }

    /** Another page or product is shown: the last answer and the open lists go, and the page is laid out from its top. */
    private void fresh() {
        answer = "";
        refused = false;
        pickingSupport = pickingMetal = pickingAdditive = false;
        glassScroll.reset();
        rebuildWidgets();
    }

    private SkinButton push(String text, Rect at, Runnable run) {
        return addRenderableWidget(new SkinButton(leftPos + at.x(), topPos + at.y(), at.w(), at.h(), Component.literal(text), b -> run.run(), CatalystShopScreen::skin));
    }

    /** An entry: the draft's text, its edits read at once (the run in hand stops). */
    private AbstractWidget box(Column.Field f, Rect slot) {
        var box = new SkinField(font, slot.x(), slot.y(), slot.w(), slot.h(), Component.literal(f.label()), CatalystShopScreen::skin);
        box.setMaxLength(f.key().equals("name") ? CatalystDesign.LONGEST_NAME : 12);
        boolean counting = f.key().equals("count");
        box.setValue(counting ? count : draft.text(f.key()));
        box.setEditable(canEdit());
        box.setResponder(text -> {
            if (counting) {
                count = text;
                return;
            }
            if (text.equals(draft.text(f.key()))) return;
            draft.set(f.key(), text);
            edited();
        });
        String label = f.label().isEmpty() ? tr(CatalystShopColumn.KEY + "name") : f.label();
        box.setTooltip(Tooltip.create(Component.literal(f.hint() == null ? label : label + "\n" + f.hint())));
        return addRenderableWidget(box);
    }

    /** The draft changed: the run in hand stops, the last answer no longer speaks of it, and the draft is read again. */
    private void changed() {
        runner.cancel();
        answer = "";
        refused = false;
        check();
    }

    /** An entry changed: {@link #changed}, and the page is laid out again where its keys follow. */
    private void edited() {
        changed();
        if (!signature(shown()).equals(signature)) door.rebuildKeepingEntry(this, this::rebuildWidgets);
    }

    /** The adsorbent pages' keys: Close, a process, Run test and Make. A reader may pick a process and run its trial (it touches nothing). */
    private void actAdsorbent(String key) {
        if (key.equals("close")) {
            onClose();
            return;
        }
        if (key.startsWith("process:")) {
            if (!key.substring(8).equals(process().id())) {
                processId = key.substring(8);
                trials.cancel();
                glassScroll.reset();
            }
            answer = "";
            refused = false;
        } else if (key.equals("run")) trials.run(process());
        else if (key.equals("make") && canEdit()) {
            int items = items();
            if (items < 1) refuseCount();
            else press(() -> CatalystShopNetwork.sendMakeAdsorbent(menu.containerId, process().adsorbent(), items));
        }
        rebuildWidgets();
    }

    private void refuseCount() {
        answer = Component.translatable("message.icheme.catalyst_shop.count", count.trim()).getString();
        refused = true;
    }

    private void act(String key) {
        if (adsorbent()) {
            actAdsorbent(key);
            return;
        }
        // A reader may look and run the test (it touches nothing); every other key edits or asks the shop.
        if (!canEdit() && !key.equals("close") && !key.startsWith("feed:") && !key.equals("run")) return;
        boolean edit = true;
        if (key.equals("close")) {
            onClose();
            return;
        } else if (key.startsWith("form:")) draft.form = CatalystDesign.Form.valueOf(key.substring(5).toUpperCase(Locale.ROOT));
        else if (key.equals("supports")) {
            pickingSupport = !pickingSupport;
            edit = false;
        } else if (key.startsWith("support:")) {
            String id = key.substring(8);
            draft.support(id.equals("none") ? Optional.empty() : Optional.of(id));
            pickingSupport = false;
        } else if (key.equals("add_metal")) {
            pickingMetal = !pickingMetal;
            edit = false;
        } else if (key.startsWith("phase:")) {
            draft.addMetal(key.substring(6));
            pickingMetal = false;
        } else if (key.equals("add_additive")) {
            pickingAdditive = !pickingAdditive;
            edit = false;
        } else if (key.startsWith("additive:")) {
            draft.addAdditive(key.substring(9));
            pickingAdditive = false;
        } else if (key.startsWith("prep:")) draft.preparation = CatalystDesign.Preparation.valueOf(key.substring(5).toUpperCase(Locale.ROOT));
        else if (key.startsWith("delivery:")) draft.delivery = CatalystDesign.Delivery.valueOf(key.substring(9).toUpperCase(Locale.ROOT));
        else if (key.startsWith("load:")) {
            // A saved design into the draft: the shop's list as the menu last received it.
            int i = Integer.parseInt(key.substring(5));
            var saved = menu.designs();
            if (i < 0 || i >= saved.size()) return;
            draft.load(saved.get(i).design());
            draft.set("name", saved.get(i).name());
        } else if (key.startsWith("reference:")) {
            var reference = catalog().designs().get(key.substring(10));
            if (reference == null) return;
            draft.load(reference.design());
        }
        else {
            edit = false;
            switch (key) {
                case "copy" -> copy();
                case "save" -> {
                    if (valid != null) press(() -> CatalystShopNetwork.sendSave(menu.containerId, valid.name(), valid));
                }
                case "run" -> {
                    if (valid != null) runner.run(valid);
                }
                case "make" -> {
                    int items = items();
                    if (items < 1) refuseCount();
                    else if (valid != null) press(() -> CatalystShopNetwork.sendMake(menu.containerId, valid, items));
                }
                case "regenerate" -> press(() -> CatalystShopNetwork.sendRegenerate(menu.containerId));
                case "delete" -> {
                    String name = draft.text("name").trim();
                    if (menu.designs().stream().anyMatch(d -> d.name().equals(name))) press(() -> CatalystShopNetwork.sendDelete(menu.containerId, name));
                }
                default -> {
                    if (key.startsWith("feed:")) for (var f : CatalystTrial.Feed.values())
                        if (key.equals("feed:" + f.key)) feed = f;
                }
            }
        }
        if (edit) changed();
        rebuildWidgets();
    }

    /** The count typed on Make, 1 to {@link CatalystShopNetwork#MOST_MADE}; 0 where it is not such a whole number (the shop's own refusal text says so). */
    private int items() {
        try {
            int n = Integer.parseInt(count.trim());
            return n >= 1 && n <= CatalystShopNetwork.MOST_MADE ? n : 0;
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** Copy from item: into the draft, the design of the first catalyst that carries one, in the player's hands, then in the input slot. */
    private void copy() {
        var player = minecraft == null ? null : minecraft.player;
        if (player != null) for (var stack : List.of(player.getMainHandItem(), player.getOffhandItem(), menu.getSlot(0).getItem())) {
            var design = stack.get(ModItems.CATALYST_DESIGN.get());
            if (design == null) continue;
            draft.load(design);
            changed();
            return;
        }
        answer = tr(CatalystShopColumn.KEY + "copy.none");
        refused = true;
    }

    /** A press sent: the page waits until the shop's answer reaches the menu. */
    private void press(Runnable send) {
        seen = menu.answer();
        waiting = true;
        answer = "";
        toEnd = page.slots();
        send.run();
    }

    private String signature(CatalystShopColumn.Shown shown) {
        var out = new StringBuilder().append(product).append(page).append(canEdit()).append(showGlass).append(menu.designsReceived()).append(imageWidth).append('x').append(imageHeight);
        var area = CatalystShopColumn.area(page, imageWidth, imageHeight);
        for (var p : Column.place(doorRows(shown), area.x(), area.y(), CatalystShopColumn.width(area), GuiCanvas.measure(font), Column.Metrics.COMPACT).rows()) {
            if (p.row() instanceof Column.Buttons b)
                for (var spec : b.buttons()) out.append('|').append(spec.key()).append(spec.active()).append(spec.latched()).append(p.slots().get(spec.key()));
            if (p.row() instanceof Column.Selector s) out.append('|').append(s.key()).append(s.on().latched()).append(s.off().active()).append(p.slots().get(s.key()));
            if (p.row() instanceof Column.Field f) out.append('|').append(f.key()).append(p.slots().get(f.key()));
            if (p.row() instanceof Column.Wide w) out.append('|').append(w.key()).append(p.slots().get(w.key()));
            if (p.row() instanceof Column.Setting s) out.append('|').append(s.key()).append(p.slots().get(s.key()));
        }
        for (var spec : shown.footer()) out.append('#').append(spec.key()).append(spec.active());
        return out.toString();
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        var now = menu.answer();
        if (now != null && now != seen) {
            seen = now;
            waiting = false;
            refused = !now.ok();
            answer = Component.translatable("message.icheme.catalyst_shop." + now.key(), now.detail()).getString();
            toEnd = page.slots();
        }
        if (toEnd || !signature(shown()).equals(signature)) door.rebuildKeepingEntry(this, this::rebuildWidgets);
    }

    @Override
    public void removed() {
        left = draft;
        leftProduct = product;
        leftProcess = processId;
        // A tour's Show me opens the guide over this screen and comes back: the tester lives on.
        if (!tour.presenting()) {
            runner.close();
            trials.close();
        }
        super.removed();
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        door.place(leftPos, topPos);
        hovered = null;
        // An open tour takes the pointer: the page under it shows no hover.
        int px = tour.pointer(mouseX), py = tour.pointer(mouseY);
        GuiCanvas.of(g, font).batch(() -> super.render(g, px, py, partialTick));
        if (!tour.isOpen()) renderTooltip(g, px, py);
        DoorInput.overlay(this, g, font, tour, hovered, mouseX, mouseY);
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        var skin = skin();
        var canvas = new GuiCanvas(g, font, leftPos, topPos);
        g.pose().pushPose();
        g.pose().translate(leftPos, topPos, 0);
        skin.page(canvas, new Rect(0, 0, imageWidth, imageHeight));
        if (page.slots()) {
            skin.group(canvas, new Rect(CatalystShopGeometry.INPUT_X, CatalystShopGeometry.TOP, CatalystShopGeometry.GROUP_WIDTH, CatalystShopGeometry.GROUP_HEIGHT),
                    List.of(tr(CatalystShopColumn.KEY + "input")));
            skin.group(canvas, new Rect(CatalystShopGeometry.OUTPUT_X, CatalystShopGeometry.TOP, CatalystShopGeometry.GROUP_WIDTH, CatalystShopGeometry.GROUP_HEIGHT),
                    List.of(tr(CatalystShopColumn.KEY + "output")));
            for (int i = 0; i < CatalystShopMenu.SHOP_SLOTS + CatalystShopMenu.PLAYER_SLOTS; i++)
                skin.slot(canvas, new Rect(CatalystShopGeometry.x(i), CatalystShopGeometry.y(i), CatalystShopGeometry.SLOT, CatalystShopGeometry.SLOT));
        } else if (glassShown()) skin.well(canvas, CatalystShopColumn.glass(imageWidth, imageHeight));
        g.pose().popPose();
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        var skin = skin();
        var canvas = new GuiCanvas(g, font, leftPos, topPos);
        int hx = mouseX - leftPos, hy = mouseY - topPos;
        skin.title(canvas, TitleStrip.TITLE_X, TitleStrip.TITLE_Y, strip().kind());
        if (page.slots()) {
            skin.text(canvas, tr(CatalystShopColumn.KEY + "inventory"), CatalystShopGeometry.INPUT_X + 2, CatalystShopGeometry.INVENTORY, Palette.MUTED);
            skin.vDivider(canvas, CatalystShopColumn.CONTROLS_X - 5, CatalystShopGeometry.TOP, imageHeight - 40);
        } else {
            var display = CatalystShopColumn.display(imageWidth);
            var message = message();
            String shown = font.plainSubstrByWidth(message.text(), display.w());
            skin.status(canvas, display, shown, message.warns() ? Palette.WARN : Palette.MUTED);
            if (display.contains(hx, hy) && shown.length() < message.text().length()) hovered = message.text();
            var glass = CatalystShopColumn.glass(imageWidth, imageHeight);
            if (!CatalystShopColumn.compact(imageWidth)) skin.vDivider(canvas, glass.x() - 2, FluidGuiLayout.DOOR_TOP, imageHeight - FluidGuiLayout.DOOR_FOOT);
            if (glassShown()) drawGlass(canvas, glass);
        }
        skin.hDivider(canvas, 8, imageWidth - 8, imageHeight - 35);
        door.place(doorRows(shown()), GuiCanvas.measure(font));
        String hint = door.draw(canvas, skin, hx, hy);
        if (hint != null) hovered = hint;
    }

    /** The glass: the pellet, its pore and its table on Design; the feeds' entries on Test; the table scrolls under the bar. */
    private void drawGlass(GuiCanvas canvas, Rect glass) {
        var t = (com.wormzjl.icheme.client.gui.common.HeatControlColumn.Texts) CatalystShopScreen::tr;
        var inside = new Rect(glass.x() + 1, glass.y() + 1, glass.w() - 2 - ScrollView.BAR, glass.h() - 2);
        canvas.batch(() -> {
            if (adsorbent()) drawIsotherms(canvas, inside, glass.right() - ScrollView.BAR - 1, t);
            else if (page == CatalystShopColumn.Page.DESIGN) {
                if (pellet == null) return;
                var reference = catalog().designs().get(CatalystItem.REFERENCE);
                var results = runner.results();
                double reach = Double.NaN;
                if (results != null && results.design().equals(pellet.design())
                        && results.outcomes().get(CatalystTrial.Feed.ATMOSPHERIC_RESIDUE.ordinal()) instanceof CatalystTrial.Tested d)
                    reach = d.effectiveness();
                var in = PelletGlass.of(pellet, reference == null ? null : Pellet.of(reference.design(), catalog()), reach, t);
                PelletGlass.drawings(canvas, PelletGlass.drawings(inside), in);
                var table = PelletGlass.table(inside);
                int h = PelletGlass.table(canvas, table, in, 0, false);
                glassScroll.layout(table, glass.right() - ScrollView.BAR - 1, h);
                canvas.clip(table);
                PelletGlass.table(canvas, table, in, glassScroll.offset(), true);
                canvas.unclip();
            } else {
                var results = runner.results();
                var outcomes = results != null && valid != null && results.design().equals(valid) ? results.outcomes() : null;
                var entries = PelletGlass.entries(outcomes, outcomes != null && results.running(), outcomes == null ? "" : results.broken(), t);
                int h = PelletGlass.test(canvas, inside, entries, 0, false);
                glassScroll.layout(inside, glass.right() - ScrollView.BAR - 1, h);
                canvas.clip(inside);
                PelletGlass.test(canvas, inside, entries, glassScroll.offset(), true);
                canvas.unclip();
            }
            glassScroll.drawBar(canvas, skin());
        });
    }

    /** The adsorbent's glass: its isotherms and gases on Design, its trial's entries on Test; the whole glass scrolls. */
    private void drawIsotherms(GuiCanvas canvas, Rect inside, int bar, com.wormzjl.icheme.client.gui.common.HeatControlColumn.Texts t) {
        var process = process();
        java.util.function.IntUnaryOperator draw;
        if (page == CatalystShopColumn.Page.DESIGN) {
            if (isotherms == null || !isothermsOf.equals(process)) {
                isotherms = IsothermGlass.of(process, adsorbent(process), CatalystShopScreen::gas, t);
                isothermsOf = process;
            }
            var in = isotherms;
            draw = dy -> IsothermGlass.design(canvas, inside, in, Math.max(0, dy), dy >= 0);
        } else {
            var results = trials.results();
            var own = results != null && results.process().equals(process) ? results : null;
            var entries = IsothermGlass.test(process, own == null ? null : own.outcomes(), own != null && own.running(), own == null ? "" : own.broken(), CatalystShopScreen::gas, t);
            draw = dy -> PelletGlass.test(canvas, inside, entries, Math.max(0, dy), dy >= 0);
        }
        glassScroll.layout(inside, bar, draw.applyAsInt(-1));
        canvas.clip(inside);
        draw.applyAsInt(glassScroll.offset());
        canvas.unclip();
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (DoorInput.press(this, font, tour, door, x, y, leftPos, topPos, button)) return true;
        if (glassShown() && glassScroll.press(x - leftPos, y - topPos, button)) return true;
        var action = door.action(x - leftPos, y - topPos);
        if (action != null) {
            act(action);
            return true;
        }
        return super.mouseClicked(x, y, button);
    }

    @Override
    public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        return door.drag(y - topPos) || glassScroll.drag(y - topPos) || super.mouseDragged(x, y, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        door.release();
        glassScroll.release();
        return super.mouseReleased(x, y, button);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        return DoorInput.wheel(tour, door, x, y, leftPos, topPos, vertical) || glassShown() && glassScroll.wheel(x - leftPos, y - topPos, vertical)
                || super.mouseScrolled(x, y, horizontal, vertical);
    }

    @Override
    public boolean charTyped(char c, int modifiers) {
        return tour.isOpen() || super.charTyped(c, modifiers);
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (tour.keyPressed(key)) return true;
        if (ProcessUi.textKeyPressed(this, key, scan, modifiers)) return true;
        return super.keyPressed(key, scan, modifiers);
    }
}
