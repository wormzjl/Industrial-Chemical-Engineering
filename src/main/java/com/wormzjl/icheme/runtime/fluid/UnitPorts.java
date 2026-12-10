package com.wormzjl.icheme.runtime.fluid;

/**
 * The identities of a cut unit's port nodes (steam generation batch, plan section 8a WP3 step 1; the arithmetic moved from
 * {@link DesalterCut}). A cut unit's vessel is no node of any island: each of its valved nozzles ends its line at one fixed
 * boundary node whose identity names the unit and the nozzle's slot, four slots a unit, and a fitted safety outlet at a
 * node of its own in a range apart. One identity range serves every kind of cut unit (the desalter, the boiler), since
 * their device identities differ.
 */
public final class UnitPorts {
    private UnitPorts(){}
    /** The slots a unit's nozzles take. */
    public static final int SLOTS=4;
    static final long BASE=Long.MIN_VALUE/128;
    static final long RELIEF_BASE=BASE/2;

    /**
     * The node of unit {@code device}'s nozzle in slot {@code slot}: its line's end ({@code far}). The unit's side
     * ({@code far} false) is no node of a unit; its identity stays reserved.
     */
    public static long identity(long device,int slot,boolean far){return BASE+8*device+2L*slot+(far?0:1);}
    /** The slot of the port node {@code node} names, or -1 for any other node (a unit has only far nodes). */
    public static int slot(long node) {
        if(node<BASE+8||node>=BASE/2)return -1;
        long x=node-BASE;if(x%2!=0)return -1;
        return (int)(x%8)/2;
    }
    /** The unit whose port node {@code node} is, or 0 for any other node. */
    public static long device(long node){return slot(node)<0?0:(node-BASE)/8;}
    /** A fitted safety outlet's boundary, separate from the unit's process accounts. */
    public static long reliefPort(long device){return RELIEF_BASE+device;}
    /** The unit owning this safety outlet boundary, or zero for another node. */
    public static long reliefOwner(long node){return node>RELIEF_BASE&&node<RELIEF_BASE/2?node-RELIEF_BASE:0;}
    /**
     * The unit's side of its safety outlet (batch 2026-12-09-boiler-revision, D4): no node, as a nozzle's unit side; its
     * identity keys what an outlet plan took (a boiler's RELIEF account), in a range of its own below the outlets'.
     */
    public static long reliefNear(long device){return RELIEF_BASE/2+device;}
    /** The unit whose process port or safety outlet {@code node} is, or zero for another node. */
    public static long owner(long node){long d=device(node);return d!=0?d:reliefOwner(node);}
}
