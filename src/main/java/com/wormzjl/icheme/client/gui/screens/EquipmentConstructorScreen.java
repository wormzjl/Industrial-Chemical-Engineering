package com.wormzjl.icheme.client.gui.screens;

import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.client.ClientConfig;
import com.wormzjl.icheme.client.EquipmentGhost;
import com.wormzjl.icheme.client.gui.common.ColumnDiagram;
import com.wormzjl.icheme.client.gui.common.ConstructorColumn;
import com.wormzjl.icheme.client.gui.common.ConstructorColumn.Category;
import com.wormzjl.icheme.client.gui.common.ConstructorColumn.Equipment;
import com.wormzjl.icheme.client.gui.common.DialogColumns;
import com.wormzjl.icheme.client.gui.common.PaintSwatch;
import com.wormzjl.icheme.client.gui.common.ProcessUi;
import com.wormzjl.icheme.client.gui.common.ScreenTours;
import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.DoorInput;
import com.wormzjl.icheme.client.gui.common.kit.GuiCanvas;
import com.wormzjl.icheme.client.gui.common.kit.KitDoor;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.common.kit.Skin;
import com.wormzjl.icheme.client.gui.common.kit.SkinButton;
import com.wormzjl.icheme.client.gui.common.kit.SkinField;
import com.wormzjl.icheme.client.gui.screens.inventory.ColumnTemplates;
import com.wormzjl.icheme.client.gui.tutorial.TourHost;
import com.wormzjl.icheme.network.EquipmentNetwork;
import com.wormzjl.icheme.science.equipment.ColumnDesign;
import com.wormzjl.icheme.science.equipment.ColumnTrays;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.EquipmentShape.ExchangerBypass;
import com.wormzjl.icheme.science.equipment.MachineDuty;
import com.wormzjl.icheme.science.equipment.Paint;
import com.wormzjl.icheme.science.equipment.SentDesign;
import com.wormzjl.icheme.science.equipment.ProcessUnit;
import com.wormzjl.icheme.science.equipment.ShapeRasterizer;
import com.wormzjl.icheme.science.equipment.TurbineExhaustLayout;
import com.wormzjl.icheme.science.equipment.UnitDesign;
import com.wormzjl.icheme.science.equipment.VesselPlacement;
import com.wormzjl.icheme.science.tutorial.equipment.EquipmentInfo;
import com.wormzjl.icheme.world.level.block.EquipmentDeconstruction;
import com.wormzjl.icheme.world.level.block.EquipmentStructure;
import com.wormzjl.icheme.world.level.block.entity.EquipmentConstructorBlockEntity;
import com.wormzjl.icheme.world.level.block.entity.EquipmentConstructorBlockEntity.Design;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.function.IntUnaryOperator;
import java.util.function.UnaryOperator;

import static com.wormzjl.icheme.science.equipment.UnitDesign.number;

/**
 * The equipment constructor's screen: first what to build (a vertical drum, a horizontal drum, a distillation column, or
 * a unit: a heat exchanger, a kettle reboiler, an air cooler bay, a steam ejector, a centrifugal pump, a reciprocating
 * compressor, a vertical or a cabin heater; owner requests 2026-10-16 and 2026-10-17), then its
 * design, on a panel door at the left beside the world and the vessel's ghost; a drum's side connections and every kind's
 * paint have pages of their own (owner requests 2026-10-16). It edits a local draft; the server receives the design when
 * the screen closes, or with a build request on Build. A column is imported whole (its diameter, trays, feed, draws,
 * pumparounds, steam and components) from a design the nearest process simulator holds and built from it only
 * (batch 2026-10-26-multi-machine-framework), or made from a column template on its Templates page (the calculator's
 * library: the bundled templates and the player's own, {@link ColumnTemplates}; owner request 2026-10-28); its
 * schematic is the calculator's ({@link ColumnDiagram}), on the HMI glass beside the world. Import, on the choice page and a
 * column's design page, lists the designs the nearest process simulator holds (its column door's saved design, then what Send to block stored; batch
 * 2026-11-02-process-simulator, S5) and lands the chosen one on the draft: its form, sizes and type; the place and paint stay the
 * player's. A bottom outlet leaving through a skirt turns to the sides its form allows (owner request
 * 2026-10-25, {@link EquipmentShape#outlets}): a standing drum's on its Nozzles page, a trickle-bed reactor's on its
 * design page. A column's side nozzles take their sides by themselves; its Nozzles page turns any of them to a side
 * the player picks (finding F3, owner decision 2026-10-27).
 *
 * <p>The door draws through the GUI kit in the client's theme (batch 2026-10-28-gui-toolkit, GUI_REVIEW.md order 3): each
 * page's rows come from {@link ConstructorColumn}; the settings' steppers, the selectors and the push buttons are kept at
 * their slots ({@link KitDoor}), the texts and values placed again each frame. An edit that changes what a widget shows
 * or where it stands rebuilds the page.
 */
public final class EquipmentConstructorScreen extends Screen {
    /** The screen's pages: what to build, its design, a drum's side connections, a column's side nozzles, the paint, a column's templates and a simulator's designs. */
    private enum Page {
        CHOOSE, DESIGN, PAINT, TEMPLATES, IMPORTS
    }

    /** The schematic's width on its glass: the steam lines (90 pixels left of the axis) to the draw marks (39 right of it), and margins. */
    private static final int STRIP = 140;
    private static final String KEY = "gui.icheme." + ConstructorColumn.KEY;

    private final BlockPos position;
    private final Direction facing;
    private Design saved;
    /** The design's name (N1), which only an import sets; the built structure takes it. */
    private String name = com.wormzjl.icheme.science.equipment.DeviceName.NONE;
    /** The screen opens on the choice page. */
    private Page page = Page.CHOOSE;
    /** The group the choice page shows: the current kind's until another is picked, again so each time the page opens. */
    private @Nullable Category category;
    private VesselPlacement.Form form;
    /** The diameter (a unit's size), always on its kind's grid: 0.5 m steps for a vessel ({@link UnitDesign#snap} for a unit). */
    private double diameter;
    private int tangentLength, support, forward, right, up;
    /** A machine's design point, which its sizes follow ({@link UnitDesign#size}); {@link MachineDuty#NONE} for another form. */
    private MachineDuty duty;
    private com.wormzjl.icheme.science.equipment.ExchangerType exchangerType;
    private ExchangerBypass exchangerBypass;
    /** A kettle's service (shape fields 20, plan 3.10): kept across form switches; only a kettle builds it. */
    private EquipmentShape.Service service = EquipmentShape.Service.REBOILER;
    /** A desalter's operating pressure's step, Pa. */
    private static final double PRESSURE_STEP = 5e4;
    /** A desalter's operating pressure, Pa absolute (D0); 0: the start value, {@link EquipmentShape#DEFAULT_OPERATING_PRESSURE}. */
    private double operatingPressure;
    /** A batch still's heater, condenser and stages (W6); the default for another form. */
    private com.wormzjl.icheme.science.equipment.BatchStillOptions still=com.wormzjl.icheme.science.equipment.BatchStillOptions.DEFAULT;
    /** The material of construction (shape fields 13): kept across pages and form switches; a form without a fluid device builds carbon steel. */
    private com.wormzjl.icheme.science.integrity.Metallurgy material = com.wormzjl.icheme.science.integrity.Metallurgy.CARBON_STEEL;
    private ColumnTrays trays;
    /** The column design imported from a column calculator, the only one a column is built from (plan 2026-10-26, section 4.5); null before an import. */
    private @Nullable ColumnDesign column;
    /** The imported trickle bed's design (S1.6): only an import sets it, and the screen states no zones by hand. */
    private com.wormzjl.icheme.science.reactor.@Nullable ReactorDesign reactor;
    /** A drum's side connections, fitted to the drum ({@link #fitConnections}), and the one the page edits. */
    private final List<EquipmentShape.Connection> connections = new ArrayList<>();
    /** The drum's diameter, length, support and orientation the connections were last fitted to. */
    private @Nullable List<Double> fittedFor;
    /** The default connections of the drum {@link #fittedFor} describes: while the player's are these, they follow the design. */
    private List<EquipmentShape.Connection> defaults = List.of();
    private int selected;
    /** A column's side nozzles the player turned ({@link Design#turns}), and the one its Nozzles page shows, in placing order. */
    private final List<ColumnTrays.Turn> turns = new ArrayList<>();
    private int nozzle;
    /** The paint, and the channel the paint page edits ({@link Paint#BODY} or {@link Paint#STRUCTURE}). */
    private Paint paint;
    private @Nullable UUID paintPlayer;
    /**
     * The colours the player chose, here or on an earlier design ({@link ClientConfig#equipmentPaint}): every form keeps them.
     * Null: a design takes its form's default colours.
     */
    private @Nullable Paint ownPaint;
    private boolean paintEdited;
    /** An air cooler's bays in parallel and in series, kept for the other kinds. */
    private ProcessUnit.Bank bank;
    private com.wormzjl.icheme.science.equipment.TowerBank towerBank;
    /** Whether a lying drum has a boot, the player's choice kept for the other forms ({@link #hasBoot}). */
    private boolean boot;
    /** Whether a drum has a demister (shape fields 14): the player's choice, kept for the other forms; only a drum builds it. */
    private boolean demister;
    /** The bottom outlet's quarter turns from the front, the player's choice kept for the other forms ({@link #outlet()}). */
    private int outlet;
    private int channel = Paint.BODY;
    /** The door's column: its view, its kept widgets, its hover. */
    private final KitDoor door = new KitDoor();
    private @Nullable EditBox custom;
    private @Nullable SkinButton build;
    /** What the page's widgets showed and where they stood at the last rebuild ({@link #signature}). */
    private List<String> built = List.of();
    /** The hint under the pointer this frame, drawn after the widgets. */
    private @Nullable String hovered;
    /** The page's help tour (batch 2026-11-12-tutorial-system, P6), opened by the ? key left of Change or Back. */
    private final TourHost tour = new TourHost(() -> tourPage().page(), this::anchor)
            .withRelatedPage(() -> page == Page.DESIGN ? EquipmentInfo.itemId(form.kind()) : null);

    /** The page as its tour names it: a column's design page has its own (ScreenTours.Constructor). */
    private ScreenTours.Constructor tourPage() {
        return switch (page) {
            case CHOOSE -> ScreenTours.Constructor.CHOOSE;
            case DESIGN -> form.column() ? ScreenTours.Constructor.DESIGN_COLUMN : ScreenTours.Constructor.DESIGN;
            case PAINT -> ScreenTours.Constructor.PAINT;
            case TEMPLATES -> ScreenTours.Constructor.TEMPLATES;
            case IMPORTS -> ScreenTours.Constructor.IMPORTS;
        };
    }

    /** A tour's anchor on the screen: the title, Change or Back, the message display, the footer's keys, a column's schematic (ScreenTours.constructor), else a door row's widget or group. */
    private @Nullable Rect anchor(String key, boolean reveal) {
        var m = GuiCanvas.measure(font);
        var frame = ScreenTours.constructor(width, height, tourPage(), shownTitle(m), m, panel());
        return com.wormzjl.icheme.client.gui.tutorial.TourHost.resolve(frame.get(key), door, key, reveal, EquipmentConstructorScreen::tr, 0, 0);
    }

    /** The title the plate shows: the constructor's on the choice page (its short form where the ? key leaves no room), else the design's kind with its name. */
    private String shownTitle(com.wormzjl.icheme.client.gui.common.kit.Measure m) {
        var equipment = Equipment.of(form);
        return page == Page.CHOOSE ? ConstructorColumn.title(this.title.getString(), tr(ConstructorColumn.KEY + "title_short"), m)
                : ConstructorColumn.title(name, tr(ConstructorColumn.KEY + "equipment." + equipment.key()), tr(ConstructorColumn.KEY + "equipment." + equipment.key() + ".short"), m,
                (n, kind) -> Component.translatable("gui.icheme.device.named", n, kind).getString());
    }
    private ShapeRasterizer.Layout layout;
    private static long nextDesignRequest;
    private long listRequest, lastImport;
    private @Nullable Design predictedImport, beforeImport;
    /** Why the last import brought no design, on the status line until the next edit; null otherwise. */
    private @Nullable Component refused;
    /** The column templates the Templates page lists, read again each time it opens. */
    private ColumnTemplates.Library templates = new ColumnTemplates.Library(List.of(), 0);
    /** The designs the Import page lists, as the server last answered. */
    private List<SentDesign> imports = List.of();
    private record Target(BlockPos origin, int shape) {
        static @Nullable Target of(@Nullable EquipmentStructure.Vessel vessel) {
            return vessel == null ? null : new Target(vessel.origin(), EquipmentDeconstruction.stamp(vessel));
        }
    }

    private record Maintenance(Target target, boolean removal) {}
    private final Map<Long, Maintenance> maintenance = new LinkedHashMap<>();
    /** The structure whose state was last asked for (its origin and stamp), and its answer: the worst used wall allowance (NaN while unknown) and its words. */
    private @Nullable Target stateAsked;
    private long stateRequest;
    private double stateUsed = Double.NaN;
    private String stateWords = "";
    private int targetAge;
    private @Nullable com.wormzjl.icheme.world.level.block.EquipmentStructure.Vessel removalTarget;
    private @Nullable Component deconstructionMessage;
    private boolean deconstructionFailed;

    private boolean sent;

    public EquipmentConstructorScreen(BlockPos position, Direction facing, Design design) {
        super(Component.translatable("block.icheme.equipment_constructor"));
        this.position = position.immutable();
        this.facing = facing;
        load(design);
    }

    private void load(Design design) {
        saved = design;
        name = design.name();
        form = design.form();
        column = design.column();
        reactor = design.reactor();
        diameter = design.diameter();
        tangentLength = design.tangentLength();
        duty = design.duty();
        exchangerType=design.exchangerType();
        exchangerBypass = design.exchangerBypass();
        operatingPressure = design.operatingPressure();
        service = design.service();
        still=design.still();
        material = design.material();
        boot = design.boot();
        demister = design.demister();
        outlet = design.outlet();
        support = Math.max(design.support(), minimumSupport());
        forward = design.placement().forward();
        right = design.placement().right();
        up = design.placement().up();
        trays = design.trays();
        connections.clear();
        connections.addAll(design.connections());
        selected = 0;
        turns.clear();
        turns.addAll(design.turns());
        nozzle = 0;
        paint = ownPaint != null ? ownPaint : design.paint();
        bank = design.bank();towerBank=design.towerBank();
        followReactor();
        serviceSizes();
        fitConnections();
        layout = ShapeRasterizer.layout(design().shape(facing));
    }

    /** The constructor this screen designs for. */
    public BlockPos position() {
        return position;
    }

    /** The draft; always valid, because every stepper is clamped to the bounds of its parameter. */
    public Design design() {
        return new Design(diameter, tangentLength, form, support, new VesselPlacement(forward, right, up), trays, List.copyOf(connections), paint, bank, hasBoot(), outlet(),
                column, List.copyOf(turns), towerBank, name, duty,exchangerType,still,material,demister,exchangerBypass,operatingPressure,service,reactor);
    }

    private static Skin skin() {
        return ClientConfig.skin();
    }

    private static String tr(String key, Object... args) {
        return Component.translatable("gui.icheme." + key, args).getString();
    }

    /** The trays the column form shows and builds: the imported design's, else the constructor's own (which build nothing). */
    private ColumnTrays shownTrays() {
        return column != null ? column.trays() : trays;
    }

    /**
     * An imported trickle bed takes its design's diameter and a bed a zone (S1.6), as an imported column keeps its own: the shape
     * is built from the design, so the draft's sizes, its outlets and the page follow it.
     */
    private void followReactor() {
        if (form.kind() != EquipmentShape.Kind.TRICKLE_BED_REACTOR || reactor == null) return;
        diameter = reactor.diameterMetres();
        tangentLength = reactor.zones().size();
    }

    /** An imported trickle bed's zones as the design page shows them, top first (S1.6); none for any other draft. */
    private List<ConstructorColumn.Zone> statedZones() {
        if (form.kind() != EquipmentShape.Kind.TRICKLE_BED_REACTOR || reactor == null) return List.of();
        var out = new ArrayList<ConstructorColumn.Zone>();
        for (var zone : reactor.zones()) out.add(new ConstructorColumn.Zone(zone.heightMetres(), reactor.area() * zone.heightMetres()));
        return out;
    }

    /** Whether the draft has a boot: a lying drum's, where it has room for one. */
    private boolean hasBoot() {
        return boot && form.kind() == EquipmentShape.Kind.DRUM && form.orientation().horizontal() && EquipmentShape.bootFor(diameter, tangentLength) != null;
    }

    /** The sides the draft's bottom outlet may face, as bits ({@link EquipmentShape#outlets}): the front only but on a standing drum or a trickle-bed reactor. */
    private int outlets() {
        return form.column() ? 1 : EquipmentShape.outlets(form.kind(), diameter, tangentLength, form.orientation(), support);
    }

    /** The draft's bottom outlet turns: the player's where the form turns it that way, else the front. */
    private int outlet() {
        return (outlets() >> outlet & 1) != 0 ? outlet : 0;
    }

    /** Each side's word ({@link EquipmentShape#side}) as seen from the constructor: a connection's, a side nozzle's or the bottom outlet's. */
    private List<String> words() {
        var out = new ArrayList<String>();
        for (int side = 0; side < EquipmentShape.CONNECTION_SIDES; side++) {
            int[] s = EquipmentShape.side(side);
            out.add(toward(s[0], s[1]));
        }
        return out;
    }

    /** The draft's drum with no side connections, which fitting and adding them place around. */
    private EquipmentShape template() {
        return EquipmentShape.drum(diameter, tangentLength, form.orientation(), front(), support, List.of(), hasBoot(), outlet());
    }

    /** The vessel the draft would build, for the ghost; null on the choice page and once the constructor is gone. */
    public @Nullable EquipmentStructure.Vessel vessel() {
        var constructor = constructor();
        return constructor != null && page != Page.CHOOSE ? constructor.vessel(design()) : null;
    }

    /**
     * Fits a drum's side connections to its design once its size, support, form or boot changed ({@link EquipmentShape#fit}):
     * connections the player has not changed from the drum's defaults become the new design's defaults (owner report
     * 2026-10-25: a lying drum lengthened kept its inlet mid-shell instead of near its far head); others each stay where
     * they meet nothing, or move to the nearest free place. Moving one on the Nozzles page changes no size, so the player
     * may still put it where it clashes and read the status. A column or a unit keeps them for when it is a drum again.
     */
    private void fitConnections() {
        if (form.kind() != EquipmentShape.Kind.DRUM) return;
        var drum = List.of(diameter, (double) tangentLength, (double) support, (double) form.orientation().ordinal(), hasBoot() ? 1.0 : 0, (double) outlet());
        if (drum.equals(fittedFor)) return;
        boolean untouched = fittedFor != null && connections.equals(defaults);
        fittedFor = drum;
        defaults = EquipmentShape.defaultConnections(diameter, tangentLength, form.orientation(), support, hasBoot(), outlet());
        var fitted = untouched ? defaults : EquipmentShape.fit(connections, template());
        connections.clear();
        connections.addAll(fitted);
        selected = clamp(selected, 0, Math.max(0, connections.size() - 1));
    }

    private @Nullable EquipmentConstructorBlockEntity constructor() {
        return minecraft != null && minecraft.level != null && minecraft.level.getBlockEntity(position) instanceof EquipmentConstructorBlockEntity constructor ? constructor : null;
    }

    // ---- The pages ----

    /** The page's rows, footer and message display as the builder makes them from the draft. */
    private ConstructorColumn.Page panel() {
        var panel = switch (page) {
            case CHOOSE -> ConstructorColumn.choose(category != null ? category : Equipment.of(form).category, Equipment.of(form), EquipmentNetwork.IMPORT_REACH, EquipmentConstructorScreen::tr);
            case DESIGN -> ConstructorColumn.design(new ConstructorColumn.Design(form, diameter, tangentLength, support, forward, right, up, bank,
                    form.column() ? new ConstructorColumn.Imported(column != null ? column.diameter() : diameter, shownTrays().count(), shownTrays().absorber() ? 0 : shownTrays().feed() + 1) : null,
                    new ConstructorColumn.Outlet(outlets(), outlet(), words()), EquipmentNetwork.IMPORT_REACH,towerBank,duty,exchangerType,still,material,exchangerBypass,
                    form.kind() == EquipmentShape.Kind.DESALTER ? design().desalterPressure() : 0,
                    form.kind() == EquipmentShape.Kind.KETTLE ? service : EquipmentShape.Service.REBOILER, statedZones()),
                    !form.designed()&&!form.column()?connectionInput():null,form.column()?nozzleInput():null,EquipmentConstructorScreen::tr);
            case PAINT -> ConstructorColumn.paint(channel, EquipmentConstructorScreen::tr);
            case TEMPLATES -> ConstructorColumn.templates(templateKeys(), templates.unreadable(), EquipmentConstructorScreen::tr);
            case IMPORTS -> ConstructorColumn.imports(importKeys(), listRequest != 0,
                    refused == null ? null : refused.getString(), EquipmentConstructorScreen::tr);
        };
        if (page != Page.CHOOSE && page != Page.DESIGN) return panel;
        String target = null, at = "";
        int cells = 0;
        if (removalTarget != null) {
            var shape = removalTarget.shape();
            target = tr("vessel.title." + shape.kind().name().toLowerCase(Locale.ROOT));
            var shell = ShapeRasterizer.layout(shape).controller();
            if (minecraft.level.getBlockEntity(removalTarget.origin().offset(shell.x(), shell.y(), shell.z())) instanceof com.wormzjl.icheme.world.level.block.entity.EquipmentShellBlockEntity entity && !entity.name().isEmpty())
                target = entity.name() + " · " + target;
            at = removalTarget.origin().toShortString();
            var layout = ShapeRasterizer.layout(shape);
            cells = layout.shell().size() + layout.interior().size();
        }
        var pending = pendingMaintenance();
        String message = pending != null ? tr(pending.removal() ? ConstructorColumn.KEY + "deconstruct.pending" : ConstructorColumn.KEY + "repair.pending")
                : deconstructionMessage != null ? deconstructionMessage.getString() : null;
        return ConstructorColumn.withRemoval(panel, new ConstructorColumn.Removal(target, at, cells, pending != null && pending.removal(),
                message, pending == null && deconstructionFailed, stateUsed, stateWords), EquipmentConstructorScreen::tr);
    }

    private ConstructorColumn.Connections connectionInput(){
        var c=connections.isEmpty()?null:connection();int[] stations=stations();
        return new ConstructorColumn.Connections(connections.size(),selected,c!=null?c.side():0,words(),c!=null?number(c.station()+.5):"",form.orientation().horizontal(),c!=null?c.offset():0,
                c!=null&&c.offset()!=0?toward(c.across(),Integer.signum(c.offset())):null,connections.size()<EquipmentShape.MAX_CONNECTIONS&&stations[0]<=stations[1],EquipmentShape.bootFor(diameter,tangentLength)!=null,hasBoot(),new ConstructorColumn.Outlet(outlets(),outlet(),words()),demister);
    }
    private ConstructorColumn.Nozzles nozzleInput(){
        var sides=sideNozzles();nozzle=clamp(nozzle,0,Math.max(0,sides.size()-1));ConstructorColumn.Nozzle shown=null;
        if(!sides.isEmpty()){var n=sides.get(nozzle);shown=new ConstructorColumn.Nozzle(n.role().name().toLowerCase(Locale.ROOT),n.index(),n.placed(),n.placed()?number(n.nozzle().base()[1]):"-",place(n).where(),n.turned(),n.side(),n.home());}
        return new ConstructorColumn.Nozzles(sides.size(),nozzle,shown,words(),(int)sides.stream().filter(ColumnDesign.SideNozzle::turned).count());
    }

    /** The templates as their page lists them: a name cut to its key (its hover says it whole), whether it builds a column and why not. */
    private List<ConstructorColumn.Template> templateKeys() {
        var m = GuiCanvas.measure(font);
        var out = new ArrayList<ConstructorColumn.Template>();
        String k = ConstructorColumn.KEY;
        for (var template : templates.templates()) {
            String hint = template.usable() ? tr(k + (template.bundled() ? "template.bundled" : "template.own"), template.name())
                    : tr(k + "template.unusable", template.name(), template.problem());
            out.add(new ConstructorColumn.Template(m.cut(template.name(), ConstructorColumn.WIDTH - 12), template.usable(), hint));
        }
        return out;
    }

    /** The designs as the Import page lists them ({@link ConstructorColumn#listed}): a name and count whole (brief 16: it wraps beside its mark), its hover whole. */
    private List<ConstructorColumn.Listed> importKeys() {
        var out = new ArrayList<ConstructorColumn.Listed>();
        for (var sent : imports) out.add(ConstructorColumn.listed(sent, EquipmentConstructorScreen::tr));
        return out;
    }

    @Override
    protected void init() {

        updateRemovalTarget();
        if (paintPlayer == null && minecraft.player != null) {
            paintPlayer = minecraft.player.getUUID();
            ownPaint = ClientConfig.equipmentPaint(paintPlayer, null);
            if (ownPaint != null) paint = ownPaint;
            follow();
        }
        build = null;
        custom = null;
        var m = GuiCanvas.measure(font);
        var shown = panel();
        door.layout(shown.area(height), shown.rows(), m);
        door.keep(this::box, (spec, slot) -> addRenderableWidget(SkinButton.of(spec, slot, this::act, EquipmentConstructorScreen::skin)));
        // The palette in the Paint group's gap: each swatch outlined while it is the edited colour.
        if (page == Page.PAINT) {
            var swatches = DialogColumns.palette(door.column(), Paint.PALETTE.size());
            for (int i = 0; i < swatches.size(); i++) {
                var slot = swatches.get(i);
                var swatch = new PaintSwatch(slot.x(), slot.y(), Paint.PALETTE.get(i), () -> paint.colour(channel), this::colour);
                swatch.setWidth(slot.w());
                door.keep(addRenderableWidget(swatch), slot);
            }
        }
        // The footer's push buttons, Build the primary one; Change (the design page) or Back (the choice page) beside the title.
        var footer = ConstructorColumn.footer(height, shown.footer().size());
        for (int i = 0; i < shown.footer().size(); i++) {
            var spec = shown.footer().get(i);
            var button = addRenderableWidget(SkinButton.of(spec, footer.get(i), this::act, EquipmentConstructorScreen::skin));
            if (spec.key().equals("build")) build = button.primary(true);
        }
        if (page == Page.DESIGN || page == Page.CHOOSE || page == Page.TEMPLATES || page == Page.IMPORTS) {
            String key = page == Page.DESIGN ? "change" : "back";
            var spec = new Column.Button(key, tr(ConstructorColumn.KEY + key), true, tr(ConstructorColumn.KEY + key + ".hint"));
            addRenderableWidget(SkinButton.of(spec, ConstructorColumn.TITLE_KEY, this::act, EquipmentConstructorScreen::skin));
        }
        if (build != null) build.active = buildable();
        var help = tour.key(ScreenTours.CONSTRUCTOR_HELP, EquipmentConstructorScreen::skin);
        if (help != null) addRenderableWidget(help);
        built = signature(shown);
        door.place(0, 0);
    }

    /** The custom colour's LCD entry: the edited channel's colour as RRGGBB, painting it once six digits are typed. */
    private AbstractWidget box(Column.Field f, Rect slot) {
        var box = new SkinField(font, slot.x(), slot.y(), slot.w(), slot.h(), Component.literal(f.label()), EquipmentConstructorScreen::skin);
        box.setTooltip(Tooltip.create(Component.literal(f.hint() == null ? f.label() : f.label() + "\n" + f.hint())));
        box.setMaxLength(7);
        box.setFilter(text -> text.matches("#?[0-9a-fA-F]{0,6}"));
        box.setValue(rgb(paint.colour(channel)));
        box.setResponder(text -> {
            if (Paint.isHex(text)) colour(Paint.parseHex(text));
        });
        custom = box;
        return addRenderableWidget(box);
    }

    /** A colour as the custom field shows it: RRGGBB, its # left out so six digits fit the box. */
    private static String rgb(int colour) {
        return Paint.hex(colour).substring(1);
    }

    /**
     * What the page's widgets show and where they stand: every slot of the column, every button's text and state, the
     * footer's. An edit that changes it rebuilds the page; values and labels that keep it are placed each frame.
     */
    private List<String> signature(ConstructorColumn.Page shown) {
        var out = new ArrayList<String>();
        for (var e : door.place(shown.rows(), GuiCanvas.measure(font)).slots().entrySet()) out.add(e.getKey() + "@" + e.getValue());
        var buttons = new ArrayList<>(ConstructorColumn.buttons(shown.rows()));
        buttons.addAll(shown.footer());
        for (var b : buttons) out.add(b.key() + "|" + b.text() + "|" + b.active() + "|" + b.latched() + "|" + b.hint());
        return out;
    }

    private void show(Page next) {
        if (next != Page.IMPORTS) listRequest = 0;
        page = next;
        rebuildWidgets();
    }

    /** A press on a key of the door, by its key ({@link ConstructorColumn}): a stepper's ends in - or +, a selector's names its position after a colon. */
    private void act(String key) {
        deconstructionMessage = null;
        refused = null;
        if (key.endsWith("-") || key.endsWith("+")) {
            step(key.substring(0, key.length() - 1), key.endsWith("+") ? 1 : -1);
            return;
        }
        int colon = key.indexOf(':');
        String what = colon < 0 ? key : key.substring(0, colon), at = colon < 0 ? "" : key.substring(colon + 1);
        switch (what) {
            case "exchanger" -> {exchangerType=com.wormzjl.icheme.science.equipment.ExchangerType.valueOf(at);rebuildWidgets();}
            case "bypass" -> {exchangerBypass = ExchangerBypass.valueOf(at); rebuildWidgets();}
            case "service" -> {service = EquipmentShape.Service.valueOf(at); followService(); rebuildWidgets(); refresh();}
            case "material" -> {material = com.wormzjl.icheme.science.integrity.Metallurgy.byName(at);rebuildWidgets();}
            case "still_heater" -> {still=still.withHeater(com.wormzjl.icheme.science.equipment.BatchStillOptions.Heater.valueOf(at));refresh();}
            case "still_condenser" -> {still=still.withCondenser(com.wormzjl.icheme.science.equipment.BatchStillOptions.Condenser.valueOf(at));refresh();}
            case "category" -> {
                category = Category.valueOf(at.toUpperCase(Locale.ROOT));
                rebuildWidgets();
            }
            case "kind" -> choose(Equipment.valueOf(at.toUpperCase(Locale.ROOT)));
            case "back" -> {
                category = null;
                show(Page.DESIGN);
            }
            case "change" -> show(Page.CHOOSE);
            case "paint" -> show(Page.PAINT);
            case "build" -> build();
            case "deconstruct" -> deconstruct();
            case "repair" -> repair();
            case "import" -> listImports();
            case "design" -> land(Integer.parseInt(at));
            case "templates" -> {
                templates = ColumnTemplates.load(minecraft);
                show(Page.TEMPLATES);
            }
            case "template" -> loadTemplate(Integer.parseInt(at));
            case "axis" -> {
                form = at.equals("crosswise") ? VesselPlacement.Form.CROSSWISE : VesselPlacement.Form.LENGTHWISE;
                refresh();
            }
            case "outlet" -> {
                outlet = Integer.parseInt(at);
                refresh();
            }
            case "turbine_exhaust" -> {
                tangentLength = at.equals("recovery") ? TurbineExhaustLayout.PACKAGE_RECOVERY : TurbineExhaustLayout.PACKAGE_STACK;
                refresh();
            }
            case "drive" -> machine(duty.withDrive(MachineDuty.Drive.valueOf(at.toUpperCase(Locale.ROOT))));
            case "steam" -> machine(duty.withSteam(MachineDuty.Steam.valueOf(at.toUpperCase(Locale.ROOT))));
            case "add" -> add();
            case "remove" -> {
                connections.remove(selected);
                selected = clamp(selected, 0, Math.max(0, connections.size() - 1));
                refresh();
            }
            case "side" -> {
                var c = connection();
                connections.set(selected, new EquipmentShape.Connection(Integer.parseInt(at), c.station(), c.offset()));
                refresh();
            }
            case "boot" -> {
                boot = at.equals("on");
                refresh();
            }
            case "demister" -> {
                demister = at.equals("on");
                refresh();
            }
            case "face" -> {
                var sides = sideNozzles();
                if (!sides.isEmpty()) face(sides.get(clamp(nozzle, 0, sides.size() - 1)), at.equals("auto") ? -1 : Integer.parseInt(at));
                refresh();
            }
            case "reset" -> {
                turns.clear();
                refresh();
            }
            case "channel" -> {
                channel = Integer.parseInt(at);
                rebuildWidgets();
            }
            case "default" -> {
                // Rebuilt, so the custom field shows the edited channel's default colour.
                paint = IChemE.defaultPaint(form.kind());
                ownPaint = null;
                paintEdited = true;
                follow();
                rebuildWidgets();
            }
            default -> {
            }
        }
    }

    /** A stepper's press on setting {@code key}, {@code direction} one way or the other; Shift steps by five. */
    private void step(String key, int direction) {
        int step = direction * (hasShiftDown() ? 5 : 1);
        var kind = form.kind();
        switch (key) {
            case "size" -> diameter(step);
            case "length" -> {
                if (form.designed()) {
                    // A compressor's throws come in opposed pairs.
                    int pair = UnitDesign.of(kind).lengthStep();
                    tangentLength = unitLength(kind, tangentLength + (pair > 1 ? pair * Integer.signum(step) : step));
                } else tangentLength = clamp(tangentLength + step, 1, (int) EquipmentShape.MAX_TANGENT_LENGTH);
            }
            case "support" -> support = clamp(support + step, minimumSupport(), form.designed() ? UnitDesign.of(kind).maxSupport() : EquipmentShape.MAX_SUPPORT);
            // A desalter's operating pressure in 50 kPa steps (Shift: 250 kPa), within the shape's range.
            case "pressure" -> operatingPressure = Math.max(EquipmentShape.MIN_OPERATING_PRESSURE, Math.min(EquipmentShape.MAX_OPERATING_PRESSURE,
                    Math.round((design().desalterPressure() + step * PRESSURE_STEP) / 1e3) * 1e3));
            case "tower_columns" -> towerBank=new com.wormzjl.icheme.science.equipment.TowerBank(clamp(towerBank.columns()+step,1,com.wormzjl.icheme.science.equipment.TowerBank.MAX_COLUMNS),towerBank.rows());
            case "tower_rows" -> towerBank=new com.wormzjl.icheme.science.equipment.TowerBank(towerBank.columns(),clamp(towerBank.rows()+step,1,com.wormzjl.icheme.science.equipment.TowerBank.MAX_ROWS));
            case "parallel" -> bank = new ProcessUnit.Bank(clamp(bank.parallel() + step, 1, ProcessUnit.Bank.MAX_PARALLEL), bank.series());
            case "series" -> bank = new ProcessUnit.Bank(bank.parallel(), clamp(bank.series() + step, 1, ProcessUnit.Bank.MAX_SERIES));
            case "forward" -> forward = clamp(forward + step, 1, VesselPlacement.MAX_FORWARD);
            case "right" -> right = clamp(right + step, -VesselPlacement.MAX_SHIFT, VesselPlacement.MAX_SHIFT);
            case "up" -> up = clamp(up + step, -VesselPlacement.MAX_SHIFT, VesselPlacement.MAX_SHIFT);
            case "connection" -> selected = clamp(selected + step, 0, Math.max(0, connections.size() - 1));
            case "station" -> {
                if (connections.isEmpty()) break;
                var c = connection();
                int[] stations = stations();
                connections.set(selected, new EquipmentShape.Connection(c.side(), clamp(c.station() + step, stations[0], stations[1]), c.offset()));
            }
            case "offset" -> {
                if (connections.isEmpty()) break;
                var c = connection();
                int across = EquipmentShape.maximumOffset(diameter);
                connections.set(selected, new EquipmentShape.Connection(c.side(), c.station(), clamp(c.offset() + step, -across, across)));
            }
            case "nozzle" -> nozzle = clamp(nozzle + step, 0, Math.max(0, sideNozzles().size() - 1));
            // A still's column: none, or 2 to 8 stages (one step from none to the fewest), only with the built-in condenser.
            case "stages" -> {
                if (!still.condenses()) break;
                int min = com.wormzjl.icheme.science.equipment.BatchStillOptions.MIN_STAGES, max = com.wormzjl.icheme.science.equipment.BatchStillOptions.MAX_STAGES;
                int next = still.stages() == 0 ? (step > 0 ? min + step - 1 : 0) : still.stages() + step;
                still = still.withStages(next < min ? 0 : Math.min(next, max));
            }
            case "flow", "head", "power", "exhaust", "base_speed" -> {
                machine(UnitDesign.of(kind).step(duty, key, step));
                return;
            }
            default -> {
            }
        }
        refresh();
    }

    /** Takes design point {@code next}: the machine's sizes follow it, its support at least the least they allow. */
    private void machine(MachineDuty next) {
        var design = UnitDesign.of(form.kind());
        duty = next;
        diameter = design.size(duty);
        tangentLength = design.length(duty);
        support = Math.max(support, minimumSupport());
        refresh();
    }

    /** Whether Build may send the draft: an imported column or another form, no side connection clashing, every column side nozzle placed. */
    private boolean buildable() {
        return clash() == null && unplaced() == null && design().buildable();
    }

    /** Paints the edited channel {@code rgb}: the custom field shows it unless typed in. */
    private void colour(int rgb) {
        if (paint.colour(channel) == rgb) return;
        paint = paint.with(channel, rgb);
        ownPaint = paint;
        paintEdited = true;
        refresh();
        if (custom != null && !custom.isFocused()) custom.setValue(rgb(rgb));
    }

    /** The draft column's side nozzles in placing order, placed or not; none for another form. */
    private List<ColumnDesign.SideNozzle> sideNozzles() {
        return form.column() ? ColumnDesign.sides(layout.shape()) : List.of();
    }

    /** The draft column's first side nozzle with no row, or null. */
    private @Nullable ColumnDesign.SideNozzle unplaced() {
        for (var n : sideNozzles()) if (!n.placed()) return n;
        return null;
    }

    /** Turns side nozzle {@code n} to side {@code side}, or lets it take its side by itself again ({@code side} -1). */
    private void face(ColumnDesign.SideNozzle n, int side) {
        turns.removeIf(t -> t.role() == n.role() && t.index() == n.index());
        if (side >= 0) turns.add(new ColumnTrays.Turn(n.role(), n.index(), side));
    }

    /** A side nozzle's name: its role and, where its role has several, its number. */
    private String nozzleName(ColumnDesign.SideNozzle n) {
        if (shownTrays().absorber() && (n.role() == EquipmentShape.Role.REFLUX || n.role() == EquipmentShape.Role.FEED)) return tr(ConstructorColumn.KEY + "nozzle.role." + (n.role() == EquipmentShape.Role.FEED ? "gas" : "solvent"));
        return tr(ConstructorColumn.KEY + "nozzle.role." + n.role().name().toLowerCase(Locale.ROOT), n.index());
    }

    /** Where a side nozzle stands, in words and in tray numbers for the schematic's mark: k - 0.5 over tray k, k + 0.5 under it, the tray count plus one in the sump. */
    private record Place(UnitDesign.Line where, double stage) {
    }

    /** Where side nozzle {@code n} stands, its trays numbered as the column calculator numbers them (tray 1 is the condenser). */
    private Place place(ColumnDesign.SideNozzle n) {
        var t = shownTrays();
        // An absorber's top tray is its first.
        int above = t.absorber() ? 0 : 1;
        int k = switch (n.role()) {
            case REFLUX -> 1;
            case FEED -> t.feed();
            case PUMPAROUND_DRAW -> t.pumparounds().get(n.index() - 1).draw();
            case RETURN -> t.pumparounds().get(n.index() - 1).ret();
            case DRAW -> t.draws().get(n.index() - 1);
            case STEAM -> t.steam().get(n.index() - 1);
            default -> t.trays() + 1;
        };
        if (k > t.trays()) {
            boolean out = n.role() == EquipmentShape.Role.BOTTOMS;
            return new Place(out ? new UnitDesign.Line("nozzle.sump_out") : new UnitDesign.Line("nozzle.sump_in", t.trays() + above), t.trays() + 1);
        }
        return switch (n.role()) {
            case REFLUX, FEED, RETURN -> new Place(new UnitDesign.Line("nozzle.over", k + above), k - .5);
            case STEAM -> new Place(new UnitDesign.Line("nozzle.under_in", k + above), k + .5);
            default -> new Place(new UnitDesign.Line("nozzle.under_out", k + above), k + .5);
        };
    }

    private EquipmentShape.Connection connection() {
        return connections.get(selected);
    }

    private int[] stations() {
        return EquipmentShape.stations(diameter, tangentLength, form.orientation(), support);
    }

    /**
     * Adds a side connection where it meets nothing ({@link EquipmentShape#place}): a standing drum's as high as it goes,
     * a lying drum's nearest its far head (an inlet's usual place, away from the outlets at the front, owner decision
     * 2026-10-25), each on its form's preferred sides. Where every place clashes it is added anyway at the first, and the
     * status says what it meets.
     */
    private void add() {
        var wanted = new EquipmentShape.Connection(EquipmentShape.preferredSides(form.orientation())[0], stations()[1], 0);
        connections.add(EquipmentShape.place(connections, wanted, template()));
        selected = connections.size() - 1;
        refresh();
    }

    private EquipmentShape.Heading front() {
        return form.front(facing.getStepX(), facing.getStepZ());
    }

    /**
     * The way frame direction {@code sign} along {@code axis} points in the world as seen from the constructor: front
     * (back towards it), back, left, right, top or bottom.
     */
    private String toward(int axis, int sign) {
        var d = new double[3];
        d[axis] = sign;
        var w = layout.shape().transform().direction(d);
        long x = Math.round(w[0]), y = Math.round(w[1]), z = Math.round(w[2]);
        if (y != 0) return y > 0 ? "top" : "bottom";
        int fx = facing.getStepX(), fz = facing.getStepZ();
        if (x == -fx && z == -fz) return "front";
        if (x == fx && z == fz) return "back";
        // The constructor's right is its facing turned clockwise seen from above.
        return x == -fz && z == fx ? "right" : "left";
    }

    /** The first clash of the draft's side connections, or null. */
    private @Nullable EquipmentShape.Clash clash() {
        var clashes = layout.shape().clashes();
        return clashes.isEmpty() ? null : clashes.getFirst();
    }

    /** What clash {@code clash} meets, as the status says it. */
    private static String clashText(EquipmentShape.Clash clash) {
        int k = clash.connection() + 1;
        String key = ConstructorColumn.KEY + "clash.";
        return switch (clash.other()) {
            case EquipmentShape.Clash.VAPOUR -> tr(key + "vapour", k);
            case EquipmentShape.Clash.LIQUID -> tr(key + "liquid", k);
            case EquipmentShape.Clash.SADDLE -> tr(key + "saddle", k);
            case EquipmentShape.Clash.GROUND -> tr(key + "ground", k);
            case EquipmentShape.Clash.MANWAY -> tr(key + "manway", k);
            case EquipmentShape.Clash.BOOT -> tr(key + "boot", k);
            default -> tr(key + "connection", k, clash.other() + 1);
        };
    }

    /**
     * The diameter (a unit's size) {@code steps} steps on: 0.5 m for a vessel, whose skirt left at its default follows the
     * diameter's default and stays tall enough to enclose the bottom head; a unit's step, its tubes kept at least three
     * bundle diameters long.
     */
    private void diameter(int steps) {
        if (form.designed()) {
            var kind = form.kind();
            var design = UnitDesign.of(kind);
            var in = serviceOf(kind);
            double next = design.step(diameter, steps, in);
            if (next == diameter) return;
            diameter = next;
            tangentLength = design.fixedProportions(in) ? design.defaultLength(diameter, in) : unitLength(kind, tangentLength);
            if (kind == EquipmentShape.Kind.AIR_COOLER) support = design.defaultSupport(diameter, tangentLength);
            return;
        }
        boolean standing = form.orientation() == EquipmentShape.Orientation.VERTICAL;
        boolean followed = standing && support == Math.max(EquipmentShape.defaultSupport(diameter, EquipmentShape.Orientation.VERTICAL), minimumSupport());
        diameter = vesselDiameter(diameter + .5 * steps);
        support = Math.max(followed ? EquipmentShape.defaultSupport(diameter, EquipmentShape.Orientation.VERTICAL) : support, minimumSupport());
    }

    /** The service the draft builds a kind in: a kettle's the player's, every other kind's its one (shape fields 20). */
    private EquipmentShape.Service serviceOf(EquipmentShape.Kind kind) {
        return kind == EquipmentShape.Kind.KETTLE ? service : EquipmentShape.Service.REBOILER;
    }

    /**
     * A service that fixes the unit's proportions sets its second size from its size (batch 2026-12-09-boiler-revision, D1):
     * a kettle switched to steam service takes the tubes its shell gives, from its least steam shell up; switched back, it keeps them.
     */
    private void followService() {
        if (!form.designed()) return;
        var kind = form.kind();
        var design = UnitDesign.of(kind);
        var in = serviceOf(kind);
        double least = design.snap(diameter, in);
        if (least != diameter) {diameter = least; if (!design.fixedProportions(in)) tangentLength = unitLength(kind, tangentLength);}
        if (design.fixedProportions(in) && !design.fixedProportions()) tangentLength = design.defaultLength(diameter, in);
    }

    /**
     * A draft saved or imported before its service's sizes (batch 2026-12-09-boiler-revision, final review item 6; a 0.42.0
     * 0.75 m steam kettle, a 3 m shell boiler): its size from the service's least up, and the length a service with fixed
     * proportions gives, as {@link #followService} sets them ({@link UnitDesign#keepsServiceSizes}). Other kinds keep their draft.
     */
    private void serviceSizes() {
        if (!form.designed() || form.kind() != EquipmentShape.Kind.SHELL_BOILER && form.kind() != EquipmentShape.Kind.KETTLE) return;
        var kind = form.kind();
        var design = UnitDesign.of(kind);
        var in = serviceOf(kind);
        boolean fixed = design.fixedProportions(in);
        if (diameter < design.minSize(in) - 1e-9) diameter = design.snap(diameter, in);
        if (fixed) tangentLength = design.defaultLength(diameter, in);
    }

    /** A unit's length (tubes, throws, radiant height or length) within its kind's range at the draft's size, on its step from the least (a compressor's throws even). */
    private int unitLength(EquipmentShape.Kind kind, int value) {
        int least = UnitDesign.of(kind).minLength(diameter), length = clamp(value, least, UnitDesign.of(kind).maxLength(diameter));
        return length - (length - least) % UnitDesign.of(kind).lengthStep();
    }

    /** {@code value} on the vessels' 0.5 m grid, within this form's range. */
    private double vesselDiameter(double value) {
        double maximum = form.column() ? EquipmentShape.MAX_COLUMN_DIAMETER : EquipmentShape.MAX_DIAMETER;
        double minimum = EquipmentShape.minDiameter(form.kind(), form.orientation());
        return Math.max(minimum, Math.min(maximum, Math.round(value * 2) / 2.0));
    }

    /**
     * A new kind starts at an interior size; reselecting the current kind keeps the player's dimensions. A horizontal
     * drum keeps its axis, and an imported column keeps its specified dimensions.
     */
    private void choose(Equipment equipment) {
        var before = form;
        category = null;
        if (Equipment.of(before) != equipment) form = equipment.form;
        boolean changedKind = before.kind() != form.kind();
        if (changedKind && paint.equals(IChemE.defaultPaint(before.kind())) && ownPaint == null) paint = IChemE.defaultPaint(form.kind());
        if (changedKind && !(form.column() && column != null)) {
            var sizes = com.wormzjl.icheme.science.equipment.ConstructorDefaults.sizes(form);
            diameter = sizes.diameter();
            tangentLength = sizes.length();
        }
        if (form.designed()) {
            var kind = form.kind();
            diameter = UnitDesign.of(kind).snap(diameter);
            tangentLength = unitLength(kind, tangentLength);
            followReactor();
            if (changedKind) followService();
            if (changedKind) support = ProcessUnit.defaultSupport(kind, diameter, tangentLength);
            // A machine keeps its design point; a new kind takes the one its starting sizes give, which its sizes follow.
            var design = UnitDesign.of(kind);
            duty = !design.hasDuty() ? MachineDuty.NONE : before.kind() != kind || duty.equals(MachineDuty.NONE) ? design.draft(diameter, tangentLength) : duty;
            if (design.hasDuty()) {
                diameter = design.size(duty);
                tangentLength = design.length(duty);
            }
        } else {
            duty = MachineDuty.NONE;
            diameter = vesselDiameter(diameter);
            tangentLength = clamp(tangentLength, 1, (int) EquipmentShape.MAX_TANGENT_LENGTH);
            if (changedKind || before.orientation() != form.orientation()) support = EquipmentShape.defaultSupport(diameter, form.orientation());
        }
        support = Math.max(support, minimumSupport());
        // A drum laid down or stood up takes that form's connection: its sides face other ways (a standing drum's left
        // is a lying drum's underside, onto its saddles).
        if (form.kind() == EquipmentShape.Kind.DRUM && before.orientation() != form.orientation()) {
            connections.clear();
            connections.addAll(EquipmentShape.defaultConnections(diameter, tangentLength, form.orientation(), support, hasBoot(), outlet()));
            selected = 0;
        }
        follow();
        show(Page.DESIGN);
    }

    /** Opens the list immediately. A late answer cannot take the player back to it. */
    private void listImports() {
        listRequest = ++nextDesignRequest;
        refused = null;
        imports = List.of();
        EquipmentNetwork.sendImportList(position, listRequest);
        show(Page.IMPORTS);
    }

    private void land(int index) {
        if (index < 0 || index >= imports.size()) return;
        var sent = imports.get(index);
        String name = ConstructorColumn.label(sent, EquipmentConstructorScreen::tr);
        long request = prepareImport(draft -> EquipmentNetwork.importDesign(draft, sent, name));
        EquipmentNetwork.sendImportChoice(position, request, index, sent, name);
    }

    public static void listed(BlockPos at, long request, Component message, List<SentDesign> designs) {
        if (!(Minecraft.getInstance().screen instanceof EquipmentConstructorScreen screen) || !screen.position.equals(at)
                || screen.page != Page.IMPORTS || screen.listRequest != request) return;
        screen.listRequest = 0;
        screen.refused = designs.isEmpty() ? message : null;
        screen.imports = List.copyOf(designs);
        screen.rebuildWidgets();
    }

    private void loadTemplate(int index) {
        if (index < 0 || index >= templates.templates().size()) return;
        var template = templates.templates().get(index);
        if (!template.usable()) return;
        long request = prepareImport(draft -> EquipmentNetwork.templateDesign(draft, template.input()));
        EquipmentNetwork.sendTemplate(position, request, template.name(), template.input());
    }

    private long prepareImport(UnaryOperator<Design> land) {
        refused = null;
        saveDraft();
        lastImport = ++nextDesignRequest;
        beforeImport = saved;
        try {
            load(land.apply(saved));
        } catch (IllegalArgumentException refused) {
            // Keep the editable draft visible. The server sends the reason using its authoritative design.
        }
        predictedImport = design();
        saved = predictedImport;
        show(Page.DESIGN);
        return lastImport;
    }

    /** Matches the import's own screen and draft. Independent edits and navigation continue while it is pending. */
    public static void answered(BlockPos at, long request, boolean imported, Component message, Optional<Design> design) {
        var minecraft = Minecraft.getInstance();
        if (minecraft.screen instanceof EquipmentConstructorScreen screen && screen.position.equals(at)
                && screen.lastImport == request && screen.predictedImport != null) {
            var prediction = screen.predictedImport;
            var authoritative = design.orElse(screen.beforeImport);
            screen.predictedImport = null;
            screen.beforeImport = null;
            if (!imported && design.isPresent()) screen.lastImport = 0;
            if (authoritative != null) {
                var edited = screen.design();
                try {
                    var rebased = prediction.rebase(edited, authoritative);
                    if (!rebased.equals(edited)) screen.load(rebased);
                } catch (IllegalArgumentException invalid) {
                    // A dimension or outlet edit may require exactly the shape the server refused.
                    screen.load(prediction.keepingPlacementAndPaint(edited, authoritative));
                }
                screen.saved = authoritative;
            }
            screen.refused = imported ? null : message;
            screen.rebuildWidgets();
        }
        if (minecraft.player != null)
            minecraft.player.displayClientMessage(imported ? message : message.copy().withStyle(ChatFormatting.RED), false);
    }

    private void saveDraft() {
        var draft = design();
        if (!draft.equals(saved)) EquipmentNetwork.send(position, draft, EquipmentNetwork.Action.KEEP, lastImport, saved);
        saved = draft;
    }

    private int minimumSupport() {
        // An imported trickle bed's skirt may stand as low as its zones allow (ReactorLayout.shape).
        if (form.kind() == EquipmentShape.Kind.TRICKLE_BED_REACTOR && reactor != null) return com.wormzjl.icheme.science.equipment.ReactorLayout.leastSupport(reactor);
        if (form.designed()) return ProcessUnit.minSupport(form.kind(), diameter, tangentLength);
        if (form.column()) return EquipmentShape.minimumSkirt(column != null ? column.diameter() : diameter);
        if (form.orientation() == EquipmentShape.Orientation.VERTICAL) return EquipmentShape.minimumSkirt(diameter);
        return hasBoot() ? EquipmentShape.minimumBootSupport(diameter, tangentLength) : 1;
    }

    /**
     * Follows an edit: a boot raises the saddles to what its drain needs; the connections fit the drum again; the ghost's
     * layout follows the shape; Build acts while the draft is buildable.
     */
    private void follow() {
        support = Math.max(support, minimumSupport());
        fitConnections();
        updateRemovalTarget();
        var shape = design().shape(facing);
        if (!shape.equals(layout.shape())) layout = ShapeRasterizer.layout(shape);
        if (build != null) build.active = buildable();
    }

    /** Follows an edit on the page, and rebuilds it where its widgets would show or stand otherwise (a side turned, the bottom outlet refused, a selection moved). */
    private void refresh() {
        follow();
        if (minecraft != null && !signature(panel()).equals(built)) rebuildWidgets();
    }

    private static int clamp(int value, int low, int high) {
        return Math.max(low, Math.min(high, value));
    }

    private void updateRemovalTarget() {
        var before = Target.of(removalTarget);
        removalTarget = minecraft == null || minecraft.level == null ? null : EquipmentDeconstruction.target(
                minecraft.level, position, facing, new VesselPlacement(forward, right, up));
        if (!Objects.equals(before, Target.of(removalTarget))) deconstructionMessage = null;
        askState(false);
    }

    /**
     * Asks the server for the shown structure's state (WP4) when the target changed since the last ask, or {@code again}
     * (after a Repair's answer). The server answers at once from cached values; the screen never asks on a timer of its own.
     * The request carries the screen's placement line, so the server looks where the screen does.
     */
    private void askState(boolean again) {
        var target = removalTarget;
        if (target == null) {
            stateAsked = null;
            stateUsed = Double.NaN;
            stateWords = "";
            return;
        }
        var key = Target.of(target);
        if (!again && key.equals(stateAsked)) return;
        if (!key.equals(stateAsked)) {
            stateUsed = Double.NaN;
            stateWords = "";
        }
        stateAsked = key;
        if (minecraft == null || minecraft.getConnection() == null) return;
        stateRequest = ++nextDesignRequest;
        EquipmentNetwork.sendStructureState(new EquipmentNetwork.StructureState(position, target.origin(), key.shape(), forward, right, up, stateRequest));
    }

    /** The server's answer to {@link #askState}: kept while it names the structure shown. */
    public static void structureState(EquipmentNetwork.StructureStateAnswer answer) {
        if (!(Minecraft.getInstance().screen instanceof EquipmentConstructorScreen screen) || !screen.position.equals(answer.position())) return;
        var target = screen.removalTarget;
        if (target == null || screen.stateRequest != answer.request() || !target.origin().equals(answer.origin())) return;
        screen.stateUsed = answer.used() >= 0 ? answer.used() : Double.NaN;
        screen.stateWords = answer.words();
        screen.refresh();
    }

    private @Nullable Maintenance pendingMaintenance() {
        var target = Target.of(removalTarget);
        Maintenance latest = null;
        for (var request : maintenance.values())
            if (request.target().equals(target)) latest = request;
        return latest;
    }

    private void repair() {
        maintain(false);
    }

    private void deconstruct() {
        maintain(true);
    }

    private void maintain(boolean removal) {
        var target = Target.of(removalTarget);
        var pending = pendingMaintenance();
        if (target == null || pending != null && pending.removal()) return;
        long request = ++nextDesignRequest;
        maintenance.put(request, new Maintenance(target, removal));
        deconstructionMessage = null;
        var placement = new VesselPlacement(forward, right, up);
        if (removal) EquipmentNetwork.sendDeconstruct(new EquipmentNetwork.Deconstruct(position, target.origin(), target.shape(), request, placement));
        else EquipmentNetwork.sendRepair(new EquipmentNetwork.Repair(position, target.origin(), target.shape(), request, placement));
        refresh();
    }

    public static void repaired(EquipmentNetwork.RepairAnswer answer) {
        maintained(answer.position(), answer.request(), answer.done(), answer.message());
    }

    public static void deconstructed(EquipmentNetwork.DeconstructAnswer answer) {
        maintained(answer.position(), answer.request(), answer.done(), answer.message());
    }

    /** Match the request to the target captured on the press. Report outcomes for other targets in chat. */
    private static void maintained(BlockPos at, long request, boolean done, Component message) {
        var client = Minecraft.getInstance();
        if (client.screen instanceof EquipmentConstructorScreen screen && screen.position.equals(at)) {
            var pending = screen.maintenance.remove(request);
            if (pending != null) {
                boolean current = pending.target().equals(Target.of(screen.removalTarget));
                screen.updateRemovalTarget();
                boolean visible = current && pending.target().equals(Target.of(screen.removalTarget)) && screen.pendingMaintenance() == null;
                if (current && !pending.removal()) screen.askState(true);
                if (visible) {
                    screen.deconstructionMessage = message;
                    screen.deconstructionFailed = !done;
                }
                screen.refresh();
                if (visible) return;
            }
        }
        if (client.player != null) client.player.displayClientMessage(message, false);
    }

    private void build() {
        EquipmentNetwork.send(position, design(), EquipmentNetwork.Action.BUILD, lastImport, saved);
        sent = true;
        onClose();
    }

    @Override
    public void tick() {
        if (constructor() == null) onClose();
        else if (++targetAge >= 20) {
            targetAge = 0;
            updateRemovalTarget();
            refresh();
        }
    }

    /** Closing keeps the draft as the constructor's design (unless Build already sent it). */
    @Override
    public void removed() {
        if (paintEdited && paintPlayer != null) {
            if (ownPaint != null) ClientConfig.rememberEquipmentPaint(paintPlayer, ownPaint);
            else ClientConfig.forgetEquipmentPaint(paintPlayer);
        }
        if (!sent) saveDraft();
        if (!tour.presenting()) sent = true;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    // ---- Drawing ----

    /** The message display's line: an import under way, what keeps Build waiting, blocked cells, else what the equipment holds or does. */
    private record Status(String text, boolean warn) {
    }

    /** What the equipment holds or does ({@link UnitDesign#held}: a vessel's volume, an exchanger's tube surface, a pump's flow and motor, a heater's duty, ...). */
    private UnitDesign.Line held() {
        var shape = layout.shape();
        return form.designed() ? UnitDesign.of(form.kind()).held(shape) : new UnitDesign.Line("volume", number(shape.volume()), number(shape.surfaceArea()));
    }

    private Status status() {
        int blocked = EquipmentGhost.blockedCount();
        var clash = clash();
        var unplaced = unplaced();
        String k = ConstructorColumn.KEY;
        if (listRequest != 0 || predictedImport != null) return new Status(tr(k + "importing"), false);
        if (refused != null) return new Status(refused.getString(), true);
        if (!design().buildable()) return new Status(tr(k + "import_needed"), true);
        if (clash != null) return new Status(clashText(clash), true);
        if (unplaced != null) return new Status(tr(k + "nozzle.unplaced", nozzleName(unplaced)), true);
        if (EquipmentGhost.standing()) return new Status(tr(k + "standing"), true);
        if (blocked > 0) return new Status(tr(k + "blocked", blocked), true);
        var held = held();
        return new Status(tr(k + held.key(), held.args()), false);
    }

    /** The message display's hover: what the equipment holds and why, its top and length, its cells, what Build needs on this page. */
    private String statusHint() {
        var shape = layout.shape();
        var held = held();
        String k = ConstructorColumn.KEY;
        return String.join("\n", tr(k + held.key(), held.args()), tr(k + held.key() + ".hint"), tr(k + "extent", number(shape.topElevation()), number(shape.overallLength())),
                tr(k + "cells", layout.shell().size(), layout.interior().size()),
                tr(k + (form.column() ? "nozzle.status.hint" : !form.designed() ? "clash.hint" : "status.hint")));
    }

    /** No blur: the ghost in the world is half of this screen. The door, its title, column and message display; a column's schematic on its glass. */
    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        var skin = skin();
        var canvas = new GuiCanvas(g, font, 0, 0);
        var m = GuiCanvas.measure(font);
        var shown = panel();
        skin.page(canvas, new Rect(0, 0, shown.panelWidth(), height));
        var equipment = Equipment.of(form);
        String title = shownTitle(m);
        skin.title(canvas, 10, 10, title);
        // Placed again for this frame's texts and values; the widgets keep their slots.
        door.place(shown.rows(), m);
        hovered = door.draw(canvas, skin, mouseX, mouseY);
        if (page != Page.CHOOSE && new Rect(6, 6, m.width(title) + 8, 16).contains(mouseX, mouseY))
            hovered = tr(ConstructorColumn.KEY + "equipment." + equipment.key()) + "\n" + tr(ConstructorColumn.KEY + "equipment." + equipment.key() + ".hint");
        if (shown.display()) {
            var line = ConstructorColumn.display(height);
            var status = status();
            skin.status(canvas, line, m.cut(status.text(), line.w()), status.warn() ? Palette.WARN : Palette.ACCENT);
            if (new Rect(line.x() - 4, line.y() - 5, line.w() + 8, 15).contains(mouseX, mouseY)) hovered = statusHint();
        }
        if (page == Page.DESIGN && form.column()) {
            double marked = Double.NaN;
            var sides = sideNozzles();
            if (!sides.isEmpty()) marked = place(sides.get(clamp(nozzle, 0, sides.size() - 1))).stage();
            schematic(g, skin.well(canvas, new Rect(width - 16 - STRIP, 16, STRIP + 12, height - 32)), marked);
        }
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        door.place(0, 0);
        hovered = null;
        // An open tour takes the pointer: the page under it shows no hover.
        super.render(g, tour.pointer(mouseX), tour.pointer(mouseY), partialTick);
        DoorInput.overlay(this, g, font, tour, hovered, mouseX, mouseY);
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        // The door stands at the screen's corner: its points are the screen's.
        if (DoorInput.press(this, font, tour, door, x, y, 0, 0, button)) return true;
        // A choice row (the Import page's designs, brief 16): its action, as a key's.
        if (button == 0 && !tour.isOpen()) {
            var action = door.action(x, y);
            if (action != null) {
                act(action);
                return true;
            }
        }
        return super.mouseClicked(x, y, button);
    }

    @Override
    public boolean charTyped(char c, int modifiers) {
        return tour.isOpen() || super.charTyped(c, modifiers);
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        return tour.keyPressed(key) || super.keyPressed(key, scan, modifiers);
    }

    @Override
    public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        return door.drag(y) || super.mouseDragged(x, y, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        door.release();
        return super.mouseReleased(x, y, button);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        return DoorInput.wheel(tour, door, x, y, 0, 0, vertical) || super.mouseScrolled(x, y, horizontal, vertical);
    }

    /**
     * The column's trays, feed, side draws, pumparounds and steam, drawn as the column calculator draws them, on the HMI
     * glass {@code box}: the draw marks end 4 pixels inside its right edge, the steam lines start at least 7 inside its
     * left one. {@code marked}: where a side nozzle stands, in tray numbers ({@link Place#stage}), a bright bar across the
     * shell; NaN for none.
     */
    private void schematic(GuiGraphics g, Rect box, double marked) {
        var trays = shownTrays();
        var c = new GuiCanvas(g, font, 0, 0);
        int x = box.right() - 4 - ColumnDiagram.MARK - 13, top = box.y() + 10, bottom = box.bottom() - 31, n = trays.trays();
        double pitch = (bottom - top - 34) / (double) Math.max(1, n);
        IntUnaryOperator at = k -> top + 14 + (int) Math.round((k - 1) * pitch);
        ColumnDiagram.shell(c, x, top, bottom, 0xFF2B3740, ProcessUi.LINE);
        for (int k = 1; k <= n; k++) if (pitch >= 3 || k % 5 == 0 || k == 1 || k == n) ColumnDiagram.tray(c, x, at.applyAsInt(k), ProcessUi.MUTED);
        int fy = at.applyAsInt(trays.feed());
        ColumnDiagram.feed(c, x, x - 70, fy, ProcessUi.ACCENT);
        g.drawString(font, tr(ConstructorColumn.KEY + "schematic.feed", trays.feed() + 1), x - 70, fy - 10, ProcessUi.ACCENT);
        for (int draw : trays.draws()) ColumnDiagram.draw(c, x, at.applyAsInt(draw), ProcessUi.ACCENT);
        for (int i = 0; i < trays.pumparounds().size(); i++) {
            var p = trays.pumparounds().get(i);
            ColumnDiagram.pumparound(c, x, i, at.applyAsInt(p.draw()), at.applyAsInt(p.ret()), ProcessUi.WARN);
        }
        for (int i = 0; i < trays.steam().size(); i++) ColumnDiagram.steam(c, x, i, at.applyAsInt(trays.steam().get(i)), ProcessUi.WARN);
        if (!Double.isNaN(marked)) {
            int y = top + 14 + (int) Math.round((marked - 1) * pitch);
            g.fill(x - ColumnDiagram.HALF + 2, y - 1, x + ColumnDiagram.HALF, y + 2, 0xFFFFFFFF);
        }
        g.drawString(font, tr(ConstructorColumn.KEY + "schematic.draws", trays.draws().size()), box.x() + 2, box.bottom() - 23, ProcessUi.MUTED);
        g.drawString(font, tr(ConstructorColumn.KEY + "schematic.extras", trays.pumparounds().size(), trays.steam().size()), box.x() + 2, box.bottom() - 12, ProcessUi.MUTED);
    }
}
