package com.wormzjl.icheme.science.equipment;

import com.wormzjl.icheme.science.math.DeterministicMath;

import java.util.ArrayList;
import java.util.List;
import static com.wormzjl.icheme.science.equipment.Mesh.*;

/**
 * The pipe valves' castings, in the block's unit cell: the check valve (compact flanged casting with one word-free axial
 * band of flow arrows), the shutoff valve (full-port ball-valve silhouette: cast body, split joint, bonnet and quarter-turn
 * safety-yellow lever) and the pressure-control valve (flanged globe casting, bolted bonnet, exposed stem and yoke and a
 * full-height diaphragm actuator). An accessory casting sits on its host pipe with an open bore; a placed valve block
 * draws its own flanged arms instead.
 */
public final class ValveGeometry {
    private static final double[] CENTRE={.5,.5,.5};
    private ValveGeometry(){}

    /**
     * A casting's radius on a line of outside {@code od}: {@code k} od plus {@code offset}, at least {@code least}; within the
     * block ({@code most}) up to a nozzle's largest line, uncut above it (owner 2026-11-28: accessories may pass the block).
     */
    private static double casting(double od,double least,double k,double offset,double most){
        double r=Math.max(least,k*od+offset);return od>PipeSizes.MAX_OUTSIDE+1e-9?r:Math.min(most,r);
    }

    /** The check valve; its arrows paint the casting's axial facets. */
    public static List<Polygon> check(LineGeometry.Key key,boolean accessory) { return check(key,accessory,RenderDetail.NORMAL); }
    public static List<Polygon> check(LineGeometry.Key key,boolean accessory,RenderDetail detail) {
        var mesh=new Mesh(detail);double od=PipeSizes.outsideOf(key.outside());
        if(accessory)od=Math.max(.40,od);
        int axis=key.facing()&~1,sides=Math.max(16,PipeSizes.sides(od));
        double radius=casting(od,.065,.64,0,.485),half=Math.min(.27,Math.max(.085,.48*od));
        double[] run=LineGeometry.step(axis|1),up=axis==0?new double[]{0,0,-1}:new double[]{0,1,0};
        var body=new Frame(CENTRE,run,up);
        mesh.prism(body,radius,-.72*half,.72*half,sides,Material.FLANGE);
        mesh.frustum(body,.82*radius,radius,-half,-.72*half,sides,Material.FLANGE);
        mesh.frustum(body,radius,.82*radius,.72*half,half,sides,Material.FLANGE);
        double aperture=accessory?Math.min(.43*od,.75*radius):0;
        for(int sign:new int[]{-1,1})mesh.annulus(body,aperture,.82*radius,sign*half,sides,sign,Material.FLANGE);
        if(aperture>0)mesh.bore(body,aperture,-half,half,sides,Material.PIPE);
        mesh.hoop(body,radius,radius+.001,-.62*half,-.58*half,sides,Material.OPENING);
        double bolt=Math.min(.025,Math.max(.006,.05*od));
        for(int sign:new int[]{-1,1})for(int i=0;i<4;i++)
            mesh.nut(new Frame(body.at(Math.PI/4+i*Math.PI/2,.90*radius,sign*half),new double[]{sign*run[0],sign*run[1],sign*run[2]},up),bolt,0,bolt,6,Material.BOLT);
        if(!accessory)arms(mesh,key,half,od,sides);
        var out=new ArrayList<>(LineGeometry.kept(mesh,key));
        boolean positive=(key.facing()&1)!=0;
        out.addAll(PortMarkings.fitting(out,key.facing(),(positive?-.45:-.62)*half,(positive?.62:.45)*half));
        return List.copyOf(out);
    }

    /** The shutoff valve. Pure geometry; the open flag changes only the lever, never pipe diameter or collision. */
    public static List<Polygon> shutoff(LineGeometry.Key key,boolean open,boolean accessory) { return shutoff(key,open,accessory,RenderDetail.NORMAL); }
    public static List<Polygon> shutoff(LineGeometry.Key key,boolean open,boolean accessory,RenderDetail detail){return shutoff(key,open,accessory,detail,true);}
    /**
     * The shutoff valve, with its lever ({@code lever}) or without it: a hand turning the valve ({@code client.ValveTurns})
     * draws the lever apart, {@link #shutoffLever} turned about {@link #shutoffStem} through {@link #shutoffPivot}.
     */
    public static List<Polygon> shutoff(LineGeometry.Key key,boolean open,boolean accessory,RenderDetail detail,boolean lever) {
        var mesh=new Mesh(detail);double od=PipeSizes.outsideOf(key.outside());
        shutoffBody(mesh,key,accessory);
        if(lever)lever(mesh,key,open);
        if(!accessory)arms(mesh,key,shutoffHalf(od),od,Math.max(16,PipeSizes.sides(od)));
        return LineGeometry.overhanging(mesh);
    }

    /** The shutoff valve's ball body with its bonnet, without lever and line. */
    private static void shutoffBody(Mesh mesh,LineGeometry.Key key,boolean accessory) {
        double od=PipeSizes.outsideOf(key.outside());
        int axis=key.facing()&~1,sides=Math.max(16,PipeSizes.sides(od));
        double radius=shutoffRadius(od),half=shutoffHalf(od);
        double[] run=LineGeometry.step(axis|1),stem=axis==0?new double[]{0,0,-1}:new double[]{0,1,0};
        var body=new Frame(CENTRE,run,stem);
        mesh.prism(body,radius,-.78*half,.78*half,sides,Material.FLANGE);
        mesh.frustum(body,.88*radius,radius,-half,-.78*half,sides,Material.FLANGE);
        mesh.frustum(body,radius,.88*radius,.78*half,half,sides,Material.FLANGE);
        double aperture=accessory?Math.min(.46*od,.82*radius):0;
        mesh.annulus(body,aperture,.88*radius,-half,sides,-1,Material.FLANGE);
        mesh.annulus(body,aperture,.88*radius,half,sides,1,Material.FLANGE);
        if(aperture>0)mesh.bore(body,aperture,-half,half,sides,Material.PIPE);
        mesh.hoop(body,radius,radius+.002,-.015*half,.015*half,sides,Material.OPENING);
        double bolt=Math.min(.03,Math.max(.008,.065*od));
        for(int sign:new int[]{-1,1})for(int i=0;i<4;i++) {
            var cap=new Frame(body.at(Math.PI/4+i*Math.PI/2,.90*radius,sign*half),new double[]{sign*run[0],sign*run[1],sign*run[2]},stem);
            mesh.nut(cap,bolt,0,1.2*bolt,6,Material.BOLT);
        }
        var bonnet=new Frame(CENTRE,stem,run);double neck=Math.max(.016,.12*od),rise=Math.max(.055,.17*od);
        mesh.cylinder(bonnet,1.65*neck,.80*radius,radius+.30*rise,12,Material.FLANGE);
        mesh.cylinder(bonnet,neck,radius,radius+rise,12,Material.BOLT);
        mesh.cylinder(bonnet,1.35*neck,radius+.50*rise,radius+.66*rise,6,Material.BOLT);
    }

    /** The shutoff valve's lever alone, open (along the run), block-local: what a turn rotates about the stem. */
    public static List<Polygon> shutoffLever(LineGeometry.Key key,RenderDetail detail){var mesh=new Mesh(detail);lever(mesh,key,true);return LineGeometry.overhanging(mesh);}
    /** The shutoff valve's stem direction, a unit axis: the lever turns about it, a quarter turn from open to closed. */
    public static double[] shutoffStem(LineGeometry.Key key){return (key.facing()&~1)==0?new double[]{0,0,-1}:new double[]{0,1,0};}
    /** The point the lever turns about, block-local: the stem's top, where the lever's hub sits. */
    public static double[] shutoffPivot(LineGeometry.Key key){double[] stem=shutoffStem(key);double reach=shutoffRadius(PipeSizes.outsideOf(key.outside()))+shutoffRise(PipeSizes.outsideOf(key.outside()));return plus(CENTRE,scale(stem,reach));}
    static double shutoffRadius(double od){return casting(od,.065,.64,0,.495);}
    /** The shutoff valve's body's half length along the run, m. */
    static double shutoffHalf(double od){return Math.min(.31,Math.max(.085,.55*od));}
    private static double shutoffRise(double od){return Math.max(.055,.17*od);}

    /**
     * The automated shutoff valve (batch 2026-11-15-fluid-interfaces, W7; redrawn in batch 2026-12-01-equipment-visual-refinements,
     * owner: "Automated shutoff valve needs a better model, check actual reference first"). The package of an automated on/off
     * ball valve, from vendor catalogues and the interface standards (ISO 5211 valve to actuator, VDI/VDE 3845 "NAMUR" actuator
     * to pilot valve and switch box): the shutoff valve's ball body without its lever; an open mounting bracket on its stem,
     * the shaft coupling seen through it; the pneumatic actuator lying along the run: on a line under 0.3 m a rack-and-pinion
     * body (a chamfered square extrusion, bolted square end caps), from 0.3 m (12") the scotch-yoke form of large shutdown
     * valves (the yoke housing, a long spring can on one side, the air cylinder on its tie rods on the other); the limit switch
     * box on its drive shaft with the safety-yellow position dome; the solenoid pilot valve flanged to the actuator's side, its
     * coil carrying the data cable's entry ({@link #actuatedSocket}); on the scotch yoke its air tube to the cylinder's end. No moving part: open
     * or closed is the valve's control, read on its page.
     */
    public static List<Polygon> actuated(LineGeometry.Key key,boolean accessory){return actuated(key,accessory,RenderDetail.NORMAL);}
    public static List<Polygon> actuated(LineGeometry.Key key,boolean accessory,RenderDetail detail) {
        var out=new ArrayList<>(shutoff(key,true,accessory,detail,false));
        var mesh=new Mesh(detail);
        actuator(mesh,key);
        out.addAll(LineGeometry.overhanging(mesh));
        return List.copyOf(out);
    }
    /**
     * The automated shutoff valve on an equipment's own line along x, {@code od} across: the ball body and its package as
     * {@link #actuated} draws them, the stem up, centred at {@code c} in the mesh's frame. The caller draws the line and its
     * flanges.
     */
    static void automated(Mesh mesh,double[] c,double od) {
        var key=new LineGeometry.Key(com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind.PIPE,5,0,PipeSizes.code(od),0,0,false);
        var was=mesh.transform();
        mesh.transform(was.after(new Transform(Transform.IDENTITY.matrix(),sub(c,CENTRE))));
        shutoffBody(mesh.pipework(),key,false);
        actuator(mesh,key);
        mesh.transform(was);
    }
    /** The bracket, the actuator, the switch box and the pilot valve on the stem of {@code key}'s valve. */
    private static void actuator(Mesh mesh,LineGeometry.Key key) {
        var a=Actuator.of(key);double ar=a.radius;var side=cross(a.run,a.stem);
        // The bracket: a bottom and a top plate on two legs across the run, open to both sides; the coupling inside.
        double bh=.55*ar,t=Math.max(.006,.08*bh),b0=a.top,b1=a.top+a.bracket;
        slab(mesh,a,b0,b0+t,-bh,bh,-bh,bh,Material.STEELWORK);
        slab(mesh,a,b1-t,b1,-bh,bh,-bh,bh,Material.STEELWORK);
        for(int sign:new int[]{-1,1})slab(mesh,a,b0+t,b1-t,sign*(bh-t),sign*bh,-bh,bh,Material.STEELWORK);
        mesh.cylinder(new Frame(CENTRE,a.stem,a.run),.32*bh,b0+t,b1-t,8,Material.SHAFT);
        if(a.yoke)scotchYoke(mesh,a);else rackAndPinion(mesh,a);
        // The limit switch box on the drive shaft: die cast, its lid on top, a nameplate and a blanking plug on the faces
        // across the run; the position indicator on the lid, its beacon (yellow open, red closed) on a graphite ring and the
        // pointer on its crown along the run.
        double base=a.lift+ar;
        slab(mesh,a,base,base+.06*ar,-.12*ar,.12*ar,-.12*ar,.12*ar,Material.BOLT);
        covered(mesh,a,base+.06*ar,base+.5*ar,-.5*ar,.5*ar,-.42*ar,.42*ar,Material.SWITCH_BOX_SIDE,new double[][]{a.stem,a.run,scale(a.run,-1),side,scale(side,-1)},
                new double[][]{a.run,a.stem,a.stem,a.stem,a.stem},new Material[]{Material.SWITCH_BOX_LID,Material.SWITCH_BOX_SIDE,Material.SWITCH_BOX_SIDE,Material.SWITCH_BOX_FRONT,Material.SWITCH_BOX_FRONT});
        var up=new Frame(plus(CENTRE,scale(a.stem,base+.5*ar)),a.stem,a.run);
        mesh.band(up,.3*ar,.3*ar,0,.035*ar,12,Material.ACTUATOR_CASTING);
        mesh.band(up,.3*ar,.3*ar,.035*ar,.12*ar,12,Material.POSITION_DOME);
        mesh.band(up,.3*ar,.2*ar,.12*ar,.2*ar,12,Material.POSITION_DOME);
        mesh.disc(up,.2*ar,.2*ar,12,1,Material.POSITION_DOME_TOP);
        // The solenoid pilot valve: its NAMUR block on the actuator's side face, its coil outside it; the data gland sits on the
        // coil's face (actuatedSocket). The coil is never under 0.1 m square, the gland's seat; the block just frames it.
        double s0=a.solenoidSide,s1=s0+.45*a.depth,s2=s0+a.depth,run=a.solenoidRun;
        double blockRun=solenoidHalfRun(ar),coilRun=Math.max(.05,.22*ar),coilUp=Math.max(.05,.3*ar),blockUp=Math.max(coilUp+.005,.38*ar);
        slab(mesh,a,a.lift-blockUp,a.lift+blockUp,run-blockRun,run+blockRun,s0,s1,Material.SOLENOID_BODY);
        covered(mesh,a,a.lift-coilUp,a.lift+coilUp,run-coilRun,run+coilRun,s1,s2,Material.SOLENOID_COIL,new double[][]{a.stem,scale(a.stem,-1),a.run,scale(a.run,-1)},
                new double[][]{side,side,a.stem,a.stem},new Material[]{Material.SOLENOID_COIL,Material.SOLENOID_COIL,Material.SOLENOID_COIL,Material.SOLENOID_COIL});
        // A rack-and-pinion takes its air through the NAMUR face, no tube. A scotch yoke's tube leaves inside its housing and
        // runs along the air cylinder, between it and its tie rods, to its end plate.
        if(a.yoke) {
            double tube=Math.max(.006,.06*ar),tubeUp=a.lift+.28*ar,from=run-blockRun,end=-(.6*ar+1.3*ar);
            var p=plus(CENTRE,plus(scale(a.stem,tubeUp),plus(scale(a.run,from),scale(side,.76*ar))));
            var q=plus(CENTRE,plus(scale(a.stem,tubeUp),plus(scale(a.run,end),scale(side,.76*ar))));
            mesh.bar(p,q,2*tube,a.stem,Material.INSTRUMENT_STEEL);
        }
    }
    /** A rack-and-pinion actuator's end cap thickness, m: about a sixth of its section, as cast caps are. */
    private static double rackCap(double ar){return Math.max(.015,.16*ar);}
    /** A rack-and-pinion actuator: a chamfered square body along the run, a bolted square end cap at each end. */
    private static void rackAndPinion(Mesh mesh,Actuator a) {
        double ar=a.radius,al=a.half,cap=rackCap(ar);var centre=plus(CENTRE,scale(a.stem,a.lift));
        var side=cross(a.run,a.stem);double c=DeterministicMath.cos(Math.PI/8),s=DeterministicMath.sin(Math.PI/8);
        var ref=new double[]{c*a.stem[0]+s*side[0],c*a.stem[1]+s*side[1],c*a.stem[2]+s*side[2]};
        // The body's sprite goes once round its eight faces (a sensor groove on each main face, the nameplate away from the
        // solenoid) and once along it; the cast caps carry their screws and travel stop in their own sprite.
        mesh.band(new Frame(centre,a.run,ref),ar/c,ar/c,-(al-cap),al-cap,8,Material.ACTUATOR_BODY);
        for(int sign:new int[]{-1,1})
            covered(mesh,a,a.lift-1.06*ar,a.lift+1.06*ar,sign*(al-cap),sign*al,-1.06*ar,1.06*ar,Material.ACTUATOR_CASTING,
                    new double[][]{scale(a.run,sign)},new double[][]{a.stem},new Material[]{Material.ACTUATOR_CAP});
        mesh.cylinder(new Frame(centre,a.stem,a.run),.12*ar,ar,ar+.06*ar,8,Material.BOLT);
    }
    /**
     * A scotch-yoke actuator: the yoke housing on the stem, the spring can along the run on one side (as long as both
     * others), the air cylinder on the other with its end plate on four tie rods.
     */
    private static void scotchYoke(Mesh mesh,Actuator a) {
        double ar=a.radius,hb=.6*ar,cap=Math.max(.012,.08*ar);var centre=plus(CENTRE,scale(a.stem,a.lift));var side=cross(a.run,a.stem);
        slab(mesh,a,a.lift-ar,a.lift+ar,-hb,hb,-ar,ar,Material.ACTUATOR_COAT);
        var along=new Frame(centre,a.run,a.stem);int n=Math.max(12,PipeSizes.sides(2*ar));
        double spring=hb+2*ar,cylinder=hb+1.3*ar;
        mesh.band(along,.9*ar,.9*ar,hb,spring,n,Material.ACTUATOR_CAN);
        mesh.ring(along,0,.96*ar,spring-cap,spring,n,3,Material.ACTUATOR_CASTING);
        mesh.band(along,.7*ar,.7*ar,-cylinder,-hb,n,Material.ACTUATOR_CAN);
        slab(mesh,a,a.lift-.8*ar,a.lift+.8*ar,-cylinder-cap,-cylinder,-.8*ar,.8*ar,Material.ACTUATOR_CASTING);
        slab(mesh,a,a.lift-.8*ar,a.lift+.8*ar,-hb-cap,-hb,-.8*ar,.8*ar,Material.ACTUATOR_CASTING);
        for(int i=0;i<4;i++) {
            double u=(i&1)==0?-.66*ar:.66*ar,v=(i&2)==0?-.66*ar:.66*ar;
            var rod=plus(centre,plus(scale(a.stem,u),scale(side,v)));
            mesh.cylinder(new Frame(rod,a.run,a.stem),Math.max(.006,.05*ar),-cylinder-cap-.02,-hb,6,Material.BOLT);
        }
        mesh.cylinder(new Frame(centre,a.stem,a.run),.12*ar,ar,ar+.06*ar,8,Material.BOLT);
    }
    /** The automated shutoff valve's cable entry: the solenoid coil's outward face, across the run. */
    public static SocketGeometry.Socket actuatedSocket(LineGeometry.Key key) {
        var a=Actuator.of(key);var side=cross(a.run,a.stem);
        var q=plus(CENTRE,plus(scale(a.stem,a.lift),plus(scale(side,a.solenoidSide+a.depth+.005),scale(a.run,a.solenoidRun))));
        return new SocketGeometry.Socket(q[0],q[1],q[2],EquipmentServices.face(side),false);
    }
    /** The solenoid block's half length along the run, m: a NAMUR pilot valve is at least 0.14 m long, whatever the actuator. */
    private static double solenoidHalfRun(double ar){return Math.max(.07,.3*ar);}
    /** Lines from this outside diameter (12") take the scotch-yoke actuator of large shutdown valves, m. */
    static final double SCOTCH_YOKE = .3;
    /**
     * The actuator's place and size, sized from the line: {@code top} the bracket's foot on the stem, {@code bracket} its
     * height, {@code lift} the actuator's axis over the line's, {@code radius} its half section, {@code half} its half length
     * along the run (the scotch yoke's air cylinder end), {@code depth} the solenoid's reach, {@code solenoidRun} and
     * {@code solenoidSide} the solenoid's station along the run and its seat across it.
     */
    private record Actuator(double[] run,double[] stem,double top,double bracket,double lift,double radius,double half,double depth,boolean yoke,double solenoidRun,double solenoidSide) {
        static Actuator of(LineGeometry.Key key) {
            double od=PipeSizes.outsideOf(key.outside()),radius=shutoffRadius(od),top=radius+shutoffRise(od);
            double[] run=LineGeometry.step((key.facing()&~1)|1),stem=shutoffStem(key);
            double ar=Math.min(.3,Math.max(.05,.7*radius)),bracket=Math.max(.06,.35*radius),depth=Math.max(.07,.45*ar);
            boolean yoke=od>=SCOTCH_YOKE-1e-9;
            double al=yoke?.6*ar+1.3*ar+Math.max(.012,.08*ar):Math.min(.45,Math.max(.12,1.8*radius));
            // A rack-and-pinion's solenoid stands between its end caps.
            double station=yoke?0:Math.min(.45*al,al-rackCap(ar)-solenoidHalfRun(ar));
            return new Actuator(run,stem,top,bracket,top+bracket+ar,ar,al,depth,yoke,station,ar);
        }
    }
    /**
     * {@link #slab} with the faces looking along {@code faces} drawn as fitted covers ({@link Mesh#fitted}), each upright along
     * its {@code ups} entry; the other faces tiled with {@code material}.
     */
    private static void covered(Mesh mesh,Actuator a,double s0,double s1,double r0,double r1,double c0,double c1,Material material,double[][] faces,double[][] ups,Material[] covers) {
        var side=cross(a.run,a.stem);double[] half={Math.abs(s1-s0)/2,Math.abs(r1-r0)/2,Math.abs(c1-c0)/2};
        var middle=plus(CENTRE,plus(scale(a.stem,(s0+s1)/2),plus(scale(a.run,(r0+r1)/2),scale(side,(c0+c1)/2))));
        int mask=ALL_FACES;
        for(int k=0;k<faces.length;k++) {
            double[] d=faces[k],v=ups[k],u=cross(v,d);
            mask&=~(1<<worldFace(d));
            mesh.fitted(plus(middle,scale(d,extent(a,side,half,d))),d,u,v,extent(a,side,half,u),extent(a,side,half,v),covers[k]);
        }
        double[] lo=new double[3],hi=new double[3];
        for(int i=0;i<3;i++) {
            double x0=CENTRE[i]+a.stem[i]*s0+a.run[i]*r0+side[i]*c0,x1=CENTRE[i]+a.stem[i]*s1+a.run[i]*r1+side[i]*c1;
            lo[i]=Math.min(x0,x1);hi[i]=Math.max(x0,x1);
        }
        mesh.box(lo,hi,mask,material);
    }
    /** The slab's half extent along the unit axis {@code d} (one of the actuator's axes, either way). */
    private static double extent(Actuator a,double[] side,double[] half,double[] d){return Math.abs(d[0]*a.stem[0]+d[1]*a.stem[1]+d[2]*a.stem[2])*half[0]+Math.abs(d[0]*a.run[0]+d[1]*a.run[1]+d[2]*a.run[2])*half[1]+Math.abs(d[0]*side[0]+d[1]*side[1]+d[2]*side[2])*half[2];}
    /** The box face bit (-x, +x, -y, +y, -z, +z) looking along the axis-aligned unit {@code d}. */
    private static int worldFace(double[] d){int axis=Math.abs(d[0])>.5?0:Math.abs(d[1])>.5?1:2;return 2*axis+(d[axis]>0?1:0);}
    /** An axis-aligned box from {@code s0} to {@code s1} along the stem, {@code r0} to {@code r1} along the run and {@code c0} to {@code c1} across it. */
    private static void slab(Mesh mesh,Actuator a,double s0,double s1,double r0,double r1,double c0,double c1,Material material) {
        var side=cross(a.run,a.stem);double[] lo=new double[3],hi=new double[3];
        for(int i=0;i<3;i++) {
            double x0=CENTRE[i]+a.stem[i]*s0+a.run[i]*r0+side[i]*c0,x1=CENTRE[i]+a.stem[i]*s1+a.run[i]*r1+side[i]*c1;
            lo[i]=Math.min(x0,x1);hi[i]=Math.max(x0,x1);
        }
        mesh.box(lo,hi,ALL_FACES,material);
    }

    /** The quarter-turn lever on its hub at the stem's top; open lies along the run, closed across it (stem x run). */
    private static void lever(Mesh mesh,LineGeometry.Key key,boolean open) {
        double od=PipeSizes.outsideOf(key.outside());
        int axis=key.facing()&~1;
        double radius=shutoffRadius(od),neck=Math.max(.016,.12*od),rise=shutoffRise(od);
        double[] run=LineGeometry.step(axis|1),stem=shutoffStem(key);
        var bonnet=new Frame(CENTRE,stem,run);
        double length=Math.min(.95,Math.max(.36,1.10*od)),width=Math.max(.065,Math.min(.19,.24*od)),thickness=Math.max(.035,.085*od);
        var pivot=bonnet.along(radius+rise);double[] lever=open?run:cross(stem,run);
        bar(mesh,pivot,lever,stem,1.35*width,1.15*thickness,-.28*length,.12*length,BOTH_ENDS,Material.FLANGE);
        // Buried shaft/grip ends have no face: only the outer cap closes the tip, avoiding coplanar paint/metal.
        bar(mesh,pivot,lever,stem,width,thickness,0,.54*length,START,Material.FLANGE);
        var rib=pivot.clone();for(int i=0;i<3;i++)rib[i]-=.65*thickness*stem[i];
        bar(mesh,rib,lever,stem,.48*width,.65*thickness,-.10*length,.65*length,BOTH_ENDS,Material.STEELWORK);
        bar(mesh,pivot,lever,stem,1.28*width,1.50*thickness,.48*length,.96*length,START,Material.GUARD);
        bar(mesh,pivot,lever,stem,1.30*width,1.55*thickness,.94*length,length,BOTH_ENDS,Material.BOLT);
        mesh.cylinder(new Frame(pivot,stem,run),Math.max(1.35*neck,.55*width),-thickness,1.05*thickness,6,Material.BOLT);
    }

    /** The pressure-control valve; its arrows paint the casting's diagonal facets, clear of the bonnet. */
    public static List<Polygon> pressure(LineGeometry.Key key,boolean accessory) { return pressure(key,accessory,RenderDetail.NORMAL); }
    public static List<Polygon> pressure(LineGeometry.Key key,boolean accessory,RenderDetail detail) {
        var mesh=new Mesh(detail);pressureBody(mesh,key,accessory);
        double half=pressureHalf(PipeSizes.outsideOf(key.outside()));
        var arrows=PortMarkings.fitting(LineGeometry.kept(mesh,key),key.facing(),-.42*half,.42*half,Math.PI/4);
        pressureTop(mesh,key,accessory,Material.VALVE_POSITIONER_COVER);var out=new ArrayList<>(LineGeometry.overhanging(mesh));out.addAll(arrows);
        return List.copyOf(out);
    }
    /** A placed pressure-control valve block's casting, into the line's mesh. */
    static void pressure(Mesh mesh,LineGeometry.Key key){pressureBody(mesh,key,false);pressureTop(mesh,key,false,Material.VALVE_POSITIONER_COVER);}
    /**
     * The normal pressure-control casting built into equipment. The equipment draws and sizes the two pipe necks,
     * so use the inline model's closed shoulders past the necks and omit its separate pipe arms.
     */
    static void pressureOnPipe(Mesh mesh, LineGeometry.Key key, Material cover) {
        pressureBody(mesh, key, false);
        pressureTop(mesh, key, true, cover);
    }
    /**
     * The casting's outline seen across its line, m from the line's axis: pairs of a height along the stem (the body's
     * underside negative) and the half extent along the line there, from the body's underside to the actuator's cap.
     * Between two pairs the outline runs straight; it holds every part of the casting at full size.
     */
    static double[][] pressureOutline(double od){
        double r=pressureRadius(od),h=pressureHalf(od),bonnet=Math.max(.075,.19*od),yoke=Math.max(.22,.42*od)+.14,casing=Math.min(.96,Math.max(.34,.30+.75*od)),rc=casing/2;
        double seat=r+bonnet,top=seat+yoke,rim=top+.15*casing,edge=rim+.035,cap=edge+.23*casing,ring=Math.max(rc,.96*rc+.025);
        return new double[][]{{-r,.5*h},{-.67*r,h},{.67*r,h},{r,.5*h},{seat,.54*r},{top,Math.max(.28*r,.3*rc)},{rim,ring},{edge,ring},{edge,rc},{cap,.34*rc}};
    }
    /** The casting's radius about its line and its half length along it, m. */
    static double[] pressureBodySize(double od){return new double[]{pressureRadius(od),pressureHalf(od)};}
    private static double pressureRadius(double od){return casting(od,.105,.62,.06,.495);}
    private static double pressureHalf(double od){return Math.min(.31,Math.max(.105,.20+.12*od));}
    private static double[] stem(int facing){return (facing&~1)==0?new double[]{0,0,-1}:new double[]{0,1,0};}
    private static double positionerSeat(LineGeometry.Key key){double od=PipeSizes.outsideOf(key.outside());return pressureRadius(od)+Math.max(.075,.19*od);}
    /** The yoke's leg spread and leg width, m: the positioner's bracket stands on the leg on its side. */
    private static double[] yoke(LineGeometry.Key key){double od=PipeSizes.outsideOf(key.outside()),casing=Math.min(.96,Math.max(.34,.30+.75*od));return new double[]{Math.max(.045,.28*pressureRadius(od)),Math.max(.016,.045*casing)};}
    /** The mounting plate's inner face from the stem's axis, m, its thickness and the standoffs' length. */
    private static final double PLATE=.012,STANDOFF=.025;
    private static double plateAt(LineGeometry.Key key){var y=yoke(key);return .86*y[0]+y[1]/2;}
    /** How far the positioner stands out from its old place against the stem, m: clear of the yoke leg, on its plate and standoffs. */
    private static double positionerShift(LineGeometry.Key key){return plateAt(key)+PLATE+STANDOFF-.03;}
    /** Cable entry on the positioner's outward side, perpendicular to its process pipe. */
    public static SocketGeometry.Socket socket(LineGeometry.Key key){var up=stem(key.facing());var run=LineGeometry.step(key.facing()|1);var n=cross(run,up);var q=plus(CENTRE,plus(scale(up,positionerSeat(key)+.18),scale(n,.215+positionerShift(key))));return new SocketGeometry.Socket(q[0],q[1],q[2],EquipmentServices.face(n),false);}
    /** A compact cable gland's length, m: its hex 0.4 of it, then its body. */
    static final double GLAND=.045;
    /**
     * A built-in valve's data gland (batch 2026-11-24-test-world-desalter, D6, owner "(a) Glands, one port"): a compact cable
     * gland screwed into the positioner's cable entry ({@link #socket}), pointing out along the entry's normal. Model only: the
     * valve's channels cross its equipment's one data port.
     */
    public static void gland(Mesh mesh,LineGeometry.Key key){
        var up=stem(key.facing());var run=LineGeometry.step(key.facing()|1);var n=cross(run,up);
        var frame=new Frame(plus(CENTRE,plus(scale(up,positionerSeat(key)+.18),scale(n,.215+positionerShift(key)))),n,run);
        mesh.cylinder(frame,.0185,-.003,.4*GLAND,6,Material.INSTRUMENT_STEEL);
        mesh.cylinder(frame,.0125,.4*GLAND,GLAND,10,Material.INSTRUMENT_STEEL);
    }

    private static void pressureBody(Mesh mesh,LineGeometry.Key key,boolean accessory) {
        double od=PipeSizes.outsideOf(key.outside()),r=pressureRadius(od),h=pressureHalf(od);int sides=Math.max(16,PipeSizes.sides(2*r));
        var frame=new Frame(CENTRE,LineGeometry.step(key.facing()|1),stem(key.facing()));
        mesh.frustum(frame,.67*r,r,-h,-.50*h,sides,Material.FLANGE);
        mesh.prism(frame,r,-.50*h,.50*h,sides,Material.FLANGE);
        mesh.frustum(frame,r,.67*r,.50*h,h,sides,Material.FLANGE);
        double hole=accessory?Math.min(.44*od,.60*r):0;
        for(int sign:new int[]{-1,1})mesh.annulus(frame,hole,.67*r,sign*h,sides,sign,Material.FLANGE);
        if(hole>0)mesh.bore(frame,hole,-h,h,sides,Material.OPENING);
    }

    private static void pressureTop(Mesh mesh, LineGeometry.Key key, boolean accessory, Material cover) {
        double od=PipeSizes.outsideOf(key.outside()),r=pressureRadius(od),h=pressureHalf(od);
        int axis=key.facing()&~1;var run=LineGeometry.step(axis|1);var stem=stem(key.facing());var f=new Frame(CENTRE,stem,run);
        double bonnet=Math.max(.075,.19*od),yoke=Math.max(.22,.42*od)+.14,casing=Math.min(.96,Math.max(.34,.30+.75*od));
        double shoulder=.82*r,seat=r+bonnet,top=seat+yoke,rc=casing/2;
        int n=Math.max(16,PipeSizes.sides(casing));
        mesh.frustum(f,.48*r,.30*r,shoulder,seat,12,Material.VALVE_BODY);
        mesh.annulus(f,0,.30*r,seat,12,1,Material.VALVE_BODY);
        mesh.ring(f,.28*r,.54*r,seat-.035,seat+.015,12,3,Material.FLANGE);
        mesh.bolts(f,od,.29*r,.54*r,seat+.015,1,Material.BOLT);
        double leg=Math.max(.016,.045*casing),spread=Math.max(.045,.28*r);var across=f.side();
        for(int sign:new int[]{-1,1}) {
            var a=f.along(seat+.015);var b=f.along(top);
            for(int i=0;i<3;i++){a[i]+=sign*spread*across[i];b[i]+=sign*.72*spread*across[i];}
            mesh.bar(a,b,leg,run,Material.STEELWORK);
        }
        mesh.cylinder(f,Math.max(.007,.020*od),seat,top+.03,10,Material.BOLT);
        mesh.cylinder(f,Math.max(.013,.035*od),seat+.06*yoke,seat+.20*yoke,6,Material.GUARD);
        mesh.ring(f,0,.30*rc,top-.025,top+.025,12,3,Material.FLANGE);
        // Full-sized diaphragm and bolted split rim; no scaling down to the host block's top face.
        double rim=top+.15*casing,edge=rim+.035,cap=edge+.23*casing;
        mesh.frustum(f,.30*rc,rc,top,rim,n,Material.ACTUATOR);
        mesh.annulus(f,0,.30*rc,top,n,-1,Material.ACTUATOR);
        mesh.ring(f,rc,.96*rc+.025,rim,edge,n,3,Material.FLANGE);
        mesh.prism(f,rc,rim,edge,n,Material.ACTUATOR);
        mesh.frustum(f,rc,.34*rc,edge,cap,n,Material.ACTUATOR);
        mesh.annulus(f,0,.34*rc,cap,n,1,Material.ACTUATOR);
        mesh.cylinder(f,.13*rc,cap,cap+.025,8,Material.BOLT);
        for(int i=0;i<8;i++)mesh.nut(new Frame(f.at(i*Math.PI/4,.92*rc,edge),stem,run),Math.max(.007,.018*casing),0,.022,6,Material.BOLT);
        // The positioner on a mounting plate bolted to the yoke's leg, on four standoffs (owner, 2026-11-17: a structure
        // holds the box; it does not sit on the stem).
        var normal=cross(run,stem);double plate=plateAt(key),shift=positionerShift(key);
        bar(mesh,plus(CENTRE,scale(normal,plate+PLATE/2)),stem,normal,.12,PLATE,seat+.04,seat+.32,START|END,Material.STEELWORK);
        for(int i=0;i<4;i++)bar(mesh,plus(CENTRE,plus(scale(stem,seat+.18+((i&1)==0?-.10:.10)),scale(run,(i&2)==0?-.04:.04))),normal,stem,.02,.02,plate+PLATE,plate+PLATE+STANDOFF,0,Material.BOLT);
        var positioner=new Frame(plus(CENTRE,plus(scale(stem,seat+.18),scale(normal,shift))),normal,run);
        positioner(mesh,positioner,.12,.13,.03,.20,.03,Material.SERVICE_CASE);
        positioner(mesh,positioner,.109,.119,.20,.209,.025,cover);
        // The feedback lever from the stem's coupling to the positioner's back, outside the plate.
        double lever=seat+.20*yoke;
        mesh.bar(plus(CENTRE,plus(scale(stem,lever),scale(run,Math.max(.013,.035*od)))),plus(CENTRE,plus(scale(stem,lever),plus(scale(normal,plate+PLATE+STANDOFF),scale(run,.075)))),.012,stem,Material.FLANGE);
        if(!accessory)arms(mesh,key,h,od,PipeSizes.sides(od));
    }
    private static void positioner(
            Mesh mesh, Frame frame, double width, double height, double back, double front,
            double radius, Material frontMaterial) {
        var rear = new ArrayList<double[]>();
        var face = new ArrayList<double[]>();
        var vertical = frame.side();
        var frontCentre = frame.along(front);
        double[][] corners = {
                {width - radius, height - radius, 0}, {-width + radius, height - radius, Math.PI / 2},
                {-width + radius, -height + radius, Math.PI}, {width - radius, -height + radius, 3 * Math.PI / 2}
        };
        for (var corner : corners) {
            for (int j = 0; j < 2; j++) {
                double angle = corner[2] + j * Math.PI / 2;
                var offset = plus(
                        scale(frame.ref(), corner[0] + radius * DeterministicMath.cos(angle)),
                        scale(vertical, corner[1] + radius * DeterministicMath.sin(angle)));
                rear.add(plus(frame.along(back), offset));
                face.add(plus(frontCentre, offset));
            }
        }
        mesh.flat(rear, neg(frame.axis()), Material.SERVICE_CASE);
        if (frontMaterial != Material.SERVICE_CASE) {
            mesh.flat(face, frame.axis(), frontMaterial,
                    new Uv(frontCentre, frame.ref(), width, 2 * width),
                    new Uv(frontCentre, vertical, height, 2 * height));
        } else {
            mesh.flat(face, frame.axis(), frontMaterial);
        }
        var inside = frame.along((back + front) / 2);
        for (int i = 0; i < rear.size(); i++) {
            int next = (i + 1) % rear.size();
            mesh.add(List.of(rear.get(i), rear.get(next), face.get(next), face.get(i)),
                    inside, FLAT, Material.SERVICE_CASE, null, null);
        }
    }

    /** A placed valve block's own flanged arms to both ends of its run, from the casting's end faces at {@code half}. */
    private static void arms(Mesh mesh,LineGeometry.Key key,double half,double od,int sides) {
        int axis=key.facing()&~1;
        for(int face:new int[]{axis,axis^1})LineGeometry.arm(mesh,face,half,od,LineGeometry.fittingEnd(key,face,od),LineGeometry.ref(face),sides,true);
    }

    private static void bar(Mesh mesh,double[] origin,double[] direction,double[] up,double width,double height,double from,double to,int ends,Material material) {
        double[] side=cross(up,direction);var previous=mesh.transform();
        mesh.transform(previous.after(new Transform(new int[]{(int)side[0],(int)up[0],(int)direction[0],(int)side[1],(int)up[1],(int)direction[1],(int)side[2],(int)up[2],(int)direction[2]},origin)));
        int faces=(ALL_FACES&~48)|((ends&START)!=0?16:0)|((ends&END)!=0?32:0);
        mesh.box(new double[]{-width/2,-height/2,from},new double[]{width/2,height/2,to},faces,material);
        mesh.transform(previous);
    }
}
