package com.wormzjl.icheme.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.client.model.FluidDeviceModel;
import com.wormzjl.icheme.network.FluidNetwork;
import com.wormzjl.icheme.registry.ModItems;
import com.wormzjl.icheme.runtime.instrument.InstrumentHosts;
import com.wormzjl.icheme.science.equipment.DesalterPlantPorts;
import com.wormzjl.icheme.science.equipment.UtilityPlantPorts;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.ExchangerPlantPorts;
import com.wormzjl.icheme.science.equipment.LineGeometry;
import com.wormzjl.icheme.science.equipment.Mesh;
import com.wormzjl.icheme.science.equipment.Paint;
import com.wormzjl.icheme.science.equipment.PipeRoute;
import com.wormzjl.icheme.science.equipment.PipeSizes;
import com.wormzjl.icheme.science.equipment.RackGeometry;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler;
import com.wormzjl.icheme.world.item.PipeLayingToolItem;
import com.wormzjl.icheme.world.level.block.FluidDeviceBlock;
import com.wormzjl.icheme.world.level.block.PipeAnchor;
import com.wormzjl.icheme.world.level.block.*;
import com.wormzjl.icheme.world.level.block.entity.EquipmentShellBlockEntity;
import com.wormzjl.icheme.world.level.block.entity.FluidDeviceBlockEntity;
import com.wormzjl.icheme.world.level.block.entity.PipeRackBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * Fluid anchor, plan and drawing adapter for {@link LineToolSession}. The shared session owns presses, cancellation,
 * pending commands, plan refresh and refusal retention. Native pipe meshes, paints and process-assembly port roles
 * remain here. Reads loaded structural geometry only, never process state. Client thread only.
 */
@EventBusSubscriber(modid = IChemE.MOD_ID, value = Dist.CLIENT)
public final class PipeLayingClient {
    private static final Object START_SLOT = "icheme:pipe_start", ROUTE_SLOT = "icheme:pipe_route", AIM_SLOT = "icheme:pipe_aim";
    /** A pipe block is one box to outline, a lane at most three legs. */
    private static final Object[] REMOVE_SLOTS = {"icheme:pipe_remove", "icheme:pipe_remove_arm", "icheme:pipe_remove_leg"};
    private static final int START_COLOUR = LineToolMarkers.START, REFUSED_COLOUR = LineToolMarkers.REFUSED, OPEN_COLOUR = LineToolMarkers.OPEN, FREE_COLOUR = LineToolMarkers.START;
    /** Ports and open ends are marked this far, at most {@link #MAX_MARKS} of each. */
    private static final double PORT_RANGE = LineToolMarkers.RANGE;
    private static final int MAX_MARKS = LineToolMarkers.MAX_MARKS, HUD_TICKS = LineToolSession.HUD_TICKS;
    private static final ResourceLocation PLATE = ResourceLocation.fromNamespaceAndPath(IChemE.MOD_ID, "block/painted_shell");
    private static final RenderType TYPE = RenderType.entityTranslucentCull(InventoryMenu.BLOCK_ATLAS);
    private static final int GHOST = 0xB0D8FF, ALPHA = 140;

    private record Start(LineTarget target, PipeAnchor anchor) {
    }

    /** The route to the aimed click, or why there is none; its ghost cells, and how they are laid when found. */
    private record Plan(LineTarget end, @Nullable PipeAnchor anchor, PipeRoute.Result route, @Nullable Component refusal,
                        @Nullable LineLayout layout, List<Junction> junctions) {
        private Plan(LineTarget end, @Nullable PipeAnchor anchor, PipeRoute.Result route, @Nullable Component refusal, @Nullable LineLayout layout) {
            this(end, anchor, route, refusal, layout, List.of());
        }
    }

    private record Junction(BlockPos cell, List<Mesh.Polygon> polygons) {}

    /** The slot aimed on a rack's tier before a click ({@link PipeAnchor#aimed}): its cell, frame and lane, the face the line passes through, and whether it is refused. */
    private record Slot(BlockPos cell, RackGeometry.Rack frame, RackGeometry.Lane lane, int through, boolean refused) {
    }

    // Rendering projection only. LineToolSession is the sole owner of selection, pending commands and refusal state.
    private static @Nullable Start start;
    private static @Nullable Plan plan;
    private static @Nullable Slot slot;
    private static final LineToolMarkers markers=new LineToolMarkers();
    private static List<ConnectionMarkers.Mark> exchangerMarks = List.of();
    private static final LineToolSession<LineTarget,Start,Plan> SESSION=new LineToolSession<>(new LineToolSession.Adapter<>(){
        public LineTarget aimed(){return PipeLayingClient.aimed(Minecraft.getInstance());}
        public BlockPos cell(LineTarget target){return target.clicked();}
        public LineToolSession.Selected<Start> select(LineTarget target){
            var mc=Minecraft.getInstance();
            var settings=LineProfile.FLUID.settings(held(mc.player));
            var resolved=LineAnchors.resolve(mc.level,PipeRackBlockEntity.target(mc.level,target),settings);
            var anchor=resolved.anchor()==null?null:resolved.anchor().placement();
            var reason=anchor==null?resolved.refusal():anchor.refuses(settings.outside());
            return reason==null?new LineToolSession.Selected<>(new Start(target,anchor),null):new LineToolSession.Selected<>(null,LineLaying.refusal(reason));
        }
        public Plan plan(Start selected,LineTarget end){var mc=Minecraft.getInstance();return PipeLayingClient.plan(mc.level,end,settingsDiameter(mc.player),selected);}
        public boolean same(LineTarget a,LineTarget b){
            if(a.port()!=null||b.port()!=null)return a.equals(b);
            var mc=Minecraft.getInstance();
            return PipeLayingClient.same(mc.level,a.click(),b.click(),PipeSizes.outside(settingsDiameter(mc.player)));
        }
        public Component refusal(Plan plan){return plan.refusal();}
        public Component started(Start selected){return LineLaying.message("started",LineLaying.describe(selected.anchor()));}
        public Component hud(Start selected,Plan plan){var p=Minecraft.getInstance().player;return plan==null?LineLaying.message("hud.aim",LineLaying.describe(selected.anchor())):LineToolSession.routeHud(selected.anchor(),plan.anchor(),plan.route(),settingsDiameter(p),p.getAbilities().instabuild,null);}
        public void show(LineToolSession.View<LineTarget,Start,Plan> view){project(view);}
        public void message(Component message){var p=Minecraft.getInstance().player;if(p!=null)say(p,message);}
        public boolean removable(LineTarget target){return target.port()==null&&PipeLayingClient.removable(Minecraft.getInstance().level,target.click())!=null;}
        public void dismantle(boolean offHand,LineTarget target){LineToolSession.command(offHand,LineLaying.Action.DISMANTLE,target,target,List.of(),List.of());}
        public void settings(boolean offHand){FluidNetwork.openPipeLaying(offHand);}
        public void lay(boolean offHand,LineTarget target,Start selected,LineTarget end,Plan plan){LineToolSession.command(offHand,LineLaying.Action.LAY,target,end,plan.route().cells().stream().map(PipeAnchor::block).toList(),plan.route().options());}
    });
    static LineToolSession<LineTarget,Start,Plan> session(){return SESSION;}

    private PipeLayingClient() {
    }

    public static boolean holding(LocalPlayer player) {
        return LineToolSession.laying(player) && !PipeLayingToolItem.conduit(held(player));
    }


    private static void project(LineToolSession.View<LineTarget,Start,Plan> view){
        var mc=Minecraft.getInstance();var player=mc.player;
        start=view.start();plan=view.plan();
        if(plan!=null&&view.refusal()!=null)plan=new Plan(plan.end,plan.anchor,plan.route,view.refusal(),plan.layout,plan.junctions);
        if(player==null||mc.level==null||!holding(player)||mc.screen!=null){start=null;plan=null;slot=null;exchangerMarks=List.of();markers.clear();return;}
        var target=view.hovered();
        var valve=target==null?null:InstrumentHosts.valvePort(mc.level,target);
        var hit=target==null||target.port()!=null?null:target.click();
        double outside=PipeSizes.outside(settingsDiameter(player));
        markers.begin();
        if(start!=null){
            markers.box(START_SLOT,new AABB(start.anchor.cell()),START_COLOUR,LineToolMarkers.BOLD);
            if(view.refusal()!=null&&target!=null){markers.line(ROUTE_SLOT,start.anchor.cell().getCenter(),(plan!=null&&plan.anchor!=null?plan.anchor.cell():valve!=null?valve.pipeCell():target.clicked()).getCenter(),REFUSED_COLOUR,LineToolMarkers.BOLD);}
        }
        var removed=start==null&&player.isShiftKeyDown()&&hit!=null?removable(mc.level,hit):null;
        for(int i=0;removed!=null&&i<REMOVE_SLOTS.length&&i<removed.size();i++){markers.box(REMOVE_SLOTS[i],removed.get(i),REFUSED_COLOUR,LineToolMarkers.BOLD);}
        if(start==null&&hit!=null&&view.age()%HUD_TICKS==0){var label=portLabel(mc.level,hit);if(label!=null)say(player,label);}
        boolean routeRefused=view.refusal()!=null;
        slot=hit!=null&&!player.isShiftKeyDown()&&(start==null||plan==null||routeRefused)?slot(mc.level,hit,outside,routeRefused):null;
        ports(mc.level,player);openEnds(mc.level,player);freeSlots(mc.level,hit);
        if (valve != null) {
            var point = valve.centre().subtract(Vec3.atLowerCornerOf(valve.cell()));
            var resolved = LineAnchors.resolve(mc.level, target, LineProfile.FLUID.settings(held(player)));
            markers.box("icheme:accessory_port",
                    square(valve.cell(), valve.face(), new double[]{point.x, point.y, point.z}, valve.radius()),
                    resolved.anchor() == null ? REFUSED_COLOUR : START_COLOUR);
        }
        if (hit != null && !player.isShiftKeyDown()) {
            var mark = exchangerMark(mc.level, hit);
            if (mark != null) {
                var resolved = PipeAnchor.resolve(mc.level, hit, outside);
                int colour = resolved.anchor() == null ? REFUSED_COLOUR : mark.rgb();
                markers.box("icheme:exchanger_first_pipe", new AABB(mark.firstPipe()).deflate(.04), colour);
            }
        }
        if(slot!=null){var aimed=slot;markers.box(AIM_SLOT,square(aimed.cell,Direction.values()[aimed.through],RackGeometry.facePoint(aimed.frame,aimed.lane,aimed.through),Math.min(.45,aimed.lane.diameter()/2+.04)),aimed.refused?REFUSED_COLOUR:START_COLOUR,LineToolMarkers.THIN);}
        markers.end();
    }

    /**
     * The click a use makes (owner 2026-10-26, "Aim on the tier"): where the view ray crosses the tier of the first rack
     * cell it crosses it in, up to the block it hits (a rack's frame is open, so aiming through it still picks the rack),
     * unless the block it hits is that rack and the hit is on a lane; else the block it hits. The tier point is sent just
     * under the beams' top, where no lane resting on them is picked.
     */
    private static @Nullable LineTarget aimed(Minecraft mc) {
        if (mc.player != null && !mc.player.isShiftKeyDown()) {
            var valve = InstrumentHosts.aimValvePort(mc.player);
            if (valve != null) return valve.target();
        }
        var click = LayingToolAim.aimed(mc, PipeLayingClient::onLane);
        return click == null ? null : LineTarget.of(click);
    }

    /** Whether {@code click} lands on a lane of {@code rack}. */
    private static boolean onLane(PipeRackBlockEntity rack, @Nullable PipeAnchor.Click click) {
        if (click == null) return false;
        if (rack.pick(click.local().x, click.local().y, click.local().z).lane() >= 0) return true;
        return rack.getLevel() != null && PipeRackBlockEntity.target(rack.getLevel(), LineTarget.of(click)).lane() > 0;
    }

    /** What a click picks on a rack: its lane and arm, or the slot it aims at on the tier for a line of {@code outside}; null on any other block. */
    private static @Nullable Object rackPick(Level level, PipeAnchor.Click click, double outside) {
        if (!(level.getBlockEntity(click.clicked()) instanceof PipeRackBlockEntity rack)) return null;
        var pick = rack.pick(click.local().x, click.local().y, click.local().z);
        return pick.lane() >= 0 ? pick : PipeAnchor.aimed(rack, click.local(), outside);
    }

    /** Two clicks that give the same anchor: the same block and face, and on a rack the same lane and arm, or the same aimed slot. */
    private static boolean same(Level level, PipeAnchor.Click a, PipeAnchor.Click b, double outside) {
        return a.clicked().equals(b.clicked()) && a.face() == b.face() && Objects.equals(rackPick(level, a, outside), rackPick(level, b, outside));
    }

    /** The slot {@code click} aims at on a rack's tier, as a ghost lane open at its far face; red where it does not fit, or where {@code refused}. */
    private static @Nullable Slot slot(Level level, PipeAnchor.Click click, double outside, boolean refused) {
        if(!(level.getBlockEntity(click.clicked()) instanceof PipeRackBlockEntity rack)||onLane(rack,click))return null;
        var aimed=LayingToolAim.slot(level,click,outside);if(aimed==null)return null;
        int through=Integer.numberOfTrailingZeros(aimed.lane().joined());
        return new Slot(aimed.rack().getBlockPos(),aimed.rack().frame(),aimed.lane(),through,refused||!aimed.fits());
    }

    /** The boxes of what a dismantle at {@code click} removes, in world coordinates: a pipe block or a rack lane's arms; null for anything else. */
    private static @Nullable List<AABB> removable(Level level, PipeAnchor.Click click) {
        var target = PipeRackBlockEntity.target(level, LineTarget.of(click));
        var at = target.clicked();
        var entity = level.getBlockEntity(at);
        if (entity instanceof FluidDeviceBlockEntity pipe && pipe.exchangerConnection() != ExchangerPipeConnection.ORDINARY) return null;
        if (entity instanceof PipeRackBlockEntity rack) {
            var lane = target.lane() > 0
                    ? rack.drawnLanes().stream().filter(l -> l.option() + 1 == target.lane()).findFirst().orElse(null)
                    : pickedLane(rack, click);
            if (lane == null) return null;
            var boxes = RackGeometry.seamSide(lane.option()) >= 0
                    ? RackGeometry.drawnEnvelope(rack.frame(), lane) : RackGeometry.boxes(rack.frame(), lane);
            return boxes.stream().map(b -> new AABB(b[0], b[1], b[2], b[3], b[4], b[5]).move(at)).toList();
        }
        return level.getBlockState(at).getBlock() instanceof FluidDeviceBlock block && block.kind() == TopologyCompiler.Kind.PIPE ? List.of(new AABB(at)) : null;
    }

    private static @Nullable RackGeometry.Lane pickedLane(PipeRackBlockEntity rack, PipeAnchor.Click click) {
        var pick = rack.pick(click.local().x, click.local().y, click.local().z);
        return pick.lane() < 0 ? null : rack.drawnLanes().get(pick.lane());
    }

    /** The laying tool the player holds: the main hand's, else the off hand's. */
    private static ItemStack held(LocalPlayer player) {
        return LayingToolAim.held(player);
    }

    private static double settingsDiameter(LocalPlayer player) {
        var settings = held(player).get(ModItems.PIPE_LAYING_SETTINGS.get());
        return settings == null ? .05 : settings.diameter();
    }

    /** The route from the start to {@code end}, searched now on this thread within the search limits. */
    private static Plan plan(Level level, LineTarget end, double diameter, Start selected) {
        var design=LineLaying.search(level,selected.target(),end,LineProfile.FLUID.settings(held(Minecraft.getInstance().player)));
        var layout=design.layout();var shown=new ArrayList<Junction>();
        if(layout!=null)for(var edit:layout.hosts()){
            var host=edit.before();
            if(host.lane()>0&&level.getBlockEntity(host.cell()) instanceof PipeRackBlockEntity rack)
                shown.add(new Junction(host.cell(),RackGeometry.lane(rack.frame(),new RackGeometry.Lane(host.lane()-1,RackGeometry.width(PipeSizes.drawn(host.bore())),host.arms(),edit.joints(),PipeSizes.code(PipeSizes.outside(host.bore()))))));
            else if(level.getBlockEntity(host.cell()) instanceof FluidDeviceBlockEntity pipe){
                var outlet = pipe.instruments().reliefFace();
                int drawFaces = outlet == null ? edit.changedFaces() : edit.changedFaces() & ~(1 << outlet.ordinal());
                if (drawFaces == 0) continue;
                var after=FluidDeviceModel.blockKey(pipe.getBlockState(),pipe.getModelData());
                for(int face=0;face<6;face++)if((drawFaces&1<<face)!=0){int packed=(int)(edit.points()>>10*face)&1023;int u=packed&31,v=packed>>5&31;after=after.withConnection(face,PipeSizes.code(PipeSizes.outside(diameter)),u>=16?u-32:u,v>=16?v-32:v);}
                shown.add(new Junction(host.cell(),LineGeometry.polygons(after)));
            }
        }
        return new Plan(end,design.end()==null?null:design.end().placement(),design.route()==null?new PipeRoute.Result(List.of(),List.of(),null):design.route(),design.refusal(),layout,List.copyOf(shown));
    }

    private static @Nullable Component portLabel(Level level, PipeAnchor.Click hit) {
        var entity = level.getBlockEntity(hit.clicked());
        var exchanger = exchangerMark(level, hit);
        if (exchanger != null) {
            double bore = entity instanceof FluidDeviceBlockEntity pipe ? pipe.bore()
                    : ((EquipmentShellBlockEntity) entity).largestBore(hit.face());
            String state = connected(level, hit.clicked(), hit.face()) ? "port.connected" : "port.free";
            return LineLaying.message("exchanger_port", exchanger.label(), LineLaying.message(state), formatBore(bore));
        }
        if (!(entity instanceof EquipmentShellBlockEntity shell)
                || marked(shell.shape())) return null;
        var port = shell.port(hit.face());
        var nozzle = shell.nozzleFacing(hit.face());
        if (port == null || nozzle == null) return null;
        var role = nozzle.role().name().toLowerCase(Locale.ROOT);
        var roleName = Component.translatableWithFallback("message.icheme.pipe_laying.role." + role, humanize(role));
        boolean connected = connected(level, hit.clicked(), hit.face());
        // The largest bore, down to the centimetre (a column's nozzle takes what its place clears, NozzleBore).
        var largest = formatBore(shell.largestBore(hit.face()));
        var label = LineLaying.message("port", roleName, LineLaying.message(connected ? "port.connected" : "port.free"), largest);
        // A watched assembly's port: its line too (plan section 9).
        var line = AssemblyToolClient.line(shell, hit.face());
        return line == null ? label : label.copy().append(" · ").append(line);
    }

    private static String formatBore(double bore) {
        return java.math.BigDecimal.valueOf(Math.floor(bore * 100 + 1e-9) / 100).stripTrailingZeros().toPlainString();
    }

    private static @Nullable ConnectionMarkers.Mark exchangerMark(Level level, PipeAnchor.Click click) {
        var entity = level.getBlockEntity(click.clicked());
        if (entity instanceof FluidDeviceBlockEntity pipe) {
            int code = pipe.exchangerConnection();
            var id = ExchangerPipeConnection.id(code);
            if (id != null && ExchangerPipeConnection.face(code) == click.face())
                return ConnectionMarkers.Mark.exchanger(click.clicked(), click.face(), id);
        } else if (entity instanceof EquipmentShellBlockEntity shell) {
            return exchangerNozzle(shell, click.face());
        }
        return null;
    }

    /** The marked connection on {@code face} of a shell cell: an exchanger's with a bypass fitted, a desalter's or a utility unit's. */
    private static @Nullable ConnectionMarkers.Mark exchangerNozzle(EquipmentShellBlockEntity shell, Direction face) {
        var shape = shell.shape();
        if (!marked(shape)) return null;
        var nozzle = shell.nozzleFacing(face);
        if (nozzle == null) return null;
        var desalter = DesalterPlantPorts.of(shape, nozzle.role());
        if (desalter != null) return ConnectionMarkers.Mark.desalter(shell.getBlockPos(), face, desalter);
        var utility = UtilityPlantPorts.of(shape, nozzle.role());
        if (utility != null) return ConnectionMarkers.Mark.utility(shell.getBlockPos(), face, utility);
        var id = ExchangerPlantPorts.Id.of(nozzle.role());
        return id == null || ExchangerPlantPorts.fitted(shape, id) ? null
                : ConnectionMarkers.Mark.exchanger(shell.getBlockPos(), face, id);
    }

    /** Whether a shape's connections carry the shared marks ({@link ConnectionMarkers}) instead of the class squares. */
    private static boolean marked(@Nullable EquipmentShape shape) {
        return shape != null && (shape.exchangerBypass().fitted() || shape.kind() == EquipmentShape.Kind.DESALTER || UtilityPlantPorts.unit(shape) != null);
    }

    private static String humanize(String name) {
        var words = name.replace('_', ' ');
        return Character.toUpperCase(words.charAt(0)) + words.substring(1);
    }

    private static boolean connected(Level level, BlockPos shell, Direction face) {
        var at = shell.relative(face);
        var state = level.getBlockState(at);
        return state.getBlock() instanceof FluidDeviceBlock && state.getValue(FluidDeviceBlock.connection(face.getOpposite()));
    }

    /**
     * Marks the ports of the equipment around the player: assembly nozzles keep their GUI colour with a grey frame when
     * connected; other nozzles use their class colour, grey when connected. Re-shown from the client's port cells; at most
     * {@link #MAX_MARKS}, nearest first.
     */
    private static void ports(Level level, LocalPlayer player) {
        var marks = new ArrayList<Mark>();
        for (var shell : EquipmentShellBlockEntity.clientPortCells()) {
            if (shell.isRemoved() || shell.getLevel() != level || shell.shape() == null) continue;
            var at = shell.getBlockPos();
            double distance = at.getCenter().distanceToSqr(player.position());
            if (distance > PORT_RANGE * PORT_RANGE) continue;
            for (var face : Direction.values()) {
                if (marked(shell.shape())) {
                    var mark = exchangerNozzle(shell, face);
                    if (mark != null) marks.add(new Mark(at, face, null, distance, mark));
                } else {
                    var port = shell.port(face);
                    if (port != null) marks.add(new Mark(at, face, port.port(), distance, null));
                }
            }
        }
        for (var pipe : FluidDeviceBlockEntity.clientExchangerPorts()) {
            if (pipe.isRemoved() || pipe.getLevel() != level) continue;
            int code = pipe.exchangerConnection();
            var id = ExchangerPipeConnection.id(code);
            var face = ExchangerPipeConnection.face(code);
            if (id == null || face == null) continue;
            var at = pipe.getBlockPos();
            marks.add(new Mark(at, face, null, at.getCenter().distanceToSqr(player.position()),
                    ConnectionMarkers.Mark.exchanger(at, face, id)));
        }
        var labels = new ArrayList<ConnectionMarkers.Mark>();
        for (var mark : LineToolMarkers.nearest(marks,Mark::distance)) {
            if (mark.exchanger() != null) {
                ConnectionMarkers.draw(markers, "icheme:exchanger_port:", mark.exchanger());
                labels.add(mark.exchanger());
                continue;
            }
            var slot = "icheme:port:" + mark.cell.asLong() + ":" + mark.face.ordinal();
            var shell = level.getBlockEntity(mark.cell) instanceof EquipmentShellBlockEntity cell ? cell : null;
            boolean connected = connected(level, mark.cell, mark.face);
            int assemblyColour = shell == null ? -1 : AssemblyToolClient.colour(shell, mark.face);
            int colour = assemblyColour >= 0 ? assemblyColour : connected ? PortColours.CONNECTED : PortColours.of(mark.port);
            markers.box(slot, square(mark.cell, mark.face, faceCentre(mark.face), .3), colour);
            // A watched assembly's port: a frame round the square (AssemblyToolClient).
            int frame = shell == null ? -1 : AssemblyToolClient.frame(shell, mark.face);
            if (frame < 0 && assemblyColour >= 0 && connected) frame = PortColours.CONNECTED;
            if (frame < 0) continue;
            var framed = slot + ":frame";
            markers.box(framed, square(mark.cell, mark.face, faceCentre(mark.face), .4), frame);
        }
        exchangerMarks = List.copyOf(labels);
    }

    private record Mark(BlockPos cell, Direction face, @Nullable EquipmentShape.PortClass port,
                        double distance, @Nullable ConnectionMarkers.Mark exchanger) {
    }

    /**
     * Marks the open line ends around the player in yellow (plan 4.7), where a line laid to them joins: a square on each
     * open face of a pipe, and on each open face of a rack lane at the lane's point there; at most {@link #MAX_MARKS},
     * nearest first.
     */
    private static void openEnds(Level level, LocalPlayer player) {
        var ends = new ArrayList<End>();
        for (var pipe : FluidDeviceBlockEntity.clientOpenEnds()) {
            if (pipe.isRemoved() || pipe.getLevel() != level) continue;
            double distance = pipe.getBlockPos().getCenter().distanceToSqr(player.position());
            if (distance > PORT_RANGE * PORT_RANGE) continue;
            int open = pipe.openEnds();
            for (var face : Direction.values())
                if ((open >> face.ordinal() & 1) != 0) ends.add(new End(pipe.getBlockPos(), face, -1, faceCentre(face), PipeSizes.outside(pipe.bore()), distance));
        }
        for (var rack : PipeRackBlockEntity.clientRacks()) {
            if (rack.isRemoved() || rack.getLevel() != level) continue;
            double distance = rack.getBlockPos().getCenter().distanceToSqr(player.position());
            if (distance > PORT_RANGE * PORT_RANGE) continue;
            var lanes = rack.lanes();
            for (int i = 0; i < lanes.size(); i++) {
                int open = rack.openFaces(i);
                var lane = lanes.get(i);
                for (var face : Direction.values())
                    if ((open >> face.ordinal() & 1) != 0)
                        ends.add(new End(rack.getBlockPos(), face, lane.option(), RackGeometry.facePoint(rack.rack(), lane.drawn(0), face.ordinal()), lane.outside(), distance));
            }
        }
        for (var end : LineToolMarkers.nearest(ends,End::distance)) {
            var slot = "icheme:open:" + end.cell.asLong() + ":" + end.face.ordinal() + ":" + end.option;
            markers.box(slot, square(end.cell, end.face, end.point, Math.min(.45, end.outside / 2 + .04)), OPEN_COLOUR);
        }
    }

    /** An open end: its cell and face, the lane's option (-1 for a pipe), its point on the face (block-local), and its size. */
    private record End(BlockPos cell, Direction face, int option, double[] point, double outside, double distance) {
    }

    private static double[] faceCentre(Direction face) {
        return new double[]{.5 + .5 * face.getStepX(), .5 + .5 * face.getStepY(), .5 + .5 * face.getStepZ()};
    }

    /** While a rack is aimed, a small cube on each tier position no lane takes: where a new lane may go. */
    private static void freeSlots(Level level, @Nullable PipeAnchor.Click hit) {
        if (hit == null || !(level.getBlockEntity(hit.clicked()) instanceof PipeRackBlockEntity rack)) return;
        int position=0;for(var box:LayingToolAim.freeSlots(rack))markers.box("icheme:free_slot:"+position++,box,FREE_COLOUR);
    }

    /** A flat square {@code 2 half} blocks across on {@code face} of {@code cell}, centred at block-local {@code point} on that face. */
    private static AABB square(BlockPos cell, Direction face, double[] point, double half) {
        return LineToolMarkers.square(cell,face,point,half);
    }

    /**
     * The found route drawn translucent at the tool's size, as the pipe blocks it would place are drawn; before a click,
     * the slot aimed on a rack's tier, red where it is refused.
     */
    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        var mc = Minecraft.getInstance();
        if (mc.player == null || !holding(mc.player)) return;
        ConnectionMarkers.labels(event, exchangerMarks);
        var shown = start != null && plan != null && plan.refusal == null ? plan : null;
        var aimed = slot;
        if (shown == null && aimed == null) return;
        var sprite = mc.getModelManager().getAtlas(InventoryMenu.BLOCK_ATLAS).getSprite(PLATE);
        var camera = event.getCamera().getPosition();
        var pose = event.getPoseStack();
        var buffers = mc.renderBuffers().bufferSource();
        var consumer = buffers.getBuffer(TYPE);
        double outside = PipeSizes.outside(settingsDiameter(mc.player));
        int code = PipeSizes.code(outside), width = RackGeometry.width(PipeSizes.outsideOf(code));
        // A painted line's ghost shows its paint on the neutral plate sprite, as a vessel's ghost does; a bare one the ghost blue.
        int paint = PipeLayingToolItem.paint(held(mc.player));
        int colour = paint == Paint.BARE ? GHOST : Paint.tint(paint);
        if (aimed != null) ghost(consumer, pose, camera, sprite, aimed.cell, RackGeometry.lane(aimed.frame, aimed.lane), aimed.refused ? REFUSED_COLOUR : colour);
        var cells = shown == null ? List.<PipeRoute.Cell>of() : shown.route.cells();
        for (int i = 0; i < cells.size(); i++) {
            var cell = PipeAnchor.block(cells.get(i));
            int option = shown.route.options().get(i);
            int joints = shown.layout.cells().get(i).joints();
            List<Mesh.Polygon> polygons;
            // A lane is drawn where the rack will draw it, welded at every joint.
            if (option >= 0) {
                if (!(mc.level.getBlockEntity(cell) instanceof PipeRackBlockEntity rack)) continue;
                polygons = RackGeometry.lane(rack.frame(), new RackGeometry.Lane(option, width, shown.layout.cells().get(i).arms(), joints, code));
            } else {
                long faces = 0, offsets = 0;
                for (int face = 0; face < 6; face++) {
                    if ((joints >> face & 1) == 0) continue;
                    faces |= (long) code << 7 * face;
                    // A plain cell beside a lane is a transition pipe to the lane's off-centre point.
                    offsets=shown.layout.cells().get(i).points();
                }
                polygons = LineGeometry.polygons(new LineGeometry.Key(TopologyCompiler.Kind.PIPE, shown.layout.cells().get(i).facing(), joints, code, faces, 0, false, offsets));
            }
            ghost(consumer, pose, camera, sprite, cell, polygons, colour);
        }
        if (shown != null) for (var junction : shown.junctions)
            ghost(consumer, pose, camera, sprite, junction.cell, junction.polygons, GHOST, true);
        buffers.endBatch(TYPE);
    }

    /** One cell's polygons drawn translucent in {@code colour} on the plate sprite, at {@code cell}. */
    private static void ghost(VertexConsumer consumer, PoseStack pose, Vec3 camera, TextureAtlasSprite sprite, BlockPos cell, List<Mesh.Polygon> polygons, int colour) {
        ghost(consumer, pose, camera, sprite, cell, polygons, colour, false);
    }

    private static void ghost(VertexConsumer consumer, PoseStack pose, Vec3 camera, TextureAtlasSprite sprite, BlockPos cell, List<Mesh.Polygon> polygons, int colour, boolean overlay) {
        pose.pushPose();
        pose.translate(cell.getX() - camera.x, cell.getY() - camera.y, cell.getZ() - camera.z);
        if (overlay) {
            // Lift the existing host's preview off its opaque surface, keeping the branch visible without z-fighting.
            pose.translate(.5, .5, .5);
            pose.scale(1.005f, 1.005f, 1.005f);
            pose.translate(-.5, -.5, -.5);
        }
        var last = pose.last();
        for (var polygon : polygons) {
            double[] p = polygon.positions(), uv = polygon.uvs(), n = polygon.normals();
            // A fan of quads, as the chunk model bakes it; a last single triangle repeats its final vertex.
            for (int first = 1; first + 1 < polygon.size(); first += 2)
                for (int corner : new int[]{0, first, first + 1, Math.min(first + 2, polygon.size() - 1)})
                    consumer.addVertex(last, (float) p[3 * corner], (float) p[3 * corner + 1], (float) p[3 * corner + 2])
                            .setColor(colour >> 16 & 0xFF, colour >> 8 & 0xFF, colour & 0xFF, ALPHA)
                            .setUv(sprite.getU((float) uv[2 * corner]), sprite.getV((float) uv[2 * corner + 1]))
                            .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT)
                            .setNormal(last, (float) n[3 * corner], (float) n[3 * corner + 1], (float) n[3 * corner + 2]);
        }
        pose.popPose();
    }

    private static void say(LocalPlayer player, Component message) {
        player.displayClientMessage(message, true);
    }
}
