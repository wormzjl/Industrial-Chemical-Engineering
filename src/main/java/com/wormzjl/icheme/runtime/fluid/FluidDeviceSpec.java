package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler;
import java.util.*;

/**
 * Validated persisted initialization/boundary settings. Finite reservoir contents live only in the world ledger. A
 * reservoir's {@code volume} and {@code levelHeight} are its vessel's (a one-block tank's capacity over 1 m; a drum's
 * design volume over its height, batch 2026-10-15-custom-equipment-rendering), fixed once it is placed; {@code open}
 * whether it is open to the atmosphere under a floating roof ({@code PassiveNetwork.Inventory#open}, batch
 * 2026-10-21-floating-roof-tanks). {@code blanket} (batch 2026-11-11-gas-blanketing): the set pressure of a closed
 * vessel's gas blanketing valve, Pa absolute ({@code GasBlanket}); 0 for a device without one. {@code relief} (same
 * batch, the pressure safety valve): the set pressure of the device's pressure safety valve, Pa absolute, on a closed
 * vessel's relief port or on a pipe; 0 for a device without one. {@code reliefFace}: a pipe's valve's outlet face; null
 * for a vessel (its outlet is its relief port) and for a device without one. {@code breached} (batch
 * 2026-11-15-pollution-system, WP6b): a blast breached the vessel's wall; it stands open to the atmosphere
 * ({@link #vented}) until a repair kit closes it again. {@code open} stays what the vessel was built as. {@code ambient}
 * (batch 2026-11-15-fluid-interfaces, W2): this generator is the atmosphere, a gas intake: its charge is the ambient air
 * ({@code Air.wet}) and no player edits it; false for every other device. {@code metallurgy} (batch
 * 2026-11-16-fouling-corrosion, facts schema 29): the material of construction its wall corrodes as
 * ({@code science.integrity.Metallurgy}); {@code CARBON_STEEL} for every device until its structure names another. It
 * changes nothing the solver reads. {@code contents} (batch 2026-11-16-solute-reaction-system, WP2c, decision D-o): what a
 * generator's fluid carries of each tag, kg per kg of carrier by tag id and compound id ({@code Water} for the water); an
 * empty map states nothing (the node's tags stay the default profile), a tag id not in it keeps its default profile, and a
 * named tag's compound not in its map carries none. Read only by {@link #initialize} for a generator; an id the model does
 * not have is ignored.
 */
public record FluidDeviceSpec(double volume,double temperature,double pressure,double[] composition,SlurryFeed solids,double levelHeight,boolean open,com.wormzjl.icheme.science.fluid.network.VesselGeometry geometry, com.wormzjl.icheme.science.fluid.network.CoolingTower tower,double blanket,double relief,PhysicalFluidTopology.Direction reliefFace,boolean breached,boolean ambient,com.wormzjl.icheme.science.integrity.Metallurgy metallurgy,Map<String,Map<String,Double>> contents,double gridArea) {
    /** A device without a desalter's electric grids ({@code gridArea} 0), as every device was before the field existed (inside facts schema 37). */
    public FluidDeviceSpec(double volume,double temperature,double pressure,double[] composition,SlurryFeed solids,double levelHeight,boolean open,com.wormzjl.icheme.science.fluid.network.VesselGeometry geometry,com.wormzjl.icheme.science.fluid.network.CoolingTower tower,double blanket,double relief,PhysicalFluidTopology.Direction reliefFace,boolean breached,boolean ambient,com.wormzjl.icheme.science.integrity.Metallurgy metallurgy,Map<String,Map<String,Double>> contents){this(volume,temperature,pressure,composition,solids,levelHeight,open,geometry,tower,blanket,relief,reliefFace,breached,ambient,metallurgy,contents,0);}
    /** These settings with a desalter's grid plan area {@code value}, m² (batch 2026-11-16-solute-reaction-system, WP6 P2; 0: none). */
    public FluidDeviceSpec withGridArea(double value){return value==gridArea?this:new FluidDeviceSpec(volume,temperature,pressure,composition,solids,levelHeight,open,geometry,tower,blanket,relief,reliefFace,breached,ambient,metallurgy,contents,value);}
    /** A device whose fluid states no contents (an empty map), as every device was before the field existed (facts schema 37). */
    public FluidDeviceSpec(double volume,double temperature,double pressure,double[] composition,SlurryFeed solids,double levelHeight,boolean open,com.wormzjl.icheme.science.fluid.network.VesselGeometry geometry,com.wormzjl.icheme.science.fluid.network.CoolingTower tower,double blanket,double relief,PhysicalFluidTopology.Direction reliefFace,boolean breached,boolean ambient,com.wormzjl.icheme.science.integrity.Metallurgy metallurgy){this(volume,temperature,pressure,composition,solids,levelHeight,open,geometry,tower,blanket,relief,reliefFace,breached,ambient,metallurgy,Map.of());}
    /** These settings with the stated contents {@code value} (D-o; empty: none). */
    public FluidDeviceSpec withContents(Map<String,Map<String,Double>> value){return value.equals(contents)?this:new FluidDeviceSpec(volume,temperature,pressure,composition,solids,levelHeight,open,geometry,tower,blanket,relief,reliefFace,breached,ambient,metallurgy,value,gridArea);}
    /** A device of carbon steel, as every device was before the field existed (facts schema 29). */
    public FluidDeviceSpec(double volume,double temperature,double pressure,double[] composition,SlurryFeed solids,double levelHeight,boolean open,com.wormzjl.icheme.science.fluid.network.VesselGeometry geometry,com.wormzjl.icheme.science.fluid.network.CoolingTower tower,double blanket,double relief,PhysicalFluidTopology.Direction reliefFace,boolean breached,boolean ambient){this(volume,temperature,pressure,composition,solids,levelHeight,open,geometry,tower,blanket,relief,reliefFace,breached,ambient,com.wormzjl.icheme.science.integrity.Metallurgy.CARBON_STEEL);}
    /** These settings built of {@code value} (batch 2026-11-16-fouling-corrosion: a structure's material of construction). */
    public FluidDeviceSpec withMetallurgy(com.wormzjl.icheme.science.integrity.Metallurgy value){return value==metallurgy?this:new FluidDeviceSpec(volume,temperature,pressure,composition,solids,levelHeight,open,geometry,tower,blanket,relief,reliefFace,breached,ambient,value,contents,gridArea);}
    /** A device no blast has breached and that is not the atmosphere (both false), as every device was before the fields existed. */
    public FluidDeviceSpec(double volume,double temperature,double pressure,double[] composition,SlurryFeed solids,double levelHeight,boolean open,com.wormzjl.icheme.science.fluid.network.VesselGeometry geometry,com.wormzjl.icheme.science.fluid.network.CoolingTower tower,double blanket,double relief,PhysicalFluidTopology.Direction reliefFace){this(volume,temperature,pressure,composition,solids,levelHeight,open,geometry,tower,blanket,relief,reliefFace,false,false);}
    /** These settings with the wall breached ({@code value} true) or whole again. */
    public FluidDeviceSpec withBreached(boolean value){return value==breached?this:new FluidDeviceSpec(volume,temperature,pressure,composition,solids,levelHeight,open,geometry,tower,blanket,relief,reliefFace,value,ambient,metallurgy,contents,gridArea);}
    /**
     * Whether the vessel's inventory stands open to the atmosphere ({@code PassiveNetwork.Inventory#open}): built open, or
     * breached. Every place a registration's settings become a graph inventory reads this; a breached vessel carries no
     * gas blanket there ({@link #ventedBlanket}) and is never rigid.
     */
    public boolean vented(){return open||breached;}
    /** The blanketing valve's set pressure the graph inventory carries: none while the vessel is {@link #vented}. */
    public double ventedBlanket(){return vented()?0:blanket;}
    /** A device without a gas blanketing valve ({@code blanket} 0), as every device was before the field existed. */
    public FluidDeviceSpec(double volume,double temperature,double pressure,double[] composition,SlurryFeed solids,double levelHeight,boolean open,com.wormzjl.icheme.science.fluid.network.VesselGeometry geometry,com.wormzjl.icheme.science.fluid.network.CoolingTower tower){this(volume,temperature,pressure,composition,solids,levelHeight,open,geometry,tower,0);}
    /** A device without a pressure safety valve ({@code relief} 0), as every device was before the field existed. */
    public FluidDeviceSpec(double volume,double temperature,double pressure,double[] composition,SlurryFeed solids,double levelHeight,boolean open,com.wormzjl.icheme.science.fluid.network.VesselGeometry geometry,com.wormzjl.icheme.science.fluid.network.CoolingTower tower,double blanket){this(volume,temperature,pressure,composition,solids,levelHeight,open,geometry,tower,blanket,0,null);}
    public FluidDeviceSpec withTower(com.wormzjl.icheme.science.fluid.network.CoolingTower value) {return new FluidDeviceSpec(volume,temperature,pressure,composition,solids,levelHeight,open,geometry,value,blanket,relief,reliefFace,breached,ambient,metallurgy,contents,gridArea);}
    /** These settings with a gas blanketing valve set to {@code value} Pa absolute, or without one (0). */
    public FluidDeviceSpec withBlanket(double value){return value==blanket?this:new FluidDeviceSpec(volume,temperature,pressure,composition,solids,levelHeight,open,geometry,tower,value,relief,reliefFace,breached,ambient,metallurgy,contents,gridArea);}
    /** These settings with a pressure safety valve set to {@code value} Pa absolute, its outlet at {@code face} (a pipe's; null on a vessel), or without one (0, null). */
    /** These settings with both valves' set pressures at once (either 0 without that valve), the safety valve's outlet kept. */
    public FluidDeviceSpec withValves(double blanket,double relief){return blanket==this.blanket&&relief==this.relief?this:new FluidDeviceSpec(volume,temperature,pressure,composition,solids,levelHeight,open,geometry,tower,blanket,relief,relief>0?reliefFace:null,breached,ambient,metallurgy,contents,gridArea);}
    public FluidDeviceSpec withRelief(double value,PhysicalFluidTopology.Direction face){return value==relief&&face==reliefFace?this:new FluidDeviceSpec(volume,temperature,pressure,composition,solids,levelHeight,open,geometry,tower,blanket,value,face,breached,ambient,metallurgy,contents,gridArea);}
    public FluidDeviceSpec(double volume,double temperature,double pressure,double[] composition,SlurryFeed solids,double levelHeight,boolean open){this(volume,temperature,pressure,composition,solids,levelHeight,open,com.wormzjl.icheme.science.fluid.network.VesselGeometry.prism(volume,levelHeight),null);}
    public FluidDeviceSpec withGeometry(com.wormzjl.icheme.science.fluid.network.VesselGeometry geometry){return new FluidDeviceSpec(volume,temperature,pressure,composition,solids,levelHeight,open,geometry,tower,blanket,relief,reliefFace,breached,ambient,metallurgy,contents,gridArea);}
    /** These settings with the charge (temperature, pressure, composition) of a restate, every valve kept. */
    public FluidDeviceSpec withCharge(double temperature,double pressure,double[] composition){return new FluidDeviceSpec(volume,temperature,pressure,composition,solids,levelHeight,open,geometry,tower,blanket,relief,reliefFace,breached,ambient,metallurgy,contents,gridArea);}
    /**
     * A pressure safety valve's set pressure, Pa absolute (decision D3 of the plan): from 10 kPa over the game's ambient to
     * 10 MPa over it; 300 kPa over it when fitted.
     */
    public static final double MIN_RELIEF=com.wormzjl.icheme.science.fluid.solver.PhaseLayout.AMBIENT_PRESSURE+1e4,MAX_RELIEF=com.wormzjl.icheme.science.fluid.solver.PhaseLayout.AMBIENT_PRESSURE+1e7,DEFAULT_RELIEF=com.wormzjl.icheme.science.fluid.solver.PhaseLayout.AMBIENT_PRESSURE+3e5;
    /** Whether {@code value} Pa absolute is a set pressure a pressure safety valve on a device with these settings takes. */
    public boolean reliefTakes(double value){return reliefTakes(value,blanket);}
    /** Whether a safety valve takes the set pressure {@code value} beside a blanketing valve set to {@code blanket} (0: none). */
    public static boolean reliefTakes(double value,double blanket){return value>=MIN_RELIEF&&value<=MAX_RELIEF&&(!(blanket>0)||value>com.wormzjl.icheme.science.fluid.network.GasBlanket.ventPressure(blanket));}
    /** The largest vessel volume, m³ (a floating-roof tank 40 m across with 23 m of fill holds about 28,900 m³, owner
     * decision FR6), and the tallest level height, m. */
    /** A gas blanketing valve's set pressure, Pa absolute: from 5 kPa over the game's ambient to 10 bar over it; 20 kPa over it when fitted. */
    public static final double MIN_BLANKET=com.wormzjl.icheme.science.fluid.solver.PhaseLayout.AMBIENT_PRESSURE+5000,MAX_BLANKET=com.wormzjl.icheme.science.fluid.solver.PhaseLayout.AMBIENT_PRESSURE+1e6,DEFAULT_BLANKET=com.wormzjl.icheme.science.fluid.solver.PhaseLayout.AMBIENT_PRESSURE+20000;
    public static final double MAX_VOLUME=com.wormzjl.icheme.science.equipment.EquipmentShape.MAX_VOLUME,MAX_LEVEL_HEIGHT=128;
    public FluidDeviceSpec(double volume,double temperature,double pressure,double[] composition,SlurryFeed solids,double levelHeight){this(volume,temperature,pressure,composition,solids,levelHeight,false);}
    public FluidDeviceSpec(double volume,double temperature,double pressure,double[] composition){this(volume,temperature,pressure,composition,SlurryFeed.NONE);}
    public FluidDeviceSpec(double volume,double temperature,double pressure,double[] composition,SlurryFeed solids){this(volume,temperature,pressure,composition,solids,com.wormzjl.icheme.science.fluid.network.PassiveStepSolver.LEVEL_HEAD_HEIGHT);}
    public FluidDeviceSpec {
        Objects.requireNonNull(metallurgy);
        if(!(gridArea>=0)||!Double.isFinite(gridArea))throw new IllegalArgumentException("Invalid grid area");
        var stated=new TreeMap<String,Map<String,Double>>();
        for(var tag:contents.entrySet()) {
            var row=new TreeMap<String,Double>();
            for(var entry:tag.getValue().entrySet()) {
                if(entry.getKey().isBlank()||entry.getKey().length()>256||!Double.isFinite(entry.getValue())||entry.getValue()<0)throw new IllegalArgumentException("Invalid stated contents");
                row.put(entry.getKey(),entry.getValue());
            }
            if(tag.getKey().isBlank()||tag.getKey().length()>256)throw new IllegalArgumentException("Invalid stated contents");
            stated.put(tag.getKey(),Collections.unmodifiableMap(row));
        }
        contents=Collections.unmodifiableMap(stated);
        if(tower!=null&&(!open||Math.abs(tower.basinVolume()-volume)>1e-8*volume||levelHeight!=com.wormzjl.icheme.science.fluid.network.CoolingTower.BASIN_DEPTH))throw new IllegalArgumentException("A cooling tower needs its own open basin geometry");
        if(!(blanket>=0)||!Double.isFinite(blanket)||blanket>0&&(open||blanket<MIN_BLANKET||blanket>MAX_BLANKET))throw new IllegalArgumentException("Invalid gas blanket pressure");
        if(!(relief>=0)||!Double.isFinite(relief)||relief>0&&(open||!reliefTakes(relief,blanket))||relief==0&&reliefFace!=null)throw new IllegalArgumentException("Invalid relief set pressure");
        if(ambient&&(open||tower!=null||blanket>0||relief>0||solids.volumeFraction()>0))throw new IllegalArgumentException("The atmosphere is a plain gas boundary");
        Objects.requireNonNull(solids);Objects.requireNonNull(geometry);if(Math.abs(geometry.capacity()-volume)>volume*1e-8||Math.abs(geometry.height()-levelHeight)>levelHeight*1e-8)throw new IllegalArgumentException("Geometry differs from vessel capacity");composition=composition.clone();
        // Structural bounds only. The input box a setting must lie in is the property package's envelope, so it is checked
        // against the model (validate, initialize), not against constants here.
        if(!Double.isFinite(volume)||volume<=0||volume>MAX_VOLUME||!Double.isFinite(levelHeight)||levelHeight<=0||levelHeight>MAX_LEVEL_HEIGHT||!Double.isFinite(temperature)||!(temperature>0)||!Double.isFinite(pressure)||!(pressure>0)||(composition.length<1||composition.length>com.wormzjl.icheme.science.material.MaterialAxis.MAX_CONSERVED_COMPONENTS))throw new IllegalArgumentException("Device settings outside the fluid model's bounds");
        double sum=0;for(double amount:composition){if(!Double.isFinite(amount)||amount<0)throw new IllegalArgumentException("Invalid composition");sum+=amount;}
        if(!Double.isFinite(sum)||sum<=0)throw new IllegalArgumentException("Empty composition");
        if(Math.abs(sum-1)>1e-12)for(int i=0;i<composition.length;i++)composition[i]/=sum;
    }
    @Override public double[] composition(){return composition.clone();}
    public static FluidDeviceSpec nitrogen(){return nitrogen(com.wormzjl.icheme.science.material.MaterialRuntime.current());}
    public static FluidDeviceSpec water(){return water(com.wormzjl.icheme.science.material.MaterialRuntime.current());}
    public static FluidDeviceSpec nitrogen(com.wormzjl.icheme.science.material.MaterialCatalog catalog){return pure(catalog,"Nitrogen");}
    public static FluidDeviceSpec water(com.wormzjl.icheme.science.material.MaterialCatalog catalog){return pure(catalog,"Water");}
    private static FluidDeviceSpec pure(com.wormzjl.icheme.science.material.MaterialCatalog catalog,String id) {
        var ids=new ArrayList<>(catalog.conservedComponents(com.wormzjl.icheme.science.fluid.thermo.FluidMaterialCatalog.networkPackage(catalog)));
        var axis=new com.wormzjl.icheme.science.material.MaterialAxis(ids);double[] n=new double[axis.size()];n[axis.requireIndex(id)]=1;
        return new FluidDeviceSpec(1,298.15,101325,n);
    }
    /**
     * Refuses a void's or a generator's temperature and pressure outside the package envelope, when the player sets them
     * ({@link com.wormzjl.icheme.science.fluid.thermo.FluidDomain#requireInput}: an input box, plan decision 9, never
     * a hold of a state the network reaches by itself). A reservoir is placed empty (decision D54), and pipes and
     * actuators hold nothing.
     */
    public void validate(FluidThermodynamics model,TopologyCompiler.Kind kind) {
        if(tower!=null&&kind!=TopologyCompiler.Kind.RESERVOIR)throw new IllegalArgumentException("A cooling tower must be a reservoir");
        if(composition.length!=model.components().size())throw new IllegalArgumentException("Device composition differs from captured fluid axis");
        switch(kind) {
            case VOID,GENERATOR->model.domain().requireInput(temperature,pressure);
            default->{}
        }
    }
    /**
     * Whether {@code other} differs from these settings at most in the vessel's geometry (its volume, level height and
     * opening): the only edit a placed vessel takes, a layout refresh rebuilding it to another size (batch
     * 2026-10-26-backward-compat), which keeps what it holds. A breach and its repair (WP6b) are such edits too: they change
     * only {@code breached}.
     */
    public boolean sameCharge(FluidDeviceSpec other) {
        return temperature==other.temperature&&pressure==other.pressure&&Arrays.equals(composition,other.composition)&&solids.equals(other.solids);
    }
    /** Called for first activation, never to reconcile an already owned finite reservoir. */
    public PassiveNetwork.Reservoir initialize(PhysicalFluidTopology.Device device,FluidThermodynamics model,Runnable checkpoint) {
        validate(model,device.kind());
        var kind=switch(device.kind()) {case RESERVOIR->PassiveNetwork.NodeKind.RESERVOIR;case GENERATOR->PassiveNetwork.NodeKind.GENERATOR;case VOID->PassiveNetwork.NodeKind.VOID;default->throw new IllegalArgumentException("Pipes and actuators have no owned reservoir");};
        // Decision D54: a placed reservoir holds nothing; it fills from what its connections deliver.
        if(kind==PassiveNetwork.NodeKind.RESERVOIR){var n=PassiveNetwork.emptyVessel(device.id(),device.position().y(),volume,levelHeight,vented(),model);return new PassiveNetwork.Reservoir(n.id(),n.elevation(),n.state(),n.kind(),new PassiveNetwork.Inventory(volume,n.inventory().moles(),0,n.inventory().solids(),levelHeight,vented(),geometry,null,tower).withBlanket(ventedBlanket()).withRigid(device.bufferedBurner()&&!vented()));}
        FluidThermodynamics.State state;
        // C1 B (batch 2026-11-10-chimney): a sink open to the air stands at the atmosphere of its own height, whatever its spec says.
        if(kind==PassiveNetwork.NodeKind.VOID)state=model.initialNitrogenCharge(volume,temperature,device.atmospheric()?com.wormzjl.icheme.science.fluid.solver.PhaseLayout.atmosphere(device.position().y()):pressure,checkpoint);
        else {
            var n=composition.clone();var unit=model.flashTP(temperature,pressure,n,checkpoint);
            var stock=solids.unitMass(model.solids);double liquidVolume=unit.condensedVolume();
            if(solids.volumeFraction()>0&&liquidVolume==0)throw new IllegalArgumentException("A slurry generator needs a liquid carrier");
            double solidVolume=solids.volumeFraction()/(1-solids.volumeFraction())*liquidVolume;
            double factor=volume/(unit.volume()+solidVolume);for(int c=0;c<n.length;c++)n[c]*=factor;
            state=model.flashTP(temperature,pressure,n,checkpoint).withSolids(solidVolume==0?com.wormzjl.icheme.science.fluid.state.SolidInventory.EMPTY:stock.scale(solidVolume*factor/stock.volume()));
        }
        var inventory=new PassiveNetwork.Inventory(volume,com.wormzjl.icheme.science.fluid.solver.PhaseLayout.totalAmounts(state),state.internalEnergy(),state.solids());
        // D-o: a generator whose spec states contents holds them explicitly; a void holds none.
        if(kind==PassiveNetwork.NodeKind.GENERATOR&&!contents.isEmpty())inventory=inventory.withTags(stated(model,inventory.moles()));
        return new PassiveNetwork.Reservoir(device.id(),device.position().y(),state,kind,inventory);
    }
    /**
     * The tags of a stock of {@code moles} on {@code model}'s axis with these stated contents (D-o): a tag the map names
     * carries {@code content * moles * molar mass} on each compound (0 where its map lacks the compound), every other tag
     * its default profile. A tag id or a compound id the model does not have is ignored.
     */
    com.wormzjl.icheme.science.solute.TagSet stated(FluidThermodynamics model,double[] moles) {
        var axis=model.tagModel();var kg=axis.defaults(moles).kg();var ids=new ArrayList<>(model.compounds());ids.add(com.wormzjl.icheme.science.thermo.phase.CubicPhaseEvaluator.WATER);
        for(int t=0;t<axis.tagCount();t++) {
            var row=contents.get(axis.tags().get(t).id());if(row==null)continue;
            for(int c=0;c<moles.length;c++)kg[t][c]=row.getOrDefault(ids.get(c),0.0)*moles[c]*axis.molarMassAt(c);
        }
        return com.wormzjl.icheme.science.solute.TagSet.of(kg,moles.length);
    }
    @Override public boolean equals(Object value){return value instanceof FluidDeviceSpec other&&Objects.equals(tower,other.tower)&&blanket==other.blanket&&relief==other.relief&&reliefFace==other.reliefFace&&breached==other.breached&&ambient==other.ambient&&metallurgy==other.metallurgy&&gridArea==other.gridArea&&geometry.equals(other.geometry)&&volume==other.volume&&levelHeight==other.levelHeight&&open==other.open&&temperature==other.temperature&&pressure==other.pressure&&Arrays.equals(composition,other.composition)&&solids.equals(other.solids);}
    @Override public int hashCode(){return 31*Objects.hash(volume,levelHeight,open,temperature,pressure,solids,geometry,tower,blanket,relief,reliefFace,breached,ambient,metallurgy,gridArea)+Arrays.hashCode(composition);}
}
