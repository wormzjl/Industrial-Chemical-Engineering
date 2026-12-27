import com.wormzjl.icheme.client.gui.common.AssemblyColumn;
import com.wormzjl.icheme.client.gui.common.TitleStrip;
import com.wormzjl.icheme.client.gui.common.AssemblyDiagram;
import com.wormzjl.icheme.client.gui.flowsheet.AssemblyBlock;
import com.wormzjl.icheme.client.gui.common.CalculatorColumn;
import com.wormzjl.icheme.client.gui.common.ConstructorColumn;
import com.wormzjl.icheme.client.gui.common.DeviceColumn;
import com.wormzjl.icheme.client.gui.common.ControlColumns;
import com.wormzjl.icheme.client.gui.common.DialogColumns;
import com.wormzjl.icheme.client.gui.common.HeatControlColumn;
import com.wormzjl.icheme.client.gui.common.MachineColumnSamples;
import com.wormzjl.icheme.client.gui.common.MachineColumn;
import com.wormzjl.icheme.client.gui.common.PumpCurve;
import com.wormzjl.icheme.client.gui.common.StillDoor;
import com.wormzjl.icheme.client.gui.common.ConverterDoor;
import com.wormzjl.icheme.client.gui.common.VesselSection;
import com.wormzjl.icheme.client.gui.common.kit.Canvas;
import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Format;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.PanelSkin;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.common.kit.RotarySwitch;
import com.wormzjl.icheme.client.gui.common.kit.ScrollView;
import com.wormzjl.icheme.client.gui.common.kit.Skin;
import com.wormzjl.icheme.client.gui.common.FluidGuiLayout;
import com.wormzjl.icheme.science.assembly.AssemblyReport;
import com.wormzjl.icheme.science.assembly.AssemblyView;
import com.wormzjl.icheme.science.assembly.Blueprint.Slot;
import com.wormzjl.icheme.science.assembly.ColumnBlueprint;
import com.wormzjl.icheme.science.equipment.ColumnComponents;
import com.wormzjl.icheme.science.equipment.ColumnDesignSpecs;
import com.wormzjl.icheme.science.equipment.ColumnDesignSpecs.Value;
import com.wormzjl.icheme.science.equipment.ColumnTrays;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.ExchangerType;
import com.wormzjl.icheme.science.equipment.Paint;
import com.wormzjl.icheme.science.equipment.MachineDuty;
import com.wormzjl.icheme.science.equipment.ProcessUnit;
import com.wormzjl.icheme.science.equipment.UnitDesign;
import com.wormzjl.icheme.science.equipment.VesselPlacement;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;
import com.wormzjl.icheme.science.integrity.Metallurgy;
import com.wormzjl.icheme.world.item.PipelineToolMode;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;

/**
 * Prototypes of the other screens under the Control tab's rules (batch 2026-10-28-gui-toolkit, GUI_REVIEW.md; owner:
 * "Review other GUI based on above rule, prototype first"): function groups in frames under one- or two-word plates, the
 * sentences in hovers, Off and On then a target where a device runs, latched selectors, no cut text, the light and dark
 * doors. Drawn through the kit (`Column`, `PanelSkin`) in the game font, like {@code HeatDiagramRender}; the screens'
 * data are illustrative. Run from the worktree root (JDK 22+ runs both files of the folder):
 * <pre>java -Duser.language=en -Djava.awt.headless=true -cp build/classes/java/main tools/heat-gui-renders/GuiPrototypes.java
 *     src/main/resources/assets/icheme/lang/en_us.json tmp/gui-prototypes [minecraft resources jar]</pre>
 */
public final class GuiPrototypes {
    static final int SCALE = HeatDiagramRender.SCALE;

    /** A prototype page: its file name, its size in GUI px, what it draws on a door, and whether it shows scrolled to the end too. */
    record Prototype(String file, int width, int height, BiConsumer<Door, Skin> body, boolean scrolls) {
        Prototype(String file, int width, int height, BiConsumer<Door, Skin> body) {
            this(file, width, height, body, false);
        }
    }

    public static void main(String[] args) throws Exception {
        HeatDiagramRender.lang = HeatDiagramRender.lang(Path.of(args[0]));
        var out = Path.of(args[1]);
        Files.createDirectories(out);
        var jar = Path.of(args.length > 2 ? args[2] : "build/moddev/artifacts/neoforge-21.1.219-client-extra-aka-minecraft-resources.jar");
        HeatDiagramRender.font = Files.exists(jar) ? HeatDiagramRender.GameFont.load(jar) : null;
        // The scrollbar state and context sheets use the shipped panel kit.
        if (System.getProperty("only", "").startsWith("scrollbar")) {
            ScrollbarRender.sheets(out);
            return;
        }
        if (System.getProperty("only", "").startsWith("column-operation-design")) {
            ColumnOperationDesign.render(out);
            return;
        }
        String only = System.getProperty("only", "");
        // A focused render can skip the unrelated equipment fixtures.
        List<Prototype> all;
        if (only.startsWith("pollution-map")) all = pollutionMap();
        else if (only.startsWith("boundary-overview-built")) all = framed(BoundaryOverviewRender.sheets());
        else if (only.startsWith("process-equipment-overview-")) all = framed(ProcessEquipmentOverviewRender.sheets());
        else if (only.startsWith("cooling-overview-built")) all = framed(CoolingOverviewRender.sheets());
        else if (only.startsWith("furnace-overview-built")) all = framed(FurnaceOverviewRender.sheets());
        else if (only.startsWith("boiler-overview-built")) all = framed(BoilerOverviewRender.sheets());
        // The built trickle-bed reactor's pages (batch 2026-12-11-catalyst-trickle-bed, W4.5 and W4.6; option B).
        else if (only.startsWith("reactor-overview-built")) all = framed(ReactorOverviewRender.sheets());
        // An adsorber set's pages (batch 2026-12-25-pressure-swing-adsorption, W3).
        else if (only.startsWith("adsorber-set-built")) all = framed(AdsorberSetRender.sheets());
        // The shipped catalyst shop (batch 2026-12-12-catalyst-item-shop, C2).
        else if (only.startsWith("catalyst-shop-built")) all = framed(CatalystShopRender.sheets());
        else if (only.startsWith("catalyst-shop-adsorbent")) all = framed(CatalystShopRender.adsorbents());
        else if (only.startsWith("equipment-constructor-heater-")) all = heaterConstructors();
        else if (only.startsWith("equipment-constructor-kettle-")) all = kettleConstructors();
        else if (only.startsWith("exchanger-overview")) all = exchangerOverviews();
        else if (only.startsWith("door-removal")) all = framed(DoorRemovalPrototypes.sheets());
        else if (only.startsWith("guide-items")) all = GuideItemsRender.sheets();
        else if (only.startsWith("feeder")) all = FeederPrototypes.sheets();
        else if (only.startsWith("reactor-catalyst")) all = ReactorCatalystPrototypes.sheets();
        else if (only.startsWith("adsorber-charge")) all = AdsorberChargePrototypes.sheets();
        else all = prototypes();
        for (var p : all) {
            if (!p.file().startsWith(only)) continue;
            // -Dsheets: each sheet's name before its pages, for a report that reads what the pages print.
            if (System.getProperty("sheets") != null) System.out.println("SHEET	" + p.file());
            var titles = new ArrayList<>(List.of("Light panel (3a)", "Dark panel (3c)"));
            var pages = new ArrayList<>(List.of(render(p, PanelSkin.LIGHT, false), render(p, PanelSkin.DARK, false)));
            if (p.scrolls()) {
                String to = FOCUS.isEmpty() ? "its end" : "its " + FOCUS + " group";
                titles.addAll(List.of("Light, the column scrolled to " + to, "Dark, the column scrolled to " + to));
                pages.addAll(List.of(render(p, PanelSkin.LIGHT, true), render(p, PanelSkin.DARK, true)));
            }
            HeatDiagramRender.grid(out.resolve(p.file() + ".png"), titles, pages);
        }
    }

    static List<Prototype> prototypes() {
        // The plain device pages draw in one batch, as FluidDeviceScreen draws every page's frame.
        var out = new ArrayList<>(calculator());
        out.addAll(GuideItemsRender.sheets());
        out.addAll(assembly());
        out.addAll(constructor());
        for (var mode : PipelineToolMode.values()) out.add(pipelineTool(mode));
        out.addAll(List.of(gauge(), thermometer(), vessel(), unit()));
        out.addAll(alarmBeacons());
        out.addAll(OperationPrototypes.operation());
        out.addAll(EquipmentOverviewPrototypes.sheets());
        out.addAll(StorageOverviewPrototypes.sheets());
        out.addAll(framed(VesselOverviewRender.sheets()));
        out.addAll(framed(BoundaryOverviewRender.sheets()));
        out.addAll(framed(ProcessEquipmentOverviewRender.sheets()));
        out.addAll(framed(CoolingOverviewRender.sheets()));
        out.addAll(framed(FurnaceOverviewRender.sheets()));
        out.addAll(framed(BoilerOverviewRender.sheets()));
        out.addAll(framed(ReactorOverviewRender.sheets()));
        out.addAll(framed(AdsorberSetRender.sheets()));
        out.addAll(exchangerOverviews());
        out.addAll(OperationPrototypes.wall());
        out.add(titleStrip());
        out.addAll(machines());
        out.addAll(machinePages());
        out.addAll(substationPages());
        out.add(exchangerTypes());
        out.addAll(createCoupling());
        out.addAll(controlPanels());
        out.addAll(flareStack());
        out.addAll(heaterConstructors());
        out.addAll(kettleConstructors());
        out.addAll(batchStill());
        out.addAll(DesalterPrototypes.all());
        out.addAll(OperationPrototypes.reactions());
        out.addAll(pollutionMap());
        out.addAll(FeederPrototypes.sheets());
        out.addAll(ReactorCatalystPrototypes.sheets());
        out.addAll(AdsorberChargePrototypes.sheets());
        return out;
    }

    /** Sheets each drawn in one batch, as FluidDeviceScreen draws its frame on every page. */
    static List<Prototype> framed(List<Prototype> sheets) {
        return sheets.stream().map(p -> framed(p)).toList();
    }

    private static Prototype framed(Prototype p) {
        return new Prototype(p.file(), p.width(), p.height(), (d, s) -> d.c.batch(() -> p.body().accept(d, s)), p.scrolls());
    }

    /** The exchanger's Overview sheets: the built ones in one batch, the construction design sheets as they were. */
    private static List<Prototype> exchangerOverviews() {
        return ExchangerOverviewPrototypes.sheets().stream()
                .map(p -> p.file().startsWith("exchanger-overview-built-") ? framed(p) : p).toList();
    }

    /**
     * The pollution map's layers (batch 2026-11-18-ground-pollution, G3, option A): a 7 by 5 chunk patch of the FTB Chunks
     * large map with an air plume to the east and polluted ground to the west, its squares in each layer
     * ({@link com.wormzjl.icheme.client.pollution.MapLayer#argb}: the air's worst colour, the ground's brown, or the higher of the two),
     * and the tooltip of the middle chunk ({@link com.wormzjl.icheme.client.pollution.MapLayer#tooltip}) in the game's colours.
     * The map and the tooltip are FTB's and vanilla's, not the panel's: the light and dark doors only frame them.
     */
    static List<Prototype> pollutionMap() {
        var out = new ArrayList<Prototype>();
        for (var layer : com.wormzjl.icheme.client.pollution.MapLayer.values()) {
            out.add(new Prototype("pollution-map-" + layer.name().toLowerCase(java.util.Locale.ROOT), 464, 254, (d, s) -> {
                int cell = 30, ox = 10, oy = 34;
                d.skin.title(d.c, 10, 10, "Pollution map, layer " + layer.name());
                for (int cz = 0; cz < 5; cz++) for (int cx = 0; cx < 7; cx++) {
                    int x = ox + cx * cell, y = oy + cz * cell;
                    d.c.fill(x, y, x + cell, y + cell, ((cx + cz) & 1) == 0 ? 0xFF5E8C3A : 0xFF6A9442);
                    int air = mapAir(cx, cz), ground = mapGround(cx, cz);
                    int argb = layer.argb(air, ground);
                    if (argb != 0) d.c.fill(x, y, x + cell, y + cell, argb);
                }
                d.c.outline(ox + 3 * cell, oy + 2 * cell, cell, cell, 0xFFFFFFFF);
                var lines = layer.tooltip(com.wormzjl.icheme.science.pollution.MapColumns.column(3, 2), mapAir(3, 2), mapGround(3, 2));
                var texts = new ArrayList<String>();
                var colours = new ArrayList<Integer>();
                for (var line : lines) {
                    var args = new Object[line.args().size()];
                    for (int i = 0; i < args.length; i++) args[i] = line.args().get(i) instanceof com.wormzjl.icheme.client.pollution.MapLayer.Key k ? Door.tr(k.key()) : line.args().get(i);
                    texts.add(Door.tr(line.key(), args));
                    colours.add(line.word() == null ? (line.args().isEmpty() ? 0xFF55FFFF : 0xFFFFFFFF) : switch (line.word()) {
                        case SAFE -> 0xFF55FF55;
                        case WARNING -> 0xFFFFFF55;
                        case DANGER -> 0xFFFFAA00;
                        case LETHAL, FLAMMABLE -> 0xFFFF5555;
                    });
                }
                int tw = 0;
                for (var t : texts) tw = Math.max(tw, d.m.width(t));
                int tx = ox + 7 * cell + 10, ty = oy + 4, th = texts.size() * 10 + 6;
                d.c.fill(tx - 3, ty - 4, tx + tw + 3, ty + th - 2, 0xF0100010);
                d.c.outline(tx - 3, ty - 4, tw + 6, th + 2, 0xFF5000FF);
                for (int i = 0; i < texts.size(); i++) d.c.text(texts.get(i), tx, ty + i * 10, colours.get(i));
            }));
        }
        return out;
    }

    /** The air plume of the map sheets: east of the middle, toxic, falling off with distance. */
    static int mapAir(int cx, int cz) {
        double d = Math.hypot(cx - 4.5, cz - 2), index = 1.4 / (1 + d * d);
        return com.wormzjl.icheme.science.pollution.MapColumns.quantise(index < 0.1 ? 0 : index) << 8 * com.wormzjl.icheme.science.pollution.Channel.TOXIC.ordinal();
    }

    /** The polluted ground of the map sheets: west of the middle, one byte. */
    static int mapGround(int cx, int cz) {
        double d = Math.hypot(cx - 1.5, cz - 2), index = 2.0 / (1 + d * d);
        return index < 0.1 ? 0 : com.wormzjl.icheme.science.pollution.MapColumns.quantise(index);
    }


    static List<Prototype> batchStill() {
        var out = new ArrayList<Prototype>();
        var outlet = new ConstructorColumn.Outlet(1, 0, STANDING);
        for (var options : List.of(new com.wormzjl.icheme.science.equipment.BatchStillOptions(com.wormzjl.icheme.science.equipment.BatchStillOptions.Heater.SOLID,
                        com.wormzjl.icheme.science.equipment.BatchStillOptions.Condenser.BUILT_IN, 4),
                new com.wormzjl.icheme.science.equipment.BatchStillOptions(com.wormzjl.icheme.science.equipment.BatchStillOptions.Heater.ELECTRIC,
                        com.wormzjl.icheme.science.equipment.BatchStillOptions.Condenser.NONE, 0))) {
            var page = ConstructorColumn.design(new ConstructorColumn.Design(VesselPlacement.Form.BATCH_STILL, 500, 1, 0, 1, 0, 0, new ProcessUnit.Bank(1, 1), null, outlet, 16,
                    com.wormzjl.icheme.science.equipment.TowerBank.ONE, MachineDuty.NONE, com.wormzjl.icheme.science.equipment.ExchangerType.STANDARD, options), DIALOG);
            out.add(new Prototype("equipment-constructor-still-" + options.heater().key(), 464, 254, (d, k) -> constructorDoor(d, page, "Batch still", "change", "", 0, Map.of()), true));
        }
        return out;
    }

    /**
     * A flare stack (batch 2026-11-09-flare-stack): its page flaring and with its flame out, its constructor design page, and
     * the heat equipment's choice with the flare's tile.
     */
    static List<Prototype> flareStack() {
        var out = new ArrayList<Prototype>();
        var outlet = new ConstructorColumn.Outlet(1, 0, STANDING);
        var flare = ConstructorColumn.design(new ConstructorColumn.Design(VesselPlacement.Form.FLARE_STACK, .3, 1, 0, 0, 0, 0, new ProcessUnit.Bank(1, 1), null, outlet, 16, com.wormzjl.icheme.science.equipment.TowerBank.ONE), DIALOG);
        out.add(new Prototype("equipment-constructor-flare", 464, 254, (d, s) -> constructorDoor(d, flare, "Flare stack", "change", DIALOG.get(CONSTRUCTOR + "flare_rating", "212.4", "32"), Palette.ACCENT, Map.of()), true));
        out.add(new Prototype("equipment-constructor-choose-heat", 464, 254, (d, s) -> constructorDoor(d, ConstructorColumn.choose(ConstructorColumn.Category.HEAT,
                ConstructorColumn.Equipment.INDUCED_DRAFT_COOLING_TOWER, 16, DIALOG), "Constructor", "back", null, 0, Map.of()), true));
        return out;
    }

    /** A kettle's design page with its Service (batch 2026-12-04-steam-generation, plan 3.10): a reboiler and a steam generator. */
    private static List<Prototype> kettleConstructors() {
        var out = new ArrayList<Prototype>();
        var form = VesselPlacement.Form.KETTLE;
        var sizes = com.wormzjl.icheme.science.equipment.ConstructorDefaults.sizes(form);
        var design = UnitDesign.of(form.kind());
        var outlet = new ConstructorColumn.Outlet(1, 0, STANDING);
        for (var service : EquipmentShape.Service.values()) {
            // In steam service the tubes follow the shell (batch 2026-12-09-boiler-revision, D1), as the constructor sets them.
            int tubes = design.fixedProportions(service) ? design.defaultLength(sizes.diameter(), service) : sizes.length();
            var page = ConstructorColumn.design(new ConstructorColumn.Design(form, sizes.diameter(), tubes,
                    design.defaultSupport(sizes.diameter(), sizes.length()), 0, 0, 0, ProcessUnit.Bank.ONE, null, outlet, 16,
                    com.wormzjl.icheme.science.equipment.TowerBank.ONE, MachineDuty.NONE, com.wormzjl.icheme.science.equipment.ExchangerType.STANDARD,
                    com.wormzjl.icheme.science.equipment.BatchStillOptions.DEFAULT, com.wormzjl.icheme.science.integrity.Metallurgy.CARBON_STEEL,
                    EquipmentShape.ExchangerBypass.NONE, 0, service), DIALOG);
            out.add(new Prototype("equipment-constructor-kettle-" + service.name().toLowerCase(java.util.Locale.ROOT).replace('_', '-'), 464, 254,
                    (d, theme) -> constructorDoor(d, page, "Kettle", "change", "", Palette.ACCENT, Map.of()), true));
        }
        return out;
    }

    private static List<Prototype> heaterConstructors() {
        var out = new ArrayList<Prototype>();
        for (var form : List.of(VesselPlacement.Form.VERTICAL_HEATER, VesselPlacement.Form.CABIN_HEATER)) {
            var sizes = com.wormzjl.icheme.science.equipment.ConstructorDefaults.sizes(form);
            var design = UnitDesign.of(form.kind());
            var outlet = new ConstructorColumn.Outlet(1, 0, STANDING);
            var page = ConstructorColumn.design(new ConstructorColumn.Design(form, sizes.diameter(), sizes.length(),
                    design.defaultSupport(sizes.diameter(), sizes.length()), 0, 0, 0, ProcessUnit.Bank.ONE,
                    null, outlet, 16, com.wormzjl.icheme.science.equipment.TowerBank.ONE), DIALOG);
            var shape = EquipmentShape.unit(form.kind(), sizes.diameter(), sizes.length(), EquipmentShape.Heading.NORTH, 3);
            var held = design.held(shape);
            String status = DIALOG.get(CONSTRUCTOR + held.key(), held.args());
            String type = form == VesselPlacement.Form.VERTICAL_HEATER ? "vertical" : "cabin";
            String title = form == VesselPlacement.Form.VERTICAL_HEATER ? "Vertical heater" : "Cabin heater";
            out.add(new Prototype("equipment-constructor-heater-" + type, 464, 254,
                    (d, theme) -> constructorDoor(d, page, title, "change", status, Palette.ACCENT, Map.of()), true));
        }
        return out;
    }

    /** Two raised alarms (batch 2026-11-09-furnace-fuel-power): the alarms group is last on a DCS's controller list and a controller box's loop page. */
    static final List<ControlColumns.Alarm> ALARMS=List.of(new ControlColumns.Alarm("EQ-0007","NO_FUEL","Fired heater, 120, 64, -40"),new ControlColumns.Alarm("EQ-0012","LOW_FUEL","Fired heater, 96, 64, -12"));
    static <T> List<T> plus(List<T> a,List<T> b){var out=new ArrayList<T>(a);out.addAll(b);return out;}
    static List<Prototype> controlPanels(){
        var out=new ArrayList<Prototype>();
        for(boolean dcs:new boolean[]{false,true})for(boolean compact:new boolean[]{false,true}){
            var layout=ControlColumns.layout(compact?320:640,compact?240:480,dcs);
            out.add(new Prototype((dcs?"control-dcs":"control-local")+(compact?"-compact":"-wide"),layout.width(),layout.height(),(d,s)->{
            d.skin.title(d.c,10,10,dcs?"DCS":"Local controller");
            var view=new ControlColumns.View(true,"m","%",true,"LT-0012 / LEVEL","37.0","CV-0021","CONTROLLING",true,ControlColumns.Variable.LEVEL);
            // KitDoor shares the long loop column's scroll offset; this one-row controller list is above the end view.
            if(layout.split()&&!d.end)doorColumn(d,plus(ControlColumns.controllers(List.of(new ControlColumns.Choice("controller:1","Drum level",true)),DIALOG::get),ControlColumns.alarms(ALARMS,DIALOG::get)),layout.areas().getFirst(),Map.of(),"DCS controller list");
            if(layout.chooser()!=null)d.skin.button(d.c,layout.chooser(),DIALOG.get("control.controllers"),Skin.Press.REST,false);
            doorColumn(d,dcs?ControlColumns.loop(view,DIALOG::get):plus(ControlColumns.loop(view,DIALOG::get),ControlColumns.alarms(ALARMS,DIALOG::get)),layout.areas().getLast(),Map.of("name","Drum level","target","25"),"Level control");
            dialogFooter(d,DIALOG.get("control.close"),DIALOG.get("control.apply"));
            },true));
        }
        var compact=ControlColumns.layout(320,240,true);
        out.add(new Prototype("control-dcs-controller-list",compact.width(),compact.height(),(d,s)->{
            d.skin.title(d.c,10,10,"DCS");
            d.skin.button(d.c,compact.chooser(),DIALOG.get("control.back"),Skin.Press.REST,false);
            doorColumn(d,plus(ControlColumns.controllers(List.of(new ControlColumns.Choice("controller:1","Drum level",true),new ControlColumns.Choice("controller:2","Feed flow",false)),DIALOG::get),ControlColumns.alarms(ALARMS,DIALOG::get)),compact.areas().getFirst(),Map.of(),"Compact controller list");
            dialogFooter(d,DIALOG.get("control.close"));
        }));
        out.add(new Prototype("control-instrument-ids",246,254,(d,s)->{
            d.skin.title(d.c,10,10,"Drum instruments");
            var rows=new ArrayList<Column.Row>();
            rows.add(new Column.Group("Readings",null,List.of(new Column.Reading("level","Liquid level","25","%",null))));
            rows.addAll(DeviceColumn.instrumentIds(List.of("LT-0012 / Liquid level","PT-0013 / Pressure probe"),TEXTS));
            doorColumn(d,rows,new Rect(10,30,226,184),Map.of(),"Instrument IDs");
            dialogFooter(d,"Close");
        }));
        return out;
    }

    static Prototype exchangerTypes() {
        return new Prototype("exchanger-types",464,254,(d,s)-> {
            var page=ConstructorColumn.design(new ConstructorColumn.Design(VesselPlacement.Form.EXCHANGER,2.25,7,2,3,0,0,ProcessUnit.Bank.ONE,null,
                    new ConstructorColumn.Outlet(1,0,STANDING),16,com.wormzjl.icheme.science.equipment.TowerBank.ONE,MachineDuty.NONE,
                    com.wormzjl.icheme.science.equipment.ExchangerType.CROSSFLOW),DIALOG);
            constructorDoor(d,page,"Heat exchanger","change",DIALOG.get(CONSTRUCTOR+"surface","2,658"),Palette.ACCENT,Map.of());
            var b=d.skin.well(d.c,new Rect(203,30,251,170));
            d.c.text("Two tube passes",b.x()+8,b.y()+10,Palette.ACCENT);
            d.c.text("Upper internal space",b.x()+8,b.y()+35,Palette.TEXT);
            d.c.fill(b.x()+20,b.y()+55,b.x()+220,b.y()+65,Palette.LINE);
            d.c.outline(b.x()+20,b.y()+50,200,80,Palette.ACCENT);
            d.c.fill(b.x()+20,b.y()+116,b.x()+220,b.y()+126,Palette.LINE);
            d.c.text("Lower internal space",b.x()+8,b.y()+139,Palette.TEXT);
        },true);
    }

    // ---- One dense fluid (batch 2026-11-15-supercritical-fluids, S5) ----



    // ---- The plunger pump (batch 2026-11-15-supercritical-fluids, S8; -Donly=plunger) ----


    // ---- W10d's pump readings and curve (batch 2026-11-03-rotating-machinery, decision D37; W10D_BUILD_PLAN.md) ----


    // ---- W7's machine pages (batch 2026-11-03-rotating-machinery, owner decision D31: option A, each machine its own page) ----

    static final String MACHINE = MachineColumn.KEY;

    /** A machine text under {@code gui.icheme.machine.}. */
    static String mt(String key, Object... args) {
        return DIALOG.get(MACHINE + key, args);
    }

    /**
     * A pump casing's page with the Drive group (the shipped DeviceColumn): a 30 kW 2-pole motor on a variable drive at 2950
     * rpm driving P-101, 100 m³/h at 80 m, efficiency 70 %, speed 100 %.
     */
    static DeviceColumn.Input casingInput() {
        return new DeviceColumn.Input(Kind.PUMP, true, true, true, "bar", "°C", "/h", DeviceColumn.Valve.NONE, null, false, null, null, List.of(),
                phases("volume", 0, 1, 0, 0), List.of(meter("temperature", "25.0", "°C"), meter("suction_pressure", "1.20", "bar"), meter("throughput", "5530.0", "kmol/h"),
                meter("pressure_rise", "7.83", "bar"), new DeviceColumn.Meter("head", "80.0", "m", TEXTS.get("head.hint")), meter("speed_share", "100.0", "%"),
                meter("shaft_power", "24.9", "kW"), new DeviceColumn.Meter("efficiency", "70.0", "%", TEXTS.get("efficiency.hint"))),
                new DeviceColumn.Drive(TEXTS.get("drive_line_poles", TEXTS.get("driver.motor"), "30.0", 2), TEXTS.get("drive_state", "RUNNING", "2950"), true, false), null);
    }

    /** A device page's frame around {@code rows} instead of a DeviceColumn.Input's (as {@link #devicePage}). */
    static Prototype devicePage(String file, int fw, int fh, List<Column.Row> rows, BiConsumer<Door, Skin> body) {
        var m = new HeatDiagramRender.Java2dCanvas(new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB).createGraphics()).measure();
        java.util.function.BiPredicate<Integer,Integer> fit = (w, h) -> FluidGuiLayout.fits(w, h, iw -> Column.place(rows, 10, FluidGuiLayout.DOOR_TOP, FluidGuiLayout.side(iw) - 10, m, Column.Metrics.COMPACT).bounds().h());
        int s = Math.max(1, Integer.getInteger("guiScale", 3)), gw = -Math.floorDiv(-fw, s), gh = -Math.floorDiv(-fh, s);
        System.out.printf(java.util.Locale.ROOT, "%-24s %d by %d window: player scale %d, %d by %d GUI px%n", file, fw, fh, s, gw, gh);
        return new Prototype(file, FluidGuiLayout.imageWidth(gw), FluidGuiLayout.imageHeight(gh), body, !fit.test(gw, gh));
    }

    /**
     * {@code rows} in a door column's view {@code area} (narrowed for its bar where taller), scrolled to its end where the door
     * asks, with their widgets; fields show {@code drafts}. Prints the column's height against the view as {@code what}.
     */
    /** {@code -Dfocus=<group title>}: the scrolled frames show the door column from that group instead of its end. */
    static final String FOCUS = System.getProperty("focus", "");

    static void doorColumn(Door d, List<Column.Row> rows, Rect area, Map<String, String> drafts, String what) {
        int tall = Column.place(rows, area.x(), area.y(), area.w(), d.m, Column.Metrics.COMPACT).bounds().h();
        int width = tall > area.h() ? area.w() - ScrollView.BAR - 4 : area.w();
        var column = Column.place(rows, area.x(), area.y(), width, d.m, Column.Metrics.COMPACT);
        var view = new ScrollView();
        view.layout(new Rect(area.x() - 2, area.y(), width + 4, area.h()), area.x() + width + 3, column.bounds().h());
        int stop = view.max();
        if (d.end && !FOCUS.isEmpty()) for (var p : column.rows())
            if (p.row() instanceof Column.Group g && g.title().equals(FOCUS)) { stop = Math.min(view.max(), p.rect().y() - area.y() - 12); break; }
        if (d.end && stop < view.max()) view.scrollTo(Math.max(0, stop));
        else while (d.end && view.offset() < view.max()) view.wheel(view.viewport().x() + 2, view.viewport().y() + 2, -1);
        d.c.clip(view.viewport());
        column.draw(d.c, -view.offset(), d.skin);
        for (var p : column.rows()) {
            if (p.row() instanceof Column.Field f) {
                var r = p.slots().get(f.key());
                if (view.visible(r)) d.skin.field(d.c, view.onScreen(r), drafts.getOrDefault(f.key(), ""), "", false);
            } else if (p.row() instanceof Column.Wide wide) {
                var r=p.slots().get(wide.key());
                if(view.visible(r))d.skin.field(d.c,view.onScreen(r),drafts.getOrDefault(wide.key(),""),"",false);
            } else if (p.row() instanceof Column.Selector selector) {
                var r = p.slots().get(selector.key());
                if (view.visible(r)) drawSelector(d, selector, view.onScreen(r));
            } else if (p.row() instanceof Column.Buttons b)
                for (var spec : b.buttons()) {
                    var r = p.slots().get(spec.key());
                    if (!view.visible(r)) continue;
                    if (spec.soft()) d.skin.softKey(d.c, view.onScreen(r), spec.text(), spec.latched());
                    else d.skin.button(d.c, view.onScreen(r), spec.text(), spec.latched() ? Skin.Press.CURRENT : !spec.active() ? Skin.Press.OFF : Skin.Press.REST, false);
                }
            else if (p.row() instanceof Column.Setting st && st.steps())
                for (var spec : List.of(st.minus(), st.plus())) {
                    var r = p.slots().get(spec.key());
                    if (view.visible(r)) d.skin.button(d.c, view.onScreen(r), spec.text(), Skin.Press.REST, false);
                }
        }
        d.c.unclip();
        view.drawBar(d.c, d.skin);
        if (!d.end && d.skin == PanelSkin.LIGHT) System.out.printf(java.util.Locale.ROOT, "%-24s column %3d px in a %d px view%n", what, column.bounds().h(), area.h());
    }

    /** A device page's door column (x 10 to {@code FluidGuiLayout.side}), its divider and the glass; returns the glass's inner box. */
    static Rect deviceDoor(Door d, List<Column.Row> rows, Map<String, String> drafts, String what) {
        int side = FluidGuiLayout.side(d.w), top = FluidGuiLayout.DOOR_TOP, bottom = d.h - FluidGuiLayout.DOOR_FOOT;
        doorColumn(d, rows, new Rect(10, top, side - 10, bottom - top), drafts, what);
        d.skin.vDivider(d.c, side + 13, top, bottom);
        return d.well(new Rect(side + 15, 72, d.w - side - 20, d.h - 50 - 72));
    }

    /** Push buttons at the footer's left under its divider, as MachineScreen places them: Close 50 px, the others 60, {@code primary} the confirm one (-1: none). */
    static void pushFooter(Door d, int primary, String... texts) {
        d.skin.hDivider(d.c, 8, d.w - 8, d.h - 35);
        int x = 10;
        for (int i = 0; i < texts.length; i++) {
            int w = i == 0 ? 50 : 60;
            d.skin.button(d.c, new Rect(x, d.h - 27, w, 18), texts[i], i == primary ? Skin.Press.PRIMARY : Skin.Press.REST, false);
            x += w + 6;
        }
    }

    /** The nameplate on the glass, as MachineScreen draws it. */
    static void nameplate(Door d, Rect box, List<String[]> lines) {
        int x = box.x() + 6, y = box.y() + 6, w = Math.min(box.w() - 12, 240);
        var all = new ArrayList<String[]>();
        all.add(new String[]{mt("nameplate"), ""});
        all.addAll(lines);
        for (int i = 0; i < all.size() && y + 10 <= box.bottom(); i++, y += 12) {
            d.c.text(d.m.cut(all.get(i)[0], w - 80), x, y, i == 0 ? Palette.MUTED : Palette.TEXT);
            d.c.text(all.get(i)[1], x + w - d.m.width(all.get(i)[1]), y, Palette.ACCENT);
            if (i == 0) d.c.hLine(x - 2, x + w + 2, y + 10, Palette.LINE);
        }
    }

    /** One machine's page from the shipped MachineColumn: its title strip, the one tab, the status once, the door, the nameplate, the footer. */
    static Prototype machinePage(String file, MachineColumn.Input in, String name, String status, Map<String, String> drafts, List<String[]> plate, boolean datasheet) {
        var rows = MachineColumn.rows(in, DIALOG);
        return devicePage(file, WINDOW[0], WINDOW[1], rows, (d, s) -> {
            d.title(mt("kind." + in.kind().name().toLowerCase(java.util.Locale.ROOT)));
            if (!name.isEmpty()) d.name(name, in.canEdit());
            d.tabs(0, TEXTS.get("overview"));
            d.status(status, MachineColumn.warns(status) ? Palette.WARN : Palette.MUTED);
            var box = deviceDoor(d, rows, drafts, file);
            nameplate(d, box, plate);
            boolean apply = in.canEdit() && in.kind().settable();
            if (datasheet) pushFooter(d, apply ? 2 : -1, apply ? new String[]{TEXTS.get("close"), TEXTS.get("datasheet"), TEXTS.get("apply")} : new String[]{TEXTS.get("close"), TEXTS.get("datasheet")});
            else pushFooter(d, apply ? 1 : -1, apply ? new String[]{TEXTS.get("close"), TEXTS.get("apply")} : new String[]{TEXTS.get("close")});
        });
    }

    /** Each machine's page (motor, motor tripped, steam turbine, generator, gearbox, creative motor, a reader) and the casing with its Drive group. */
    static List<Prototype> machinePages() {
        var t = DIALOG;
        var motorPlate = List.of(new String[]{mt("rating"), "30.0 kW"}, new String[]{mt("poles"), "2"}, new String[]{mt("drive"), mt("drive.variable")},
                new String[]{mt("rated_speed"), "2950 rpm"});
        var casing = casingInput();
        return List.of(
                machinePage("machine-motor", MachineColumnSamples.sample(MachineColumn.Kind.MOTOR, true, true, MachineColumn.Mode.SPEED, false, t), "M-101", "RUNNING",
                        Map.of("speed", "100"), motorPlate, true),
                machinePage("machine-motor-head", MachineColumnSamples.sample(MachineColumn.Kind.MOTOR, true, true, MachineColumn.Mode.HEAD, false, t), "M-101", "RUNNING",
                        Map.of(), motorPlate, true),
                machinePage("machine-motor-tripped", MachineColumnSamples.sample(MachineColumn.Kind.MOTOR, true, false, MachineColumn.Mode.SPEED, true, t), "M-102", "TRIPPED: OVERLOAD",
                        Map.of(), List.of(new String[]{mt("rating"), "30.0 kW"}, new String[]{mt("poles"), "2"}, new String[]{mt("drive"), mt("drive.fixed")},
                                new String[]{mt("rated_speed"), "2950 rpm"}), true),
                machinePage("machine-turbine", MachineColumnSamples.sample(MachineColumn.Kind.STEAM_TURBINE, true, true, MachineColumn.Mode.FLOW, false, t), "KT-101", "RUNNING",
                        Map.of(), List.of(new String[]{mt("rating"), "2500.0 kW"}, new String[]{mt("rated_speed"), "4200 rpm"}), true),
                machinePage("machine-turbine-tripped", MachineColumnSamples.sample(MachineColumn.Kind.STEAM_TURBINE, true, true, MachineColumn.Mode.SPEED, true, t), "KT-102", "TRIPPED: OVERSPEED",
                        Map.of("speed", "4200"), List.of(new String[]{mt("rating"), "2500.0 kW"}, new String[]{mt("rated_speed"), "4200 rpm"}), true),
                machinePage("machine-generator", MachineColumnSamples.sample(MachineColumn.Kind.GENERATOR, true, true, MachineColumn.Mode.SPEED, false, t), "G-101", "RUNNING",
                        Map.of("powerLimit", ""), List.of(new String[]{mt("rating"), "30.0 kW"}, new String[]{mt("poles"), "2"}, new String[]{mt("rated_speed"), "2950 rpm"}), true),
                machinePage("machine-gearbox", MachineColumnSamples.sample(MachineColumn.Kind.GEARBOX, true, true, MachineColumn.Mode.SPEED, false, t), "GB-101", "RUNNING",
                        Map.of("ratio", "0"), List.<String[]>of(new String[]{mt("rated_speed"), "12600 rpm"}), true),
                machinePage("machine-creative-motor", MachineColumnSamples.sample(MachineColumn.Kind.CREATIVE_MOTOR, true, true, MachineColumn.Mode.SPEED, false, t), "", "RUNNING",
                        Map.of("speed", "2950", "powerLimit", ""), List.<String[]>of(new String[]{mt("rated_speed"), "2950 rpm"}), false),
                machinePage("machine-motor-reader", MachineColumnSamples.sample(MachineColumn.Kind.MOTOR, false, true, MachineColumn.Mode.SPEED, false, t), "M-101", "RUNNING",
                        Map.of(), motorPlate, true),
                devicePage("machine-casing", WINDOW[0], WINDOW[1], casing, (d, s) -> {
                    d.title("Centrifugal pump");
                    d.name("P-101", true);
                    d.tabs(0, "Overview", "Datasheet");
                    d.status(Door.tr("gui.icheme.fluid.flowing"), Palette.MUTED);
                    var box = device(d, casing, Map.of("volumeFlow", "100.0", "maximumAddedPressure", "10.0"));
                    contents(d, box, 1, List.of(new String[]{"Component", "Mole %", "kmol/h"}, new String[]{"Water", "100.0", "5530"}));
                    d.footer(2, "Close", "Apply", "Mole", "°C", "bar", "/h");
                }));
    }

    // ---- The electrical substation's page (batch 2026-12-01-control-system, brief 18, step 6; -Donly=substation) ----

    /**
     * The substation's page from the shipped SubstationColumn at the image sizes of a 960 by 540, a 480 by 270 and a 320 by
     * 240 GUI window: charging, empty (NO POWER), a 630 MW one discharging at its rating (OVER CAPACITY), and before the first view.
     */
    static List<Prototype> substationPages() {
        var charging = new com.wormzjl.icheme.runtime.fluid.SubstationView(140, 2.5e6, 7.5e8, 2.1e8, -1.25e6, false, false, false);
        var empty = new com.wormzjl.icheme.runtime.fluid.SubstationView(140, 2.5e6, 7.5e8, 0, 0, true, true, false);
        var large = new com.wormzjl.icheme.runtime.fluid.SubstationView(141, 6.3e8, 1.89e11, 1.512e11, 6.3e8, false, false, true);
        var out = new ArrayList<Prototype>();
        for (int[] size : new int[][]{{790, 524}, {464, 254}, {304, 224}}) {
            String at = "-" + size[0] + "x" + size[1];
            out.add(substationPage("substation-charging" + at, size, charging, "SS-101"));
            out.add(substationPage("substation-empty" + at, size, empty, "SS-101"));
            out.add(substationPage("substation-630-discharging" + at, size, large, "SS-102"));
            out.add(substationPage("substation-waiting" + at, size, null, ""));
        }
        return out;
    }

    /** One substation sheet as SubstationScreen draws it: the title strip (help and theme keys), the Overview tab, the status, the door, the glass, Close and Datasheet. */
    static Prototype substationPage(String file, int[] size, com.wormzjl.icheme.runtime.fluid.SubstationView view, String name) {
        var rows = com.wormzjl.icheme.client.gui.common.SubstationColumn.rows(com.wormzjl.icheme.client.gui.common.SubstationColumn.input(view), DIALOG);
        return new Prototype(file, size[0], size[1], (d, s) -> {
            d.strip = TitleStrip.placeKeys(d.w, 2, DIALOG.get("vessel.title.substation"), d.m);
            d.skin.title(d.c, TitleStrip.TITLE_X, TitleStrip.TITLE_Y, d.strip.kind());
            var keys = FluidGuiLayout.titleKeys(d.w, true);
            d.skin.iconKey(d.c, keys.getFirst(), Skin.Icon.THEME, false);
            d.skin.iconKey(d.c, keys.getLast(), Skin.Icon.HELP, false);
            if (!name.isEmpty()) d.name(name, false);
            var tab = FluidGuiLayout.tabs(d.w, 1).getFirst();
            d.skin.button(d.c, new Rect(tab.x(), 29, tab.width(), 18), TEXTS.get("overview"), Skin.Press.CURRENT, false);
            var status = view == null ? null : com.wormzjl.icheme.client.gui.common.SubstationColumn.status(view);
            d.status(status == null ? mt("waiting_first") : DIALOG.get(status.key()), status != null && status.warns() ? Palette.WARN : Palette.MUTED);
            var layout = com.wormzjl.icheme.client.gui.common.MachineOverview.layout(d.w, d.h);
            doorColumn(d, rows, layout.door(), Map.of(), file);
            d.skin.vDivider(d.c, layout.glass().x() - 2, FluidGuiLayout.DOOR_TOP, d.h - FluidGuiLayout.DOOR_FOOT);
            d.well(layout.glass());
            com.wormzjl.icheme.client.gui.common.SubstationColumn.draw(d.c, layout, 0, view, DIALOG);
            pushFooter(d, -1, TEXTS.get("close"), TEXTS.get("datasheet"));
        }, size[1] < 254);
    }

    // ---- W6b's Create coupling page (batch 2026-11-03-rotating-machinery, form A, decision D40; -Donly=create-coupling) ----

    /**
     * The Create coupling's page as the game draws it (D41): a published MachineView through MachineColumn.input and its
     * nameplate, no switches, no Apply: the 30 kW pump train of W6B_BUILD_PLAN
     * section 1 behind an auto gearbox (11.52), 24.9 kW at the pump, 25.4 kW at the coupling over the gear's 98 %, so 17,345 su at
     * 1.465 W per su. RUNNING on 40 large water wheels (20,480 su, 3,135 spare); POWER LIMITED on 24 (12,288 su, all drawn: the
     * train slows to 2629 rpm, 18.0 kW by the cube law); NO ROTATION with Create at rest.
     */
    static List<Prototype> createCoupling() {
        var t = DIALOG;
        return List.of(
                coupling("create-coupling-running", MachineColumnSamples.couplingSample("RUNNING", 256, 2950, 17345, 20480, 25.41e3), t),
                coupling("create-coupling-limited", MachineColumnSamples.couplingSample("POWER LIMITED", 256, 2629, 12287, 12288, 18.0e3), t),
                coupling("create-coupling-no-rotation", MachineColumnSamples.couplingSample("NO ROTATION", 0, 0, 0, 0, 0), t));
    }

    /** One coupling sheet from view {@code v}, for a player who may build (as MachineScreen: the coupling's rows, its nameplate, Close only). */
    static Prototype coupling(String file, com.wormzjl.icheme.runtime.fluid.MachineView v, HeatControlColumn.Texts t) {
        return machinePage(file, MachineColumn.input(v, true, true, MachineColumn.Mode.SPEED, t), "", v.status(), Map.of(), MachineColumn.nameplate(v, t), false);
    }

    // ---- N1's title strip (the owner 2026-11-03: "You can put the equipment name here") ----

    /** A 32-character name of the widest letters, and a 32-character name as a plant would write it. */
    static final String WIDEST = "W".repeat(32), LONG = "CDU-1 crude charge pump P-101A/B";

    /** One strip a row: the screen, its width, its theme key, the kind, the name, an editor's entry or a reader's text. */
    record StripCase(String screen, int width, int key, String kind, String name, boolean editor) {
    }

    static final List<StripCase> STRIPS = List.of(
            new StripCase("device", 448, 18, "Centrifugal pump", "P-101", true),
            new StripCase("device", 448, 18, "Centrifugal pump", "", true),
            new StripCase("device", 448, 18, "Centrifugal pump", WIDEST, true),
            new StripCase("device", 448, 18, "Centrifugal pump", LONG, false),
            new StripCase("device", 448, 18, "Circulating fluidized-bed boiler", LONG, true),
            new StripCase("device", 790, 18, "Natural-draft cooling tower", LONG, true),
            new StripCase("assembly", 448, 18, "Distillation column", "T-101", true),
            new StripCase("datasheet", 400, 0, "Circulating fluidized-bed boiler", WIDEST, true),
            new StripCase("datasheet", 400, 0, "Drum", "", false));

    /** Each case on its own band of door, its screen and width beside it; prints each name place's width (STRIP). */
    static Prototype titleStrip() {
        int band = 30;
        return new Prototype("title-strip", 1000, STRIPS.size() * (band + 6) + 4 + band + 6, (d, s) -> {
            for (int i = 0; i <= STRIPS.size(); i++) {
                int dy = 4 + i * (band + 6);
                if (i == STRIPS.size()) {
                    // The constructor's header as built: its 200 px panel holds the kind and Change, no room for the entry.
                    d.skin.page(d.c, new Rect(0, dy, ConstructorColumn.PANEL, band));
                    String title = ConstructorColumn.title(LONG, "Horizontal drum", "Drum", d.m, (nm, k) -> nm + " · " + k);
                    d.skin.title(d.c, 10, dy + 10, title);
                    d.c.text("constructor 200 px, as built (no room for a " + TitleStrip.NAME + " px entry)", 810, dy + 10, Palette.MUTED);
                    continue;
                }
                var k = STRIPS.get(i);
                d.skin.page(d.c, new Rect(0, dy, k.width(), band));
                var strip = TitleStrip.place(k.width(), k.key(), k.kind(), d.m);
                d.skin.title(d.c, TitleStrip.TITLE_X, TitleStrip.TITLE_Y + dy, strip.kind());
                if (k.key() > 0) d.skin.iconKey(d.c, new Rect(k.width() - 10 - k.key(), 5 + dy, k.key(), 18), Skin.Icon.THEME, false);
                var place = strip.name() == null ? null : strip.name().moved(0, dy);
                if (place != null && k.editor()) d.skin.field(d.c, place, k.name(), TEXTS.get("name"), false);
                else if (place != null) {
                    int[] at = TitleStrip.textAt(place);
                    d.skin.text(d.c, TitleStrip.text(k.name(), place, d.m), at[0], at[1], Palette.TEXT);
                }
                d.c.text(k.screen() + " " + k.width() + " px, " + (k.editor() ? "editor" : "reader"), 810, dy + 10, Palette.MUTED);
                if (d.skin == PanelSkin.LIGHT) System.out.printf(java.util.Locale.ROOT, "STRIP %-9s %3d px %-34s name place %s px%n", k.screen(), k.width(), k.kind(),
                        strip.name() == null ? "none" : Integer.toString(strip.name().w()));
            }
        });
    }

    // ---- A machine's design point (batch 2026-11-03-rotating-machinery, option A, owner pick 2026-11-04) ----

    /** The shipped design page of a pump, a motor and a steam turbine: Duty, then Speed and Drive or Inlet steam and Exhaust, then Place. */
    static List<Prototype> machines() {
        var outlet = new ConstructorColumn.Outlet(1, 0, STANDING);
        var one = com.wormzjl.icheme.science.equipment.TowerBank.ONE;
        var bank = new ProcessUnit.Bank(1, 1);
        var pump = ConstructorColumn.design(new ConstructorColumn.Design(VesselPlacement.Form.PUMP, UnitDesign.of(com.wormzjl.icheme.science.equipment.EquipmentShape.Kind.PUMP).size(MachineDuty.pump(200, 100, 2)), 1, 0, 3, 0, 0, bank, null, outlet, 16, one,
                MachineDuty.pump(200, 100, 2)), DIALOG);
        var motor = ConstructorColumn.design(new ConstructorColumn.Design(VesselPlacement.Form.MOTOR, 250, 1, 2, 3, 0, 0, bank, null, outlet, 16, one,
                MachineDuty.motor(250, 4, MachineDuty.Drive.FIXED)), DIALOG);
        var turbine = ConstructorColumn.design(new ConstructorColumn.Design(VesselPlacement.Form.STEAM_TURBINE, UnitDesign.of(com.wormzjl.icheme.science.equipment.EquipmentShape.Kind.STEAM_TURBINE).size(MachineDuty.turbine(2500, MachineDuty.Steam.HP, 450)), 1, 2, 3, 0, 0, bank, null, outlet, 16, one,
                MachineDuty.turbine(2500, MachineDuty.Steam.HP, 450)), DIALOG);
        return List.of(
                new Prototype("equipment-constructor-pump", 464, 254, (d, s) -> constructorDoor(d, pump, "Pump", "change",
                        DIALOG.get(CONSTRUCTOR + "pump_flow", "200", "100", "78"), Palette.ACCENT, Map.of()), true),
                new Prototype("equipment-constructor-motor", 464, 254, (d, s) -> constructorDoor(d, motor, "Motor", "change",
                        DIALOG.get(CONSTRUCTOR + "motor.rating", "250", "1,500", "0.75"), Palette.ACCENT, Map.of()), true),
                new Prototype("equipment-constructor-turbine", 464, 254, (d, s) -> constructorDoor(d, turbine, "Steam turbine", "change",
                        DIALOG.get(CONSTRUCTOR + "steam_turbine.power", "2,500", "4,200", "450"), Palette.ACCENT, Map.of()), true));
    }

    // ---- The column calculator: the shipped CalculatorColumn on its door (GUI_REVIEW.md order 5) ----

    /** The Column page with draw D1 selected and the Results page's profiles, at the smallest split door, a one-column door and a wide one. */
    static List<Prototype> calculator() {
        return List.of(new Prototype("column-calculator", 464, 254, (d, s) -> calculatorDoor(d, CalculatorColumn.Page.COLUMN, CalculatorColumn.Metric.TEMPERATURE), true),
                new Prototype("column-calculator-narrow", 380, 254, (d, s) -> calculatorDoor(d, CalculatorColumn.Page.COLUMN, CalculatorColumn.Metric.TEMPERATURE), true),
                new Prototype("column-calculator-wide", 533, 280, (d, s) -> calculatorDoor(d, CalculatorColumn.Page.COLUMN, CalculatorColumn.Metric.TEMPERATURE)),
                new Prototype("column-calculator-results", 464, 254, (d, s) -> calculatorDoor(d, CalculatorColumn.Page.RESULTS, CalculatorColumn.Metric.TEMPERATURE)),
                new Prototype("column-calculator-results-wide", 533, 280, (d, s) -> calculatorDoor(d, CalculatorColumn.Page.RESULTS, CalculatorColumn.Metric.TRAFFIC)),
                // C1 (COOLER_MODEL_PLAN.md section 6): the condenser's third choice, air then water, with its banks and its trim's shells.
                new Prototype("column-calculator-air-then-water", 464, 254, (d, s) -> calculatorDoor(d, CalculatorColumn.Page.EQUIPMENT, CalculatorColumn.Metric.TEMPERATURE), true),
                new Prototype("column-calculator-air-then-water-narrow", 380, 254, (d, s) -> calculatorDoor(d, CalculatorColumn.Page.EQUIPMENT, CalculatorColumn.Metric.TEMPERATURE), true),
                // W8 (rotating machinery, D43, option B as built): the pump keys gone, the pumps' duties as one table on the glass, rated and before a rating.
                new Prototype("pump-duty-table", 464, 254, (d, s) -> calculatorDoor(d, CalculatorColumn.Page.EQUIPMENT, CalculatorColumn.Metric.TEMPERATURE, twoPumparounds(), GuiPrototypes::dutyTable), true),
                new Prototype("pump-duty-table-narrow", 380, 254, (d, s) -> calculatorDoor(d, CalculatorColumn.Page.EQUIPMENT, CalculatorColumn.Metric.TEMPERATURE, twoPumparounds(), GuiPrototypes::dutyTable), true),
                new Prototype("pump-duty-table-unrated", 464, 254, (d, s) -> calculatorDoor(d, CalculatorColumn.Page.EQUIPMENT, CalculatorColumn.Metric.TEMPERATURE, twoPumparounds(), GuiPrototypes::unratedTable)));
    }

    /** The draft's entries as the door shows them. */
    static final Map<String, String> CALCULATOR = Map.ofEntries(Map.entry("s2", "20"), Map.entry("s9", "8.0"), Map.entry("s7", "1.20"), Map.entry("s0", "420"),
            Map.entry("s1", "180.0"), Map.entry("s3", "8"), Map.entry("s4", "45.0"), Map.entry("s6", "2.50"), Map.entry("s5", "12.0"), Map.entry("d0rate", "60.0"),
            Map.entry("d0stage", "14"));

    /** A made-up accepted result down the 22 nodes: temperature, and the four phases' flows (water vapour only in the top half, no aqueous phase below tray 6). */
    static double[][] calculatorProfile(CalculatorColumn.Metric metric) {
        int nodes = 22;
        if (metric == CalculatorColumn.Metric.TEMPERATURE) {
            var t = new double[1][nodes];
            for (int i = 0; i < nodes; i++) t[0][i] = 45 + 190 * Math.pow(i / 21.0, 0.8);
            return t;
        }
        var f = new double[4][nodes];
        for (int i = 0; i < nodes; i++) {
            f[0][i] = i == 0 ? 1050 : 900 + 30 * Math.sin(i / 3.0) + (i >= 8 ? 420 : 0);
            f[1][i] = i == nodes - 1 ? Double.NaN : 1300 - 25 * i;
            f[2][i] = i < 11 ? 180 - 12 * i : Double.NaN;
            f[3][i] = i < 6 ? 60 - 9 * i : Double.NaN;
        }
        return f;
    }

    /**
     * The calculator's door as ColumnCalculatorV3Screen draws it: the title and the theme key; the tabs, the page shown
     * latched; the status once; the footer's divider and the display keys' tray; the glass (the drawing with D1
     * selected, or a profile) left of the door columns, one view over them, scrolled to its end where the door asks;
     * Templates, Solve (primary) and Save; the basis and temperature keys.
     */
    static void calculatorDoor(Door d, CalculatorColumn.Page page, CalculatorColumn.Metric metric) {
        calculatorDoor(d, page, metric, null);
    }

    /** The shipped Equipment page of a crude column with two pumparounds, an air-then-water condenser and a kettle. */
    static CalculatorColumn.Rows twoPumparounds() {
        return CalculatorColumn.equipment(new CalculatorColumn.EquipmentInput(false, ColumnComponents.Condenser.AIR_THEN_WATER, 2, true, new ColumnComponents.Units(2, 1, List.of(1, 2), 3), true), DIALOG);
    }

    /**
     * W8 (batch 2026-11-03-rotating-machinery, D43): the pumps' duties on the glass through the shipped builder
     * ({@link CalculatorColumn#pumpDuties}), at sample duties: reflux 60 m³/h and 55 m of naphtha (700 kg/m³); PA 1 250 m³/h and 45 m of
     * kerosene (760); PA 2 350 m³/h and 50 m of gas oil (820), each through {@link com.wormzjl.icheme.science.flowsheet.sizing.PumpSizing#duty}.
     */
    static void dutyTable(Door d, Rect box) {
        var t = DIALOG;
        var pumps = List.of(sampleDuty(t.get("column.component_reflux_pump"), 60, 55, 700), sampleDuty(t.get("column.component_pa", 1), 250, 45, 760),
                sampleDuty(t.get("column.component_pa", 2), 350, 50, 820));
        drawDuties(d, box, pumps, "pump duty table");
    }

    /** The same table before the sheet has a rating: each number a dash, and the note under it. */
    static void unratedTable(Door d, Rect box) {
        var t = DIALOG;
        drawDuties(d, box, List.of(CalculatorColumn.PumpDuty.unknown(t.get("column.component_reflux_pump")), CalculatorColumn.PumpDuty.unknown(t.get("column.component_pa", 1)),
                CalculatorColumn.PumpDuty.unknown(t.get("column.component_pa", 2))), "pump duty table, unrated");
    }

    static void drawDuties(Door d, Rect box, List<CalculatorColumn.PumpDuty> pumps, String what) {
        var sheet = CalculatorColumn.pumpDuties(pumps, box.w(), d.m, DIALOG);
        CalculatorColumn.draw(d.c, sheet, box, 0);
        if (d.skin == PanelSkin.LIGHT && !d.end)
            System.out.printf(java.util.Locale.ROOT, "%-28s glass %d by %d: table %d px tall, %d lines%n", what, box.w(), box.h(), sheet.height(), sheet.lines().size());
    }

    static CalculatorColumn.PumpDuty sampleDuty(String name, double flow, double head, double density) {
        var load = new com.wormzjl.icheme.science.flowsheet.sizing.PumpSizing.Load(flow, head, 0, null, density);
        // The duty at the size the calculator picks for it (PumpSizing.duty takes the size since the sized pump speed).
        var duty = com.wormzjl.icheme.science.flowsheet.sizing.PumpSizing.duty(load, com.wormzjl.icheme.science.flowsheet.sizing.PumpSizing.auto(load).size());
        return new CalculatorColumn.PumpDuty(name, duty.flow(), duty.head(), duty.shaft(), duty.npsh(), duty.motor());
    }

    static void calculatorDoor(Door d, CalculatorColumn.Page page, CalculatorColumn.Metric metric, CalculatorColumn.Rows override) {
        calculatorDoor(d, page, metric, override, null);
    }

    /** The calculator door with {@code override}'s rows, and {@code glass} painting the Equipment page's glass (null: left empty, as the screen leaves it). */
    static void calculatorDoor(Door d, CalculatorColumn.Page page, CalculatorColumn.Metric metric, CalculatorColumn.Rows override, BiConsumer<Door, Rect> glass) {
        var t = DIALOG;
        d.skin.title(d.c, 10, 10, d.m.cut(HeatDiagramRender.tr("block.icheme.process_simulator"), CalculatorColumn.title(d.w)));
        d.skin.iconKey(d.c, CalculatorColumn.theme(d.w), Skin.Icon.THEME, false);
        var tabs = CalculatorColumn.tabs(page, t);
        var tabSlots = CalculatorColumn.tabSlots(d.w);
        for (int i = 0; i < tabs.size(); i++) {
            var spec = tabs.get(i);
            d.skin.button(d.c, tabSlots.get(i), spec.text(), spec.latched() ? Skin.Press.CURRENT : !spec.active() ? Skin.Press.OFF : Skin.Press.REST, false);
        }
        var status = CalculatorColumn.status(new CalculatorColumn.StatusInput(false, false, "", "", false, false, false, null, true, false, null), t);
        d.skin.status(d.c, CalculatorColumn.display(d.w), status.text(), status.palette());
        var rows = override != null ? override : page == CalculatorColumn.Page.COLUMN
                ? CalculatorColumn.column(new CalculatorColumn.ColumnInput(false, true, "°C", "bar", "kmol/h", CalculatorColumn.Connection.DRAW, 0, true, true, true, true), t)
                : page == CalculatorColumn.Page.EQUIPMENT
                ? CalculatorColumn.equipment(new CalculatorColumn.EquipmentInput(false, ColumnComponents.Condenser.AIR_THEN_WATER, 1, true, new ColumnComponents.Units(2, 1, List.of(1), 3), true), t)
                : CalculatorColumn.results(new CalculatorColumn.ResultsInput(false, CalculatorColumn.View.PROFILES, metric, List.of(), 0, 13, 20), t);
        boolean two = rows.two();
        d.skin.hDivider(d.c, 8, d.w - 8, d.h - CalculatorColumn.DIVIDER);
        d.skin.softKeys(d.c, CalculatorColumn.keys(d.w, d.h));
        for (int x : CalculatorColumn.dividers(d.w, d.h, two)) d.skin.vDivider(d.c, x, CalculatorColumn.TOP, d.h - CalculatorColumn.FOOT);
        var box = d.well(CalculatorColumn.glass(d.w, d.h, two));
        d.c.clip(box);
        if (page == CalculatorColumn.Page.COLUMN) {
            var shares = new double[22];
            for (int i = 0; i < shares.length; i++) shares[i] = Math.pow(i / 21.0, 0.8);
            var in = new CalculatorColumn.DrawingInput(20, 7, List.of(new CalculatorColumn.Mark(0, 13, 0)), List.of(new CalculatorColumn.Mark(0, 10, 8)),
                    List.of(new CalculatorColumn.Mark(0, 21, 0)), 13, CalculatorColumn.Connection.DRAW, 0, shares);
            CalculatorColumn.draw(d.c, CalculatorColumn.drawing(in, box, 0, d.m, t, node -> ""), t);
        } else if (page == CalculatorColumn.Page.EQUIPMENT) {
            // The derived components' glass is the screen's own; the sheet shows the door (or a prototype's glass).
            if (glass != null) glass.accept(d, box);
        } else {
            var legend = metric == CalculatorColumn.Metric.TRAFFIC ? List.of(new CalculatorColumn.Legend(t.get("column.traffic.organic"), CalculatorColumn.TRAFFIC[0]),
                    new CalculatorColumn.Legend(t.get("column.traffic.vapor"), CalculatorColumn.TRAFFIC[1]), new CalculatorColumn.Legend(t.get("column.traffic.water"), CalculatorColumn.TRAFFIC[2]),
                    new CalculatorColumn.Legend(t.get("column.traffic.aqueous"), CalculatorColumn.TRAFFIC[3])) : List.<CalculatorColumn.Legend>of();
            String title = metric == CalculatorColumn.Metric.TRAFFIC ? t.get("column.traffic") : t.get("column.temperature", "°C");
            int head = CalculatorColumn.heading(d.c, box, title, legend, d.m);
            CalculatorColumn.profile(d.c, CalculatorColumn.plot(box, head), calculatorProfile(metric),
                    metric == CalculatorColumn.Metric.TRAFFIC ? CalculatorColumn.TRAFFIC : new int[]{Palette.ACCENT});
        }
        d.c.unclip();
        // The door columns in one view (KitDoor): each in its area, the bar right of the last.
        var areas = CalculatorColumn.door(d.w, d.h, two);
        var lists = rows.at(d.w);
        var columns = new ArrayList<Column>();
        int tall = 0;
        for (int i = 0; i < areas.size(); i++) {
            var a = areas.get(i);
            columns.add(Column.place(lists.get(i), a.x(), a.y(), a.w(), d.m, Column.Metrics.COMPACT));
            tall = Math.max(tall, columns.getLast().bounds().h());
        }
        var first = areas.getFirst();
        var view = new ScrollView();
        view.layout(new Rect(first.x() - 2, first.y(), areas.getLast().right() - first.x() + 4, first.h()), CalculatorColumn.bar(d.w), tall);
        while (d.end && view.offset() < view.max()) view.wheel(view.viewport().x() + 2, view.viewport().y() + 2, -1);
        d.c.clip(view.viewport());
        for (var column : columns) {
            column.draw(d.c, -view.offset(), d.skin);
            for (var p : column.rows()) {
                List<Column.Button> specs = p.row() instanceof Column.Buttons b ? b.buttons() : p.row() instanceof Column.Setting st && st.steps() ? List.of(st.minus(), st.plus()) : List.of();
                for (var spec : specs) {
                    var r = p.slots().get(spec.key());
                    if (view.visible(r)) d.skin.button(d.c, view.onScreen(r), spec.text(), spec.latched() ? Skin.Press.CURRENT : !spec.active() ? Skin.Press.OFF : Skin.Press.REST, false);
                }
                if (p.row() instanceof Column.Field f && view.visible(p.slots().get(f.key())))
                    d.skin.field(d.c, view.onScreen(p.slots().get(f.key())), CALCULATOR.getOrDefault(f.key(), ""), "", false);
            }
        }
        d.c.unclip();
        view.drawBar(d.c, d.skin);
        var footer = CalculatorColumn.footer(d.w, d.h);
        var keys = CalculatorColumn.footerButtons(new CalculatorColumn.Footer(false, false, true, false, "°C"), t);
        for (int i = 0; i < keys.size(); i++) {
            var spec = keys.get(i);
            if (spec.soft()) d.skin.softKey(d.c, footer.get(i), spec.text(), false);
            else d.skin.button(d.c, footer.get(i), spec.text(), spec.key().equals("solve") ? Skin.Press.PRIMARY : Skin.Press.REST, false);
        }
        if (!d.end && d.skin == PanelSkin.LIGHT)
            System.out.printf(java.util.Locale.ROOT, "%-24s %d by %d: %d door columns %d px wide, %d px tall in a %d px view, glass %d px%n", "calculator " + page.key(), d.w, d.h,
                    areas.size(), first.w(), tall, first.h(), box.w());
    }

    /** A column on the glass as an illustration (the constructor's schematic): the shell, its trays, the condenser and reboiler, the feed and one draw. */
    static void columnDrawing(Door d, Rect box) {
        var c = d.c;
        int cx = box.x() + box.w() / 2, x0 = cx - 18, x1 = cx + 18, y0 = box.y() + 30, y1 = box.bottom() - 34;
        c.fill(x0, y0, x1, y1, 0xFF1C2630);
        c.outline(x0, y0, x1 - x0, y1 - y0, Palette.TEAL);
        for (int i = 1; i < 22; i++) c.hLine(x0 + 2, x1 - 2, y0 + i * (y1 - y0) / 22, 0xFF3C5A66);
        c.outline(cx + 30, box.y() + 6, 36, 16, Palette.TEAL);
        c.text("Condenser", cx + 34, box.y() + 10, Palette.MUTED);
        c.hLine(cx, cx + 30, box.y() + 14, Palette.TEAL);
        c.vLine(cx, box.y() + 14, y0, Palette.TEAL);
        c.outline(cx + 30, y1 + 8, 36, 16, Palette.TEAL);
        c.text("Reboiler", cx + 36, y1 + 12, Palette.MUTED);
        c.hLine(cx, cx + 30, y1 + 16, Palette.TEAL);
        c.vLine(cx, y1, y1 + 16, Palette.TEAL);
        int fy = y0 + 8 * (y1 - y0) / 22, dy = y0 + 14 * (y1 - y0) / 22;
        c.hLine(box.x() + 8, x0, fy, Palette.ACCENT);
        c.text("Feed", box.x() + 8, fy - 10, Palette.ACCENT);
        c.hLine(x1, box.right() - 30, dy, Palette.YELLOW);
        c.outline(box.right() - 30, dy - 6, 20, 12, Palette.YELLOW);
        c.text("D1", box.right() - 26, dy - 3, Palette.YELLOW);
        c.outline(x0 - 2, dy - 4, x1 - x0 + 4, 8, 0xFFFFFFFF);
        c.text("Tray 14", box.x() + 8, dy + 4, Palette.TEXT);
    }

    // ---- The assembly check: the shipped AssemblyColumn and AssemblyBlock on the door (GUI_REVIEW.md order 4) ----

    /** A column with a kettle, one side draw and one pumparound. */
    static final ColumnTrays ASSEMBLY = new ColumnTrays(20, 10, List.of(6), List.of(), List.of(new ColumnTrays.Pumparound(8, 6)),
            new ColumnComponents(ColumnComponents.Condenser.EXCHANGER, ColumnComponents.Pump.STANDARD, List.of(ColumnComponents.Pump.STANDARD), false, true));

    static final ColumnTrays SIZED_ASSEMBLY = ASSEMBLY.withDesignSpecs(new ColumnDesignSpecs(Map.of(
            ColumnBlueprint.REFLUX_PUMP, new ColumnDesignSpecs.Part(EquipmentShape.Kind.PUMP, null, Metallurgy.STAINLESS_STEEL,
                    Map.of(Value.COUNT, 1., Value.DISCHARGE_BORE, .15, Value.DESIGN_FLOW, 152.4, Value.HEAD, 42.1,
                            Value.NPSH, 2.8, Value.SPEED, 2950., Value.SHAFT_POWER, 21.8e3, Value.MOTOR_RATING, 30e3)),
            ColumnBlueprint.CONDENSER, new ColumnDesignSpecs.Part(EquipmentShape.Kind.EXCHANGER, ExchangerType.CROSSFLOW,
                    Metallurgy.STAINLESS_STEEL, Map.of(Value.COUNT, 1., Value.DIAMETER, 2., Value.TUBE_LENGTH, 6., Value.TOTAL_AREA, 1800.)))));

    /**
     * S3b: the same column asking for three condenser shells, two kettles and two shells on its PA cooler. Two condenser shells
     * stand in parallel (a count fault), the kettles are in place, and one PA cooler shell is another size.
     */
    static final ColumnTrays COUNTED = new ColumnTrays(20, 10, List.of(6), List.of(), List.of(new ColumnTrays.Pumparound(8, 6)),
            new ColumnComponents(ColumnComponents.Condenser.EXCHANGER, ColumnComponents.Pump.STANDARD, List.of(ColumnComponents.Pump.STANDARD), false, true,
                    new ColumnComponents.Units(3, 2, List.of(2))));

    /** A column in amine service (batch 2026-12-25-amine-absorption): all of its condensate goes back, so no tee, distillate valve, water valve or boot. */
    static final ColumnTrays AMINE = new ColumnTrays(16, 3, List.of(), List.of(), List.of(),
            new ColumnComponents(ColumnComponents.Condenser.EXCHANGER, ColumnComponents.Pump.STANDARD, List.of(), false, true)
                    .withService(com.wormzjl.icheme.science.equipment.ColumnService.AMINE));

    /** A check of {@link #ASSEMBLY}: an in-line pump where the reflux pump goes (misplaced), no feed valve, the PA cooler's line open; the rest in place. */
    static AssemblyReport assemblyReport() {
        return assemblyReport(ASSEMBLY, Map.of(ColumnBlueprint.REFLUX_PUMP, new AssemblyReport.SlotReport(ColumnBlueprint.REFLUX_PUMP, AssemblyReport.State.WRONG_KIND, 1003, AssemblyReport.NONE, "INLINE_PUMP"),
                ColumnBlueprint.FEED_VALVE, new AssemblyReport.SlotReport(ColumnBlueprint.FEED_VALVE, AssemblyReport.State.MISSING, AssemblyReport.NONE, AssemblyReport.NONE, ""),
                ColumnBlueprint.pumparoundCooler(1), new AssemblyReport.SlotReport(ColumnBlueprint.pumparoundCooler(1), AssemblyReport.State.OPEN_END, 1012, AssemblyReport.NONE, "unconnected")));
    }

    /** A check of {@link #COUNTED}: two condenser shells where the design asks for three, the kettles in parallel, a PA cooler shell of another size. */
    static AssemblyReport countedReport() {
        return assemblyReport(COUNTED, Map.of(ColumnBlueprint.CONDENSER, new AssemblyReport.SlotReport(ColumnBlueprint.CONDENSER, AssemblyReport.State.UNIT_COUNT, 1001, AssemblyReport.NONE, "2:3", List.of(1101L)),
                ColumnBlueprint.REBOILER, new AssemblyReport.SlotReport(ColumnBlueprint.REBOILER, AssemblyReport.State.OK, 1002, AssemblyReport.NONE, "", List.of(1102L)),
                ColumnBlueprint.pumparoundCooler(1), new AssemblyReport.SlotReport(ColumnBlueprint.pumparoundCooler(1), AssemblyReport.State.UNIT_SHAPES, 1012, 1112, "", List.of(1112L))));
    }

    /** A check of {@code trays}: {@code faults} where they are, every other slot in place. */
    static AssemblyReport assemblyReport(ColumnTrays trays, Map<Slot, AssemblyReport.SlotReport> faults) {
        var slots = ColumnBlueprint.of(trays).slots();
        var reports = new ArrayList<AssemblyReport.SlotReport>();
        var members = new ArrayList<Long>();
        for (int i = 0; i < slots.size(); i++) {
            var slot = slots.get(i);
            var r = faults.getOrDefault(slot, new AssemblyReport.SlotReport(slot, AssemblyReport.State.OK, 1000L + i, AssemblyReport.NONE, ""));
            reports.add(r);
            if (r.member() != AssemblyReport.NONE) members.add(r.member());
        }
        // Each drawn port of a unit in place is connected; a faulted unit's still need their pipes.
        var ports = new ArrayList<AssemblyReport.PortReport>();
        for (var m : AssemblyDiagram.of(trays).ports())
            for (var r : reports)
                if (r.slot().equals(m.slot()) && r.member() != AssemblyReport.NONE)
                    for (long unit : r.units())
                        ports.add(new AssemblyReport.PortReport(unit, m.role(), Math.max(0, m.ordinal()), r.state() == AssemblyReport.State.OK ? AssemblyReport.PortState.CONNECTED : AssemblyReport.PortState.NEEDED));
        return new AssemblyReport(reports, ports, java.util.Set.of(), members);
    }

    /** Nothing selected after a check; then the reflux pump selected while the next check is queued; then S3b's members in parallel, the condenser selected. */
    static List<Prototype> assembly() {
        return List.of(new Prototype("assembly", 464, 254, (d, s) -> assemblyDoor(d, null, false)),
                new Prototype("assembly-selected", 464, 254, (d, s) -> assemblyDoor(d, SIZED_ASSEMBLY, assemblyReport(), ColumnBlueprint.REFLUX_PUMP, true), true),
                new Prototype("assembly-selected-small", 320, 240, (d, s) -> assemblyDoor(d, SIZED_ASSEMBLY, assemblyReport(), ColumnBlueprint.REFLUX_PUMP, false), true),
                new Prototype("assembly-condenser-specs", 464, 254, (d, s) -> assemblyDoor(d, SIZED_ASSEMBLY, assemblyReport(), ColumnBlueprint.CONDENSER, false), true),
                // At a 1600 by 900 window's size, where the block's labels draw (scale 0.5 and up).
                new Prototype("assembly-wide", 760, 400, (d, s) -> assemblyDoor(d, ASSEMBLY, assemblyReport(), ColumnBlueprint.REFLUX_PUMP, false)),
                new Prototype("assembly-amine", 464, 254, (d, s) -> assemblyDoor(d, AMINE, assemblyReport(AMINE, Map.of()), ColumnBlueprint.REFLUX_VALVE, false)),
                new Prototype("assembly-amine-wide", 760, 400, (d, s) -> assemblyDoor(d, AMINE, assemblyReport(AMINE, Map.of()), ColumnBlueprint.RECEIVER, false)),
                new Prototype("assembly-member-counts", 760, 400, (d, s) -> assemblyDoor(d, COUNTED, countedReport(), ColumnBlueprint.CONDENSER, false)),
                new Prototype("assembly-air-then-water", 760, 400, (d, s) -> assemblyDoor(d, TRIMMED, assemblyReport(TRIMMED, Map.of()), ColumnBlueprint.TRIM_CONDENSER, false)),
                // The drawing alone, with an ejector, the trim selected, to read the pair's labels and lines.
                new Prototype("assembly-air-then-water-drawing", 360, 420, (d, s) -> {
                    var box = d.well(new Rect(8, 8, 344, 404));
                    var vacuum = new ColumnTrays(TRIMMED.trays(), TRIMMED.feed(), TRIMMED.draws(), TRIMMED.steam(), TRIMMED.pumparounds(), new ColumnComponents(ColumnComponents.Condenser.AIR_THEN_WATER, ColumnComponents.Pump.STANDARD, List.of(ColumnComponents.Pump.STANDARD), true, true, TRIMMED.components().units()));
                    var block = new AssemblyBlock(vacuum);
                    block.fit(box);
                    block.draw(d.c, box, assemblyReport(vacuum, Map.of()), ColumnBlueprint.TRIM_CONDENSER, "T-101", DIALOG);
                }));
    }

    /** C1 (COOLER_MODEL_PLAN.md section 6): the same column with an air-then-water condenser, two air cooler banks and three trim shells, all in place. */
    static final ColumnTrays TRIMMED = new ColumnTrays(20, 10, List.of(6), List.of(), List.of(new ColumnTrays.Pumparound(8, 6)),
            new ColumnComponents(ColumnComponents.Condenser.AIR_THEN_WATER, ColumnComponents.Pump.STANDARD, List.of(ColumnComponents.Pump.STANDARD), false, true,
                    new ColumnComponents.Units(2, 1, List.of(1), 3)));

    static void assemblyDoor(Door d, Slot selected, boolean queued) {
        assemblyDoor(d, ASSEMBLY, assemblyReport(), selected, queued);
    }

    /**
     * The assembly screen's door as AssemblyScreen draws it: the title and the theme key, the tabs (Structure latched,
     * Operation off until the structure is complete), the status once, the glass with the drawing and the parts list, the
     * door column, the footer under its divider.
     */
    static void assemblyDoor(Door d, ColumnTrays trays, AssemblyReport report, Slot selected, boolean queued) {
        var t = DIALOG;
        var diagram = AssemblyDiagram.of(trays);
        var slots = ColumnBlueprint.of(trays).slots();
        d.title(t.get(AssemblyColumn.KEY + "title"));
        d.name("T-101", true);
        var tabs = AssemblyColumn.tabs(false, false, t);
        var tabSlots = AssemblyColumn.tabSlots(d.w);
        for (int i = 0; i < tabs.size(); i++) {
            var spec = tabs.get(i);
            d.skin.button(d.c, tabSlots.get(i), spec.text(), spec.latched() ? Skin.Press.CURRENT : !spec.active() ? Skin.Press.OFF : Skin.Press.REST, false);
        }
        var status = AssemblyColumn.status(new AssemblyView(AssemblyView.Status.CHECKED, report, AssemblyReport.NONE), at -> "?", t);
        d.skin.status(d.c, AssemblyColumn.display(d.w), status.text(), status.palette());
        d.skin.hDivider(d.c, 8, d.w - 8, d.h - AssemblyColumn.DIVIDER);
        var box = d.well(AssemblyColumn.glass(d.w, d.h, true));
        var split = AssemblyColumn.split(box);
        // The drawing as the process simulator draws a column (owner's option A, 2026-11-03), the parts list beside it.
        var block = new AssemblyBlock(trays);
        block.fit(split.drawing());
        d.c.clip(split.drawing());
        block.draw(d.c, split.drawing(), report, selected, "T-101", t);
        d.c.unclip();
        var area = split.list();
        d.c.vLine(area.x() - AssemblyColumn.GAP / 2, box.y() - 1, box.bottom(), Palette.LINE);
        var lines = new Rect(area.x(), area.y(), area.w() - ScrollView.BAR - 2, area.h());
        var parts = AssemblyColumn.parts(AssemblyColumn.parts(slots, diagram, report, t), AssemblyColumn.words(t), lines.w(), d.m);
        var listView = new ScrollView();
        listView.layout(area, area.right() - ScrollView.BAR, parts.height());
        d.c.clip(area);
        AssemblyColumn.draw(d.c, parts, lines, 0, selected == null ? -1 : slots.indexOf(selected));
        d.c.unclip();
        listView.drawBar(d.c, d.skin);
        if (d.skin == PanelSkin.LIGHT) System.out.printf(java.util.Locale.ROOT, "%-24s block at scale %.2f in %d by %d px%n", "assembly " + d.w + "x" + d.h, block.scale(), split.drawing().w(), split.drawing().h());
        // The door column, narrowed for its bar where it is taller than its area (KitDoor).
        String name = selected == null ? null : AssemblyColumn.text(diagram.part(selected).name(), t);
        // N1 (the owner 2026-11-03): a player who may build names the column in the title strip, sent with the footer's Apply.
        var spec = selected == null ? null : trays.designSpecs().parts().get(selected);
        var rows = AssemblyColumn.rows(AssemblyColumn.input(slots.size(), report, queued, name, spec), t);
        doorColumn(d, rows, AssemblyColumn.area(d.w, d.h), Map.of(), selected == null ? "assembly" : "assembly selected");
        var footer = AssemblyColumn.footer(d.w, d.h, 3);
        var keys = AssemblyColumn.footerButtons(true, t);
        for (int i = 0; i < keys.size(); i++) d.skin.button(d.c, footer.get(i), keys.get(i).text(), keys.get(i).key().equals("apply") ? Skin.Press.PRIMARY : Skin.Press.REST, false);
    }

    // ---- The equipment constructor: the shipped ConstructorColumn on its door left of the world (GUI_REVIEW.md order 3) ----

    /** A standing drum's sides as seen from the constructor ({@code EquipmentShape.side} 0 to 3): front, left, back, right. */
    static final List<String> STANDING = List.of("front", "left", "back", "right");
    static final String CONSTRUCTOR = ConstructorColumn.KEY;

    static List<Prototype> constructor() {
        var outlet = new ConstructorColumn.Outlet(1, 0, STANDING);
        var drum = ConstructorColumn.design(new ConstructorColumn.Design(VesselPlacement.Form.VERTICAL, 2, 6, 3, 3, 0, 0, new ProcessUnit.Bank(1, 1), null, outlet, 16, com.wormzjl.icheme.science.equipment.TowerBank.ONE), DIALOG);
        var lying = ConstructorColumn.design(new ConstructorColumn.Design(VesselPlacement.Form.CROSSWISE, 2.5, 8, 2, 4, -2, 0, new ProcessUnit.Bank(1, 1), null, outlet, 16, com.wormzjl.icheme.science.equipment.TowerBank.ONE), DIALOG);
        var connections = ConstructorColumn.connections(new ConstructorColumn.Connections(2, 1, 1, STANDING, "4.5", false, -1, "back", true, false, false,
                new ConstructorColumn.Outlet(0b1011, 0, STANDING)), DIALOG);
        // The Demister group with a pad (batch 2026-11-17-three-phase-separator; -Donly=equipment-constructor-nozzles): a standing
        // drum, and a lying drum with its boot.
        var padded = ConstructorColumn.connections(new ConstructorColumn.Connections(2, 1, 1, STANDING, "4.5", false, -1, "back", true, false, false,
                new ConstructorColumn.Outlet(0b1011, 0, STANDING), true), DIALOG);
        var paddedLying = ConstructorColumn.connections(new ConstructorColumn.Connections(1, 0, 1, STANDING, "6.5", true, 0, null, true, true, true,
                new ConstructorColumn.Outlet(1, 0, STANDING), true), DIALOG);
        var nozzles = ConstructorColumn.nozzles(new ConstructorColumn.Nozzles(7, 2, new ConstructorColumn.Nozzle("pumparound_draw", 1, true, "18.5",
                new UnitDesign.Line("nozzle.under_out", 12), false, 3, 1), STANDING, 0), DIALOG);
        String volume = DIALOG.get(CONSTRUCTOR + "volume", "20.9", "46.4");
        // A column's design page with Import and Templates, and its Templates page: the bundled templates, the pot off, one of the player's.
        var columnDesign = ConstructorColumn.design(new ConstructorColumn.Design(VesselPlacement.Form.COLUMN, 8, 6, 10, 3, 0, 0, new ProcessUnit.Bank(1, 1),
                new ConstructorColumn.Imported(8, 42, 38), outlet, 16, com.wormzjl.icheme.science.equipment.TowerBank.ONE), DIALOG);
        var templates = new ArrayList<ConstructorColumn.Template>();
        for (var name : List.of("Bonga", "Cold Lake Blend", "Dalia", "Tia Juana Light (default)", "Upper Zakum", "WTI Light - Export"))
            templates.add(new ConstructorColumn.Template(name, true, DIALOG.get(CONSTRUCTOR + "template.bundled", name)));
        templates.add(new ConstructorColumn.Template("Two-tray pot", false, DIALOG.get(CONSTRUCTOR + "template.unusable", "Two-tray pot", "a column needs a tray")));
        templates.add(new ConstructorColumn.Template("My vacuum column", true, DIALOG.get(CONSTRUCTOR + "template.own", "My vacuum column")));
        var templatePage = ConstructorColumn.templates(templates, 0, DIALOG);
        var removal = ConstructorColumn.withRemoval(drum, new ConstructorColumn.Removal("V-101 · Vertical drum", "12, 64, -8", 382, false, null, false, .93, "WEEPING"), DIALOG);
        var refused = ConstructorColumn.withRemoval(drum, new ConstructorColumn.Removal("V-101 · Vertical drum", "12, 64, -8", 382, false,
                "Drain and depressure its vessels first.", true, 1, "LEAKING"), DIALOG);
        return List.of(
                new Prototype("equipment-constructor-removal", 464, 254, (d, theme) -> constructorDoor(d, removal, "Vertical drum", "change", volume, Palette.ACCENT, Map.of()), true),
                new Prototype("equipment-constructor-repair-refused", 464, 254, (d, theme) -> constructorDoor(d, refused, "Vertical drum", "change", volume, Palette.ACCENT, Map.of()), true),
                new Prototype("equipment-constructor-column-design", 464, 254, (d, s) -> {
                    constructorDoor(d, columnDesign, "Distillation column", "change", DIALOG.get(CONSTRUCTOR + "volume", "1696.5", "792.7"), Palette.ACCENT, Map.of());
                    columnDrawing(d, d.well(new Rect(d.w - 16 - 140, 16, 152, d.h - 32)));
                }, true),
                new Prototype("equipment-constructor-templates", 464, 254, (d, s) -> constructorDoor(d, templatePage, "Distillation column", "back", null, 0, Map.of()), true),
                new Prototype("equipment-constructor-choose-separation", 464, 254, (d, s) -> constructorDoor(d, ConstructorColumn.choose(ConstructorColumn.Category.SEPARATION,
                        ConstructorColumn.Equipment.COLUMN, 16, DIALOG), "Constructor", "back", null, 0, Map.of()), true),
                new Prototype("equipment-constructor-choose-rotating", 320, 240, (d, s) -> constructorDoor(d, ConstructorColumn.choose(ConstructorColumn.Category.ROTATING,
                        ConstructorColumn.Equipment.PUMP, 16, DIALOG), "Constructor", "back", null, 0, Map.of()), true),
                new Prototype("equipment-constructor-choose", 464, 254, (d, s) -> constructorDoor(d, ConstructorColumn.choose(ConstructorColumn.Category.VESSELS,
                        ConstructorColumn.Equipment.VERTICAL_DRUM, 16, DIALOG), "Equipment constructor", "back", null, 0, Map.of()), true),
                new Prototype("equipment-constructor", 464, 254, (d, s) -> constructorDoor(d, drum, "Vertical drum", "change", volume, Palette.ACCENT, Map.of()), true),
                new Prototype("equipment-constructor-lying", 464, 254, (d, s) -> constructorDoor(d, lying, "Horizontal drum", "change",
                        DIALOG.get(CONSTRUCTOR + "blocked", 3), Palette.WARN, Map.of()), true),
                new Prototype("equipment-constructor-nozzles", 464, 254, (d, s) -> constructorDoor(d, connections, "Vertical drum", null,
                        DIALOG.get(CONSTRUCTOR + "clash.liquid", 2), Palette.WARN, Map.of()), true),
                new Prototype("equipment-constructor-nozzles-demister", 464, 254, (d, s) -> constructorDoor(d, padded, "Vertical drum", null, volume, Palette.ACCENT, Map.of()), true),
                new Prototype("equipment-constructor-nozzles-lying-demister", 464, 254, (d, s) -> constructorDoor(d, paddedLying, "Horizontal drum", null, volume, Palette.ACCENT, Map.of()), true),
                new Prototype("equipment-constructor-column", 464, 254, (d, s) -> {
                    constructorDoor(d, nozzles, "Distillation column", null, DIALOG.get(CONSTRUCTOR + "volume", "1696.5", "792.7"), Palette.ACCENT, Map.of());
                    // The schematic on its glass beside the world (the screen draws the calculator's; here an illustration).
                    columnDrawing(d, d.well(new Rect(d.w - 16 - 140, 16, 152, d.h - 32)));
                }, true),
                new Prototype("equipment-constructor-paint", 464, 254, (d, s) -> {
                    var column = constructorDoor(d, ConstructorColumn.paint(0, DIALOG), "Vertical drum", null, volume, Palette.ACCENT, Map.of("custom", "A1A1A0"));
                    swatches(d, DialogColumns.palette(column, Paint.PALETTE.size()), 0);
                }, true));
    }

    /** The palette as PaintSwatch draws it: the edited colour ({@code chosen}) outlined in white. */
    static void swatches(Door d, List<Rect> swatches, int chosen) {
        for (int i = 0; i < swatches.size(); i++) {
            var r = swatches.get(i);
            boolean edited = i == chosen;
            d.c.fill(r.x(), r.y(), r.right(), r.bottom(), edited ? 0xFFFFFFFF : Palette.LINE);
            if (edited) d.c.fill(r.x() + 1, r.y() + 1, r.right() - 1, r.bottom() - 1, 0xFF000000);
            int inset = edited ? 2 : 1;
            d.c.fill(r.x() + inset, r.y() + inset, r.right() - inset, r.bottom() - inset, 0xFF000000 | Paint.PALETTE.get(i).rgb());
        }
    }

    /**
     * The constructor's door as EquipmentConstructorScreen draws it: the world beside it; the title and its key
     * ({@code key}: Change or Back, or none); the page's column in its view, narrowed for its bar where it is taller,
     * scrolled to its end where the door asks; the message display; the footer, Build the primary key. Fields show
     * {@code values}. Returns the column as placed, unscrolled (where the column scrolls, the palette is not drawn).
     */
    static Column constructorDoor(Door d, ConstructorColumn.Page page, String title, String key, String status, int tone, Map<String, String> values) {
        int panel = page.panelWidth();
        d.c.fill(panel, 0, d.w, d.h, 0xFF4A6B3A);
        if (panel == ConstructorColumn.PANEL) d.c.text("(the world and the ghost)", panel + 30, d.h / 2, 0xFFE0E0E0);
        d.skin.page(d.c, new Rect(0, 0, panel, d.h));
        d.skin.title(d.c, 10, 10, title);
        if (key != null) d.skin.button(d.c, ConstructorColumn.TITLE_KEY, DIALOG.get(CONSTRUCTOR + key), Skin.Press.REST, false);
        var area = page.area(d.h);
        int tall = Column.place(page.rows(), area.x(), area.y(), area.w(), d.m, Column.Metrics.COMPACT).bounds().h();
        int width = tall > area.h() ? area.w() - ScrollView.BAR - 4 : area.w();
        var column = Column.place(page.rows(), area.x(), area.y(), width, d.m, Column.Metrics.COMPACT);
        var view = new ScrollView();
        view.layout(new Rect(area.x() - 2, area.y(), width + 4, area.h()), area.x() + width + 3, column.bounds().h());
        while (d.end && view.offset() < view.max()) view.wheel(view.viewport().x() + 2, view.viewport().y() + 2, -1);
        d.c.clip(view.viewport());
        column.draw(d.c, -view.offset(), d.skin);
        for (var p : column.rows()) {
            List<Column.Button> specs = p.row() instanceof Column.Buttons b ? b.buttons() : p.row() instanceof Column.Setting st && st.steps() ? List.of(st.minus(), st.plus()) : List.of();
            for (var spec : specs) {
                var r = p.slots().get(spec.key());
                if (view.visible(r)) d.skin.button(d.c, view.onScreen(r), spec.text(), spec.latched() ? Skin.Press.CURRENT : !spec.active() ? Skin.Press.OFF : Skin.Press.REST, false);
            }
            if (p.row() instanceof Column.Field f && view.visible(p.slots().get(f.key())))
                d.skin.field(d.c, view.onScreen(p.slots().get(f.key())), values.getOrDefault(f.key(), ""), "", false);
        }
        d.c.unclip();
        view.drawBar(d.c, d.skin);
        if (page.display()) d.skin.status(d.c, ConstructorColumn.display(d.h), status, tone);
        var slots = ConstructorColumn.footer(d.h, page.footer().size());
        for (int i = 0; i < page.footer().size(); i++) {
            var spec = page.footer().get(i);
            d.skin.button(d.c, slots.get(i), spec.text(), spec.key().equals("build") ? Skin.Press.PRIMARY : spec.active() ? Skin.Press.REST : Skin.Press.OFF, false);
        }
        if (!d.end && d.skin == PanelSkin.LIGHT) System.out.printf(java.util.Locale.ROOT, "%-24s column %3d px in a %d px view%n", title, column.bounds().h(), area.h());
        return view.offset() == 0 ? column : Column.place(List.of(), area.x(), area.y(), width, d.m, Column.Metrics.COMPACT);
    }

    // ---- Small dialogs: the shipped DialogColumns on the door (the gauge, the pipeline tool, the vessel's datasheet) ----

    static final HeatControlColumn.Texts DIALOG = (key, a) -> HeatDiagramRender.tr("gui.icheme." + key, a);

    /** A dialog's height as its screen sizes it: its column with every line it may show, then the footer. */
    static int dialogHeight(List<Column.Row> tallest, int width) {
        return DialogColumns.TOP + Column.place(tallest, 10, DialogColumns.TOP, width - 20, new HeatDiagramRender.Java2dCanvas(new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB).createGraphics()).measure(), Column.Metrics.COMPACT).bounds().h()
                + DialogColumns.FOOTER;
    }

    /** The dialog's footer push buttons, as DialogColumns places them; the last of two is the confirm one. */
    static void dialogFooter(Door d, String... texts) {
        var slots = DialogColumns.footer(d.w, d.h, texts.length);
        for (int i = 0; i < texts.length; i++)
            d.skin.button(d.c, slots.get(i), texts[i], texts.length == 2 && i == 1 ? Skin.Press.PRIMARY : Skin.Press.REST, false);
    }

    static Prototype pipelineTool(PipelineToolMode mode) {
        var tallest = DialogColumns.pipelineTool(new DialogColumns.PipelineTool(mode, 0, false, false), DIALOG);
        String file = mode == PipelineToolMode.PIPE ? "pipeline-tool" : "pipeline-tool-" + mode.name().toLowerCase(java.util.Locale.ROOT);
        return new Prototype(file, 230, dialogHeight(tallest, 230), (d, s) -> {
            d.skin.title(d.c, 10, 10, "Piping Multitool");
            var column = d.column(DialogColumns.pipelineTool(new DialogColumns.PipelineTool(mode, 0, false, true), DIALOG), 10, DialogColumns.TOP, d.w - 20,
                    Map.of("bore", "0.150", "custom", "A1A1A0"));
            // The palette as PaintSwatch draws it: the edited colour outlined in white.
            var swatches = DialogColumns.palette(column, Paint.PALETTE.size());
            for (int i = 0; i < swatches.size(); i++) {
                var r = swatches.get(i);
                boolean chosen = i == 0;
                d.c.fill(r.x(), r.y(), r.right(), r.bottom(), chosen ? 0xFFFFFFFF : Palette.LINE);
                if (chosen) d.c.fill(r.x() + 1, r.y() + 1, r.right() - 1, r.bottom() - 1, 0xFF000000);
                int inset = chosen ? 2 : 1;
                d.c.fill(r.x() + inset, r.y() + inset, r.right() - inset, r.bottom() - inset, 0xFF000000 | Paint.PALETTE.get(i).rgb());
            }
            dialogFooter(d, "Cancel", "Save");
        });
    }

    // ---- The alarm beacon (batch 2026-11-15-fluid-interfaces, W9): the shipped AlarmColumns on its door ----

    static final java.util.function.BiFunction<String, Object[], String> ALARM_TEXT = (key, a) -> HeatDiagramRender.tr("gui.icheme." + key, a);

    /** A beacon's settings, {@code view}, on its 246 px door, Apply alone at the right. */
    static Prototype alarmBeacon(String name, com.wormzjl.icheme.client.gui.common.AlarmColumns.View view, Map<String, String> entries) {
        var rows = com.wormzjl.icheme.client.gui.common.AlarmColumns.rows(view, ALARM_TEXT);
        return new Prototype(name, 246, dialogHeight(rows, 246), (d, s) -> {
            d.skin.title(d.c, 10, 10, "Alarm beacon AL-0A1B2C3D");
            d.column(rows, 10, DialogColumns.TOP, d.w - 20, entries);
            d.skin.button(d.c, DialogColumns.footer(d.w, d.h, 1).get(0), "Apply", Skin.Press.PRIMARY, false);
        });
    }

    static List<Prototype> alarmBeacons() {
        return List.of(
                alarmBeacon("alarm-beacon", new com.wormzjl.icheme.client.gui.common.AlarmColumns.View(true, false, "LT-0012 / LEVEL", false, true, "%", "ACTIVE", "84.2", "%", true, ""),
                        Map.of("name", "DRUM HIGH LEVEL", "threshold", "80")),
                alarmBeacon("alarm-beacon-any", new com.wormzjl.icheme.client.gui.common.AlarmColumns.View(true, true, "", false, true, "m", "CLEAR", "", "", true, ""),
                        Map.of("name", "HEATER TRIP")),
                // The horn's sound (owner jobs, 2026-12-04): the evacuation sweep chosen, amber until Apply's answer.
                alarmBeacon("alarm-beacon-sound", new com.wormzjl.icheme.client.gui.common.AlarmColumns.View(true, false, "LT-0012 / LEVEL", false, true, "%", "CLEAR",
                                "12.0", "%", true, "", com.wormzjl.icheme.runtime.control.AlarmSound.DIN_SWEEP, true),
                        Map.of("name", "DRUM HIGH LEVEL", "threshold", "80")),
                alarmBeaconWindow("alarm-beacon-sound-464x254", 254), alarmBeaconWindow("alarm-beacon-sound-320x240", 240));
    }

    /**
     * The beacon's screen as a window of height {@code window} shows it (batch 2026-12-04-test-world-pump-control, the alarm sound
     * port): {@code AlarmBeaconScreen}'s height, min(300, window − 8), its column in a scrolled view; the scrolled frames go to
     * {@code -Dfocus=Sound}'s group, the evacuation sweep chosen and amber.
     */
    static Prototype alarmBeaconWindow(String name, int window) {
        var view = new com.wormzjl.icheme.client.gui.common.AlarmColumns.View(true, false, "LT-0012 / LEVEL", false, true, "%", "CLEAR",
                "12.0", "%", true, "", com.wormzjl.icheme.runtime.control.AlarmSound.DIN_SWEEP, true);
        var rows = com.wormzjl.icheme.client.gui.common.AlarmColumns.rows(view, ALARM_TEXT);
        int h = Math.min(300, window - 8);
        return new Prototype(name, 246, h, (d, s) -> {
            d.skin.title(d.c, 10, 10, "Alarm beacon AL-0A1B2C3D");
            doorColumn(d, rows, new Rect(10, DialogColumns.TOP, d.w - 20, d.h - DialogColumns.TOP - DialogColumns.FOOTER),
                    Map.of("name", "DRUM HIGH LEVEL", "threshold", "80"), name);
            d.skin.button(d.c, DialogColumns.footer(d.w, d.h, 1).get(0), "Apply", Skin.Press.PRIMARY, false);
        }, true);
    }

    static Prototype gauge() {
        var units = List.of("Pa", "kPa", "bar", "MPa");
        var tallest = DialogColumns.gauge(new DialogColumns.Gauge(true, units, 2, true, false), DIALOG);
        return new Prototype("gauge", 246, dialogHeight(tallest, 246), (d, s) -> {
            d.skin.title(d.c, 10, 10, "Pressure gauge");
            d.column(DialogColumns.gauge(new DialogColumns.Gauge(true, units, 2, true, true), DIALOG), 10, DialogColumns.TOP, d.w - 20, Map.of("minimum", "0.00", "maximum", "10.00"));
            dialogFooter(d, "Cancel", "Save");
        });
    }

    /** A thermometer whose drafts form no range: the warning line under the groups, Save waiting. */
    static Prototype thermometer() {
        var tallest = DialogColumns.gauge(new DialogColumns.Gauge(false, List.of("°C", "K"), 0, false, false), DIALOG);
        return new Prototype("gauge-thermometer", 246, dialogHeight(tallest, 246), (d, s) -> {
            d.skin.title(d.c, 10, 10, "Thermometer");
            d.column(tallest, 10, DialogColumns.TOP, d.w - 20, Map.of("minimum", "200", "maximum", "20"));
            var slots = DialogColumns.footer(d.w, d.h, 2);
            d.skin.button(d.c, slots.get(0), "Cancel", Skin.Press.REST, false);
            d.skin.button(d.c, slots.get(1), "Save", Skin.Press.OFF, false);
        });
    }

    static DialogColumns.Size size(String key, String value, String unit, boolean chosen) {
        return new DialogColumns.Size(key, value, unit, chosen);
    }

    /** A datasheet: the door's sizes and switch, the glass's notes and nozzles, as VesselScreen draws them. */
    static void datasheet(Door d, String title, DialogColumns.Sheet sheet, boolean moving) {
        // N1 (the owner 2026-11-03): the name in the title strip, sent with Apply beside Done; the datasheet has no theme key.
        d.title(title, 0);
        d.name(moving ? "AC-101" : "D-101", true);
        var values = new java.util.HashMap<String, String>();
        for (var size : sheet.sizes()) values.put(size.key(), size.value());
        var rows = DialogColumns.vessel(sheet.sizes(), moving, true, DIALOG);
        d.column(rows, 10, DialogColumns.TOP, 150, values);
        if (d.skin == PanelSkin.LIGHT) System.out.printf(java.util.Locale.ROOT, "%-24s column %3d px in a %d px view%n", "datasheet" + (moving ? " unit" : ""),
                Column.place(rows, 10, DialogColumns.TOP, 150, d.m, Column.Metrics.COMPACT).bounds().h(), d.h - DialogColumns.TOP - DialogColumns.FOOTER);
        var box = d.well(new Rect(166, 25, d.w - 171, d.h - 60));
        var glass = DialogColumns.glass(sheet, false, box.w() - ScrollView.BAR - 2, d.m, DIALOG);
        d.c.clip(box);
        DialogColumns.draw(d.c, glass, new Rect(box.x(), box.y(), box.w() - ScrollView.BAR - 2, box.h()), 0);
        d.c.unclip();
        dialogFooter(d, "Done", TEXTS.get("apply"));
    }

    static Prototype vessel() {
        var sheet = new DialogColumns.Sheet(List.of(size("diameter", "2.00", "m", true), size("length", "6.00", "m", true), size("overall", "7.10", "m", false),
                size("top", "10.1", "m", false), size("volume", "20.9", "m³", false), size("area", "46.4", "m²", false)),
                List.of(DIALOG.get("vessel.kind.skirt"), DIALOG.get("vessel.skirt", 3), DIALOG.get("vessel.cells", 112, 36), DIALOG.get("vessel.controller", "120, 64, -40")),
                null, List.of(new DialogColumns.Nozzle("Feed", "Bulk", "Left"), new DialogColumns.Nozzle("Vapour outlet", "Vapour", "Top"),
                new DialogColumns.Nozzle("Liquid outlet", "Liquid", "Front"), new DialogColumns.Nozzle("Side connection", "Bulk", "Right")));
        return new Prototype("vessel-datasheet", 400, 250, (d, s) -> datasheet(d, "Drum", sheet, false));
    }

    /** A unit with moving parts and long nozzle names: the roles wrap in their column; a blocked count in the warning tone. */
    static Prototype unit() {
        var sheet = new DialogColumns.Sheet(List.of(size("overall", "14.0", "m", false), size("top", "5.20", "m", false)),
                List.of(DIALOG.get("vessel.kind.air_cooler"), DIALOG.get("vessel.bay", "3.0", "9.0", "24.3"), DIALOG.get("vessel.bank", 2, 1),
                        DIALOG.get("vessel.fans", 2, "2.4", 45), DIALOG.get("vessel.air_side", "1210", "60"), DIALOG.get("vessel.unit_support.air_cooler", 4),
                        DIALOG.get("vessel.cells", 640, 210), DIALOG.get("vessel.controller", "120, 64, -40")),
                DIALOG.get("vessel.blocked", 3), List.of(new DialogColumns.Nozzle("Process inlet", "Bulk", "Front"), new DialogColumns.Nozzle("Process outlet", "Bulk", "Back"),
                new DialogColumns.Nozzle("Regeneration gas outlet", "Vapour", "Bottom")));
        return new Prototype("vessel-datasheet-unit", 400, 250, (d, s) -> datasheet(d, "Air cooler", sheet, true));
    }

    // ---- FluidDeviceScreen's device pages: the shipped DeviceColumn on the door, the tables on the HMI glass ----

    static final HeatControlColumn.Texts TEXTS = (key, a) -> HeatDiagramRender.tr("gui.icheme.fluid." + key, a);

    /** A phase split, its four amounts on a basis; mole leaves custom solids out where some are held. */
    static DeviceColumn.Phases phases(String basis, double... amounts) {
        return new DeviceColumn.Phases(basis, amounts, false, TEXTS.get("phase_ratio.hint"));
    }

    /**
     * A device's page as FluidDeviceScreen draws it (GUI_TOOLKIT_PLAN.md section 14): the door column from x 10 to
     * {@code FluidGuiLayout.side}, its view and bar, the divider, the tables' glass; scrolled to the end where the door
     * asks for it. Fields show {@code drafts} by key. Returns the glass's inner box.
     */
    static Rect device(Door d, DeviceColumn.Input in, Map<String, String> drafts) {
        // N1 (the owner 2026-11-03): the name in the title strip, an entry for an editor of a device that takes one (a plain pipe takes none).
        // A tank with contents holds Copy where Apply would stand: its name reads as text (an open item).
        if (in.kind() != Kind.PIPE) d.name(NAMES.getOrDefault(in.kind(), ""), in.canEdit() && in.kind() != Kind.RESERVOIR);
        return device(d, in, DeviceColumn.rows(in, TEXTS), drafts);
    }

    /** As {@link #device(Door, DeviceColumn.Input, Map)} with {@code rows} in place of the input's own (a prototype's added groups); the name is the caller's. */
    static Rect device(Door d, DeviceColumn.Input in, List<Column.Row> rows, Map<String, String> drafts) {
        int side = FluidGuiLayout.side(d.w), top = FluidGuiLayout.DOOR_TOP, bottom = d.h - FluidGuiLayout.DOOR_FOOT;
        var column = Column.place(rows, 10, top, side - 10, d.m, Column.Metrics.COMPACT);
        var view = new ScrollView();
        view.layout(new Rect(8, top, side - 6, bottom - top), side + 3, column.bounds().h());
        while (d.end && view.offset() < view.max()) view.wheel(view.viewport().x() + 2, view.viewport().y() + 2, -1);
        d.c.clip(view.viewport());
        column.draw(d.c, -view.offset(), d.skin);
        for (var p : column.rows()) {
            if (p.row() instanceof Column.Field f) {
                var r = p.slots().get(f.key());
                if (view.visible(r)) d.skin.field(d.c, view.onScreen(r), drafts.getOrDefault(f.key(), ""), "", false);
            } else if (p.row() instanceof Column.Selector selector) {
                var r = p.slots().get(selector.key());
                if (view.visible(r)) drawSelector(d, selector, view.onScreen(r));
            } else if (p.row() instanceof Column.Buttons b)
                for (var spec : b.buttons()) {
                    var r = p.slots().get(spec.key());
                    if (!view.visible(r)) continue;
                    if (spec.soft()) d.skin.softKey(d.c, view.onScreen(r), spec.text(), false);
                    else d.skin.button(d.c, view.onScreen(r), spec.text(), spec.latched() ? Skin.Press.CURRENT : !spec.active() ? Skin.Press.OFF : Skin.Press.REST, false);
                }
        }
        d.c.unclip();
        view.drawBar(d.c, d.skin);
        if (!d.end && d.skin == PanelSkin.LIGHT) System.out.printf(java.util.Locale.ROOT, "%-16s column %3d px in a %d px view%n", in.kind(), column.bounds().h(), bottom - top);
        d.skin.vDivider(d.c, side + 13, top, bottom);
        return d.well(new Rect(side + 15, 72, d.w - side - 20, d.h - 50 - 72));
    }

    /** A composition on the glass: the phase tabs latched, the table. */
    static void drawSelector(Door d, Column.Selector selector, Rect slot) {
        RotarySwitch.draw(d.c, d.skin, slot, selector.state(false), selector.off().text(), selector.on().text(), false);
    }

    static void contents(Door d, Rect box, int phase, List<String[]> table) {
        String[] phases = {"Org", "Aq", "Gas", "Solid"};
        int n = phases.length, tw = (box.w() - 3 * (n - 1)) / n;
        for (int i = 0; i < n; i++) d.skin.button(d.c, new Rect(box.x() + i * (tw + 3), box.y(), tw, 16), phases[i], i == phase ? Skin.Press.CURRENT : Skin.Press.REST, false);
        d.table(new Rect(box.x(), box.y() + 20, box.w(), box.h() - 20), new int[]{box.w() - 120, 60, 60}, table);
    }



    static DeviceColumn.Meter meter(String key, String value, String unit) {
        return new DeviceColumn.Meter(key, value, unit, null);
    }

    /** The window the device pages are drawn for, in screen px: {@code -Dwindow=1920x1080} (the default). */
    static final int[] WINDOW = java.util.Arrays.stream(System.getProperty("window", "1920x1080").split("x")).mapToInt(Integer::parseInt).toArray();

    /**
     * A device's page as a window {@code fw} by {@code fh} screen px shows it: at the scale FluidDeviceScreen takes
     * (the explicit -DguiScale preview setting), its image 8 px inside the window's GUI size; drawn scrolled to its
     * end too where even that scale leaves the column a bar.
     */
    static Prototype devicePage(String file, int fw, int fh, DeviceColumn.Input in, BiConsumer<Door, Skin> body) {
        var m = new HeatDiagramRender.Java2dCanvas(new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB).createGraphics()).measure();
        var rows = DeviceColumn.rows(in, TEXTS);
        java.util.function.BiPredicate<Integer,Integer> fit = (w, h) -> FluidGuiLayout.fits(w, h, iw -> Column.place(rows, 10, FluidGuiLayout.DOOR_TOP, FluidGuiLayout.side(iw) - 10, m, Column.Metrics.COMPACT).bounds().h());
        int s = Math.max(1, Integer.getInteger("guiScale", 3)), gw = -Math.floorDiv(-fw, s), gh = -Math.floorDiv(-fh, s);
        System.out.printf(java.util.Locale.ROOT, "%-24s %d by %d window: player scale %d, %d by %d GUI px%n", file, fw, fh, s, gw, gh);
        return new Prototype(file, FluidGuiLayout.imageWidth(gw), FluidGuiLayout.imageHeight(gh), body, !fit.test(gw, gh));
    }






    /** The names the device pages' title strips show (N1), by kind. */
    static final Map<Kind, String> NAMES = Map.of(Kind.PUMP, "P-101", Kind.COMPRESSOR, "K-101", Kind.VALVE, "FV-101", Kind.GENERATOR, "F-101", Kind.RESERVOIR, "TK-101",
            Kind.VOID, "FL-101", Kind.FILTER, "S-101", Kind.HEAT_SIDE, "E-101");


    /** The hover as the game draws it: its text at ({@code x}, {@code y}), its frame round it (renderTooltip's look). */
    static void hover(Door d, String text, int x, int y) {
        var lines = text.split("\n");
        int w = 0;
        for (var line : lines) w = Math.max(w, d.m.width(line));
        int left = x - 3, top = y - 3, h = lines.length * 10 + 4;
        d.c.fill(left, top, left + w + 6, top + h, 0xF0100010);
        d.c.outline(left, top, w + 6, h, 0xFF5000FF);
        for (int i = 0; i < lines.length; i++) d.c.text(lines[i], x, y + i * 10, 0xFFFFFFFF);
    }











    static BufferedImage render(Prototype p, Skin skin, boolean end) {
        var image = new BufferedImage((p.width() + 8) * SCALE, (p.height() + 8) * SCALE, BufferedImage.TYPE_INT_RGB);
        var g = image.createGraphics();
        g.scale(SCALE, SCALE);
        g.translate(4, 4);
        var canvas = new HeatDiagramRender.Java2dCanvas(g);
        var door = new Door(canvas, skin, p.width(), p.height(), end);
        skin.page(canvas, new Rect(0, 0, p.width(), p.height()));
        p.body().accept(door, skin);
        canvas.count(p.file() + " " + (skin == PanelSkin.LIGHT ? "light" : skin == PanelSkin.DARK ? "dark" : "plain") + (end ? " end" : ""));
        g.dispose();
        return image;
    }

    /** A door being drawn: the screen's frame parts and the kit's rows with their widgets. */
    static final class Door {
        final Canvas c;
        final Skin skin;
        final int w, h;
        final Measure m;
        /** Whether a scrolled column is drawn scrolled to its end. */
        final boolean end;

        Door(Canvas c, Skin skin, int w, int h, boolean end) {
            this.end = end;
            this.c = c;
            this.skin = skin;
            this.w = w;
            this.h = h;
            this.m = c.measure();
        }

        static String tr(String key, Object... args) {
            return HeatDiagramRender.tr(key, args);
        }

        /** The title strip as last placed: the kind's plate and the name's place (N1). */
        TitleStrip.Strip strip;

        /** The title plate and the theme key with its contrast sign, as FluidDeviceScreen draws them. */
        void title(String text) {
            title(text, 18);
        }

        /** The title strip (N1): the kind's plate, the theme key {@code key} px wide at the right (0: none, as the datasheet). */
        void title(String text, int key) {
            strip = TitleStrip.place(w, key, text, m);
            skin.title(c, TitleStrip.TITLE_X, TitleStrip.TITLE_Y, strip.kind());
            if (key > 0) skin.iconKey(c, new Rect(w - 10 - key, 5, key, 18), Skin.Icon.THEME, false);
        }

        /** The name in the title strip (N1): an editor's LCD entry (its hint while empty), a reader's text. */
        void name(String name, boolean editor) {
            if (strip == null || strip.name() == null) return;
            if (editor) skin.field(c, strip.name(), name, TEXTS.get("name"), false);
            else {
                int[] at = TitleStrip.textAt(strip.name());
                skin.text(c, TitleStrip.text(name, strip.name(), m), at[0], at[1], Palette.TEXT);
            }
        }

        /** Tabs side by side at y 29, {@code current} latched. */
        void tabs(int current, String... names) {
            int n = names.length, tw = (w - 20 - 4 * (n - 1)) / n;
            for (int i = 0; i < n; i++)
                skin.button(c, new Rect(10 + i * (tw + 4), 29, tw, 18), names[i], i == current ? Skin.Press.CURRENT : Skin.Press.REST, false);
        }

        void status(String text, int palette) {
            skin.status(c, new Rect(10, 59, w - 20, 9), text, palette);
        }

        /**
         * The footer under a divider: its first {@code actions} texts are push buttons at the left (the second the
         * confirm one), the rest display keys (units, bases) on their strip at the right, as FluidDeviceScreen draws them.
         */
        void footer(int actions, String... texts) {
            skin.hDivider(c, 8, w - 8, h - 35);
            int keys = texts.length - actions, kw = 40, strip = keys * kw + Math.max(0, keys - 1) * 6;
            int bw = (w - 20 - (keys > 0 ? strip + 14 : 0) - 4 * (actions - 1)) / actions;
            for (int i = 0; i < actions; i++)
                skin.button(c, new Rect(10 + i * (bw + 4), h - 27, bw, 18), texts[i], i == 1 ? Skin.Press.PRIMARY : Skin.Press.REST, false);
            if (keys == 0) return;
            int x = w - 10 - strip;
            skin.softKeys(c, new Rect(x - 4, h - 31, strip + 8, 26));
            for (int i = 0; i < keys; i++) skin.softKey(c, new Rect(x + i * (kw + 6), h - 27, kw, 18), texts[actions + i], false);
        }

        /** The HMI screen's glass in {@code r}; returns the box inside it. */
        Rect well(Rect r) {
            return skin.well(c, r);
        }

        /**
         * {@code rows} placed at ({@code x}, {@code y}), {@code width} wide, at compact heights, drawn with their widgets:
         * fields show {@code values} (by key, blank shows the hint "off"), buttons their latched or acting state.
         */
        Column column(List<? extends Column.Row> rows, int x, int y, int width, Map<String, String> values) {
            var column = Column.place(rows, x, y, width, m, Column.Metrics.COMPACT);
            column.draw(c, 0, skin);
            for (var p : column.rows()) {
                if (p.row() instanceof Column.Field f) skin.field(c, p.slots().get(f.key()), values.getOrDefault(f.key(), ""), "off", false);
                else if (p.row() instanceof Column.Wide wide) skin.field(c, p.slots().get(wide.key()), values.getOrDefault(wide.key(), ""), "", false);
                else if (p.row() instanceof Column.Selector selector) drawSelector(this, selector, p.slots().get(selector.key()));
                else if (p.row() instanceof Column.Buttons b)
                    for (var spec : b.buttons())
                        skin.button(c, p.slots().get(spec.key()), spec.text(), spec.latched() ? Skin.Press.CURRENT : !spec.active() ? Skin.Press.OFF : Skin.Press.REST, false);
                else if (p.row() instanceof Column.Setting st && st.steps())
                    for (var spec : List.of(st.minus(), st.plus())) skin.button(c, p.slots().get(spec.key()), spec.text(), Skin.Press.REST, false);
            }
            return column;
        }

        /** A table on the HMI glass: a header row, then rows; numbers right-aligned in the last columns. */
        void table(Rect box, int[] widths, List<String[]> rows) {
            int y = box.y() + 2;
            for (int r = 0; r < rows.size() && y + 10 <= box.bottom(); r++, y += 12) {
                int x = box.x() + 3;
                for (int i = 0; i < widths.length; i++) {
                    String cell = m.cut(rows.get(r)[i], widths[i] - 4);
                    int colour = r == 0 ? Palette.MUTED : i == 0 ? Palette.TEXT : Palette.ACCENT;
                    c.text(cell, i == 0 ? x : x + widths[i] - 4 - m.width(cell), y, colour);
                    x += widths[i];
                }
                if (r == 0) c.hLine(box.x() + 2, box.right() - 2, y + 10, Palette.LINE);
            }
        }

        static Column.Group group(String title, String hint, Column.Row... rows) {
            return new Column.Group(title, hint, List.of(rows));
        }

        static Column.Buttons switchRow(String off, String on, boolean isOn) {
            return new Column.Buttons(List.of(new Column.Button("off", off, isOn, null, !isOn), new Column.Button("on", on, !isOn, null, isOn)));
        }

        static Column.Field field(String key, String label, String unit) {
            return new Column.Field(key, label, unit, null);
        }

        /** A meter: a value the plant reads, drawn by the skin as an LED meter (an entry is an LCD). */
        static Column.Reading reading(String key, String label, String value, String unit) {
            return new Column.Reading(key, label, value, unit, null);
        }

        static List<Column.Row> rows(Column.Row... rows) {
            return new ArrayList<>(List.of(rows));
        }
    }
}
