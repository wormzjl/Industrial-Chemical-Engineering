package com.wormzjl.icheme.client.gui.screens.inventory;
import com.wormzjl.icheme.science.display.DisplayUnit.PressureUnit;
import com.wormzjl.icheme.science.display.DisplayUnit;
import com.wormzjl.icheme.science.display.DisplayUnit.FlowRateUnit;
import com.wormzjl.icheme.science.display.DisplayUnit.TemperatureUnit;

import com.wormzjl.icheme.client.ClientConfig;
import com.wormzjl.icheme.client.gui.common.*;
import com.wormzjl.icheme.client.gui.common.DeviceMeters.PhaseRatioBasis;
import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.GuiCanvas;
import com.wormzjl.icheme.client.gui.common.kit.KitDoor;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.common.kit.RotarySwitchWidget;
import com.wormzjl.icheme.client.gui.common.kit.Skin;
import com.wormzjl.icheme.client.gui.common.kit.SkinButton;
import com.wormzjl.icheme.client.gui.common.kit.SkinField;
import com.wormzjl.icheme.client.gui.common.kit.ScrollView;
import com.wormzjl.icheme.client.gui.flowsheet.SheetClipboard;
import com.wormzjl.icheme.runtime.fluid.FluidView;
import com.wormzjl.icheme.runtime.instrument.Instrument;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.HeatSides.Side;
import com.wormzjl.icheme.science.equipment.HeatSides.Unit;
import com.wormzjl.icheme.science.fluid.network.CoolingTower;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import com.wormzjl.icheme.world.level.block.EquipmentStructure;
import com.wormzjl.icheme.world.level.block.FluidDeviceBlock;
import com.wormzjl.icheme.world.level.block.entity.EquipmentShellBlockEntity;
import com.wormzjl.icheme.network.FluidNetwork;
import com.wormzjl.icheme.runtime.fluid.HeatUnit;
import com.wormzjl.icheme.runtime.fluid.SlurryFeed;
import com.wormzjl.icheme.science.fluid.network.PipeResistance;
import com.wormzjl.icheme.science.fluid.state.ParticleSize;
import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler;
import com.wormzjl.icheme.science.material.MaterialName;
import com.wormzjl.icheme.science.material.SolidMaterialCatalog;
import com.wormzjl.icheme.world.inventory.FluidDeviceMenu;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import org.jetbrains.annotations.Nullable;
import java.util.*;
import static com.wormzjl.icheme.client.gui.common.ProcessUi.*;

/** Shared process controls and phase tables. Opening replays the last published snapshot; new state follows engine buckets. */
public final class FluidDeviceScreen extends AbstractContainerScreen<FluidDeviceMenu> {
    private final Map<String,NumericDraft> fields=new LinkedHashMap<>();
    private final Map<String,EditBox> editors=new LinkedHashMap<>();
    private final List<Label> labels=new ArrayList<>();
    private final ProcessScroll scroll=new ProcessScroll();
    private RelativeComposition composition;
    private ComponentDropdown componentDropdown;
    // The units and the table and flow basis are the client's, one switch for every screen (ClientConfig).
    private TemperatureUnit temperatureUnit=ClientConfig.temperature();
    private PressureUnit pressureUnit=ClientConfig.pressure();
    private FlowRateUnit flowRateUnit=ClientConfig.flowTime();
    private boolean mass=ClientConfig.basis()==ClientConfig.Basis.MASS;
    /** The Phases group's basis, a display key of the door column's own: kept while the game runs. */
    private static PhaseRatioBasis preferredPhaseBasis=PhaseRatioBasis.VOLUME;
    private PhaseRatioBasis phaseBasis=preferredPhaseBasis;
    private String[][] particles=new String[64][3];
    private long revision=Long.MIN_VALUE,loadedRevision=Long.MIN_VALUE;
    private final Draft generalDraft=new Draft(),converterDraft=new Draft(),exchangerDraft=new Draft();
    private record Pending(String action,Draft draft,long version) {}
    private final Map<Long,Pending> pending=new LinkedHashMap<>();
    private List<String> outcomes=List.of();
    private boolean hasCopy,recoverable;

    private static final class Draft {
        long version,saved,latest;
        boolean follows(Map<Long,Pending> pending){return version==saved&&!pending.containsKey(latest);}
        void change(){version++;}
    }

    private void submit(String action,Draft draft,java.util.function.LongConsumer send){
        long command=menu.nextCommand();
        send.accept(command);
        pending.put(command,new Pending(action,draft,draft==null?0:draft.version));
        if(draft!=null)draft.latest=command;
        message="";
    }

    private void refreshReplies(){
        var shown=new ArrayList<String>();
        for(var reply:menu.takeReplies()){
            var request=pending.get(reply.command());
            if(request==null||reply.state()==com.wormzjl.icheme.runtime.fluid.FluidPresentation.ReplyState.QUEUED)continue;
            pending.remove(reply.command());
            if(request.action().startsWith("still_fuel."))rebuildNext=true;
            var draft=request.draft();
            if(draft!=null&&draft.latest==reply.command()&&draft.version==request.version()
                    &&reply.state()==com.wormzjl.icheme.runtime.fluid.FluidPresentation.ReplyState.APPLIED){
                draft.saved=request.version();
                if(draft==generalDraft){loadedRevision=Long.MIN_VALUE;stillDrafts.shown=null;}
                else if(draft==converterDraft)converterDrafts.shown=null;
            }
            String detail=reply.detail();
            if(detail.startsWith("message.icheme."))detail=Component.translatable(detail).getString();
            shown.add(tr(request.action())+" — "+reply.summary(detail));
        }
        if(!shown.isEmpty()){
            outcomes=List.copyOf(shown);
            message=shown.getLast();
        }
    }
    private Page page=Page.OVERVIEW;private int phase=2;
    private boolean hasBlanket, hasRelief;
    private boolean templates,rebuildNext,hasConnections,powerOn=true,phaseSelected;
    private String search="",message="",hovered;
    private V3ClientPresets library;
    private V3ClientPresets.Snapshot mixtureSnapshot;
    /** The preset whose contents the next apply asks a generator to take (WP3b): null keeps them, the empty string clears them. */
    private String contentsOf;
    private record Choice(String label,Runnable select){}
    private List<Choice> choices=List.of();
    /** Equipment datasheet (page 5), from the client's synced cells (VesselScreen.sheet); null for one-block devices. */
    private com.wormzjl.icheme.client.gui.common.DialogColumns.Sheet datasheet;

    private VesselOverviewData vesselOverview;
    private VesselOverviewData.Overview vesselModel;
    private BoundaryFigure.Kind boundaryKind;
    private BoundaryOverviewData.Overview boundaryModel;
    private BoundaryFigure.Layout boundaryFigureLayout;
    private BoundaryFigure.Input drawnBoundary;
    private EquipmentShape.Kind coolingKind;
    private CoolingOverviewData coolingOverview;
    private CoolingOverviewData.Overview coolingModel;
    private CoolingFigure.Layout coolingFigureLayout;
    private CoolingFigure.Input drawnCooling;
    private FurnaceOverviewData furnaceOverview;
    private FurnaceOverviewData.Overview furnaceModel;
    private FurnaceFigure.Layout furnaceFigureLayout;
    private FurnaceFigure.Input drawnFurnace;
    private ExchangerOverviewData exchangerOverview;
    private ExchangerOverviewData.Overview exchangerModel;
    private ExchangerFigure.Layout exchangerFigureLayout;
    private ExchangerFigure.Input drawnExchanger;
    private ProcessOverviewData processOverview;
    private ProcessOverviewData.Overview processModel;
    private ProcessEquipmentFigure.Layout processFigureLayout;
    private boolean hasPerformance;
    private HeatUnit.Control acceptedTrim;
    private HeatUnit.Mode trimTarget = HeatUnit.Mode.OUTLET_TEMPERATURE;
    private boolean trimAutomatic;
    private double trimManualShare;
    private FluidView overviewView;
    private DenseLabel.Reading vesselInventoryDense = DenseLabel.Reading.NONE;
    private long overviewInstrumentRevision = Long.MIN_VALUE;
    private final Map<String, VesselComposition> overviewSamples = new HashMap<>();
    private final Map<String, CompositionPhase> overviewPhases = new HashMap<>();
    private String selectedSample = VesselOverviewData.INVENTORY;
    private String selectedConnection = VesselOverviewData.INVENTORY;
    private VesselFigure.Target vesselFocus;
    private VesselFigure.Layout vesselFigureLayout;
    private VesselFigure.Input drawnVessel;
    private Rect overviewFigureGlass, overviewTableGlass, overviewTable;
    private final ScrollView overviewScroll = new ScrollView();
    private CompositionCard.Layout<String, CompositionPhase> overviewCards;
    private SkinButton previousSample, nextSample;
    private int overviewCardWidth;
    private boolean overviewShowReadings, jumpToSamplePending, revealSamplePhase;

    private boolean hasEquipmentOverview() { return vesselOverview != null || boundaryKind != null || coolingOverview != null || furnaceOverview != null || exchanger() || processOverview != null; }
    private boolean equipmentOverviewPage() { return hasEquipmentOverview() && page == Page.OVERVIEW; }
    private boolean fullDatasheet() { return (coolingOverview != null || furnace() || exchanger() || processOverview != null) && page == Page.DATASHEET; }
    private boolean fullGlass() { return fullDatasheet() || page == Page.PERFORMANCE; }
    private boolean furnace() { return furnaceOverview != null; }
    private boolean exchanger() { return exchangerOverview != null; }
    private double lastFurnaceTarget;
    private boolean airCooler() { return coolingKind == EquipmentShape.Kind.AIR_COOLER; }
    private VesselOverview.Layout overviewLayout() {
        if (exchanger()) return ExchangerOverview.layout(imageWidth, imageHeight);
        if (furnace()) return FurnaceOverview.layout(imageWidth, imageHeight);
        if (coolingOverview != null) return CoolingOverview.layout(imageWidth, imageHeight);
        if (processOverview != null && processOverview.isRotating()) return RotatingOverview.layout(imageWidth, imageHeight);
        return boundaryKind == null ? VesselOverview.layout(imageWidth, imageHeight) : BoundaryOverview.layout(imageWidth, imageHeight);
    }
    private boolean overviewReadingsShown() { return !overviewLayout().compact() || overviewShowReadings; }
    private static String assemblyText(String key, Object... args) {
        return Component.translatable("gui.icheme." + key, args).getString();
    }

    public FluidDeviceScreen(FluidDeviceMenu menu,Inventory inventory,Component title){super(menu,inventory,title);}
    private static String tr(String key,Object...args){return Component.translatable("gui.icheme.fluid."+key,args).getString();}
    /** The title strip (N1, the owner 2026-11-03: "You can put the equipment name here"): the kind's plate, the name after it, the theme key. */
    private TitleStrip.Strip strip(){return TitleStrip.placeKeys(imageWidth,FluidGuiLayout.titleKeys(imageWidth,tourPage()!=null).size(),title.getString(),GuiCanvas.measure(font));}
    // The help tour (batch 2026-11-12-tutorial-system, P1; P6: every page has one): a ? key beside the theme key. The tour
    // changes no widget and is not in the signature, so a rebuild under it keeps it at its stop.
    private final com.wormzjl.icheme.client.gui.tutorial.TourHost tour=new com.wormzjl.icheme.client.gui.tutorial.TourHost(this::tourPage,this::anchor);
    private List<String> tabIds=List.of();private List<Page> tabPages=List.of();
    /**
     * Overview tours can start from the placed equipment's frame before its first publication.
     */
    private String tourPage(){
        if(menu.clientData()==null&&!hasEquipmentOverview())return null;int i=tabPages.indexOf(page);
        var name=DeviceTour.page(i<0?"overview":tabIds.get(i),layout());return com.wormzjl.icheme.client.gui.tutorial.HelpTour.of(name)!=null?name:null;
    }
    /** The Overview's door layout (DeviceTour.Layout), by what leads the device column (deviceInput) and what the glass draws. */
    private DeviceTour.Layout layout(){
        var data=menu.clientData();
        if(boundaryKind!=null)return DeviceTour.Layout.BOUNDARY;
        if(airCooler())return DeviceTour.Layout.COOLER;
        if(furnace())return DeviceTour.Layout.FURNACE;
        if(exchanger())return DeviceTour.Layout.EXCHANGER;
        if (coolingOverview != null) return DeviceTour.Layout.TOWER;
        if (curve()) return DeviceTour.Layout.PUMP_CURVE;
        if (processOverview != null) return processOverview.tourLayout(data == null ? null : data.view());
        if(converter()!=null)return DeviceTour.Layout.CONVERTER;
        var s=still();
        if(s!=null)return s.stages()>0&&s.condenser()?DeviceTour.Layout.STILL_COLUMN:DeviceTour.Layout.STILL;
        if(tower())return DeviceTour.Layout.TOWER;if(heat()!=null)return DeviceTour.Layout.HEAT;
        return data == null ? DeviceTour.Layout.VESSEL : switch(data.kind()) {
            case PUMP, COMPRESSOR -> DeviceTour.Layout.MOVER;
            case VALVE -> DeviceTour.Layout.VALVE;
            case PIPE -> DeviceTour.Layout.PIPE;
            default -> DeviceTour.Layout.VESSEL;
        };
    }
    /** A tour's anchor on the screen (Tour): a frame place (DeviceTour.frame); the title; a door widget's or meter's slot or a group by its plate, scrolled into view where {@code reveal}. */
    private Rect anchor(String key,boolean reveal){
        int i=tabPages.indexOf(page);
        boolean legend=page==Page.CONTROL&&heat()!=null&&flowsheet().diagram.parts().stream().anyMatch(HeatDiagram.Part::line);
        if (fullGlass() && key.equals("glass")) return pageWell().moved(leftPos, topPos);
        if (equipmentOverviewPage()) {
            var layout = overviewLayout();
            var pane = DeviceTour.overviewFrame(layout).get(key);
            if (pane != null) {
                if (reveal && layout.compact() && key.equals("figure")) showOverviewReadings(false);
                return pane.moved(leftPos, topPos);
            }
        }
        var at=DeviceTour.frame(imageWidth,imageHeight,tabIds,i<0?"overview":tabIds.get(i),legend,hasApply(),copies(),templates).get(key);
        if(at!=null)return at.moved(leftPos,topPos);
        if(key.equals("title"))return strip().plate().moved(leftPos,topPos);
        var r = doorAnchor(key);
        if (r == null) return null;
        if (reveal && equipmentOverviewPage() && !overviewReadingsShown()) {
            showOverviewReadings(true);
            r = doorAnchor(key);
        }
        return r == null ? null : TourAnchors.reveal(door.view(), r, reveal).moved(leftPos, topPos);
    }

    private @Nullable Rect doorAnchor(String key) {
        var at = TourAnchors.find(key, door.columns(), FluidDeviceScreen::tr);
        if (at != null || !key.startsWith("reading:") || menu.clientData() == null || page == Page.ACCESSORY)
            return at;
        var meters = deviceInput().readings();
        for (int i = 0; i < meters.size(); i++)
            if (meters.get(i).key().equals(key.substring("reading:".length())))
                return TourAnchors.find("meter:" + i, door.columns(), FluidDeviceScreen::tr);
        return null;
    }
    /** The device's name as the client's block holds it (N1): a structure's on its cells, a one-block device's on itself. */
    private String currentName(){var level=minecraft==null?null:minecraft.level;return level==null?"":com.wormzjl.icheme.world.level.block.EquipmentStructure.name(level,menu.position());}
    /** Whether this device takes a name (N1): a structure, or a one-block device with a screen of its own (FluidDeviceBlockEntity.nameable). */
    private boolean nameable(){var level=minecraft==null?null:minecraft.level;if(level==null)return false;
        return level.getBlockEntity(menu.position()) instanceof com.wormzjl.icheme.world.level.block.entity.FluidDeviceBlockEntity device?device.nameable():com.wormzjl.icheme.world.level.block.EquipmentStructure.find(level,menu.position())!=null;}
    /** The name's entry (N1, the owner's pick A; NameEntry): the name as typed, sent with Apply where the device takes a name, following the device's name while the player has not changed it. */
    private final NameEntry nameEntry=new NameEntry(this::currentName,this::nameable);
    private boolean equipmentIdentified;

    @Override protected void init(){
        imageWidth=FluidGuiLayout.imageWidth(width);imageHeight=FluidGuiLayout.imageHeight(height);
        super.init();titleLabelY=inventoryLabelY=-1000;
        nameEntry.seed();
        if(library==null)library=new V3ClientPresets(minecraft.gameDirectory.toPath(),name->{
            try{return minecraft.getResourceManager().getResource(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("icheme",name.substring("assets/icheme/".length()))).orElseThrow().open();}
            catch(java.io.IOException|NoSuchElementException e){return null;}
        });
        refresh();rebuild();
    }

    /** The chunk's structural metadata can arrive after the menu's opening packet. */
    private void identifyEquipment(){
        var level=minecraft.level;
        if(equipmentIdentified||level==null)return;
        var position=menu.position();
        var vessel=EquipmentStructure.find(level,position);
        var state=level.getBlockState(position);
        var block=state.getBlock();
        if(vessel==null&&!(block instanceof FluidDeviceBlock))return;
        equipmentIdentified=true;
        datasheet=vessel==null?null:com.wormzjl.icheme.client.gui.screens.VesselScreen.sheet(vessel);
        vesselOverview = vessel != null && VesselOverview.supports(vessel.shape().kind())
                ? new VesselOverviewData(vessel, FluidDeviceScreen::tr, FluidDeviceScreen::assemblyText) : null;
        boundaryKind = BoundaryOverviewData.kind(block, vessel);
        if (vessel != null) processOverview = ProcessOverviewData.of(vessel, position);
        else if (block instanceof FluidDeviceBlock device) {
            var kind = FluidDeviceBlock.hasPump(state) ? TopologyCompiler.Kind.PUMP
                    : FluidDeviceBlock.hasCompressor(state) ? TopologyCompiler.Kind.COMPRESSOR
                    : FluidDeviceBlock.hasFilter(state) ? TopologyCompiler.Kind.FILTER
                    : FluidDeviceBlock.hasPressureValve(state) ? TopologyCompiler.Kind.VALVE : device.kind();
            boolean safetyValve = kind == TopologyCompiler.Kind.PIPE
                    && level.getBlockEntity(position) instanceof com.wormzjl.icheme.runtime.instrument.Instrument.Holder holder
                    && holder.instruments().safetyValve();
            processOverview = safetyValve ? ProcessOverviewData.safetyValve() : ProcessOverviewData.of(kind);
        }
        if(processOverview!=null&&processOverview.isRotating())overviewShowReadings=true;
        var kind = vessel == null ? null : vessel.shape().kind();
        if (kind != null && CoolingOverview.supports(kind)) {
            setCooling(kind, vessel);
        }
        if (kind == EquipmentShape.Kind.VERTICAL_HEATER || kind == EquipmentShape.Kind.CABIN_HEATER) {
            setFurnace(vessel.shape());
        }
        if (kind == EquipmentShape.Kind.EXCHANGER) setExchanger(vessel.shape());
        rebuildNext=true;
    }

    private void setExchanger(@Nullable EquipmentShape shape) {
        if (!exchanger()) overviewShowReadings = true;
        exchangerOverview = new ExchangerOverviewData(shape);
    }

    private void setFurnace(@Nullable EquipmentShape shape) {
        if (!furnace()) overviewShowReadings = true;
        furnaceOverview = new FurnaceOverviewData(shape, FluidDeviceScreen::assemblyText);
    }

    private void setCooling(EquipmentShape.Kind kind, @Nullable EquipmentStructure.Vessel vessel) {
        if (coolingOverview == null) overviewShowReadings = true;
        coolingKind = kind;
        var figure = switch (kind) {
            case AIR_COOLER -> CoolingFigure.Kind.AIR_COOLER;
            case INDUCED_DRAFT_COOLING_TOWER -> CoolingFigure.Kind.INDUCED_TOWER;
            case NATURAL_DRAFT_COOLING_TOWER -> CoolingFigure.Kind.NATURAL_TOWER;
            default -> throw new IllegalArgumentException("Expected cooling equipment");
        };
        coolingOverview = new CoolingOverviewData(figure, vessel, FluidDeviceScreen::assemblyText);
    }
    private boolean generator(){return menu.clientData()!=null&&menu.clientData().kind()==TopologyCompiler.Kind.GENERATOR&&!fixed();}
    /** A gas intake (batch 2026-11-15-fluid-interfaces, W2), told by its block: the atmosphere, which shows its air and flow and takes no setting. */
    private boolean intake(){var level=minecraft==null?null:minecraft.level;return level!=null&&level.getBlockState(menu.position()).getBlock() instanceof com.wormzjl.icheme.world.level.block.FluidDeviceBlock block&&block.ambient();}
    /** A liquid hopper (W4), told by its block: its Forge tank, rule and what it books, and no setting. */
    private boolean hopper(){var level=minecraft==null?null:minecraft.level;return level!=null&&level.getBlockState(menu.position()).getBlock() instanceof com.wormzjl.icheme.world.level.block.FluidDeviceBlock block&&block.hopper();}
    /** A water intake or a waste outfall (batch 2026-11-18-water-intake-outfall), told by its block: the world outside, nothing to set. */
    private boolean boundaryBlock(){var level=minecraft==null?null:minecraft.level;return level!=null&&level.getBlockState(menu.position()).getBlock() instanceof com.wormzjl.icheme.world.level.block.FluidDeviceBlock block&&(block.waterIntake()||block.outfall());}
    /** A boundary block with nothing the player sets: a gas intake, a liquid hopper, a water intake or a waste outfall. */
    private boolean fixed(){return intake()||hopper()||boundaryBlock();}
    private boolean pipe(){return menu.clientData()!=null&&menu.clientData().kind()==TopologyCompiler.Kind.PIPE;}
    private boolean transport(){return menu.clientData()!=null&&menu.clientData().view().pipeInfo()!=null;}
    private com.wormzjl.icheme.science.fluid.network.FlowControl.ValveSource valveSource=com.wormzjl.icheme.science.fluid.network.FlowControl.ValveSource.NONE;
    /** A control valve's selected sensor, a draft until Apply (ValveSignal; null for none); and the published choices and selection the widgets were placed for. */
    private UUID valveSensor;private String sensorsShown="";
    /** The published data the sensors' line was last read from: it is read again only when new data arrives. */
    private FluidNetwork.MenuData sensorsData;
    /** The choice row under the pointer this frame and its hover (KitDoor.choice): a choice's hover stands beside the door column, level with its row. */
    private Rect hoverChoice;private String hoverChoiceText;
    private boolean canEdit(){return !menu.debug()&&menu.clientData()!=null;}
    /** A tank with contents shows Copy in the footer. */
    private boolean copies(){var data=menu.clientData();return vesselOverview==null&&processOverview==null&&data!=null&&tank()&&!tower()&&data.view().state()!=null;}
    /** Whether the title strip holds the name's entry: an editor of a device that takes a name. Enter saves it, Apply sends it with the controls. */
    private boolean names(){return !menu.debug()&&nameable();}
    /** Save the name on Apply or Enter in the title entry. */
    private void saveName(){if(names())nameEntry.apply(menu.position());}
    private boolean hasApply(){return (canEdit()&&controlsApply())||(names()&&!copies());}
    /** Whether Apply sends controls from the current page. */
    private boolean controlsApply(){
        var data=menu.clientData();
        if(data==null||fixed()||page==Page.PERFORMANCE)return false;
        if(processOverview!=null&&page==Page.DATASHEET)return false;
        if(furnace())return page==Page.OVERVIEW&&burners();
        if(valveOnly())return page==Page.OVERVIEW&&relief();
        if(exchanger()&&page==Page.OVERVIEW)return acceptedTrim != null;
        if(coolingOverview!=null){
            return page==Page.OVERVIEW&&(airCooler()&&controllable()
                    ||coolingKind==EquipmentShape.Kind.INDUCED_DRAFT_COOLING_TOWER&&tower())
                    ||page==Page.ACCESSORY&&(blanket()||relief());
        }
        return (data.kind()!=TopologyCompiler.Kind.RESERVOIR||blanket()||relief()||still()!=null||converter()!=null)
                &&data.kind()!=TopologyCompiler.Kind.FILTER
                &&(data.kind()!=TopologyCompiler.Kind.HEAT_SIDE||page==Page.CONTROL&&controllable());
    }
    private boolean constructedMover(){var data=menu.clientData();return data!=null&&datasheet!=null&&(data.kind()==TopologyCompiler.Kind.PUMP||data.kind()==TopologyCompiler.Kind.COMPRESSOR);}
    /** An air cooler's side: its fans switch as a mover does (batch 2026-10-27-heat-exchanger-design). */
    private boolean fans(){var data=menu.clientData();return data!=null&&data.view().heat()!=null&&data.view().heat().fans()!=null;}
    /** A fired heater's coil: its burners switch and its set point is a field, both coils at once (W6). */
    private boolean burners(){var data=menu.clientData();return data!=null&&data.view().heat()!=null&&data.view().heat().burners()!=null;}
    /** An exchanger side or an air cooler: its control's mode, set point, low limit and manual share are fields (W4). */
    private boolean controllable(){var data=menu.clientData();return data!=null&&data.controls().heat()!=null;}
    /** The control mode as drafted, OFF while the switch stands at Off; the set points, low limit and bypass are drafts in {@link #fields}. */
    private HeatUnit.Mode heatMode=HeatUnit.Mode.OFF;
    private boolean towerAuto;
    private boolean tower(){return menu.clientData()!=null&&menu.clientData().controls().tower()!=null;}
    // A batch still's pot (batch 2026-11-09-batch-distiller, W6): its Firing, Reflux valve and Fuel lead its door column
    // (StillDoor), its readings join the meters; the switches and set points are drafts until Apply.
    // A fluid converter's process vessel (batch 2026-11-12-fluid-conversion, W5): its Mode, Rate and Alarm levels lead its door
    // column (ConverterDoor), then its tanks, its rule and what it books; the settings are drafts until Apply.
    private com.wormzjl.icheme.runtime.fluid.FluidView.Converter converter(){var data=menu.clientData();return data==null?null:data.view().converter();}
    /** The converter's Mode and the settings it follows (ConverterDrafts); the rate, deadband and alarm levels are drafts in {@link #fields}. */
    private final ConverterDrafts converterDrafts=new ConverterDrafts();
    /** The converter's settings as drafted, queued by its own edit (ConverterDrafts.apply). */
    private void converterApply(){
        try{
            converterDrafts.apply(fields,(mode,rate,band,t)->submit("apply",converterDraft,command->FluidNetwork.converterEdit(menu,command,mode,rate,band,t)));
            saveName();
        }catch(IllegalArgumentException e){message=tr("invalid_input");}
    }
    /** The converter's groups' input (ConverterDoor), from its view and the player's units: the rate in L per the time basis. */
    private ConverterDoor.Input converterInput(){
        var c=converter();var data=menu.clientData();String unit=flowRateUnit.unit("L");
        java.util.function.DoubleFunction<String> litres=v->value(flowRateUnit.display(v));
        var thresholds=new ArrayList<String>();for(var v:c.thresholds())thresholds.add(v==null?"—":value(100*v));
        var forge=new ConverterDoor.Tank(c.forge(),value(100*c.forge()),tr("converter_tank.forge_amount",number(c.stored()),number(c.capacity())));
        double fill=c.fill()==null?Double.NaN:c.fill();
        var process=new ConverterDoor.Tank(fill,value(100*fill),c.closed()?tr("converter_tank.gas_amount",value(c.kmol()),value(c.kg())):tr("converter_tank.liquid_amount",number(c.litres())));
        var ranges=new ArrayList<ConverterDoor.Range>();
        for(var r:c.ranges()){
            String name,unitText;java.util.function.Function<Double,String> shown;
            switch(r.kind()){
                case "TEMPERATURE"->{name=tr("converter_temperature");unitText=temperatureUnit.symbol();shown=v->temperatureValue(v);}
                case "PRESSURE"->{name=tr("converter_pressure");unitText=pressureUnit.symbol();shown=v->pressureUnit.number(v);}
                case "OTHERS"->{name=tr("converter_others");unitText=tr("converter_basis.mole");shown=v->value(v);}
                default->{name=materialName(data.materialNames().getOrDefault(r.name(),MaterialName.chemical(r.name())));unitText=tr(r.kind().equals("MASS")?"converter_basis.mass":"converter_basis.mole");shown=v->value(v);}
            }
            if(r.kind().equals("OTHERS")&&c.ranges().stream().anyMatch(x->x.kind().equals("MASS")))unitText=tr("converter_basis.mass");
            String bounds=!c.reverse()?tr("converter_bounds.gives"):r.min()!=null&&r.max()!=null?tr("converter_bounds.between",shown.apply(r.min()),shown.apply(r.max())):r.min()!=null?tr("converter_bounds.at_least",shown.apply(r.min())):r.max()!=null?tr("converter_bounds.at_most",shown.apply(r.max())):tr("converter_bounds.any");
            ranges.add(new ConverterDoor.Range(name,r.value()==null?"—":shown.apply(r.value()),bounds,unitText,r.outside()));
        }
        return new ConverterDoor.Input(canEdit(),converterDrafts.mode,unit,litres.apply(c.rated()),litres.apply(c.rate()),value(100*c.deadband()),thresholds,forge,c.fluid().isEmpty()?null:c.fluid(),process,
            c.rule().isEmpty()?null:c.rule(),c.reverse(),ranges,litres.apply(c.booked()),c.direction().toLowerCase(java.util.Locale.ROOT));
    }
    private com.wormzjl.icheme.runtime.fluid.FluidView.Still still(){var data=menu.clientData();return data==null?null:data.view().still();}
    /** The still's Firing switch and Reflux valve and the settings they follow (StillDrafts); the firing and the ratio are drafts in {@link #fields}. */
    private final StillDrafts stillDrafts=new StillDrafts();
    /** The still's groups' input (StillDoor): its heater, the drafts, what a controller holds, a solid still's slot. */
    private StillDoor.Input stillInput(){
        var s=still();var heater=StillDoor.Heater.valueOf(s.heater());
        String heldFiring=s.heldFiring()==null?null:value(100*s.heldFiring());
        String heldReflux=s.heldClosed()?tr("still_reflux.closed"):s.heldReflux()==null?null:value(s.heldReflux());
        StillDoor.Fuel fuel=null;
        if(heater==StillDoor.Heater.SOLID){
            String item=null;
            if(!s.fuel().isEmpty()){var id=net.minecraft.resources.ResourceLocation.tryParse(s.fuel());
                var known=id==null?null:net.minecraft.core.registries.BuiltInRegistries.ITEM.getOptional(id).orElse(null);
                item=known==null?s.fuel():new net.minecraft.world.item.ItemStack(known).getHoverName().getString();}
            // The fire left: the slot's heat and the burning item's, at the heat it fires now over its efficiency.
            double heat=s.fuelCount()*s.fuelEnergy()+s.burning(),draw=s.heat()/com.wormzjl.icheme.science.plant.still.BatchStill.Heater.SOLID.efficiency();
            fuel=new StillDoor.Fuel(item,Integer.toString(s.fuelCount()),draw>0?value(heat/draw/60):"—",value(heat/1e9),pending.values().stream().anyMatch(p->p.action().equals("still_fuel.load")));
        }
        return new StillDoor.Input(heater,canEdit(),stillDrafts.firing,s.stages()>0&&s.condenser(),stillDrafts.open,heldFiring,heldReflux,fuel);
    }
    /** The target the switch's On holds: the drafted mode while On (OFF: an air cooler's fixed fan speed); for a side loaded Off, the outlet temperature. */
    private HeatUnit.Mode heatTarget=HeatUnit.Mode.OUTLET_TEMPERATURE;
    /** The door column's Off and On switch: a generator's or a built mover's. A heat unit's fans and burners are on its Control tab. */
    private boolean switchable(){return generator()||constructedMover();}
    /**
     * The screen's pages, in the order of the integers they replace (finding C1, batch 2026-11-13-codebase-review). Client
     * state only: no page is saved, sent or read from the menu, and no ordinal is used.
     */
    private enum Page{
        /** The Overview: the door column and the contents' tables, or a pump's curve. */
        OVERVIEW,
        /** A generator's feed: its composition. */
        COMPOSITION,
        /** A generator's feed: its solids. */
        SOLIDS,
        /** A pipe's connections, where it has more than one. */
        CONNECTIONS,
        /** A tank's connections by face. */
        OUTLETS,
        /** A structure's equipment datasheet. */
        DATASHEET,
        /** A driven centrifugal pump's accepted operating point and curve. */
        PERFORMANCE,
        /** The Control tab (HEAT_GUI_PLAN.md section 2): every heat unit's sides and a kettle's pool. */
        CONTROL,
        /** A drum's accessory page (batch 2026-11-11-gas-blanketing): its gas blanketing valve and its pressure safety valve; a pipe's safety valve's own screen. */
        ACCESSORY
    }
    private boolean blanket(){return tank()&&menu.clientData().controls().blanket()>0;}
    /** A drum's or a pipe's pressure safety valve. */
    private boolean relief(){return menu.clientData()!=null&&menu.clientData().controls().relief()>0;}
    /** A drum with an accessory page: one with either valve. */
    private boolean accessory(){return tank()&&(blanket()||relief());}
    /** A pipe's pressure safety valve: the pipe's screen is the valve's own, its one page (owner: "PSV on pipe get a standalone GUI"). */
    private boolean valveOnly(){return processOverview != null && processOverview.isSafetyValve();}
    /** The page a heat unit's screen opens on: the one last chosen this client session (the side selector keeps it). */
    private static Page preferredHeatPage=Page.OVERVIEW;
    private boolean heatPageSet;
    private com.wormzjl.icheme.runtime.fluid.FluidView.Heat heat(){var data=menu.clientData();return data==null?null:data.view().heat();}
    private com.wormzjl.icheme.science.equipment.HeatSides.Unit unitKind(){return com.wormzjl.icheme.science.equipment.HeatSides.Unit.valueOf(heat().unit());}
    private com.wormzjl.icheme.science.equipment.HeatSides.Side sideKind(){return com.wormzjl.icheme.science.equipment.HeatSides.Side.valueOf(heat().side());}
    /** A kettle's shell (W7): its pool, which the tubes heat; it has no control of its own. */
    private boolean pool(){return heat()!=null&&unitKind()==com.wormzjl.icheme.science.equipment.HeatSides.Unit.KETTLE&&sideKind()==com.wormzjl.icheme.science.equipment.HeatSides.Side.SHELL;}
    private String flowUnit(){return flowRateUnit.unit(mass?"kg":"kmol");}
    // Every page but the Control tab: the door column from x 10 to side(), its bar right of it, then the tables' HMI
    // screen, sized from the window at the player's GUI scale (FluidGuiLayout.imageWidth, imageHeight; owner 2026-11-07).
    // A column taller than its view scrolls in its own view (the Control tab's view), as the table area scrolls its rows.
    private int side(){return FluidGuiLayout.side(imageWidth);}
    private int hoverX=-1,hoverY=-1;
    private int tableX(){return fullGlass()?18:side()+24;}
    private int tableWidth(){return imageWidth-tableX()-22;}
    // Page 4 is a tank's "Connections by face": one two-line row per connection in the table area, scrolled like the
    // other tables, so the list is readable at every GUI scale (it was in the device's column, below the tank's values,
    // and did not fit below about 323 scaled pixels of height). Page 5 is an equipment datasheet, scrolled the same way.
    private boolean tank(){return menu.clientData()!=null&&menu.clientData().kind()==TopologyCompiler.Kind.RESERVOIR;}
    // A heat unit's Overview has its stream switch and the stream's line above the phase tabs (HEAT_GUI_PLAN.md section 2).
    private int tableTop(){return page==Page.OVERVIEW?(heat()!=null?164:130):page==Page.COMPOSITION?166:page==Page.CONNECTIONS?116:page==Page.OUTLETS||page==Page.DATASHEET?100:142;}
    private int rowHeight(){return page==Page.OVERVIEW||page==Page.CONNECTIONS?18:page==Page.OUTLETS?24:page==Page.DATASHEET?com.wormzjl.icheme.client.gui.common.DialogColumns.PITCH:25;}
    private int visibleRows(){return Math.max(1,(imageHeight-64-tableTop())/rowHeight());}
    private void refresh(){
        refreshReplies();
        identifyEquipment();
        var data=menu.clientData();if(data==null)return;
        boolean performance = curve();
        if (hasPerformance != performance) {
            hasPerformance = performance;
            if (!performance && page == Page.PERFORMANCE) page = Page.OVERVIEW;
            rebuildNext = true;
        }
        boolean copy=copies(),canRecover=data.view().filter()!=null&&!data.view().filter().captured().empty();
        if(copy!=hasCopy||canRecover!=recoverable){hasCopy=copy;recoverable=canRecover;rebuildNext=true;}
        if (coolingOverview == null) {
            if (fans()) setCooling(EquipmentShape.Kind.AIR_COOLER, null);
            else if (tower()) {
                setCooling(data.controls().tower().draft() == CoolingTower.Draft.INDUCED
                        ? EquipmentShape.Kind.INDUCED_DRAFT_COOLING_TOWER : EquipmentShape.Kind.NATURAL_DRAFT_COOLING_TOWER, null);
            }
            if (coolingOverview != null) {
                page = Page.OVERVIEW;
                rebuildNext = true;
            }
        }
        if (!furnace() && burners()) {
            setFurnace(null);
            page = Page.OVERVIEW;
            rebuildNext = true;
        }
        if (heat() != null && unitKind() == Unit.EXCHANGER) {
            if (!exchanger()) {
                setExchanger(null);
                page = Page.OVERVIEW;
                rebuildNext = true;
            }
            refreshTrim(heat());
            if (selectedSample.equals(VesselOverviewData.INVENTORY)) {
                selectedSample = selectedConnection = ExchangerOverviewData.portKey(sideKind(), false);
                jumpToSamplePending = true;
            }
        }
        if (!hasEquipmentOverview() && !hopper()) {
            processOverview = heat() != null && unitKind() == Unit.KETTLE ? ProcessOverviewData.kettle()
                    : still() != null || heat() != null && unitKind() == Unit.STILL ? ProcessOverviewData.still()
                    : converter() != null ? ProcessOverviewData.converter() : ProcessOverviewData.of(data.kind());
            if (processOverview != null) {
                if (processOverview.isRotating()) overviewShowReadings = true;
                rebuildNext = true;
            }
        }
        if (pipe() && valveOnly() != relief()) {
            processOverview = relief() ? ProcessOverviewData.safetyValve() : ProcessOverviewData.of(data.kind());
            page = Page.OVERVIEW;
            rebuildNext = true;
        }
        // The legacy side selector opens the other heat side on the same tab.
        if(!heatPageSet&&data.view().heat()!=null){heatPageSet=true;if(!airCooler()&&!furnace()&&!exchanger()&&page==Page.OVERVIEW&&preferredHeatPage==Page.CONTROL){page=Page.CONTROL;rebuildNext=true;}}
        boolean connected=pipe()&&data.view().pipeInfo().connections().size()>1;
        if(connected!=hasConnections){hasConnections=connected;if(!connected&&page==Page.CONNECTIONS)page=Page.OVERVIEW;rebuildNext=true;}
        // A valve fitted or removed while the screen is open: its tab comes and goes, and its page closes with it.
        boolean blanketFitted = blanket(), reliefFitted = relief();
        if (blanketFitted != hasBlanket || reliefFitted != hasRelief) {
            hasBlanket = blanketFitted;
            hasRelief = reliefFitted;
            if (!hasBlanket && !hasRelief && page == Page.ACCESSORY) page = Page.OVERVIEW;
            rebuildNext = true;
        }
        // An initially empty publication must not leave a newly flowing void on an absent default phase.
        // Once the player chooses a phase, retain that choice across later publications.
        if(!hasEquipmentOverview()&&!phaseSelected){
            int selected=data.kind()==TopologyCompiler.Kind.FILTER?3:phase;double largest=0;
            if(data.kind()!=TopologyCompiler.Kind.FILTER){
                var phases=amounts();
                for(int i=0;i<phases.length;i++){double amount=Arrays.stream(phases[i]).sum();if(amount>largest){largest=amount;selected=i;}}
                if(largest==0&&!displayedSolids().empty())selected=3;
            }
            if(selected!=phase){phase=selected;scroll.reset();rebuildNext=true;}
        }
        boolean follow=generalDraft.follows(pending);
        stillDrafts.refresh(data.view().still(),fields,follow,()->rebuildNext=true);
        converterDrafts.refresh(data.view().converter(),fields,flowRateUnit,converterDraft.follows(pending),()->rebuildNext=true);
        // A control valve's Sensor group lists the sensors linked to it: a sensor fitted, removed or wired moves the rows under it.
        if(data!=sensorsData){
            String sensors=data.valve()==null||data.valve().sensors()==null?"":data.valve().sensors().stream().map(v->v.id()+" "+v.label()).toList()+" "+data.controls().sensor();
            if(!sensors.equals(sensorsShown)){sensorsShown=sensors;rebuildNext=true;}
            sensorsData=data;
        }
        revision=data.view().inputRevision();
        if(!follow||revision==loadedRevision)return;
        loadedRevision=revision;var c=data.controls();
        powerOn=c.power()==FluidNetwork.Power.ON;valveSource=c.valveSource();valveSensor=c.sensor();
        fields.put("temperature",new NumericDraft(c.temperature(),temperatureUnit));
        if (furnace()) lastFurnaceTarget = c.temperature();
        fields.put("pressure",new NumericDraft(c.pressure(),pressureUnit));fields.put("diameter",new NumericDraft(c.diameter()));
        fields.put("blanket",new NumericDraft(c.blanket()>0?c.blanket():com.wormzjl.icheme.runtime.fluid.FluidDeviceSpec.DEFAULT_BLANKET,pressureUnit));
        fields.put("relief",new NumericDraft(c.relief()>0?c.relief():com.wormzjl.icheme.runtime.fluid.FluidDeviceSpec.DEFAULT_RELIEF,pressureUnit));
        // A desalter's set points (batch 2026-11-24-test-world-desalter, D3): each entry prefilled with the set its valve holds.
        if(c.desalter()!=null){
            fields.put("desalter_pressure",new NumericDraft(c.desalter().pressure(),pressureUnit));
            fields.put("interface_height",new NumericDraft(c.desalter().interfaceHeight()));
            // D7: the crude feed rate, kg/s, and the wash ratio, % of the crude by mass.
            fields.put("feed_rate",new NumericDraft(c.desalter().feedRate()));
            fields.put("wash_ratio",new NumericDraft(100*c.desalter().washRatio()));
        }
        fields.put("volumeFlow",new NumericDraft(c.volumeFlow(),flowRateUnit));fields.put("maximumAddedPressure",new NumericDraft(c.maximumAddedPressure(),pressureUnit));
        if(c.tower()!=null){
            towerAuto=c.tower().mode()==com.wormzjl.icheme.science.fluid.network.CoolingTower.Mode.TARGET_TEMPERATURE;
            fields.put("towerSpeed",new NumericDraft(c.tower().speed()*100));
            fields.put("towerTemperature",new NumericDraft(c.tower().setPoint(),temperatureUnit));
        }
        fields.put("maximumPressureRatio",new NumericDraft(c.maximumPressureRatio()));fields.put("massFlow",new NumericDraft(c.massFlow(),flowRateUnit));
        // A controllable heat side's control (W4): the set point of the other mode starts at 40 °C or 0 kW; no low limit is blank.
        var heat=c.heat();heatMode=heat==null?HeatUnit.Mode.OFF:heat.mode();heatTarget=heatMode==HeatUnit.Mode.OFF
                ? exchanger() ? HeatUnit.Mode.RATIO : HeatUnit.Mode.OUTLET_TEMPERATURE : heatMode;
        fields.put("heatTemperature",new NumericDraft(heat!=null&&heat.mode()==HeatUnit.Mode.OUTLET_TEMPERATURE?heat.target():313.15,temperatureUnit));
        fields.put("heatDuty",new NumericDraft(heat!=null&&heat.mode()==HeatUnit.Mode.DUTY?heat.target()/1000:0));
        fields.put("heatRatio",new NumericDraft(heat!=null&&heat.mode()==HeatUnit.Mode.RATIO?heat.target():1));
        var low=new NumericDraft(heat!=null&&heat.lowLimit()>0?heat.lowLimit():0,temperatureUnit);if(heat==null||heat.lowLimit()==0)low.text("");fields.put("lowLimit",low);
        fields.put("bypass",new NumericDraft(heat==null?0:heat.share()*100));
        // An air cooler's switch stands On while a controller holds a target or its fans run at a fixed speed (mode OFF, share above 0).
        double fanSpeed=heat!=null&&heat.share()>0?heat.share():1;
        if(heat!=null&&airCooler()){
            powerOn=heatMode!=HeatUnit.Mode.OFF||heat.share()>0;
            if(heatMode==HeatUnit.Mode.OFF&&powerOn)heatTarget=HeatUnit.Mode.OFF;
        }
        fields.put("fans",new NumericDraft(fanSpeed*100));
        composition=new RelativeComposition(data.components(),data.molecularWeights(),c.composition());
        if(mass)composition.toggleBasis();
        loadSolids(c.solids());
        rebuildNext=true;
    }
    private void refreshTrim(FluidView.Heat heat) {
        var snapshot = heat.exchanger();
        var applied = snapshot == null ? null : snapshot.trim();
        if (Objects.equals(acceptedTrim, applied) || !exchangerDraft.follows(pending)) return;
        acceptedTrim = applied;
        if (applied != null) {
            trimAutomatic = applied.mode() == HeatUnit.Mode.OUTLET_TEMPERATURE || applied.mode() == HeatUnit.Mode.DUTY;
            if (trimAutomatic) trimTarget = applied.mode();
            var installed = exchangerOverview.fittedSide(heat);
            var side = installed == null ? null : snapshot.side(installed.name());
            var outlet = side == null ? null : side.outlet();
            double currentTemperature = outlet == null || outlet.temperature() == null ? 313.15 : outlet.temperature();
            double currentDuty = side == null || side.heatWatt() == null ? 0 : Math.abs(side.heatWatt());
            fields.putIfAbsent("trimTemperature", new NumericDraft(currentTemperature, temperatureUnit));
            fields.putIfAbsent("trimDuty", new NumericDraft(currentDuty / 1000));
            if (applied.mode() == HeatUnit.Mode.OUTLET_TEMPERATURE)
                fields.put("trimTemperature", new NumericDraft(applied.target(), temperatureUnit));
            else if (applied.mode() == HeatUnit.Mode.DUTY)
                fields.put("trimDuty", new NumericDraft(applied.target() / 1000));
            trimManualShare = applied.share();
            fields.put("trimBypass", new NumericDraft(trimManualShare * 100));
        }
        rebuildNext = true;
    }

    private void loadSolids(SlurryFeed solids){
        particles=new String[64][3];int i=0;
        for(var grade:solids.grades())particles[i++]=new String[]{grade.material(),new java.math.BigDecimal(grade.size().metres()).scaleByPowerOfTen(6).toPlainString(),Double.toString(grade.massShare())};
        fields.put("solidFraction",new NumericDraft(solids.volumeFraction()*100));
    }
    private Button button(String text,int x,int y,int w,Runnable action){
        return vanilla(ProcessUi.button(text,leftPos+x,topPos+y,w,action));
    }
    /**
     * A game widget, which draws on GuiGraphics past the canvas (its background goes out at once): what the frame's batch
     * holds goes out first, so the widget lies over everything drawn before it. It takes input and draws in the order it was added.
     */
    private <T extends AbstractWidget> T vanilla(T widget){
        addWidget(widget);Renderable drawn=(g,mx,my,pt)->{GuiCanvas.drawOut(g);widget.render(g,mx,my,pt);};addRenderableOnly(drawn);return widget;
    }
    private Button action(String key,int x,int y,int w,Runnable run){
        var b=button(tr(key),x,y,w,run);b.setTooltip(Tooltip.create(Component.translatable("gui.icheme.fluid."+key+".hint")));return b;
    }
    // The panel door (GUI_TOOLKIT_PLAN.md sections 10 and 14): the frame, the title row, the tabs, the footer and the
    // door column (switches, set points, meters) are drawn by the theme's skin; the tables and the drawing sit in its HMI
    // screen, in the screens' dark palette, with the game's own widgets.
    private static Skin skin(){return ClientConfig.skin();}
    /** A button on the door, drawn by the theme's skin. */
    private SkinButton doorButton(String text,int x,int y,int w,Runnable action){
        var b=new SkinButton(leftPos+x,topPos+y,w,18,Component.literal(text),p->action.run(),FluidDeviceScreen::skin);
        b.setTooltip(Tooltip.create(Component.literal(text)));return addRenderableWidget(b);
    }
    private SkinButton doorAction(String key,int x,int y,int w,Runnable run){
        var b=doorButton(tr(key),x,y,w,run);b.setTooltip(Tooltip.create(Component.translatable("gui.icheme.fluid."+key+".hint")));return b;
    }
    /** The theme key on the title row: a square with the contrast sign (owner: "an icon instead of word"). */
    private int themeWidth(){return 18;}
    private EditBox field(String key,String label,int x,int y,int width){
        labels.add(new Label(label,x,y,width));
        var box=new EditBox(font,leftPos+x,topPos+y+12,width,18,Component.literal(label));
        box.setMaxLength(48);box.setValue(fields.get(key).text());box.setResponder(v->{fields.get(key).text(v);generalDraft.change();});
        box.setTooltip(Tooltip.create(Component.literal(label)));box.setEditable(canEdit());editors.put(key,vanilla(box));
        return box;
    }
    private void changePage(Page target){if(heat()!=null&&!airCooler()&&!furnace()&&(target==Page.OVERVIEW||target==Page.CONTROL))preferredHeatPage=target;page=target;templates=false;scroll.reset();door.reset();rebuild();}
    private void toggleBasis(){
        try{if(composition!=null){composition.toggleBasis();mass=composition.mass();}else mass=!mass;ClientConfig.basis(mass?ClientConfig.Basis.MASS:ClientConfig.Basis.MOLE);rebuild();}
        catch(IllegalArgumentException e){message=tr("invalid_composition");}
    }
    /** Validate all affected drafts first, so a refused unit change loses no input or precision. */
    private boolean convertUnit(DisplayUnit next,String... keys){
        try{
            var converted=new LinkedHashMap<String,NumericDraft>();
            // A blank field (a heat side's low limit: none) stays blank in the new unit.
            for(var key:keys)if(fields.containsKey(key)){var draft=fields.get(key);if(draft.text().isBlank()){var blank=new NumericDraft(0,next);blank.text("");converted.put(key,blank);}else converted.put(key,draft.in(next));}
            fields.putAll(converted);return true;
        }catch(IllegalArgumentException e){message=tr("invalid_unit");return false;}
    }
    private void toggleTemperature(){
        var next=temperatureUnit.next();if(convertUnit(next,"temperature","heatTemperature","lowLimit","towerTemperature","trimTemperature")){temperatureUnit=next;ClientConfig.temperature(next);rebuild();}
    }
    private void toggleFlowRate(){
        var next=flowRateUnit.next();if(convertUnit(next,"volumeFlow","massFlow","converterRate")){flowRateUnit=next;ClientConfig.flowTime(next);rebuild();}
    }
    private void togglePressure(){
        var next=pressureUnit.next();if(convertUnit(next,"pressure","maximumAddedPressure","blanket","relief","desalter_pressure")){pressureUnit=next;ClientConfig.pressure(next);rebuild();}
    }
    private void rebuild(){
        rebuildNext=false;String focused=editors.entrySet().stream().filter(e->e.getValue()==getFocused()).map(Map.Entry::getKey).findFirst().orElse(null);
        int cursor=focused==null?0:editors.get(focused).getCursorPosition();
        boolean dropdownOpen=componentDropdown!=null&&componentDropdown.expanded();
        vesselModel = null;
        boundaryModel = null;
        coolingModel = null;
        furnaceModel = null;
        exchangerModel = null;
        processModel = null;
        overviewCards = null;
        vesselFigureLayout = null;
        boundaryFigureLayout = null;
        coolingFigureLayout = null;
        furnaceFigureLayout = null;
        exchangerFigureLayout = null;
        processFigureLayout = null;
        shownRows = null;
        placedRows = null;
        door.view().shown(true);
        clearWidgets();editors.clear();nameEntry.forget();labels.clear();componentDropdown=null;
        var data=menu.clientData();
        var tabs=new ArrayList<String>();var pages=new ArrayList<Page>();tabs.add("overview");pages.add(Page.OVERVIEW);
        if(heat()!=null&&!airCooler()&&!furnace()){
            tabs.add("control");
            pages.add(Page.CONTROL);
        }
        if(generator()&&canEdit()){tabs.add("composition");pages.add(Page.COMPOSITION);tabs.add("solids");pages.add(Page.SOLIDS);}
        if(pipe()&&data.view().pipeInfo().connections().size()>1){tabs.add("connections");pages.add(Page.CONNECTIONS);}
        if(tank()&&vesselOverview==null&&coolingOverview==null&&(processOverview==null||processOverview.isReservoir())){
            tabs.add("outlets");
            pages.add(Page.OUTLETS);
        }
        if(hasPerformance){tabs.add("performance");pages.add(Page.PERFORMANCE);}
        if(datasheet!=null){tabs.add("datasheet");pages.add(Page.DATASHEET);}
        if(vesselOverview==null&&accessory()&&tabs.size()<4){tabs.add("accessory");pages.add(Page.ACCESSORY);}
        if(valveOnly()){tabs.clear();pages.clear();tabs.add("safety_valve");pages.add(Page.OVERVIEW);}
        var tabSlots=FluidGuiLayout.tabs(imageWidth,tabs.size());
        for(int i=0;i<tabs.size();i++){
            Page target=pages.get(i);var slot=tabSlots.get(i);
            String label = tabs.get(i);
            if (boundaryKind == BoundaryFigure.Kind.GENERATOR && target == Page.COMPOSITION) label = "overview.recipe";
            if (exchanger() && target == Page.CONTROL) label = "overview.exchanger.feed_control";
            doorAction(label,slot.x(),29,slot.width(),()->changePage(target)).latched(page == target).active = page != target;
        }
        tabIds=List.copyOf(tabs);tabPages=List.copyOf(pages);
        // The theme key shows the contrast sign; its hover names the panel shown, its message stays for narration.
        String theme=tr(ClientConfig.theme()==ClientConfig.Theme.DARK?"theme.dark":"theme.light");
        var titleKeys=FluidGuiLayout.titleKeys(imageWidth,tourPage()!=null);var themeKey=titleKeys.get(0);
        doorButton(theme,themeKey.x(),themeKey.y(),themeKey.w(),()->{ClientConfig.toggleTheme();rebuild();}).icon(Skin.Icon.THEME)
            .setTooltip(Tooltip.create(Component.literal(theme+"\n").append(Component.translatable("gui.icheme.fluid.theme.hint"))));
        // The help key left of it, where the page has a tour: a sign, not a word (panel rule 7).
        if(titleKeys.size()>1){var help=titleKeys.get(1);String hint=Component.translatable("tutorial.icheme.guide.help").getString();
            doorButton(hint,help.x(),help.y(),help.w(),tour::open).icon(Skin.Icon.HELP);}
        // The name's entry in the title strip, for an editor of a device that takes a name, sent with Apply; a reader sees its text (renderLabels).
        var namePlace=strip().name();if(names()&&namePlace!=null)nameBox(namePlace);
        var footer=FluidGuiLayout.footer(imageWidth);int by=imageHeight-27;
        var close=footer.get(0);doorAction("close",close.x(),by,close.width(),this::onClose);
        // The basis and the units are display keys on their strip (renderBg): they change what the screen shows, not the
        // plant. Each shows its value alone; its hover says what it switches.
        var basis=footer.get(2);doorButton(tr(mass?"mass_basis_short":"mole_basis_short"),basis.x(),by,basis.width(),this::toggleBasis).soft(true)
            .setTooltip(Tooltip.create(Component.translatable("gui.icheme.fluid.table_basis.hint")));
        var temperature=footer.get(3);doorButton(temperatureUnit.symbol(),temperature.x(),by,temperature.width(),this::toggleTemperature).soft(true)
            .setTooltip(Tooltip.create(Component.translatable("gui.icheme.column.temperature_unit.hint")));
        var pressure=footer.get(4);doorButton(pressureUnit.symbol(),pressure.x(),by,pressure.width(),this::togglePressure).soft(true)
            .setTooltip(Tooltip.create(Component.translatable("gui.icheme.fluid.pressure_unit.hint")));
        var rate=footer.get(5);doorButton(flowRateUnit.suffix(),rate.x(),by,rate.width(),this::toggleFlowRate).soft(true)
            .setTooltip(Tooltip.create(Component.translatable("gui.icheme.fluid.flow_unit.hint")));
        if(equipmentOverviewPage()) buildOverviewNavigation();
        if(copies()){var copy=FluidGuiLayout.copy(imageWidth,imageHeight,hasApply());doorAction("copy",copy.x(),copy.y(),copy.w(),this::copyContents);}
        // A heat side applies its control from its Control tab only.
        // Apply sends the controls and the name typed in the title strip.
        if(hasApply()){var apply=footer.get(1);var key=doorAction("apply",apply.x(),by,apply.width(),this::apply).primary(true);if(!controlsApply())key.setTooltip(Tooltip.create(Component.translatable("gui.icheme.fluid.apply_name.hint")));}
        if(data==null){
            if(!fullDatasheet())buildDevice();
            configureScroll(page==Page.DATASHEET?datasheetGlass().lines().size():0);
            if(focused!=null&&editors.containsKey(focused)){setFocused(editors.get(focused));editors.get(focused).setCursorPosition(cursor);}
            return;
        }
        if(page==Page.CONTROL){
            buildControl();
            if(focused!=null&&editors.containsKey(focused)){setFocused(editors.get(focused));editors.get(focused).setCursorPosition(cursor);}
            return;
        }
        if(!fullGlass())buildDevice();
        if(equipmentOverviewPage()||page==Page.PERFORMANCE)configureScroll(0);else if(page==Page.OVERVIEW)buildContents();else if(page==Page.COMPOSITION)buildComposition();else if(page==Page.SOLIDS)buildSolids();
        else if(page==Page.OUTLETS)configureScroll(data.view().outlets().size());else if(page==Page.DATASHEET)configureScroll(datasheetGlass().lines().size());
        // A tank's view has no pipe information: its Accessory page has nothing to scroll.
        else configureScroll(data.view().pipeInfo()==null?0:data.view().pipeInfo().connections().size());
        if(focused!=null&&editors.containsKey(focused)){setFocused(editors.get(focused));editors.get(focused).setCursorPosition(cursor);}
        if(componentDropdown!=null&&"search".equals(focused))componentDropdown.expanded(dropdownOpen);
    }
    /** The Overview's stream (HEAT_GUI_PLAN.md section 2): an index into {@link #streams}. */
    private int stream;
    /** A heat unit's streams for the Overview's switch: each port of the unit, this side's first; a vessel's own contents (null) ahead of them. */
    private List<com.wormzjl.icheme.runtime.fluid.FluidView.Port> streams(){
        var h=heat();if(h==null||h.ports().isEmpty())return List.of();
        var list=new ArrayList<com.wormzjl.icheme.runtime.fluid.FluidView.Port>();if(pool())list.add(null);list.addAll(h.ports());return list;
    }
    /** The port the Overview shows, or null for the node's own contents (and on every other page). */
    private com.wormzjl.icheme.runtime.fluid.FluidView.Port selectedPort(){
        if(page!=Page.OVERVIEW)return null;var list=streams();return stream>=0&&stream<list.size()?list.get(stream):null;
    }
    private String portName(String role){return Component.translatable(HeatDiagram.KEY+"port."+role.toLowerCase(Locale.ROOT)).getString();}
    private void buildContents(){
        int w=(tableWidth()-12)/4,tabsY=82;
        var list=streams();
        if(!list.isEmpty()){
            // The stream switch: one button per port, the selected one inactive, as the phase tabs are.
            int n=list.size(),bw=Math.max(20,(tableWidth()-4*(n-1))/n);
            for(int i=0;i<n;i++){
                int selected=i;var port=list.get(i);String label=port==null?tr("stream.contents"):portName(port.role());
                var b=button(label,tableX()+i*(bw+4),82,bw,()->{stream=selected;scroll.reset();rebuild();});b.active=stream!=i;
                b.setTooltip(Tooltip.create(Component.literal(label+"\n"+tr("stream.hint"))));
            }
            tabsY=118;
        }
        var measure=GuiCanvas.measure(font);
        int dense=deviceMeters().dense();
        for(int i=0;i<4;i++){
            int selected=i;String key=DeviceColumn.phaseKey(i,dense);
            var tab=button(DeviceColumn.phaseTab(key,w,measure,FluidDeviceScreen::tr),tableX()+i*(w+4),tabsY,w,()->{phase=selected;phaseSelected=true;scroll.reset();rebuild();});
            tab.active=phase!=i;tab.setTooltip(Tooltip.create(Component.literal(tr("phase."+key))));
        }
        configureScroll(phase==3?shownSolids().size():present().size());
    }
    private void configureScroll(int size){scroll.configure(leftPos+imageWidth-16,topPos+tableTop(),imageHeight-64-tableTop(),visibleRows(),size);}
    private void openTemplates(){
        mixtureSnapshot=library.refresh(V3ClientPresets.Kind.MIXTURE);choices=mixtureChoices();templates=true;scroll.reset();rebuild();
    }
    private List<Choice> mixtureChoices(){
        var data=menu.clientData();var list=new ArrayList<Choice>();
        for(var preset:data.presets())list.add(new Choice(preset.name(),()->{
            var replacement=new RelativeComposition(data.components(),data.molecularWeights(),preset.moleFractions());
            if(mass)replacement.toggleBasis();loadMixture(replacement,preset.solids());contentsOf=preset.id();
        }));
        if(mixtureSnapshot!=null)for(var entry:mixtureSnapshot.entries()){
            var mixture=(V3ClientPresets.Mixture)entry.preset();
            if(!data.components().containsAll(mixture.amounts().keySet()))continue;
            String name=mixture.translationKey().isBlank()?mixture.name():Component.translatable(mixture.translationKey()).getString();
            list.add(new Choice(name+" · "+tr(entry.bundled()?"bundled":"custom"),()->{
                var replacement=new RelativeComposition(data.components(),data.molecularWeights(),new double[data.components().size()]);
                replacement.load(mixture.amounts(),mixture.mass());
                // A template's conditions are the set point's draft, as its parts are; the flow here is by volume, which a mixture's kmol/h does not fix.
                mixture.temperature().ifPresent(k->fields.put("temperature",new NumericDraft(k,temperatureUnit)));
                mixture.pressure().ifPresent(bar->fields.put("pressure",new NumericDraft(bar*1e5,pressureUnit)));
                loadMixture(replacement,mixture.solids());contentsOf="";
            }));
        }
        return List.copyOf(list);
    }
    /** Copies what this page shows from the last published snapshot, to the one clipboard: it reads the menu's data, sends no packet and solves nothing. */
    private void copyContents(){
        var data=menu.clientData();var state=data==null?null:data.view().state();
        if(state==null)return;
        var pos=menu.position();
        var held=com.wormzjl.icheme.client.gui.flowsheet.SheetClipboard.vessel(trFlowsheet("clipboard.tank",pos.getX(),pos.getY(),pos.getZ()),data.components(),state.phaseMoles(),state.temperature(),state.pressure())
                .withTags(com.wormzjl.icheme.client.gui.flowsheet.SheetClipboard.tags(data.view().contents()));
        com.wormzjl.icheme.client.gui.flowsheet.SheetClipboard.copy(held);
        message=trFlowsheet("door.copied",held.amounts().size(),temperatureValue(state.temperature()),temperatureUnit.symbol(),pressureValue(state.pressure()),pressureUnit.symbol());
    }
    private static String trFlowsheet(String key,Object... args){return Component.translatable("gui.icheme.flowsheet."+key,args).getString();}
    /** Every preset choice loads a whole feed: its fluid composition and its solids (none clears the previous grades). */
    private void loadMixture(RelativeComposition replacement,SlurryFeed solids){
        composition=replacement;mass=replacement.mass();loadSolids(solids);generalDraft.change();
        templates=false;scroll.reset();message=tr("mixture_loaded");rebuild();
    }
    private void buildComposition(){
        int x=tableX(),w=tableWidth();
        if(templates){
            int bw=(w-12)/3;
            action("back",x,82,bw,()->{templates=false;scroll.reset();rebuild();});
            action("refresh",x+bw+6,82,bw,this::openTemplates);
            action("folder",x+2*(bw+6),82,bw,()->net.minecraft.Util.getPlatform().openPath(library.directory(V3ClientPresets.Kind.MIXTURE)));
            configureScroll(choices.size());
            for(int i=scroll.value();i<Math.min(choices.size(),scroll.value()+visibleRows());i++){
                var choice=choices.get(i);button(choice.label(),x,tableTop()+(i-scroll.value())*25,w-4,choice.select());
            }return;
        }
        int bw=Math.max(60,(w-12)/3);
        action("load_mixture",x,82,bw,this::openTemplates);
        action("new_mixture",x+bw+6,82,bw,()->{composition.clear();generalDraft.change();scroll.reset();message="";rebuild();});
        var options=new ArrayList<ComponentSearch.Option>();var data=menu.clientData();
        for(int i=0;i<data.components().size();i++)if(!composition.contains(i))
            options.add(new ComponentSearch.Option(i,material(i),data.components().get(i)));
        componentDropdown=new ComponentDropdown(font,leftPos+x,topPos+112,Math.min(360,w-4),imageHeight-178,options,search,
            value->search=value,id->{composition.add(id);generalDraft.change();search="";rebuild();});
        editors.put("search",vanilla(componentDropdown));
        var ids=composition.rows();configureScroll(ids.size());
        int amount=x+w/2,norm=amount+76;
        for(int i=scroll.value();i<Math.min(ids.size(),scroll.value()+visibleRows());i++){
            int id=ids.get(i),y=tableTop()+(i-scroll.value())*25;
            var box=new EditBox(font,leftPos+amount,topPos+y,64,18,Component.translatable("gui.icheme.fluid.relative"));
            box.setValue(composition.get(id));box.setMaxLength(32);box.setResponder(v->{composition.set(id,v);generalDraft.change();});
            box.setTooltip(Tooltip.create(Component.translatable("gui.icheme.column.relative_amount.hint")));editors.put("comp"+id,vanilla(box));
            button("×",x+w-26,y,22,()->{composition.remove(id);generalDraft.change();rebuild();}).setTooltip(Tooltip.create(Component.translatable("gui.icheme.column.remove_component.hint")));
        }
    }
    private void buildSolids(){
        field("solidFraction",tr("solid_fraction"),tableX(),82,Math.min(160,tableWidth()));
        configureScroll(64);
        for(int i=scroll.value();i<Math.min(64,scroll.value()+visibleRows());i++)for(int c=0;c<3;c++){
            int index=i,col=c,w=tableWidth(),x=tableX()+(c==0?0:c==1?w/2:3*w/4);
            int width=c==0?w/2-6:w/4-6;
            var box=new EditBox(font,leftPos+x,topPos+142+(i-scroll.value())*25,width,18,Component.literal(tr("solid_col."+c)));
            box.setMaxLength(c==0?128:64);box.setValue(particles[i][c]==null?"":particles[i][c]);
            box.setResponder(v->{particles[index][col]=v;generalDraft.change();});editors.put("solid"+i+"_"+c,vanilla(box));
        }
    }
    private SlurryFeed solids(){
        var grades=new ArrayList<SlurryFeed.Grade>();
        for(var row:particles){
            if(Arrays.stream(row).allMatch(v->v==null||v.isBlank()))continue;
            if(Arrays.stream(row).anyMatch(v->v==null||v.isBlank()))throw new IllegalArgumentException(tr("invalid_solid"));
            grades.add(new SlurryFeed.Grade(row[0].strip(),ParticleSize.micrometres(row[1].strip()),Double.parseDouble(row[2])));
        }
        return new SlurryFeed(fields.get("solidFraction").value()/100,grades);
    }
    private void apply(){
        if(!controlsApply()){saveName();return;}
        if(!canEdit())return;
        if (exchanger() && page == Page.OVERVIEW) {
            if (sendTrim(trimAutomatic, trimTarget)) saveName();
            return;
        }
        // A converter's page sends its settings by their own edit (W5); its accessory page sends the valves as a drum's.
        if(converter()!=null&&page!=Page.ACCESSORY){converterApply();return;}
        // A compressor's ratio outside its bounds is named with them (the bounds Controls validates with), not the generic message.
        if(menu.clientData().kind()==TopologyCompiler.Kind.COMPRESSOR){
            double ratio;try{ratio=fields.get("maximumPressureRatio").value();}catch(IllegalArgumentException e){ratio=Double.NaN;}
            if(!FluidNetwork.pressureRatioAllowed(ratio)){message=tr("invalid_ratio",(Object[])FluidNetwork.pressureRatioBoundsText());return;}
        }
        try{
            if (furnace()) {
                var accepted = menu.clientData().controls();
                double target = FurnaceStatus.targetForApply(fields.get("temperature")::si, powerOn, lastFurnaceTarget);
                var form = accepted.withBurnerSettings(target, powerOn ? FluidNetwork.Power.ON : FluidNetwork.Power.OFF);
                submit("apply",generalDraft,command->FluidNetwork.sendEdit(menu,revision,command,form));
                lastFurnaceTarget = target;
                saveName();
                return;
            }
            var controls=new FluidNetwork.Controls(fields.get("temperature").si(),fields.get("pressure").si(),
                fields.get("diameter").value(),PipeResistance.DEFAULT_ROUGHNESS_METRES,fields.get("volumeFlow").si(),
                fields.get("maximumAddedPressure").si(),composition.moleFractions(),solids(),fields.get("maximumPressureRatio").value(),powerOn?FluidNetwork.Power.ON:FluidNetwork.Power.OFF,valveSource,fields.get("massFlow").si(),
                heatControl(),towerControl()).withBlanket(blanket()?fields.get("blanket").si():0).withRelief(relief()?fields.get("relief").si():0).withSensor(valveSensor).withContentsOf(contentsOf).withDesalter(desalterForm());
            var form=still()!=null?controls.withStill(stillDrafts.controls(fields)):controls;
            submit("apply",generalDraft,command->FluidNetwork.sendEdit(menu,revision,command,form));
            saveName();
        }catch(IllegalArgumentException e){message=tr("invalid_input");}
    }
    private boolean sendTrim(boolean automatic, HeatUnit.Mode target) {
        if (!canEdit() || acceptedTrim == null) return false;
        try {
            HeatUnit.Mode mode = automatic ? target : HeatUnit.Mode.OFF;
            double value = switch (mode) {
                case OUTLET_TEMPERATURE -> fields.get("trimTemperature").si();
                case DUTY -> fields.get("trimDuty").value() * 1000;
                default -> 0;
            };
            double share = automatic ? trimManualShare : fields.get("trimBypass").value() / 100;
            var control = new HeatUnit.Control(mode, value, acceptedTrim.lowLimit(), share);
            exchangerDraft.change();
            submit("apply", exchangerDraft, command -> FluidNetwork.sendExchangerTrim(menu, revision, command, control));
            trimAutomatic = automatic;
            trimTarget = target;
            trimManualShare = share;
            return true;
        } catch (IllegalArgumentException invalid) {
            message = tr("invalid_input");
            return false;
        }
    }

    private void trimAction(String action) {
        boolean automatic = !action.equals("trim:manual");
        var target = switch (action) {
            case "trim:outlet_temperature" -> HeatUnit.Mode.OUTLET_TEMPERATURE;
            case "trim:duty" -> HeatUnit.Mode.DUTY;
            default -> trimTarget;
        };
        if (sendTrim(automatic, target)) rebuild();
    }

    private com.wormzjl.icheme.science.fluid.network.CoolingTower towerControl(){
        if(!tower())return null;var t=menu.clientData().controls().tower();
        return t.withControl(towerAuto?com.wormzjl.icheme.science.fluid.network.CoolingTower.Mode.TARGET_TEMPERATURE:com.wormzjl.icheme.science.fluid.network.CoolingTower.Mode.FAN_SPEED,
            fields.get("towerSpeed").value()/100,fields.get("towerTemperature").si());
    }
    /** A controllable heat side's control as drafted (W4), null for another device: the set point of its mode (K, or the
     * duty in kW as W), the low limit (blank for none) and the manual share: an exchanger side's bypass in %; an air
     * cooler's fans, still while Off, at the fixed fan speed in % with no controller. A controller starts from the
     * applied share. An invalid draft throws, which the caller reports. */
    private HeatUnit.Control heatControl(){
        if(!controllable())return null;
        double target=switch(heatMode){case OUTLET_TEMPERATURE->fields.get("heatTemperature").si();case DUTY->fields.get("heatDuty").value()*1000;case RATIO->fields.get("heatRatio").value();default->0;};
        var low=fields.get("lowLimit");double lowLimit=low.text().isBlank()?0:low.si();
        String manual=airCooler()?"fans":"bypass";
        double share=airCooler()&&!powerOn?0:heatMode==HeatUnit.Mode.OFF?fields.get(manual).value()/100:menu.clientData().controls().heat().share();
        return new HeatUnit.Control(heatMode,target,lowLimit,share);
    }
    // The shown amounts, as the door column's meters read them.
    private double[][] amounts(){return deviceMeters().amounts();}
    private List<Integer> present(){
        double[] values=amounts()[Math.min(2,phase)];var ids=new ArrayList<Integer>();
        for(int i=0;i<values.length;i++)if(values[i]>0)ids.add(i);return ids;
    }
    private SolidInventory displayedSolids(){
        var data=menu.clientData();if(data==null)return SolidInventory.EMPTY;var view=data.view();
        // A port carries fluid phases only (HEAT_GUI_PLAN.md section 1).
        if(selectedPort()!=null)return SolidInventory.EMPTY;
        if(view.filter()!=null)return view.filter().captured();
        if(view.pipeInfo()!=null)return view.pipeInfo().contents().solids();
        return view.state()==null?SolidInventory.EMPTY:view.state().solids();
    }
    /** The Solids tab's rows: one per solid at its mean size (owner decision D23: one size per solid in each stock), the
     * arrivals since the stock's last refresh merged in as its next refresh merges them. Display arithmetic on what the
     * server sent. */
    private List<SolidInventory.Population> shownSolids(){return displayedSolids().oneSizePerSolid().populations();}
    /** A crystal is its component in the solid phase, for example "Carbon dioxide (solid)"; a custom solid is its material id. */
    private String solidName(SolidMaterialCatalog.SolidMaterial material){
        var crystal=material.crystal();if(crystal==null)return material.id();
        return tr("crystal_name",materialName(menu.clientData().materialNames().getOrDefault(crystal.component(),MaterialName.chemical(crystal.component()))));
    }
    private String material(int id){
        var data=menu.clientData();String name=data.components().get(id);
        return materialName(data.materialNames().getOrDefault(name,MaterialName.chemical(name)));
    }
    private void text(GuiCanvas canvas,String value,int x,int y,int color,int width){
        String shown=font.plainSubstrByWidth(value,Math.max(0,width));canvas.text(shown,x,y,color);
        // A line cut to its column reads in full on hover, so a narrow screen drops nothing silently.
        if(shown.length()<value.length()&&hoverX>=x&&hoverX<x+width&&hoverY>=y&&hoverY<y+9)hovered=value;
    }
    @Override public void render(GuiGraphics g,int mouseX,int mouseY,float partialTick){
        ProcessUi.restoreCursor(minecraft,this);refresh();if(rebuildNext)rebuild();hovered=null;hoverChoice=null;hoverChoiceText=null;
        // The door column's widgets follow its scroll before they draw.
        door.place(leftPos,topPos);
        // An open tour takes the pointer: the page under it shows no hover.
        if(tour.isOpen()){frame(g,-1,-1,partialTick);tour.render(g,font,width,height,mouseX,mouseY);return;}
        frame(g,mouseX,mouseY,partialTick);
        if(hovered!=null&&(componentDropdown==null||!componentDropdown.popupContains(mouseX,mouseY))){
            var lines=new ArrayList<net.minecraft.util.FormattedCharSequence>();
            for(var line:hovered.split("\\n"))lines.addAll(font.split(Component.literal(line),Math.max(160,width/2)));
            // A choice's hover beside the door column, level with its row, so it covers none of the list (the tooltip draws 12 px right of and above its point).
            if(hoverChoice!=null&&hovered==hoverChoiceText)g.renderTooltip(font,lines,leftPos+hoverChoice.right()+6-12,topPos+hoverChoice.y()+12);
            else g.renderTooltip(font,lines,mouseX,mouseY);
        }
        if(componentDropdown!=null)componentDropdown.renderSuggestions(g,mouseX,mouseY);
    }
    /**
     * The whole frame, widgets too, goes out in one batch on every page, as the kit screens draw theirs. A draw that
     * bypasses the canvas (a game widget, the table's scroll bar, the accessory notes' wrapped lines) sends out what the
     * batch holds first, so it lies over everything drawn before it.
     */
    private void frame(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        GuiCanvas.of(g, font).batch(() -> super.render(g, mouseX, mouseY, partialTick));
    }
    /** The drawing's box inside the Control tab's HMI screen, as {@link #renderBg} drew it this frame. */
    private Rect drawingBox;
    /** The box inside every other page's glass, as {@link #renderBg} drew it this frame (a pump's curve, W10d). */
    private Rect pageBox;
    /** Every page but the Control tab: the tables' HMI screen right of the door column, from below the status to the footer's divider. */
    private Rect pageWell(){int left=fullGlass()?8:side()+15;return new Rect(left,72,imageWidth-left-5,imageHeight-50-72);}
    @Override protected void renderBg(GuiGraphics g,float partialTick,int mouseX,int mouseY){
        var skin=skin();var canvas=new GuiCanvas(g,font,leftPos,topPos);
        g.pose().pushPose();g.pose().translate(leftPos,topPos,0);
        skin.page(canvas,new Rect(0,0,imageWidth,imageHeight));
        // The HMI screen goes under the widgets that sit on it.
        var data=menu.clientData();
        if (equipmentOverviewPage()) {
            var layout = overviewLayout();
            overviewFigureGlass = layout.compact() && overviewShowReadings ? null : skin.well(canvas, layout.figure());
            overviewTableGlass = skin.well(canvas, layout.composition());
        } else {
            if(page==Page.CONTROL&&data!=null&&data.view().heat()!=null)drawingBox=skin.well(canvas,controlWell());else pageBox=skin.well(canvas,pageWell());
        }
        skin.softKeys(canvas,FluidGuiLayout.softKeys(imageWidth,imageHeight));
        g.pose().popPose();
    }
    /** A line of text on the door in the tone {@code palette} names, cut to {@code width} and read in full on hover. */
    private void doorText(GuiCanvas canvas,Skin skin,String value,int x,int y,int palette,int width){
        String shown=font.plainSubstrByWidth(value,Math.max(0,width));skin.text(canvas,shown,x,y,palette);
        if(shown.length()<value.length()&&hoverX>=x&&hoverX<x+width&&hoverY>=y&&hoverY<y+9)hovered=value;
    }
    /** The status line on the door's message display; its full text on hover where it is cut. */
    private void doorStatus(GuiCanvas canvas,Skin skin,String value,int palette){
        int inset = equipmentOverviewPage() ? 14 : 10;
        int width=imageWidth-2*inset;String shown=font.plainSubstrByWidth(value,width);skin.status(canvas,new Rect(inset,59,width,9),shown,palette);
        if(shown.length()<value.length()&&hoverX>=10&&hoverX<10+width&&hoverY>=55&&hoverY<69)hovered=value;
    }
    @Override protected void renderLabels(GuiGraphics g,int mouseX,int mouseY){
        hoverX=mouseX-leftPos;hoverY=mouseY-topPos;
        var skin=skin();var canvas=new GuiCanvas(g,font,leftPos,topPos);
        var strip=strip();skin.title(canvas,TitleStrip.TITLE_X,TitleStrip.TITLE_Y,strip.kind());
        if(strip.kind().length()<title.getString().length()&&strip.plate().contains(hoverX,hoverY))hovered=title.getString();
        var nameHover=nameEntry.draw(canvas,skin,strip,font,hoverX,hoverY);if(nameHover!=null)hovered=nameHover;
        var data=menu.clientData();
        if(data==null){
            doorStatus(canvas,skin,tr("waiting"),MUTED);
            if(!fullDatasheet()&&(!equipmentOverviewPage()||overviewReadingsShown()))renderDevice(canvas,skin);
            if (equipmentOverviewPage()) renderEquipmentOverview(canvas, skin);
            else if(page==Page.DATASHEET){renderDatasheet(canvas,hoverX,hoverY);drawTableScroll(g);}
            return;
        }
        // A refused mover's reason ("ERROR: pump inlet dry ...") and a hold read in the warning colour.
        var view=data.view();
        String status=FluidStatus.forDisplay(view.status(),ClientConfig.informationDetail());
        skin.hDivider(canvas,8,imageWidth-8,imageHeight-49);
        String waiting=pending.isEmpty()?"":tr("pending_count",pending.size());
        String notice=message.isBlank()?waiting:waiting.isBlank()?message:waiting+" · "+message;
        int noticeX=copies()&&hasApply()?FluidGuiLayout.copy(imageWidth,imageHeight,true).right()+6:10;
        if(!notice.isBlank())doorText(canvas,skin,notice,noticeX,imageHeight-42,WARN,imageWidth-noticeX-10);
        if(!outcomes.isEmpty()&&hoverX>=noticeX&&hoverY>=imageHeight-45&&hoverY<imageHeight-31){
            hovered=waiting.isBlank()?String.join("\n",outcomes):waiting+"\n"+String.join("\n",outcomes);
        }
        if(page==Page.CONTROL&&view.heat()!=null){
            // The status in words, in the player's unit; the engine's own line on hover.
            doorStatus(canvas,skin,controlStatus(status),warning(status)?WARN:ACCENT);
            if(hoverX>=10&&hoverX<imageWidth-10&&hoverY>=55&&hoverY<69)hovered=status;
            renderControl(canvas);
            return;
        }
        // The status in words, once, on the message display (a pipe's reversed interval first); the engine's own line on hover.
        String words=(pipe()&&view.pipeInfo().changedDirection()?tr("reversed_interval")+" ":"")+statusText(status);
        // A control valve with no signal says so in place of the engine's words (ValveSignal), the engine's line still on hover.
        boolean noSignal=data.valve()!=null&&data.valve().noSignal();
        if(noSignal)words=tr("valve_no_signal");
        var firing = furnace() ? FurnaceStatus.read(view, data.controls().power() == FluidNetwork.Power.ON,
                temperatureUnit, FluidDeviceScreen::tr) : null;
        if (firing != null) words = firing.text();
        boolean trimWarning = false;
        if (equipmentOverviewPage() && exchanger()) {
            var fitted = exchangerOverview.fittedSide(heat());
            var branch = fitted == null ? null : ExchangerOverviewData.publishedSide(heat(), fitted);
            if (branch != null) {
                String trimStatus = ExchangerOverviewData.trimStatus(branch, FluidDeviceScreen::tr);
                trimWarning = branch.trimStatus().equals("UNAVAILABLE") || branch.trimStatus().equals("REVERSED")
                        || branch.trimStatus().equals("FULLY_OPEN");
                if (trimStatus != null) words = trimStatus;
            }
        }
        doorStatus(canvas,skin,words,noSignal||warning(status)||firing!=null&&firing.warning()||trimWarning?WARN:MUTED);
        if(hoverX>=10&&hoverX<imageWidth-10&&hoverY>=55&&hoverY<69)hovered=noSignal?tr("valve_no_signal.hint")+"\n"+status:words.equals(status)?words:words+"\n"+status;
        if (equipmentOverviewPage()) {
            if (overviewReadingsShown()) renderDevice(canvas, skin);
            renderEquipmentOverview(canvas, skin);
            return;
        }
        if (!fullGlass()) {
            skin.vDivider(canvas,side()+13,controlTop(),controlBottom());
            for(var label:labels)text(canvas,label.text(),label.x(),label.y(),MUTED,label.width());
            renderDevice(canvas,skin);
        }
        if(page==Page.PERFORMANCE&&curve()){var box=pageBox!=null?pageBox:skin.well(canvas,pageWell());canvas.clip(box);PumpCurve.draw(canvas,box,curveInput(),FluidDeviceScreen::tr);canvas.unclip();}
        else if(page==Page.OVERVIEW)renderContents(canvas,mouseX-leftPos,mouseY-topPos);
        else if(page==Page.COMPOSITION)renderComposition(canvas,mouseX-leftPos,mouseY-topPos);
        else if(page==Page.CONNECTIONS)renderConnections(canvas,mouseX-leftPos,mouseY-topPos);
        else if(page==Page.OUTLETS)renderOutlets(canvas,mouseX-leftPos,mouseY-topPos);
        else if(page==Page.DATASHEET)renderDatasheet(canvas,mouseX-leftPos,mouseY-topPos);
        else if(page==Page.ACCESSORY)renderAccessory(g,canvas,mouseX-leftPos,mouseY-topPos);
        else {
            int w=tableWidth();text(canvas,tr("solid_col.0"),tableX(),128,TEXT,w/2);
            text(canvas,tr("solid_col.1"),tableX()+w/2,128,TEXT,w/4);text(canvas,tr("solid_col.2"),tableX()+3*w/4,128,TEXT,w/4);
        }
        drawTableScroll(g);
    }
    private void buildOverviewNavigation() {
        var layout = overviewLayout();
        if (layout.compact()) {
            overviewButton(tr(vesselOverview != null ? "overview.vessel" : "overview.diagram"), layout.vesselTab(),
                    () -> showOverviewReadings(false)).latched(!overviewShowReadings);
            overviewButton(tr("device_group.readings"), layout.readingsTab(), () -> showOverviewReadings(true)).latched(overviewShowReadings);
        }
        var box = layout.composition();
        int y = box.y() + 6;
        int left = box.x() + 7;
        int right = box.right() - 7;
        previousSample = overviewButton("‹", new Rect(left, y, 18, 16), () -> cycleSample(-1));
        nextSample = overviewButton("›", new Rect(right - 18, y, 18, 16), () -> cycleSample(1));
        previousSample.setTooltip(Tooltip.create(Component.literal(tr("overview.previous_source"))));
        nextSample.setTooltip(Tooltip.create(Component.literal(tr("overview.next_source"))));
    }

    private SkinButton overviewButton(String text, Rect slot, Runnable action) {
        return addRenderableWidget(new SkinButton(leftPos + slot.x(), topPos + slot.y(), slot.w(), slot.h(),
                Component.literal(text), ignored -> action.run(), FluidDeviceScreen::skin));
    }

    private void showOverviewReadings(boolean shown) {
        if (overviewShowReadings == shown) return;
        overviewShowReadings = shown;
        rebuild();
    }

    private List<OverviewSample> overviewSources() {
        var data = menu.clientData();
        var view = data == null ? null : data.view();
        boolean newView = overviewView != view;
        if (newView) {
            overviewView = view;
            overviewSamples.clear();
        }
        if (exchanger()) {
            if (exchangerModel == null || newView) {
                exchangerModel = exchangerOverview.view(heat(), temperatureUnit, pressureUnit, flowRateUnit,
                        FluidDeviceScreen::tr, FluidDeviceScreen::assemblyText);
                updateSampleCards(exchangerModel.sources());
            }
            return exchangerModel.sources();
        }
        if (furnace()) {
            if (furnaceModel == null || newView) {
                furnaceModel = furnaceOverview.view(view, temperatureUnit, pressureUnit, flowRateUnit, FluidDeviceScreen::tr);
                updateSampleCards(furnaceModel.sources());
            }
            return furnaceModel.sources();
        }
        if (processOverview != null) {
            if (processModel == null || newView) {
                if (processOverview.hasInventory() && data != null) vesselInventoryDense = dense(metersFor(data, null));
                processModel = processOverview.view(data, converter() == null ? null : converterInput(),
                        processOverview.isDiverter() ? diverterOutlet() : null, vesselInventoryDense.weight(),
                        FluidDeviceScreen::tr, FluidDeviceScreen::assemblyText);
                updateSampleCards(processModel.sources());
            }
            return processModel.sources();
        }
        if (boundaryKind != null) {
            if (boundaryModel == null || newView) {
                boundaryModel = BoundaryOverviewData.view(boundaryKind, data, temperatureUnit, pressureUnit, flowRateUnit, FluidDeviceScreen::tr);
                updateSampleCards(boundaryModel.sources());
            }
            return boundaryModel.sources();
        }
        Instrument.Metadata installed = minecraft != null && minecraft.level != null
                && minecraft.level.getBlockEntity(menu.position()) instanceof EquipmentShellBlockEntity shell ? shell.instruments() : null;
        long installedRevision = installed == null ? Long.MIN_VALUE : installed.revision();
        if (coolingOverview != null) {
            if (coolingModel == null || newView || overviewInstrumentRevision != installedRevision) {
                overviewInstrumentRevision = installedRevision;
                coolingModel = coolingOverview.view(data, installed, flowRateUnit, FluidDeviceScreen::tr);
                updateSampleCards(coolingModel.sources());
            }
            return coolingModel.sources();
        }
        if (vesselModel == null || newView || overviewInstrumentRevision != installedRevision) {
            overviewInstrumentRevision = installedRevision;
            vesselInventoryDense = data == null ? DenseLabel.Reading.NONE : dense(metersFor(data, null));
            vesselModel = vesselOverview.view(data, installed, vesselInventoryDense,
                    temperatureUnit, pressureUnit, flowRateUnit, FluidDeviceScreen::tr);
            updateSampleCards(vesselModel.sources());
        }
        return vesselModel.sources();
    }

    private void updateSampleCards(List<OverviewSample> sources) {
        overviewCards = null;
        overviewPhases.entrySet().removeIf(entry -> {
            var source = OverviewSample.find(sources, entry.getKey());
            var sample = source == null ? null : sample(source);
            return sample == null || sample.phase(entry.getValue()) == null;
        });
    }

    private @Nullable OverviewSample selectedSample(List<OverviewSample> sources) {
        var source = OverviewSample.find(sources, selectedSample);
        if (source != null) return source;
        for (var option : sources) if (option.nozzle().equals(selectedConnection)) return option;
        return sources.isEmpty() ? null : sources.getFirst();
    }

    private @Nullable VesselComposition sample(OverviewSample source) {
        return source.sampled() ? overviewSamples.computeIfAbsent(source.key(), ignored -> readSample(source)) : null;
    }

    private @Nullable VesselComposition readSample(OverviewSample source) {
        var data = menu.clientData();
        if (data == null || !source.sampled()) return null;
        if (source.key().equals(ProcessOverviewData.CAPTURED)) {
            var filter = data.view().filter();
            return filter == null ? null : VesselComposition.captured(filter.captured());
        }
        if (source.inventory()) {
            var state = data.view().state();
            return state == null ? VesselComposition.emptyInventory()
                    : VesselComposition.inventoryReading(state, data.components(), data.molecularWeights(), vesselInventoryDense);
        }
        var port = source.port();
        return port == null
                ? VesselComposition.stream(new double[3][data.components().size()], null, null, data.components(), data.molecularWeights())
                : VesselComposition.stream(port, data.components(), data.molecularWeights(), DenseLabel.model(MaterialRuntime.active()));
    }

    private void cycleSample(int step) {
        var sources = overviewSources();
        if (sources.size() < 2) return;
        int index = sources.indexOf(selectedSample(sources));
        jumpToSample(sources.get(Math.floorMod(index + step, sources.size())));
    }

    private void focusSample(OverviewSample source) {
        selectedSample = source.key();
        selectedConnection = source.nozzle();
        vesselFocus = null;
    }

    private void jumpToSample(OverviewSample source) {
        focusSample(source);
        jumpToSamplePending = true;
        revealSamplePhase = false;
    }

    private void selectPhase(OverviewSample source, @Nullable CompositionPhase phase) {
        focusSample(source);
        if (phase == null) overviewPhases.remove(source.key());
        else overviewPhases.put(source.key(), phase);
        overviewCards = null;
        revealSamplePhase = true;
        jumpToSamplePending = false;
    }

    private void renderEquipmentOverview(GuiCanvas canvas, Skin skin) {
        var sources = overviewSources();
        var source = selectedSample(sources);
        var measure = GuiCanvas.measure(font);
        if (exchangerModel != null) {
            renderExchangerFigure(canvas, source, measure);
        } else if (boundaryModel != null) {
            renderBoundaryFigure(canvas, source, measure);
        } else if (coolingModel != null) {
            renderCoolingFigure(canvas, source, measure);
        } else if (furnaceModel != null) {
            renderFurnaceFigure(canvas, source);
        } else if (processModel != null) {
            if (overviewFigureGlass == null) processFigureLayout = null;
            else {
                if (processFigureLayout == null || processFigureLayout.input() != processModel.figure()
                        || !processFigureLayout.area().equals(overviewFigureGlass))
                    processFigureLayout = ProcessEquipmentFigure.layout(overviewFigureGlass, processModel.figure());
                ProcessEquipmentFigure.draw(canvas, processFigureLayout, source == null ? null : source.nozzle());
                var tip = processFigureLayout.tip(hoverX, hoverY);
                if (!tip.isEmpty()) hovered = String.join("\n", tip);
            }
        } else if (overviewFigureGlass != null) {
            var input = vesselModel.figure();
            var vesselPhase = overviewPhases.get(source.key());
            if (vesselFigureLayout == null || drawnVessel != input || !vesselFigureLayout.area().equals(overviewFigureGlass)) {
                vesselFigureLayout = VesselFigure.layout(overviewFigureGlass, input, measure);
                drawnVessel = input;
            }
            VesselFigure.Target selected = vesselFocus;
            if (selected == null && !source.inventory()) selected = new VesselFigure.Target(VesselFigure.Part.NOZZLE, source.nozzle());
            if (selected == null && vesselPhase != null)
                selected = new VesselFigure.Target(switch (vesselPhase) {
                    case VAPOR -> VesselFigure.Part.VAPOUR;
                    case ORGANIC -> VesselFigure.Part.ORGANIC;
                    case AQUEOUS -> VesselFigure.Part.AQUEOUS;
                    case DENSE -> VesselFigure.Part.DENSE;
                }, "");
            VesselFigure.draw(canvas, vesselFigureLayout, selected);
            var target = vesselFigureLayout.hit(hoverX, hoverY);
            var hint = vesselFigureLayout.tip(target);
            if (!hint.isEmpty()) hovered = String.join("\n", hint);
        } else vesselFigureLayout = null;
        if (overviewTableGlass == null) return;
        var glass = overviewTableGlass;
        boolean compact = overviewLayout().compact();
        previousSample.active = nextSample.active = sources.size() > 1;
        previousSample.visible = nextSample.visible = boundaryKind == null && processOverview == null || sources.size() > 1;
        String title = tr("overview.composition");
        canvas.text(title, glass.x() + (glass.w() - measure.width(title)) / 2, glass.y() + 5, MUTED);
        var bounds = new Rect(glass.x() + 2, glass.y() + 20, glass.w() - 4, Math.max(0, glass.h() - 21));
        if (source == null) {
            String missing = tr(menu.clientData() == null ? "overview.waiting" : "overview.no_boundary_connections");
            canvas.clip(bounds);
            var y = bounds.y() + 4;
            for (String line : measure.wrap(missing, Math.max(1, bounds.w() - 8))) {
                canvas.text(line, bounds.x() + 4, y, MUTED);
                y += 11;
            }
            canvas.unclip();
            overviewScroll.layout(bounds, bounds.right() - ScrollView.BAR, 0);
            jumpToSamplePending = revealSamplePhase = false;
            return;
        }
        overviewTable = new Rect(bounds.x(), bounds.y(), bounds.w() - ScrollView.BAR - 2, bounds.h());
        if (overviewCards == null || overviewCardWidth != overviewTable.w()) {
            var units = new OperationColumn.Units(temperatureUnit, pressureUnit, flowRateUnit, mass);
            var order = CompositionTable.componentOrder(MaterialRuntime.active());
            boolean coolingTower = coolingKind != null && coolingKind.coolingTower();
            var cards = sources.stream().map(option -> {
                var card = OperationReadouts.vesselCard(option.key(), option.label(), option.inventory(), sample(option),
                        overviewPhases.get(option.key()), units, FluidDeviceScreen::assemblyText,
                        this::overviewComponentName, order, compact);
                var contents = overviewContents(option);
                card = card.withContents(ContentsTable.table(contents, FluidDeviceScreen::tr),
                        id -> ContentsTable.carrierHint(contents, id, overviewComponentName(id), FluidDeviceScreen::tr));
                if (exchanger()) return card.withHeaderColour(ExchangerFigure.colour(ExchangerOverviewData.side(option.key())));
                if (processOverview != null && option.sampled() && option.key().equals(ProcessOverviewData.THROUGHFLOW))
                    return card.withHeaderHint(tr("throughput.hint"));
                return coolingTower && option.inventory() ? card.withoutPressure() : card;
            }).toList();
            overviewCardWidth = overviewTable.w();
            overviewCards = CompositionCard.layout(cards, overviewCardWidth, measure, compact || CompositionCard.compactFor(overviewCardWidth));
        }
        overviewScroll.layout(bounds, bounds.right() - ScrollView.BAR, overviewCards.height());
        if (jumpToSamplePending)
            overviewScroll.scrollTo(overviewCards.headerOffset(source.key(), overviewTable.h()));
        else if (revealSamplePhase)
            overviewScroll.scrollTo(overviewCards.revealOffset(source.key(), overviewScroll.offset(), overviewTable.h()));
        jumpToSamplePending = false;
        revealSamplePhase = false;
        var hit = overviewCards.actionAt(overviewTable, overviewScroll.offset(), hoverX, hoverY);
        canvas.clip(bounds);
        overviewCards.draw(canvas, overviewTable, overviewScroll.offset(), measure, skin, hit);
        canvas.unclip();
        overviewScroll.drawBar(canvas, skin);
        if (hit != null && !hit.hint().isBlank()) hovered = hit.hint();
        else if (bounds.contains(hoverX, hoverY)) {
            String hint = overviewCards.headerHint((int)overviewScroll.contentY(hoverY) - overviewTable.y());
            if (hint == null) hint = overviewCards.rowHint(overviewTable, overviewScroll.offset(), hoverX, hoverY);
            if (hint != null) hovered = hint;
        }
    }

    /**
     * The contents of what {@code option} shows, where they are the stock's own: a vessel's inventory, a line's stream (its
     * junction's stock), a generator's feed. Null for a port's sample and the captured solids: the view states no tags for them.
     */
    private FluidView.@Nullable Contents overviewContents(OverviewSample option) {
        var data = menu.clientData();
        var contents = data == null ? null : data.view().contents();
        // A vessel's leaving nozzle: what its stream carries by the engine's donor rule, published with it.
        if (option.port() != null && option.port().contents() != null) return option.port().contents();
        if (contents == null || option.key().equals(ProcessOverviewData.CAPTURED)) return null;
        if (option.inventory() || option.key().equals(ProcessOverviewData.THROUGHFLOW)) return contents;
        return boundaryKind == BoundaryFigure.Kind.GENERATOR && !option.key().endsWith("/in") ? contents : null;
    }

    private void renderBoundaryFigure(GuiCanvas canvas, @Nullable OverviewSample source,
                                      com.wormzjl.icheme.client.gui.common.kit.Measure measure) {
        if (overviewFigureGlass == null) {
            boundaryFigureLayout = null;
            return;
        }
        var input = boundaryModel.figure();
        if (boundaryFigureLayout == null || drawnBoundary != input) {
            boundaryFigureLayout = BoundaryFigure.layout(overviewFigureGlass, input, measure);
            drawnBoundary = input;
        }
        BoundaryFigure.draw(canvas, boundaryFigureLayout, source == null ? null : source.nozzle());
        var tip = boundaryFigureLayout.tip(hoverX, hoverY);
        if (!tip.isEmpty()) hovered = String.join("\n", tip);
    }

    private void renderCoolingFigure(GuiCanvas canvas, @Nullable OverviewSample source, Measure measure) {
        if (overviewFigureGlass == null) {
            coolingFigureLayout = null;
            return;
        }
        var input = coolingModel.figure();
        if (coolingFigureLayout == null || drawnCooling != input || !coolingFigureLayout.area().equals(overviewFigureGlass)) {
            coolingFigureLayout = CoolingFigure.layout(overviewFigureGlass, input, measure);
            drawnCooling = input;
        }
        CoolingFigure.draw(canvas, coolingFigureLayout, source == null ? null : source.nozzle());
        var tip = coolingFigureLayout.tip(hoverX, hoverY);
        if (!tip.isEmpty()) hovered = String.join("\n", tip);
    }

    private void renderExchangerFigure(GuiCanvas canvas, @Nullable OverviewSample source, Measure measure) {
        if (overviewFigureGlass == null) {
            exchangerFigureLayout = null;
            return;
        }
        var input = exchangerModel.figure();
        if (exchangerFigureLayout == null || drawnExchanger != input || !exchangerFigureLayout.area().equals(overviewFigureGlass)) {
            exchangerFigureLayout = ExchangerFigure.layout(overviewFigureGlass, input, measure);
            drawnExchanger = input;
        }
        ExchangerFigure.draw(canvas, exchangerFigureLayout, source == null ? null : source.nozzle());
        var tip = exchangerFigureLayout.tip(hoverX, hoverY);
        if (!tip.isEmpty()) hovered = String.join("\n", tip);
    }

    private void renderFurnaceFigure(GuiCanvas canvas, @Nullable OverviewSample source) {
        if (overviewFigureGlass == null) {
            furnaceFigureLayout = null;
            return;
        }
        var input = furnaceModel.figure();
        if (furnaceFigureLayout == null || drawnFurnace != input || !furnaceFigureLayout.area().equals(overviewFigureGlass)) {
            furnaceFigureLayout = FurnaceFigure.layout(overviewFigureGlass, input, canvas.measure());
            drawnFurnace = input;
        }
        FurnaceFigure.draw(canvas, furnaceFigureLayout, source == null ? null : source.nozzle());
        var tip = furnaceFigureLayout.tip(hoverX, hoverY);
        if (!tip.isEmpty()) hovered = String.join("\n", tip);
    }

    private String overviewComponentName(String id) {
        return materialName(MaterialRuntime.active().name(id), InformationDetail.NORMAL);
    }

    private boolean overviewClick(double x, double y) {
        var action = overviewCards == null ? null : overviewCards.actionAt(overviewTable, overviewScroll.offset(), x, y);
        if (action != null) {
            var source = OverviewSample.find(overviewSources(), action.key());
            if (action.active() && source != null) {
                if (action.copy()) copyOverviewSample(source);
                else selectPhase(source, action.phase());
            }
            return true;
        }
        if (exchangerModel != null) {
            var connection = exchangerFigureLayout == null ? null : exchangerFigureLayout.hit(x, y);
            return connection != null && showConnection(overviewSources(), connection);
        }
        if (boundaryModel != null) {
            var connection = boundaryFigureLayout == null ? null : boundaryFigureLayout.hit(x, y);
            return connection != null && showConnection(overviewSources(), connection);
        }
        if (coolingModel != null) {
            var connection = coolingFigureLayout == null ? null : coolingFigureLayout.hit(x, y);
            return connection != null && showConnection(overviewSources(), connection);
        }
        if (furnaceModel != null) {
            var connection = furnaceFigureLayout == null ? null : furnaceFigureLayout.hit(x, y);
            return connection != null && showConnection(overviewSources(), connection);
        }
        if (processModel != null) {
            var connection = processFigureLayout == null ? null : processFigureLayout.hit(x, y);
            return connection != null && showConnection(overviewSources(), connection);
        }
        var target = vesselFigureLayout == null ? null : vesselFigureLayout.hit(x, y);
        if (target == null) return false;
        var sources = overviewSources();
        var inventory = sources.getFirst();
        switch (target.part()) {
            case NOZZLE -> showConnection(sources, target.key());
            case ACCESSORY -> focusVesselAccessory(target.key());
            case INVENTORY -> {
                selectPhase(inventory, null);
                jumpToSample(inventory);
            }
            case DENSE -> selectPhase(inventory, CompositionPhase.DENSE);
            case VAPOUR -> selectPhase(inventory, CompositionPhase.VAPOR);
            case ORGANIC -> selectPhase(inventory, CompositionPhase.ORGANIC);
            case AQUEOUS -> selectPhase(inventory, CompositionPhase.AQUEOUS);
            case INSTRUMENT, UNSETTLED -> vesselFocus = target;
        }
        return true;
    }

    private boolean showConnection(List<OverviewSample> sources, String key) {
        var selected = selectedSample(sources);
        if (selected != null && selected.nozzle().equals(key)) {
            jumpToSample(selected);
            return true;
        }
        for (var option : sources) if (option.nozzle().equals(key)) {
            jumpToSample(option);
            return true;
        }
        return false;
    }

    private void focusVesselAccessory(String key) {
        if (overviewLayout().compact()) showOverviewReadings(true);
        vesselFocus = new VesselFigure.Target(VesselFigure.Part.ACCESSORY, key);
        String name = tr(key.equals(VesselOverviewData.BLANKET) ? "accessory.blanket.group" : "accessory.relief.group");
        for (var column : door.columns()) for (var row : column.rows()) {
            if (row.row() instanceof Column.Group group && group.title().equals(name)) {
                door.view().scrollTo(row.rect().y() - door.view().viewport().y());
                return;
            }
        }
    }

    private void copyOverviewSample(OverviewSample source) {
        var sample = sample(source);
        if (sample == null) return;
        String name = currentName();
        if (name.isBlank()) name = title.getString();
        name += " · " + source.label();
        var contents = overviewContents(source);
        minecraft.keyboardHandler.setClipboard(SheetClipboard.vesselCompositionJson(name, sample,
                OperationReadouts.componentOrder(MaterialRuntime.active()), contents));
        var held = SheetClipboard.vesselComposition(name, sample, contents);
        if (held != null) SheetClipboard.copy(held);
        message = tr("overview.copied");
    }


    /** Scrollbars store screen coordinates because all mouse events arrive there. The bar fills on GuiGraphics past the canvas: what the batch holds goes out first. */
    private void drawTableScroll(GuiGraphics g){
        GuiCanvas.drawOut(g);g.pose().pushPose();g.pose().translate(-leftPos,-topPos,0);scroll.draw(g);g.pose().popPose();
    }
    private String displayPressure(Double value){return value==null?"—":pressureUnit.format(value);}
    private String quantity(double value,String unit){return DeviceMeters.quantity(value,unit);}
    private String value(double v){return DeviceMeters.value(v);}
    /** A desalter's set points as published (D3), or null for a device without its controls. */
    private @Nullable FluidNetwork.DesalterSets desalterSets(){var data=menu.clientData();return data==null?null:data.controls().desalter();}
    /** The desalter's Controls group's texts: each set point its valve holds, and the interface the published state reads. */
    private DeviceColumn.DesalterControls desalterControls(){
        var s=desalterSets();var view=menu.clientData().view();var state=view.state();var tank=view.tank();
        String reading=state==null||tank==null?"—":value(tank.geometry().heightAt(Math.min(state.phaseVolumes()[1],tank.geometry().capacity())));
        return new DeviceColumn.DesalterControls(pressureUnit.number(s.pressure()),value(s.interfaceHeight()),reading,value(s.feedRate()),value(100*s.washRatio()));
    }
    /** The desalter's set points to send (D3): the entries as they stand. */
    private @Nullable FluidNetwork.DesalterSets desalterForm(){
        var s=desalterSets();if(s==null)return null;
        // A ratio entry left alone sends the set it showed, exactly.
        double ratio=fields.get("wash_ratio").value()/100;if(Math.abs(ratio-s.washRatio())<=1e-12)ratio=s.washRatio();
        return new FluidNetwork.DesalterSets(fields.get("desalter_pressure").si(),fields.get("interface_height").value(),fields.get("feed_rate").value(),ratio);
    }
    private String temperatureValue(double kelvin){return value(temperatureUnit.display(kelvin));}
    private String pressureValue(Double pascals){return pascals==null?"—":pressureUnit.number(pascals);}
    /** What the door column's meters read (DeviceMeters): this device's data, the Overview's stream, the Phases' basis, the player's units, the dense label. */
    private DeviceMeters deviceMeters() {
        var meters = metersFor(menu.clientData(), selectedPort());
        return meters.withDense(dense(meters));
    }

    private DeviceMeters metersFor(FluidNetwork.MenuData data, @Nullable FluidView.Port port) {
        var input = new DeviceMeters.Data(data.kind(), data.view(), data.components(), data.molecularWeights(),
                data.controls().power() == FluidNetwork.Power.ON, data.controls().heat(), data.controls().tower() != null, data.sensors());
        return new DeviceMeters(input, port, phaseBasis, temperatureUnit, pressureUnit, flowRateUnit, mass, FluidDeviceScreen::tr);
    }

    /** The view and stream the dense label was evaluated on, and its row and weight (S5 of batch 2026-11-15-supercritical-fluids, DenseLabel; the weight colours the share, P2 of 2026-11-16-supercritical-followups). */
    private FluidView denseView;
    private FluidView.Port denseStream;
    private DenseLabel.Reading dense = DenseLabel.Reading.NONE;
    /** The shown contents' dense row: one cubic root on the client's catalog when a new view is published or another stream is shown, kept until then. */
    private DenseLabel.Reading dense(DeviceMeters meters) {
        var view = meters.data().view();
        var port = meters.port();
        if (view != denseView || port != denseStream) {
            denseView = view;
            denseStream = port;
            dense = meters.dense(DenseLabel.model(MaterialRuntime.active()));
        }
        return dense;
    }
    /** What the door column reads on a device's page (DeviceColumn): this device's view and drafts, the player's units. */
    private DeviceColumn.Input deviceInput(){
        var data=menu.clientData();var view=data.view();
        // A control valve that takes a selection shows its set point for the selected sensor's kind (a draft until Apply), none while none is selected.
        var sensors=data.valve()==null?null:data.valve().sensors();var chosen=selectedSensor();
        var valve=data.kind()!=TopologyCompiler.Kind.VALVE?DeviceColumn.Valve.NONE:sensors!=null?(chosen==null?DeviceColumn.Valve.UNCONFIGURED:chosen.kind()==com.wormzjl.icheme.runtime.instrument.Sensor.Kind.PRESSURE?DeviceColumn.Valve.PRESSURE:valveSource==com.wormzjl.icheme.science.fluid.network.FlowControl.ValveSource.VOLUME_FLOW?DeviceColumn.Valve.VOLUME_FLOW:DeviceColumn.Valve.MASS_FLOW)
            :data.valve()!=null&&!data.valve().configured()?DeviceColumn.Valve.UNCONFIGURED:switch(valveSource){
            case MASS_FLOW->DeviceColumn.Valve.MASS_FLOW;case VOLUME_FLOW->DeviceColumn.Valve.VOLUME_FLOW;default->DeviceColumn.Valve.PRESSURE;};
        // NO SIGNAL stands on the message display alone, not again under the opening.
        var opening=data.valve()==null?null:new DeviceColumn.Opening(data.valve().opening(),data.valve().noSignal()?"":data.valve().status());
        String junction=pipe()&&view.pipeInfo().junction()?tr("junction",view.pipeInfo().connections().size()):null;
        // A paired heat side leads with its side selector, as its Control tab does.
        var lead=converter()!=null?hopper()?ConverterDoor.plant(converterInput(),FluidDeviceScreen::tr,false):ConverterDoor.rows(converterInput(),FluidDeviceScreen::tr):still()!=null?StillDoor.rows(stillInput(),FluidDeviceScreen::tr):tower()?DeviceColumn.towerControl(menu.clientData().controls().tower().draft()==com.wormzjl.icheme.science.fluid.network.CoolingTower.Draft.INDUCED,towerAuto,canEdit(),temperatureUnit.symbol(),FluidDeviceScreen::tr):heat()!=null?HeatControlColumn.sideSelector(controlInput(),FluidDeviceScreen::tr)
            :sensors!=null?DeviceColumn.sensors(sensorChoices(sensors),canEdit()&&!fixed(),FluidDeviceScreen::tr)
            :desalterSets()!=null?DeviceColumn.desalterControls(desalterControls(),canEdit(),pressureUnit.symbol(),FluidDeviceScreen::tr):List.<Column.Row>of();
        var m=deviceMeters();var input=new DeviceColumn.Input(data.kind(),canEdit()&&!fixed(),switchable(),powerOn,pressureUnit.symbol(),temperatureUnit.symbol(),flowRateUnit.suffix(),valve,opening,
            view.filter()!=null&&!view.filter().captured().empty(),m.level(),junction,lead,boundaryKind==null&&processOverview==null?m.phases():null,m.meters(),m.drive(),m.power(),m.suction())
            // The wall and the trim (batch 2026-11-16-fouling-corrosion, WP4); the names are lines under gui.icheme.
            .withIntegrity(m.wall((key,args)->Component.translatable("gui.icheme."+key,args).getString()),m.trim()).withCarried(m.carried()).withDesalting(m.desalting());
        return data.controls().fixedMover()?input.withFixedDuty(tr(data.kind()==TopologyCompiler.Kind.PUMP?"inline.pump_rating":"inline.compressor_rating",value(data.controls().volumeFlow()*3600))):input;
    }
    /** The selected sensor among the valve's published choices (the draft), or null: a law whose sensor is not linked shows none selected. */
    private FluidNetwork.ValveSensor selectedSensor(){
        var data=menu.clientData();if(data==null||data.valve()==null||data.valve().sensors()==null||valveSensor==null)return null;
        return data.valve().sensors().stream().filter(v->v.id().equals(valveSensor)).findFirst().orElse(null);
    }
    /** The Sensor group's rows: each linked sensor by its label, where it is on hover, the draft's selection marked. */
    private List<DeviceColumn.SensorChoice> sensorChoices(List<FluidNetwork.ValveSensor> sensors){
        var chosen=selectedSensor();
        return sensors.stream().map(v->{var p=net.minecraft.core.BlockPos.of(v.position());
            String hint=ControlColumns.sensorHint(new ControlColumns.SensorLocation(v.located(),v.mount(),p.getX(),p.getY(),p.getZ(),v.equipment()),(k,a)->Component.translatable("gui.icheme."+k,a).getString());
            return new DeviceColumn.SensorChoice(v.label(),hint,chosen!=null&&chosen.id().equals(v.id()),DeviceColumn.SENSOR_KEY+v.id());}).toList();
    }
    /** A Sensor group choice: none, or a linked sensor, whose kind picks what the set point holds (a probe the upstream pressure, a flowmeter a flow). */
    private void selectSensor(String action){
        if(action.equals(DeviceColumn.SENSOR_NONE)){valveSensor=null;return;}
        UUID id;try{id=UUID.fromString(action.substring(DeviceColumn.SENSOR_KEY.length()));}catch(IllegalArgumentException e){return;}
        var data=menu.clientData();if(data==null||data.valve()==null||data.valve().sensors()==null)return;
        var v=data.valve().sensors().stream().filter(x->x.id().equals(id)).findFirst().orElse(null);if(v==null)return;
        valveSensor=id;
        if(v.kind()==com.wormzjl.icheme.runtime.instrument.Sensor.Kind.PRESSURE)valveSource=com.wormzjl.icheme.science.fluid.network.FlowControl.ValveSource.PRESSURE;
        else if(valveSource!=com.wormzjl.icheme.science.fluid.network.FlowControl.ValveSource.MASS_FLOW&&valveSource!=com.wormzjl.icheme.science.fluid.network.FlowControl.ValveSource.VOLUME_FLOW)valveSource=com.wormzjl.icheme.science.fluid.network.FlowControl.ValveSource.MASS_FLOW;
    }
    /** Whether this centrifugal pump has an accepted curve point to display on its Performance page. */
    private boolean curve(){var view=menu.clientData()==null?null:menu.clientData().view();return view!=null&&view.pump()!=null&&view.pump().curve()!=null&&view.drive()!=null;}
    /** The curve's input from the view: the speed share, the suction volume flow and the head as the Readings show them, the NPSH available. */
    private PumpCurve.Input curveInput(){
        var view=menu.clientData().view();var c=view.pump().curve();var state=view.state();
        double density=state!=null&&state.volume()>0?state.mass()/state.volume():Double.NaN,rise=view.devicePressureChange()==null?Double.NaN:view.devicePressureChange();
        var pump=new com.wormzjl.icheme.science.machine.CentrifugalPump(c.ratedFlow(),c.ratedHead(),c.efficiency(),c.ratedSpeed());
        double available=view.pump().npshAvailable()==null?Double.NaN:view.pump().npshAvailable();
        return new PumpCurve.Input(pump,Math.max(0,view.drive().share()),Math.abs(view.massFlow())/density,rise/(density*9.80665),available,flowRateUnit.display(1),flowRateUnit.unit("m³"));
    }
    private static boolean warning(String status){return status.contains("HELD")||status.contains("ERROR");}
    /**
     * A tank's connections by face (plan 4.3), page 4: what each outlet is and which face it leaves by, what it drew over
     * the last interval and its flow; one two-line row per connection in the table area, scrolled when they do not all fit.
     */
    /**
     * The accessory page's glass: the gas blanketing valve, the pressures at which it pads and vents, and what it needs;
     * the pressure safety valve, the pressure it opens at and where it relieves to.
     */
    private void renderAccessory(GuiGraphics g,GuiCanvas canvas,int mx,int my){
        int x=tableX(),w=tableWidth(),y=82;String unit=pressureUnit.symbol();
        if(blanket()){
            double set=menu.clientData().controls().blanket();
            text(canvas,tr("accessory.blanket"),x,y,ACCENT,w);if(mx>=x&&mx<x+w&&my>=y-2&&my<y+10)hovered=tr("accessory.blanket.hint");
            text(canvas,tr("accessory.blanket.pad",pressureValue(set),unit),x,y+18,TEXT,w-4);canvas.hLine(x,x+w,y+30,LINE);
            text(canvas,tr("accessory.blanket.vent",pressureValue(com.wormzjl.icheme.science.fluid.network.GasBlanket.ventPressure(set)),unit),x,y+36,TEXT,w-4);canvas.hLine(x,x+w,y+48,LINE);
            // The note's wrapped lines draw on GuiGraphics past the canvas: what the batch holds goes out first.
            y+=54;GuiCanvas.drawOut(g);for(var line:font.split(Component.literal(tr("accessory.blanket.supply")),w-4)){g.drawString(font,line,x,y,MUTED,false);y+=10;}
            // Two valves, two sections: an accent rule between them.
            if(relief()){canvas.hLine(x,x+w,y+5,ACCENT);canvas.hLine(x,x+w,y+6,ACCENT);}
            y+=14;
        }
        if(relief()){
            var reading=menu.clientData().view().relief();
            text(canvas,tr("accessory.relief"),x,y,ACCENT,w);if(mx>=x&&mx<x+w&&my>=y-2&&my<y+10)hovered=tr("accessory.relief.hint");
            text(canvas,tr("accessory.relief.opens",pressureValue(menu.clientData().controls().relief()),unit),x,y+18,TEXT,w-4);canvas.hLine(x,x+w,y+30,LINE);
            text(canvas,tr(reading==null||reading.open()?"accessory.relief.open":"accessory.relief.piped"),x,y+36,TEXT,w-4);canvas.hLine(x,x+w,y+48,LINE);
            y+=54;GuiCanvas.drawOut(g);for(var line:font.split(Component.literal(tr("accessory.relief.note")),w-4)){g.drawString(font,line,x,y,MUTED,false);y+=10;}
        }
    }
    /** The accessory page's column: a group per fitted valve. */
    private List<com.wormzjl.icheme.client.gui.common.kit.Column.Row> accessoryRows(){
        var data=menu.clientData();var state=data.view().state();var rows=new ArrayList<com.wormzjl.icheme.client.gui.common.kit.Column.Row>();
        var line = valveOnly() ? data.view().pipeInfo().reading() : null;
        Double protectedPressure = state == null ? null : state.pressure();
        if (line != null) protectedPressure = line.pressure();
        String pressure = pressureValue(protectedPressure);
        List<com.wormzjl.icheme.client.gui.common.kit.Column.Row> blanket=blanket()?DeviceColumn.blanketValve(canEdit(),pressureUnit.symbol(),pressureValue(data.controls().blanket()),pressure,FluidDeviceScreen::tr):List.of(),relief=List.of();
        if(relief()){var reading=data.view().relief();
            relief=DeviceColumn.reliefValve(canEdit(),pressureUnit.symbol(),pressureValue(data.controls().relief()),blanket()?null:pressure,
                    reading==null?"—":value(flowRateUnit.display(reading.massFlow())),flowRateUnit.unit("kg"),reading!=null&&reading.open(),FluidDeviceScreen::tr);
            if (reading == null) {
                var group = (Column.Group) relief.getFirst();
                var available = group.rows().subList(0, group.rows().size() - 1);
                relief = List.of(new Column.Group(group.title(), group.hint(), available));
            }
        }
        rows.addAll(DeviceColumn.accessories(blanket,relief));
        return rows;
    }
    private void renderOutlets(GuiCanvas canvas,int mx,int my){
        var outlets=menu.clientData().view().outlets();int x=tableX(),w=tableWidth();
        text(canvas,tr("outlets"),x,82,ACCENT,w);if(mx>=x&&mx<x+w&&my>=80&&my<92)hovered=tr("outlets.hint");
        configureScroll(outlets.size());
        for(int i=scroll.value();i<Math.min(outlets.size(),scroll.value()+visibleRows());i++){
            var outlet=outlets.get(i);int y=tableTop()+(i-scroll.value())*rowHeight();
            // No row tooltip: a screen opens with the cursor at the window centre, inside these rows at GUI scale 2 and
            // above, and a tooltip there would cover them. The hint is on the page title and on the tab button.
            text(canvas,outletName(outlet),x,y,MUTED,w-4);text(canvas,outletState(outlet),x,y+11,TEXT,w-4);canvas.hLine(x,x+w,y+21,LINE);
        }
        if(outlets.isEmpty())text(canvas,tr("outlets.none"),x,tableTop()+8,MUTED,w);
    }
    /** A drum's datasheet's lines on page 5's glass: its sizes, its notes wrapped and its nozzles' table (VesselScreen's glass with the sizes). */
    private com.wormzjl.icheme.client.gui.common.DialogColumns.Glass datasheetGlass(){
        return com.wormzjl.icheme.client.gui.common.DialogColumns.glass(datasheet,true,tableWidth()-1,GuiCanvas.measure(font),(k,a)->Component.translatable("gui.icheme."+k,a).getString());
    }
    /** A drum's datasheet, page 5: its geometry and nozzles from the client's cells, scrolled a line at a time; no line is cut. */
    private void renderDatasheet(GuiCanvas canvas,int mx,int my){
        int x=tableX(),w=tableWidth();
        text(canvas,tr("datasheet"),x,82,ACCENT,w);if(mx>=x&&mx<x+w&&my>=80&&my<92)hovered=tr("datasheet.hint");
        var glass=datasheetGlass();configureScroll(glass.lines().size());
        var box=new Rect(x-3,tableTop()-2,w-1,visibleRows()*rowHeight()+2);
        canvas.clip(box);com.wormzjl.icheme.client.gui.common.DialogColumns.draw(canvas,glass,box,scroll.value()*rowHeight());canvas.unclip();
    }
    private String outletName(com.wormzjl.icheme.runtime.fluid.FluidView.Outlet outlet){
        String face=tr("face."+outlet.face().name().toLowerCase(Locale.ROOT));
        return switch(outlet.port()){
            case VAPOR->tr("outlet.top",face);
            case SPRAY,BULK->tr("outlet.side",face);
            case LIQUID,BOOT_WATER,BOOT_HC->outlet.head()>0?tr("outlet.bottom_head",face,pressureUnit.format(outlet.head())):tr("outlet.bottom",face);
            case OVERFLOW->tr("outlet.overflow",face);
        };
    }
    private String outletState(com.wormzjl.icheme.runtime.fluid.FluidView.Outlet outlet){
        double flow=flowRateUnit.display(mass?outlet.massFlow():outlet.moleFlow()/1000);String unit=" "+flowUnit();
        if(outlet.massFlow()<0)return tr("outlet.receiving")+" · "+number(-flow)+unit;
        if(!(outlet.massFlow()>0))return tr("outlet.idle");
        String drawing=outlet.port()==com.wormzjl.icheme.science.fluid.network.PassiveNetwork.PhasePort.BULK?tr("outlet.drawing_all")
            :outlet.drawn()==2?tr("outlet.drawing_gas")
            :outlet.port()==com.wormzjl.icheme.science.fluid.network.PassiveNetwork.PhasePort.VAPOR?tr("outlet.drawing_overflow")
            :outlet.drawn()==1?tr("outlet.drawing_water"):outlet.drawn()==0?tr("outlet.drawing_oil"):"—";
        return drawing+" · "+number(flow)+unit;
    }
    /**
     * The engine status in words, clause by clause (" / " between a device's prefixes and its island's status), so a prefixed
     * "/ FULL" reads as words too; a temperature a clause names is shown in the player's unit. A data-range notice (an
     * advisory line, never a hold) follows the island's own status.
     */
    private String statusText(String status){
        // A held device beside this network (registry first): named first, in words, before the rest of the status.
        var held=HELD_DEVICE.matcher(status);
        if(held.lookingAt()){
            String words=held.group(4)==null?tr("status.held_device",held.group(1),held.group(2),held.group(3)):tr("status.held_devices",held.group(1),held.group(2),held.group(3),held.group(4));
            String rest=status.substring(held.end());return rest.isBlank()?words:words+" · "+statusText(rest);
        }
        String notice=com.wormzjl.icheme.science.fluid.thermo.DataRangeNotices.suffix(status);
        if(!notice.isEmpty())return statusText(status.substring(0,status.length()-notice.length()))+notice;
        if(status.contains("HELD")||status.contains("ERROR")||status.contains("WAITING")||status.contains("closed")||status.contains("UNBOUND"))return status;
        var words=new ArrayList<String>();for(var clause:status.split(" / "))if(!clause.isBlank())words.add(clauseText(clause.strip()));
        return String.join(" · ",words);
    }
    /** A held low limit and a heater's shortfall, as {@code FluidWorldAuthority} writes them (K). */
    private static final java.util.regex.Pattern LOW_LIMIT=java.util.regex.Pattern.compile("LOW LIMIT: the outlet is held at ([0-9.]+) K"),
        DUTY_SHORT=java.util.regex.Pattern.compile("DUTY INSUFFICIENT: outlet ([0-9.]+) K below the set point"),SINCE=java.util.regex.Pattern.compile("since ([0-9.]+) s"),
        COLUMN=java.util.regex.Pattern.compile("COLUMN: part of the column at (-?[0-9]+), (-?[0-9]+), (-?[0-9]+), running"),
        HELD_DEVICE=java.util.regex.Pattern.compile(java.util.regex.Pattern.quote(com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority.HELD_DEVICE)+"(-?[0-9]+), (-?[0-9]+), (-?[0-9]+)(?: \\(and ([0-9]+) more\\))?(?: / )?");
    private String clauseText(String clause){
        if(clause.equals("STEADY"))return tr("status_base.local_steady");
        if(clause.startsWith("STEADY: no flow"))return tr("no_flow");
        if(clause.startsWith("STEADY:"))return tr("flowing");
        if(clause.equals("FULL")||clause.equals("READY"))return tr("ready");
        // A water intake whose strainer touches no water body (batch 2026-11-18-water-intake-outfall): closed until it does.
        if(clause.startsWith(com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority.NO_WATER_BODY))return tr("status.no_water_body");
        // A desalter's word (WP6 P4): its reason and remedy stay in the clause, which the status line's hover reads.
        String desalter=com.wormzjl.icheme.runtime.fluid.DesalterStatus.word(clause);if(desalter!=null)return tr("status."+desalter.toLowerCase(Locale.ROOT).replace(' ','_'));
        // Its column's ground water (batch 2026-11-18-ground-pollution, G5): compounds and mole fractions, display only.
        if(clause.startsWith(com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority.GROUND_WATER))return groundWaterText(clause.substring(com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority.GROUND_WATER.length()));
        // A unit a running column holds (C7): the column runs it.
        var column=COLUMN.matcher(clause);if(column.matches())return tr("status.column",column.group(1),column.group(2),column.group(3));
        var low=LOW_LIMIT.matcher(clause);if(low.matches())return tr("status.low_limit",quantity(temperatureUnit.display(Double.parseDouble(low.group(1))),temperatureUnit.symbol()));
        // A difference: the same number in kelvin and in degrees Celsius.
        var short_=DUTY_SHORT.matcher(clause);if(short_.matches())return tr("status.duty_short",quantity(Double.parseDouble(short_.group(1)),temperatureUnit.symbol()));
        return clause;
    }
    private static final java.util.regex.Pattern GROUND_MORE=java.util.regex.Pattern.compile(" \\(and ([0-9]+) more\\)$");
    private String groundWaterText(String body){
        var more=GROUND_MORE.matcher(body);String extra="";if(more.find()){extra=" "+tr("status.ground_water_more",more.group(1));body=body.substring(0,more.start());}
        var parts=new ArrayList<String>();
        for(var item:body.split(";")){int eq=item.lastIndexOf('=');if(eq<=0)continue;String name=item.substring(0,eq);
            parts.add(tr("status.ground_water_item",materialName(menu.clientData().materialNames().getOrDefault(name,MaterialName.chemical(name))),item.substring(eq+1)));}
        return tr("status.ground_water",String.join(", ",parts))+extra;
    }
    /** The island's own state in a few words for the Control tab's status: steady since when, solving, or nothing. */
    private String islandWords(String status){
        String notice=com.wormzjl.icheme.science.fluid.thermo.DataRangeNotices.suffix(status);
        String base=status.substring(0,status.length()-notice.length());int cut=base.lastIndexOf(" / ");if(cut>=0)base=base.substring(cut+3);
        if(base.equals("STEADY"))return tr("status_base.local_steady");
        var since=SINCE.matcher(base);
        if(base.startsWith("STEADY: no flow"))return since.find()?tr("status_base.no_flow",since.group(1)):tr("no_flow");
        if(base.startsWith("STEADY:"))return since.find()?tr("status_base.steady",since.group(1)):tr("flowing");
        if(base.equals("FULL"))return tr("status_base.full");
        return "";
    }
    private void renderConnections(GuiCanvas canvas,int mx,int my){
        var view=menu.clientData().view();var metrics=view.pipeInfo().connections();int x=tableX(),w=tableWidth();
        text(canvas,tr("connections.hint"),x,82,MUTED,w);
        ProcessUi.tableRow(canvas,new String[]{tr("connection"),flowUnit(),tr("speed"),pressureUnit.symbol()+"/m"},x,tableTop()-16,w,true);
        configureScroll(metrics.size());
        for(int i=scroll.value();i<Math.min(metrics.size(),scroll.value()+visibleRows());i++){
            var metric=metrics.get(i);String name=tr("connection");
            for(var route:view.pipeRoutes())if(route.pipeId()==metric.pipeId())name=(metric.reverse()?route.second():route.first())+" → "+(metric.reverse()?route.first():route.second());
            int y=tableTop()+(i-scroll.value())*18;
            ProcessUi.tableRow(canvas,new String[]{name,number(connectionFlow(view,metric)),number(metric.velocityMetresPerSecond()),pressureUnit.number(metric.pressureDropPascalPerMetre())},x,y,w,false);
            if(mx>=x&&mx<x+w&&my>=y-2&&my<y+16)hovered=name;
        }
    }
    private double connectionFlow(com.wormzjl.icheme.runtime.fluid.FluidView view,
            com.wormzjl.icheme.runtime.fluid.FluidView.PipeConnection metric){
        if(mass)return flowRateUnit.display(metric.massRateKgPerSecond());
        if(view.intervalSeconds()<=0)return 0;
        for(var transfer:view.pipeHistory())if(transfer.pipeId()==metric.pipeId())
            return flowRateUnit.display((Arrays.stream(transfer.forward().componentMoles()).sum()+Arrays.stream(transfer.reverse().componentMoles()).sum())/1000/view.intervalSeconds());
        return 0;
    }
    private void renderContents(GuiCanvas canvas,int mx,int my){
        int x=tableX(),w=tableWidth();
        // The selected stream's line under the switch: temperature, pressure and flow.
        if(!streams().isEmpty()){
            var port=selectedPort();var state=menu.clientData().view().state();String line;
            if(port==null)line=tr("stream.contents")+": "+(state==null?"—":quantity(temperatureUnit.display(state.temperature()),temperatureUnit.symbol())+" · "+pressureUnit.format(state.pressure()));
            else line=portName(port.role())+": "+(port.temperature()==null?tr("stream.empty"):quantity(temperatureUnit.display(port.temperature()),temperatureUnit.symbol())+" · "+displayPressure(port.pressure())+" · "+quantity(flowRateUnit.display(Math.abs(port.massFlow())),flowRateUnit.unit("kg")));
            text(canvas,line,x,105,TEXT,w);
            if(mx>=x&&mx<x+w&&my>=103&&my<114)hovered=tr("stream.hint");
        }
        if(phase==3){
            boolean rates=transport()&&menu.clientData().view().filter()==null;
            double perInterval=transportMultiplier(rates);
            ProcessUi.tableRow(canvas,new String[]{tr("solid"),tr("mean_size"),rates?flowRateUnit.unit("kg"):tr("mass_kg")},x,tableTop()-16,w,true);
            var populations=shownSolids();configureScroll(populations.size());
            for(int i=scroll.value();i<Math.min(populations.size(),scroll.value()+visibleRows());i++){
                var p=populations.get(i);int y=tableTop()+(i-scroll.value())*18;
                double kg=p.massKg()*perInterval;
                ProcessUi.tableRow(canvas,new String[]{solidName(p.material()),number(p.size().diameterMetres()*1e6),Double.isFinite(kg)?number(kg):"—"},x,y,w,false);
                if(mx>=x&&mx<x+w/2&&my>=y-2&&my<y+16)hovered=p.material().crystal()==null?p.material().id():solidName(p.material())+"\n"+p.material().id()+"\n"+tr("crystal.hint");
            }
            if(populations.isEmpty())text(canvas,tr("absent"),x,tableTop()+8,MUTED,w);return;
        }
        var data=menu.clientData();boolean rates=transport()||selectedPort()!=null;double[] values=amounts()[phase];
        double[] weights=data.molecularWeights().stream().mapToDouble(Double::doubleValue).toArray();
        double total=0;for(int i=0;i<values.length;i++)total+=values[i]*(mass?weights[i]:1);
        // The percentage follows the basis toggle; the amount (or rate) shows on both bases, kmol and kg, side by side.
        ProcessUi.tableRow(canvas,new String[]{tr("component"),tr(mass?"mass_percent":"mole_percent"),rates?flowRateUnit.unit("kmol"):tr("kmol"),rates?flowRateUnit.unit("kg"):tr("kg")},x,tableTop()-16,w,true);
        var ids=present();configureScroll(ids.size());
        double perInterval=transportMultiplier(rates);
        for(int i=scroll.value();i<Math.min(ids.size(),scroll.value()+visibleRows());i++){
            int id=ids.get(i),y=tableTop()+(i-scroll.value())*18;double amount=values[id]*(mass?weights[id]:1);
            // values are mol and the molecular weights kg/mol (FluidThermodynamics), so mol x weight is already kg.
            double kmol=values[id]/1000*perInterval,kg=values[id]*weights[id]*perInterval;
            ProcessUi.tableRow(canvas,new String[]{material(id),number(100*amount/total),Double.isFinite(kmol)?number(kmol):"—",Double.isFinite(kg)?number(kg):"—"},x,y,w,false);
            if(mx>=x&&mx<x+w/2&&my>=y-2&&my<y+16)hovered=material(id)+"\n"+data.components().get(id);
        }
        if(ids.isEmpty())text(canvas,tr("absent"),x,tableTop()+8,MUTED,w);
    }
    private double transportMultiplier(boolean rates){
        // A port's amounts are already per second.
        if(selectedPort()!=null)return flowRateUnit.display(1);
        double seconds=menu.clientData().view().intervalSeconds();
        return !rates?1:seconds>0?flowRateUnit.display(1/seconds):Double.NaN;
    }
    private void renderComposition(GuiCanvas canvas,int mx,int my){
        int x=tableX(),w=tableWidth();
        if(templates){text(canvas,tr("mixture_library"),x,116,ACCENT,w);return;}
        text(canvas,tr("component"),x,150,TEXT,w/2-6);text(canvas,tr("relative"),x+w/2,150,TEXT,70);
        text(canvas,tr(mass?"mass_percent":"mole_percent"),x+w/2+76,150,TEXT,w/2-108);
        double[] fractions=null;try{fractions=composition.displayFractions();}catch(IllegalArgumentException ignored){}
        var ids=composition.rows();
        for(int i=scroll.value();i<Math.min(ids.size(),scroll.value()+visibleRows());i++){
            int id=ids.get(i),y=tableTop()+(i-scroll.value())*25;
            text(canvas,material(id),x+3,y+5,MUTED,w/2-8);text(canvas,fractions==null?"—":number(fractions[id]*100),x+w/2+76,y+5,TEXT,w/2-108);
            canvas.hLine(x,x+w,y+22,LINE);
            if(mx>=x&&mx<x+w/2&&my>=y&&my<y+23)hovered=material(id)+"\n"+menu.clientData().components().get(id);
        }
        if(ids.isEmpty())text(canvas,tr("empty_mixture"),x,tableTop()+8,MUTED,w);
    }
    // ---- The Control tab (HEAT_GUI_PLAN.md section 2): the unit's flowsheet on the left, its control column on the right ----

    /**
     * The door column's view on every page (KitDoor, finding C2): the Control tab's columns, layout C's two
     * (GUI_TOOLKIT_PLAN.md section 10) or one on a narrow screen, or a device's page's column (DeviceColumn); one view, one
     * bar, the kept widgets.
     */
    private final KitDoor door=new KitDoor();
    /**
     * A device's page's door rows as last built ({@link #shownDeviceRows}) and the four outside inputs they were built
     * from: the published data, the selected sample, the instruments' sensors and ids and the block state. A draft or
     * display change rebuilds the screen, which drops them. The instruments' record is found again with each delivery.
     */
    private List<Column.Row> shownRows;
    private FluidNetwork.MenuData shownData;
    private String shownSample;
    private Instrument.Metadata shownInstruments;
    private Map<UUID,String> shownSensorIds;
    private List<com.wormzjl.icheme.runtime.instrument.Sensor.Installed> shownSensors;
    private net.minecraft.world.level.block.state.BlockState shownState;
    /** The rows last handed to the door: unchanged rows are not placed again. */
    private List<Column.Row> placedRows;
    private HeatFlowsheet flowsheet;private String flowsheetKey="";
    private int controlTop(){return FluidGuiLayout.DOOR_TOP;}
    private int controlBottom(){return imageHeight-FluidGuiLayout.DOOR_FOOT;}
    /** The name entry follows the device's name (another player's rename, this one's answered) while the player has not changed it. */
    @Override protected void containerTick(){super.containerTick();nameEntry.follow();}
    private FluidGuiLayout.ControlSlots controlSlots(){return FluidGuiLayout.control(imageWidth);}
    private int drawingRight(){return controlSlots().drawingRight();}
    private HeatControlColumn.Input controlInput(){return new HeatControlColumn.Input(heat(),menu.clientData().controls().heat(),canEdit(),controllable(),heatMode,powerOn,temperatureUnit,pressureUnit,flowRateUnit,deviceMeters().power(),exchanger());}
    /**
     * The Control column on the GUI kit (batch 2026-10-28-gui-toolkit): placed once from the columns' widths, at compact
     * heights; its fields and buttons are kept at their slots and moved as it scrolls, so a scroll rebuilds nothing. Both
     * columns scroll together, in one view with one bar.
     */
    private com.wormzjl.icheme.runtime.fluid.FluidView lastControlView;
    private void buildControl(){
        lastControlView = menu.clientData().view();
        var slots=controlSlots();
        door.layout(controlAreas(imageWidth),slots.scrollX(),controlRows(imageWidth),GuiCanvas.measure(font));
        keepWidgets(this::controlAction);
    }
    /** The Control tab's columns' areas at an image width: layout C's two, or one on a narrow screen; the door's view spans them. */
    private List<Rect> controlAreas(int width){
        var slots=FluidGuiLayout.control(width);int h=controlBottom()-controlTop();
        if(!slots.split())return List.of(new Rect(slots.rightX(),controlTop(),slots.rightWidth(),h));
        return List.of(new Rect(slots.leftX(),controlTop(),slots.leftWidth(),h),new Rect(slots.rightX(),controlTop(),slots.rightWidth(),h));
    }
    /** The Control tab's columns' rows at an image width: layout C's two, or one on a narrow screen. */
    private List<List<Column.Row>> controlRows(int width){
        var slots=FluidGuiLayout.control(width);var input=controlInput();
        if(!slots.split())return List.of(HeatControlColumn.rows(input,FluidDeviceScreen::tr));
        var two=HeatControlColumn.columns(input,FluidDeviceScreen::tr);
        return List.of(two.left(),two.right());
    }
    /**
     * A device's page's door column (DeviceColumn, GUI_REVIEW.md order 1) in place of the old rail: from x 10 to
     * {@link #side}, its bar right of it. Placed at each rebuild for its widgets, and again for its texts when the
     * published data, the selected sample, the instruments or the block state change ({@link #renderDevice}).
     */
    private void buildDevice(){
        if (equipmentOverviewPage()) {
            door.layout(overviewLayout().readings(), shownDeviceRows(), GuiCanvas.measure(font));
            placedRows = shownRows;
            door.view().shown(overviewReadingsShown());
            if (overviewReadingsShown()) {
                keepWidgets(exchanger() ? this::trimAction : airCooler() || furnace() ? this::controlAction : this::deviceAction);
            }
            return;
        }
        door.layout(List.of(new Rect(10,controlTop(),side()-10,controlBottom()-controlTop())),side()+3,List.of(shownDeviceRows()),GuiCanvas.measure(font));
        placedRows=shownRows;
        keepWidgets(this::deviceAction);
    }
    /**
     * The device's page's rows, built again only when one of their outside inputs changes: a new delivery of the
     * published data, the selected sample, the instruments fitted or the block state. Every draft or display change
     * rebuilds the screen, which drops the rows.
     */
    private List<Column.Row> shownDeviceRows(){
        var data=menu.clientData();var level=minecraft.level;
        var state=level==null?null:level.getBlockState(menu.position());
        if(shownRows==null||data!=shownData)shownInstruments=com.wormzjl.icheme.client.InstrumentRenderer.metadata(level,menu.position());
        var ids=shownInstruments==null?null:shownInstruments.sensorIds();var sensors=shownInstruments==null?null:shownInstruments.sensors();
        if(shownRows==null||data!=shownData||!selectedSample.equals(shownSample)||ids!=shownSensorIds||sensors!=shownSensors||state!=shownState){
            shownRows=deviceRows();shownData=data;shownSample=selectedSample;shownSensorIds=ids;shownSensors=sensors;shownState=state;
        }
        return shownRows;
    }
    /** The device's page's column's rows, placed from x 10 to {@code FluidGuiLayout.side}. */
    private List<Column.Row> deviceRows(){
        if(equipmentOverviewPage()&&processOverview!=null&&processOverview.isRotating()) {
            var data=menu.clientData();
            return data==null?RotatingOverview.waitingRows(processOverview.isMover(),pressureUnit,FluidDeviceScreen::tr)
                    :RotatingOverview.rows(deviceInput(),data.view(),pressureUnit,processOverview.designSpeed(),overviewLayout().compact(),FluidDeviceScreen::tr);
        }
        if(menu.clientData()==null)return BoundaryOverview.waitingRows(boundaryKind,temperatureUnit,pressureUnit,flowRateUnit,FluidDeviceScreen::tr);
        if (equipmentOverviewPage() && processOverview != null && processOverview.isConverter()) {
            if (converter() == null)
                return BoundaryOverview.waitingRows(null, temperatureUnit, pressureUnit, flowRateUnit, FluidDeviceScreen::tr);
            var meters = deviceMeters();
            var rows = new ArrayList<>(ConverterDoor.overview(converterInput(), meters.meters(), FluidDeviceScreen::tr));
            var wall = meters.wall(FluidDeviceScreen::assemblyText);
            if (wall != null) rows.add(DeviceColumn.integrity(wall, FluidDeviceScreen::tr));
            return rows;
        }
        if (equipmentOverviewPage() && processOverview != null) {
            var rows = new ArrayList<Column.Row>();
            if (valveOnly()) rows.addAll(accessoryRows());
            else rows.addAll(DeviceColumn.rows(deviceInput(), FluidDeviceScreen::tr));
            if (processOverview.isDiverter()) {
                String route = diverterOutlet();
                rows.add(new Column.Group(tr("overview.diverter_route"), null,
                        List.of(new Column.Paragraph(route == null ? tr("overview.waiting") : route, MUTED,
                                tr("overview.diverter_route.hint")))));
            }
            var filter = menu.clientData().view().filter();
            if (filter != null && !filter.captured().empty()) {
                var sizes = new ArrayList<Column.Row>();
                for (var particle : filter.captured().oneSizePerSolid().populations()) {
                    sizes.add(new Column.Reading("particle:" + particle.material().id(), solidName(particle.material()),
                            number(particle.size().diameterMetres() * 1e6), "µm", null));
                }
                rows.add(new Column.Group(tr("overview.particle_size"), null, sizes));
            }
            rows.addAll(instrumentRows());
            return VesselOverview.alignedUnits(rows);
        }
        if (equipmentOverviewPage() && exchanger()) return exchangerRows();
        if (equipmentOverviewPage() && furnace()) {
            var controls = new FurnaceOverview.Controls(canEdit() && burners(), powerOn, temperatureUnit);
            return FurnaceOverview.rows(menu.clientData().view(), controls, pressureUnit, flowRateUnit,
                    furnaceOverview.ratedFiringWatt(), FluidDeviceScreen::tr);
        }
        if (equipmentOverviewPage() && coolingOverview != null) {
            var data = menu.clientData();
            var meters = metersFor(data, null);
            var air = airCooler() && controllable()
                    ? new CoolingOverview.AirControls(canEdit(), powerOn, heatMode, temperatureUnit.symbol()) : null;
            var tower = coolingKind == EquipmentShape.Kind.INDUCED_DRAFT_COOLING_TOWER && tower()
                    ? new CoolingOverview.TowerControls(canEdit(), towerAuto, temperatureUnit.symbol()) : null;
            return CoolingOverview.rows(coolingKind, meters, air, tower,
                    meters.wall(FluidDeviceScreen::assemblyText), FluidDeviceScreen::tr);
        }
        if (boundaryKind != null) {
            var wall = menu.clientData().view().integrity();
            return BoundaryOverview.rows(deviceInput(), wall == null ? null : wall.usedShare() * 100, FluidDeviceScreen::tr);
        }
        if (equipmentOverviewPage()) {
            var data = menu.clientData();
            var meters = deviceMeters();
            var settings = VesselOverview.accessories(canEdit(), blanket() ? data.controls().blanket() : null,
                    relief() ? data.controls().relief() : null, data.view().relief(), pressureUnit, flowRateUnit, FluidDeviceScreen::tr);
            return VesselOverview.rows(meters, settings, meters.wall(FluidDeviceScreen::assemblyText), FluidDeviceScreen::tr);
        }
        var rows=new ArrayList<>(page==Page.ACCESSORY?accessoryRows():DeviceColumn.rows(deviceInput(),FluidDeviceScreen::tr));
        rows.addAll(instrumentRows());
        return rows;
    }

    private @Nullable String diverterOutlet() {
        var level = minecraft.level;
        if (level == null) return null;
        var state = level.getBlockState(menu.position());
        if (!(state.getBlock() instanceof FluidDeviceBlock block) || block.kind() != TopologyCompiler.Kind.DIVERTER_VALVE)
            return null;
        var inlet = com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Direction.valueOf(state.getValue(FluidDeviceBlock.FACING).name());
        for (var outlet : com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.diverterOutlets(inlet)) {
            var side = net.minecraft.core.Direction.valueOf(outlet.name());
            if (state.getValue(FluidDeviceBlock.connection(side)))
                return tr("overview.face." + outlet.name().toLowerCase(Locale.ROOT));
        }
        return null;
    }

    private List<Column.Row> instrumentRows() {
        var ids=new ArrayList<>(com.wormzjl.icheme.client.InstrumentRenderer.identities(minecraft.level,menu.position()));
        if(menu.clientData().valve()!=null)ids.add(String.format(Locale.ROOT,"CV-%04d",menu.identity()));
        return DeviceColumn.instrumentIds(ids,FluidDeviceScreen::tr);
    }
    /**
     * The door columns' fields and buttons, kept at their slots and moved as the view scrolls, so a scroll rebuilds
     * nothing; a button acts through {@code action}.
     */
    private List<Column.Row> exchangerRows() {
        Side side = heat() == null ? Side.TUBE : selectedSample.equals(VesselOverviewData.INVENTORY)
                ? sideKind() : ExchangerOverviewData.side(selectedSample);
        var data = menu.clientData();
        var installed = exchangerOverview.fittedSide(heat());
        ExchangerOverview.Trim trim = null;
        if (installed != null && acceptedTrim != null) {
            var branch = ExchangerOverviewData.publishedSide(heat(), installed);
            trim = new ExchangerOverview.Trim(installed, canEdit(), trimAutomatic, trimTarget,
                    branch == null ? null : branch.bypassFlow(), branch == null ? null : branch.bypassShare(),
                    branch == null ? null : branch.valvePosition(), ExchangerOverviewData.trimStatus(branch, FluidDeviceScreen::tr),
                    branch == null ? null : branch.exchangerValvePosition());
        }
        return ExchangerOverview.rows(new ExchangerOverview.Input(side, exchangerOverview.readings(data == null ? null : data.view(), side),
                trim, temperatureUnit, pressureUnit, flowRateUnit), FluidDeviceScreen::tr);
    }

    private void keepWidgets(java.util.function.Consumer<String> action){
        door.keep(this::doorBox,(spec,slot)->{
            // The side shown is latched, as the page's tab is; a display key is flat.
            var button=doorButton(spec.text(),slot.x(),slot.y(),slot.w(),()->action.accept(spec.key())).latched(spec.latched()).soft(spec.soft());
            button.active=spec.active();if(spec.hint()!=null)button.setTooltip(Tooltip.create(Component.literal(spec.hint())));
            return button;
        },(spec,slot)->addRenderableWidget(RotarySwitchWidget.of(spec,slot,FluidDeviceScreen::skin,this::settingsPending,action)));
        door.place(leftPos,topPos);
    }
    /** General Apply sends the switches with the device settings. */
    private boolean settingsPending(){
        if (exchanger() && page == Page.OVERVIEW) return pending.containsKey(exchangerDraft.latest);
        return pending.values().stream().anyMatch(request -> request.draft() == generalDraft);
    }
    /**
     * A device's page's action (DeviceColumn's keys): the other side's screen; the solids' recovery, sent at once; the
     * Phases' basis, the display's alone; the switch and a valve's target, drafts until Apply.
     */
    private void deviceAction(String action){
        if(action.startsWith("side:"))FluidNetwork.openPartner(menu);
        else if(action.equals("open_driver"))com.wormzjl.icheme.network.MachineNetwork.openDriver(menu.containerId,menu.position(),menu.identity());
        else if(action.equals("recover"))submit("recover",null,command->FluidNetwork.recoverSolids(menu,revision,command));
        // A solid still's fuel slot (W6): an item move, sent at once; the page's next bucket shows the slot.
        else if(action.equals("still_fuel:load")||action.equals("still_fuel:unload")){
            boolean load=action.endsWith(":load");
            submit(load?"still_fuel.load":"still_fuel.unload",null,command->FluidNetwork.stillFuel(menu,command,load));
            rebuild();
        }
        // A control valve's Sensor group (ValveSignal): a draft until Apply.
        else if(action.startsWith(DeviceColumn.SENSOR_KEY)){selectSensor(action);generalDraft.change();rebuild();}
        else{
            if(action.startsWith("converter_mode:"))converterDraft.change();
            else if(!action.equals("phase_basis"))generalDraft.change();
            switch(action){
                case "tower:manual","tower:auto"->towerAuto=action.endsWith(":auto");
                case "phase_basis"->phaseBasis=preferredPhaseBasis=phaseBasis.next();
                case "power:off","power:on"->powerOn=action.endsWith(":on");
                case "valve:mass"->valveSource=com.wormzjl.icheme.science.fluid.network.FlowControl.ValveSource.MASS_FLOW;
                case "valve:volume"->valveSource=com.wormzjl.icheme.science.fluid.network.FlowControl.ValveSource.VOLUME_FLOW;
                case "still_firing:off","still_firing:on"->stillDrafts.firing=action.endsWith(":on");
                case "still_reflux:closed","still_reflux:open"->stillDrafts.open=action.endsWith(":open");
                case "converter_mode:off","converter_mode:balance","converter_mode:to_icheme","converter_mode:to_forge"->converterDrafts.mode=ConverterDoor.Mode.valueOf(action.substring("converter_mode:".length()).toUpperCase(java.util.Locale.ROOT));
                default->{}
            }
            rebuild();
        }
    }
    /**
     * A device's page's door column, placed again when its rows are built again (the published data, the selected
     * sample, the instruments or the block state changed): its texts follow the plant with no rebuild.
     */
    private void renderDevice(GuiCanvas canvas,Skin skin){
        var rows=shownDeviceRows();
        if(rows!=placedRows){door.place(rows,GuiCanvas.measure(font));placedRows=rows;}
        drawDoor(canvas,skin);
    }
    /** The door columns as placed: drawn clipped to their view, the view's bar, a row's hint read on hover. */
    private void drawDoor(GuiCanvas canvas,Skin skin){
        var hover=door.draw(canvas,skin,hoverX,hoverY);if(hover!=null){hovered=hover;hoverChoice=door.choice(hoverX,hoverY);hoverChoiceText=hover;}
    }
    /** The name's entry in the title strip (N1): the name as typed, at most DeviceName.MAX characters, sent with Apply; its hint while empty. */
    private EditBox nameBox(Rect slot){
        var box=nameEntry.box(font,slot.moved(leftPos,topPos),FluidDeviceScreen::skin,this::saveName);
        editors.put("name",addRenderableWidget(box));return box;
    }
    /** A field of a door column: a panel's LCD entry at rest, the game's text field while edited. */
    private EditBox doorBox(Column.Field f,Rect slot){
        var box=new SkinField(font,leftPos+slot.x(),topPos+slot.y(),slot.w(),slot.h(),Component.literal(f.label()),FluidDeviceScreen::skin);
        box.setMaxLength(48);box.setValue(fields.get(f.key()).text());box.setResponder(v->{
            fields.get(f.key()).text(v);
            (f.key().startsWith("trim") ? exchangerDraft : f.key().startsWith("converter") ? converterDraft : generalDraft).change();
        });box.setEditable(canEdit());
        box.setTooltip(Tooltip.create(Component.literal(f.hint()==null?f.label():f.label()+"\n"+f.hint())));
        if(f.key().equals("lowLimit"))box.setHint(Component.literal(tr("heat_field.off")));
        editors.put(f.key(),addRenderableWidget(box));return box;
    }
    /**
     * A Control column action (HeatControlColumn's keys), a draft until Apply: the other side's screen; the switch (a
     * heater's burners; else Off, or the target On holds, an air cooler's fans running too); a target (an air cooler's
     * fixed fan speed: no controller); the lines' check (W8).
     */
    private void controlAction(String action){
        if(airCooler()&&action.startsWith("target:")&&!action.equals("target:outlet_temperature")&&!action.equals("target:fan_speed"))return;
        if(action.startsWith("side:"))FluidNetwork.openPartner(menu);
        else if(action.equals("check_lines"))submit("check_lines",null,command->FluidNetwork.checkLines(menu,command));
        else if(action.equals("clean"))submit("clean",null,command->FluidNetwork.clean(menu,command));
        else{
            generalDraft.change();
            if(action.startsWith("power:")){
                boolean on=action.endsWith(":on");
                if(burners())powerOn=on;
                else{if(airCooler())powerOn=on;heatMode=on?heatTarget:HeatUnit.Mode.OFF;}
            }else if(action.startsWith("target:")){
                String key=action.substring(7);
                heatMode=heatTarget=key.equals("fan_speed")?HeatUnit.Mode.OFF:HeatUnit.Mode.valueOf(key.toUpperCase(Locale.ROOT));
            }
            rebuild();
        }
    }
    /** The lines an exchanger's drawing shows: those its parts name. */
    private static com.wormzjl.icheme.science.assembly.ExchangerBlueprint.Design design(com.wormzjl.icheme.runtime.fluid.FluidView.Heat heat){
        if(heat.lines()==null)return com.wormzjl.icheme.science.assembly.ExchangerBlueprint.Design.NONE;
        return new com.wormzjl.icheme.science.assembly.ExchangerBlueprint.Design(drawnLines(heat,"tube"),drawnLines(heat,"shell"));
    }
    /** A side's lines by their parts: a tee is a bypass, a feed station's own meter (U2) a flow station, a feed valve alone a ratio. */
    private static com.wormzjl.icheme.science.assembly.ExchangerBlueprint.Lines drawnLines(com.wormzjl.icheme.runtime.fluid.FluidView.Heat heat,String side){
        return heat.lines().part(side+"_inlet_tee")!=null?com.wormzjl.icheme.science.assembly.ExchangerBlueprint.Lines.BYPASS
            :heat.lines().part(side+"_feed_meter")!=null?com.wormzjl.icheme.science.assembly.ExchangerBlueprint.Lines.FEED
            :heat.lines().part(side+"_feed_valve")!=null?com.wormzjl.icheme.science.assembly.ExchangerBlueprint.Lines.RATIO:com.wormzjl.icheme.science.assembly.ExchangerBlueprint.Lines.NONE;
    }
    private HeatFlowsheet flowsheet(){
        var heat=heat();var design=design(heat);String key=heat.unit()+"/"+heat.side()+"/"+design;
        if(flowsheet==null||!key.equals(flowsheetKey)){flowsheetKey=key;flowsheet=HeatFlowsheet.forDevice(unitKind(), sideKind(), design);}
        return flowsheet;
    }
    private final HeatFlowsheet.Data flowData=new HeatFlowsheet.Data(){
        @Override public String value(HeatDiagram.Value value){return heatValue(value);}
        @Override public String state(String slot){return partState(slot);}
        @Override public String text(AssemblyDiagram.Text text){return Component.translatable(HeatDiagram.KEY+text.key(),text.args().toArray()).getString();}
    };
    /** A line part's hover: its name and its state in the column's words. */
    private static Component partHover(String slot,String state,String detail,long at){
        var name=Component.translatable("gui.icheme.assembly.part."+slot);var where=Component.translatable("gui.icheme.assembly.where."+slot);
        try{return AssemblyScreen.stateText(name,where,null,com.wormzjl.icheme.science.assembly.AssemblyReport.State.valueOf(state),detail,at);}
        catch(IllegalArgumentException notChecked){return Component.translatable("gui.icheme.assembly.state.not_validated",name,where);}
    }
    /** A drawing's reading from this side's view, in the player's units; empty (a pill "—") where nothing reads it yet. */
    private String heatValue(HeatDiagram.Value value){
        var heat=heat();
        for(var source:value.sources()){
            Double t=null,f=null;
            if(source.startsWith("port:")){var p=heat.port(source.substring(5));if(p==null)continue;t=p.temperature();f=p.temperature()==null?null:Math.abs(p.massFlow());}
            else if(source.startsWith("part:")){var p=heat.lines()==null?null:heat.lines().part(source.substring(5));if(p==null)continue;t=p.temperature();f=p.massFlow()==null?null:Math.abs(p.massFlow());}
            else if (source.startsWith("coil:")) {
                var coil = heat.coil(source.substring(5));
                return coil == null ? "—" : quantity(coil.heatWatt() / 1000, "kW");
            }
            else if(source.equals("duty"))return quantity(Math.abs(heat.heatWatt())/1000,"kW");
            else if(source.equals("ua")){if(heat.ua()==null)continue;return quantity(heat.ua()/1000,"kW/K");}
            else if(source.equals("air"))return Component.translatable(HeatDiagram.KEY+"air",quantity(temperatureUnit.display(com.wormzjl.icheme.science.equipment.HeatSides.AIR_TEMPERATURE),temperatureUnit.symbol())).getString();
            String temperature=t==null?null:quantity(temperatureUnit.display(t),temperatureUnit.symbol()),flow=f==null?null:quantity(flowRateUnit.display(f),flowRateUnit.unit("kg"));
            switch(value.show()){
                case TEMPERATURE->{if(temperature!=null)return temperature;}
                case FLOW->{if(flow!=null)return flow;}
                case BOTH->{if(temperature!=null)return flow==null?temperature:temperature+" · "+flow;}
                default->{}
            }
        }
        return value.show()==HeatDiagram.Show.TEMPERATURE?"—":"";
    }
    /**
     * A line part's state: the report's; a valve's own flowmeter is in place on complete lines and missing on unmetered
     * ones (this side's valve), and otherwise reads as its valve.
     */
    private String partState(String slot){
        var lines=heat().lines();if(lines==null)return "NOT_VALIDATED";
        if(slot.endsWith("_valve_meter")){
            String valve=slot.substring(0,slot.length()-"_meter".length());
            if(valve.startsWith(sideKind().name().toLowerCase(Locale.ROOT))){if(lines.status().equals("COMPLETE"))return "OK";if(lines.status().equals("UNMETERED"))return "MISSING";}
            var p=lines.part(valve);return p==null?"NOT_VALIDATED":p.state();
        }
        var p=lines.part(slot);return p==null?"NOT_VALIDATED":p.state();
    }
    /** The Control tab's status in words, in the player's unit: what the control does now, then the island's state. */
    private String controlStatus(String status){
        var data=menu.clientData();var view=data.view();var heat=view.heat();
        if(warning(status)||status.contains("WAITING")||status.contains("UNBOUND"))return statusText(status);
        String unit=temperatureUnit.symbol(),doing="";
        if(pool())doing=tr("heat_status.boiling",number(Math.abs(heat.heatWatt())/1000));
        else if(data.controls().heat()!=null){
            var c=data.controls().heat();
            String low=quantity(temperatureUnit.display(c.lowLimit()),unit);
            doing=switch(c.mode()){
                case OUTLET_TEMPERATURE,DUTY->{
                    String target=c.mode()==HeatUnit.Mode.OUTLET_TEMPERATURE?quantity(temperatureUnit.display(c.target()),unit):quantity(c.target()/1000,"kW");
                    yield switch(heat.limit()){case "LOW_LIMIT"->tr("heat_status.low_limit",low);case "LOWEST","HIGHEST"->tr("heat_status.short",target,limitClause(status));default->tr("heat_status.holding",target);};
                }
                case RATIO->heat.lines()!=null&&"COMPLETE".equals(heat.lines().status())?tr("heat_status.ratio",number(c.target())):tr("heat_status.ratio_waiting");
                case COLUMN->{String texts=com.wormzjl.icheme.client.gui.common.HeatControlColumn.columnTexts(unitKind());yield heat.lines()!=null&&"COMPLETE".equals(heat.lines().status())?tr("heat_status."+texts):tr("heat_status."+texts+"_waiting");}
                default->heat.limit().equals("LOW_LIMIT")?tr("heat_status.low_limit",low):tr("heat_status.manual");
            };
        }
        String island=islandWords(view.status());
        return doing.isEmpty()?island:island.isEmpty()?doing:doing+" · "+island;
    }
    /** The words of a controller's LIMITED clause, as the server names its actuator at that end. */
    private static String limitClause(String status){
        for(var clause:status.split(" / "))if(clause.startsWith("LIMITED: "))return clause.substring("LIMITED: ".length());
        return "";
    }
    /** The legend's row under the drawing: its top, 12 px above the column's foot. */
    private int legendY(){return controlBottom()-12;}
    /** The Control tab's HMI screen: the drawing's well, above the legend where the drawing has line parts. */
    private Rect controlWell(){
        boolean legend=flowsheet().diagram.parts().stream().anyMatch(HeatDiagram.Part::line);
        int bottom=legend?legendY()-6:controlBottom();
        return new Rect(5,controlTop()-3,drawingRight()-3,bottom-controlTop()+3);
    }
    private void renderControl(GuiCanvas canvas){
        var skin=skin();
        var sheet=flowsheet();boolean legend=sheet.diagram.parts().stream().anyMatch(HeatDiagram.Part::line);
        // The drawing on the HMI screen renderBg drew this frame.
        var box=drawingBox!=null?drawingBox:skin.well(canvas,controlWell());
        sheet.fit(box.x(),box.y(),box.w(),box.h());sheet.draw(canvas,flowData);
        // A line part reads its state in the column's words; a pill its full text where it was cut.
        if(box.contains(hoverX,hoverY)){
            var part=sheet.part(hoverX,hoverY);
            if(part!=null&&part.line()){var p=heat().lines()==null?null:heat().lines().part(part.slot());
                hovered=partHover(part.slot(),partState(part.slot()),p==null?"":p.detail(),p==null?com.wormzjl.icheme.science.assembly.AssemblyReport.NONE:p.at()).getString();}
            else{var pill=sheet.pill(hoverX,hoverY);if(pill!=null)hovered=portName(pill.role())+" "+heatValue(pill.value());}
        }
        if(legend){
            int lx=10,ly=legendY();
            int[][] marks={{Palette.TEAL_FILL,Palette.TEAL},{Palette.YELLOW_FILL,Palette.YELLOW},{Palette.RED_FILL,Palette.RED}};String[] words={"legend.in_place","legend.misplaced","legend.missing"};
            for(int i=0;i<3;i++){
                String word=tr(words[i]);if(lx+11+font.width(word)>drawingRight())break;
                canvas.fill(lx,ly,lx+8,ly+8,marks[i][1]);canvas.fill(lx+1,ly+1,lx+7,ly+7,marks[i][0]);skin.text(canvas,word,lx+11,ly,MUTED);lx+=19+font.width(word);
            }
        }
        var slots=controlSlots();
        skin.vDivider(canvas,slots.leftX()-6,controlTop(),controlBottom());
        if(slots.split())skin.vDivider(canvas,slots.rightX()-7,controlTop(),controlBottom());
        if (lastControlView != menu.clientData().view()) {
            lastControlView = menu.clientData().view();
            door.placeAll(controlRows(imageWidth), GuiCanvas.measure(font));
        }
        // The columns as placed: drawn clipped to their view, a row's hint read on hover.
        drawDoor(canvas,skin);
    }
    // An open tour takes the typed characters too: none reaches an entry under it.
    @Override public boolean charTyped(char c,int modifiers){return tour.isOpen()||super.charTyped(c,modifiers);}
    @Override public boolean keyPressed(int key,int scan,int modifiers){
        if(tour.keyPressed(key))return true;
        if(ProcessUi.textKeyPressed(this,key,scan,modifiers))return true;
        return super.keyPressed(key,scan,modifiers);
    }
    @Override public boolean mouseClicked(double x,double y,int button){
        if(tour.mouseClicked(font,width,height,x,y))return true;
        if(componentDropdown!=null&&componentDropdown.popupClick(x,y,button))return true;
        SkinField.clickOutside(this,x,y);
        // The door column's view on every page: its bar, then a choice it places (a mode, a valve's target); then the table's scroll.
        double rx=x-leftPos,ry=y-topPos;
        if(door.press(rx,ry,button))return true;
        if(button==0){var action=door.action(rx,ry);if(action!=null){if(equipmentOverviewPage()&&exchanger())trimAction(action);else if(page==Page.CONTROL||equipmentOverviewPage()&&(airCooler()||furnace()))controlAction(action);else deviceAction(action);return true;}}
        if (equipmentOverviewPage()) {
            if (overviewScroll.press(rx, ry, button)) return true;
            if (button == 0 && overviewClick(rx, ry)) return true;
        } else if(page!=Page.CONTROL&&scroll.click(x,y,button)){rebuildNext=true;return true;}
        return super.mouseClicked(x,y,button);
    }
    @Override public boolean mouseDragged(double x,double y,int button,double dx,double dy){
        if(componentDropdown!=null&&componentDropdown.popupDrag(y))return true;
        if(door.drag(y-topPos))return true;
        if (equipmentOverviewPage()) {
            if (overviewScroll.drag(y - topPos)) return true;
        } else if(page!=Page.CONTROL&&scroll.drag(y)){rebuildNext=true;return true;}
        return super.mouseDragged(x,y,button,dx,dy);
    }
    @Override public boolean mouseReleased(double x,double y,int button){if(componentDropdown!=null)componentDropdown.popupRelease();scroll.release();door.release();overviewScroll.release();return super.mouseReleased(x,y,button);}
    @Override public boolean mouseScrolled(double x,double y,double horizontal,double vertical){
        if(tour.isOpen())return true;
        if(componentDropdown!=null&&componentDropdown.popupScroll(x,y,vertical))return true;
        if(door.wheel(x-leftPos,y-topPos,vertical))return true;
        if (equipmentOverviewPage()) {
            if (overviewScroll.wheel(x - leftPos, y - topPos, vertical)) return true;
        } else if(page!=Page.CONTROL&&x>=leftPos+tableX()&&scroll.wheel(vertical)){rebuildNext=true;return true;}
        return super.mouseScrolled(x,y,horizontal,vertical);
    }
}
