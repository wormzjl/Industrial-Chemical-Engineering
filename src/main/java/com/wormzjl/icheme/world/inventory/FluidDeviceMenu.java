package com.wormzjl.icheme.world.inventory;

import com.wormzjl.icheme.network.FluidNetwork;
import com.wormzjl.icheme.registry.ModMenus;
import com.wormzjl.icheme.runtime.fluid.Converters;
import com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority;
import com.wormzjl.icheme.runtime.fluid.FluidView;
import com.wormzjl.icheme.runtime.fluid.FluidPresentation;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.*;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;

/**
 * One bounded subscription, owned by the player's existing open-container lifetime. On the server the menu is a
 * consumer of its device's presentation bucket: construction registers it, then openMenu replays the cached
 * server snapshot after the opening packet. The engine delivers
 * its static and live payloads with the bucket. On the client it shows the last state delivered for the device
 * (from an earlier menu, if any) until its first bucket arrives.
 */
public final class FluidDeviceMenu extends AbstractContainerMenu {
    private final BlockPos position;
    private final long identity;
    private final boolean debug;
    /** How far from {@code position} the player may stand: {@link #REACH} for a block, more for a drum, whose node is one of many cells. */
    private final double reach;
    /** The reach the page has at the equipment (the server's menu only; the client's holds its reach): items move only within it. */
    private final double near;
    private final ServerPlayer serverPlayer;
    private static long commandSequence;
    private long firstOwnRevision=-1,lastOwnRevision=-1,lastCommand;
    private long draftRevision=-1;
    private FluidNetwork.Controls lastDraft;
    private Converters.Settings publishedConverter, submittedConverter;
    private long converterSequence;
    private FluidNetwork.MenuData clientData;
    private FluidNetwork.StaticData staticData;
    private boolean receivedLiveData;
    private final List<FluidPresentation.Reply> replies=new ArrayList<>();
    /** The client's menu: shows the last state delivered for this device, if this session has one, until its first bucket. */
    public FluidDeviceMenu(int id,Inventory inventory,RegistryFriendlyByteBuf buffer) {
        this(id,inventory,buffer.readBlockPos(),buffer.readLong(),buffer.readBoolean(),buffer.readDouble());
        clientData=FluidNetwork.lastDelivered(identity);
    }
    /** A one-block device's menu: valid within {@link #REACH} of the block. */
    public FluidDeviceMenu(int id,Inventory inventory,BlockPos position,long identity,boolean debug){this(id,inventory,position,identity,debug,REACH);}
    /** A device's menu valid within {@code reach} of {@code position}: a drum's reach grows with its size. */
    public FluidDeviceMenu(int id,Inventory inventory,BlockPos position,long identity,boolean debug,double reach){this(id,inventory,position,identity,debug,reach,reach);}
    /** A device's menu valid within {@code reach} of {@code position}, {@code near} its reach at the equipment (brief 14, 6.1). */
    public FluidDeviceMenu(int id,Inventory inventory,BlockPos position,long identity,boolean debug,double reach,double near) {
        super(ModMenus.FLUID_DEVICE.get(),id);this.position=position.immutable();this.identity=identity;this.debug=debug;this.reach=reach;this.near=near;serverPlayer=inventory.player instanceof ServerPlayer p?p:null;
        // Subscribe first; the block sends cached data after openMenu finishes installing this menu.
        if(serverPlayer!=null&&serverPlayer.server.isSameThread())FluidWorldAuthority.find(serverPlayer.server).ifPresent(world->world.subscribe(this));
    }
    public BlockPos position(){return position;}
    public long identity(){return identity;}
    public boolean debug(){return debug;}
    /** The reach of a one-block device. */
    public static final double REACH=8;
    /** The reach the page has at the equipment. */
    public double near(){return near;}
    /**
     * One reach rule for a page (batch 2026-12-01-control-system, brief 14, 6.1): it stays open while the player stands within
     * its own reach {@code near} of the equipment, or within {@link #REACH} of where they stood, {@code distance} away, when it
     * opened. A page opened by a click in the world so has at most {@link #REACH} more slack than its own reach.
     */
    public static double reach(double near,double distance){return Math.max(near,distance+REACH);}
    /** {@link #reach(double,double)} for {@code player} opening the page of the equipment at {@code position}. */
    public static double reach(double near,Player player,BlockPos position){return reach(near,Math.sqrt(player.distanceToSqr(position.getCenter())));}
    /** Whether a player {@code distance} from the equipment stands at it, within {@code near}: only there do items move. */
    public static boolean atEquipment(double near,double distance){return distance<=near;}
    /** {@link #atEquipment(double,double)} for {@code player} on this menu. */
    public boolean atEquipment(Player player){return atEquipment(near,Math.sqrt(player.distanceToSqr(position.getCenter())));}
    /** The refusal of an item action beyond {@link #near}. */
    public static final String AT_EQUIPMENT="Stand at the equipment to move items.";
    /** The server player this menu belongs to, or null on the client. */
    public ServerPlayer serverPlayer(){return serverPlayer;}
    public FluidNetwork.MenuData clientData(){return clientData;}
    /** Whether this menu has accepted a snapshot of its own, possibly replayed by the server. */
    public boolean receivedLiveData(){return receivedLiveData;}
    /** Client: the static payload of a bucket; the live payload that follows it is joined with it. */
    public void acceptStatic(FluidNetwork.StaticData data){staticData=data;}
    /** Client: the live snapshot of a bucket. */
    public void acceptLive(FluidNetwork.LiveData live) {
        if(staticData==null)return;
        var data=FluidNetwork.MenuData.of(staticData,live);clientData=data;receivedLiveData=true;FluidNetwork.remember(identity,data);
    }
    /** Client-thread request identity, shared across successive screens. */
    public long nextCommand(){return ++commandSequence;}
    /** A positive command ID is unique to this open menu's ordered request stream. */
    public boolean acceptsCommand(long command){
        if(command<=lastCommand)return command==0;
        lastCommand=command;
        return true;
    }
    public void acceptReplies(List<FluidPresentation.Reply> received){replies.addAll(received);}
    public List<FluidPresentation.Reply> takeReplies(){
        if(replies.isEmpty())return List.of();
        var received=List.copyOf(replies);
        replies.clear();
        return received;
    }
    /**
     * A reader can submit again from its last view while its own commands move the registration. An intervening edit
     * from another source ends that sequence, so an unrelated stale form cannot overwrite it.
     */
    public boolean acceptsRevision(long command,long requested,long current){
        return requested==current||command>0&&current==lastOwnRevision&&requested>=firstOwnRevision&&requested<current;
    }
    public void changedRevision(long previous,long current){
        if(previous!=lastOwnRevision)firstOwnRevision=previous;
        lastOwnRevision=current;
    }
    /** The form this menu last submitted from this published revision, including while it waits on a fence. */
    public FluidNetwork.Controls draftBaseline(long revision, FluidNetwork.Controls published) {
        return revision == draftRevision ? lastDraft : published;
    }
    public void rememberDraft(long revision, FluidNetwork.Controls controls) {
        draftRevision = revision;
        lastDraft = controls;
    }
    public void publishedConverter(FluidView.Converter view, List<FluidPresentation.Reply> outcomes) {
        if (view == null) return;
        publishedConverter = Converters.Settings.of(view);
        if (outcomes.stream().anyMatch(reply -> reply.command() == converterSequence
                && reply.state() != FluidPresentation.ReplyState.QUEUED)) submittedConverter = null;
    }
    public Converters.Settings converterBaseline(Converters.Settings current) {
        if (submittedConverter != null) return submittedConverter;
        return publishedConverter == null ? current : publishedConverter;
    }
    public void submittedConverter(long command, Converters.Settings settings) {
        converterSequence = command;
        submittedConverter = settings;
    }
    @Override public boolean stillValid(Player player) {
        var level=player.level();return level.hasChunkAt(position)&&player.distanceToSqr(position.getX()+.5,position.getY()+.5,position.getZ()+.5)<=reach*reach
                &&level.getBlockEntity(position) instanceof FluidView.Receiver receiver&&receiver.fluidIdentity()==identity;
    }
    @Override public ItemStack quickMoveStack(Player player,int index){return ItemStack.EMPTY;}
    /** Closing ends the subscription; a menu that is simply abandoned is dropped at its next bucket. */
    @Override public void removed(Player player) {
        super.removed(player);
        if(serverPlayer!=null&&serverPlayer.server.isSameThread())FluidWorldAuthority.find(serverPlayer.server).ifPresent(world->world.unsubscribe(this));
    }
}
