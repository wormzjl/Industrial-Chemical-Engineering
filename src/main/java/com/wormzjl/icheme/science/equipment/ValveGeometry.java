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
        int axis=key.facing()&~1,sides=Math.max(16,PipeSizes.sides(od));
        double radius=shutoffRadius(od),half=Math.min(.31,Math.max(.085,.55*od));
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
        if(lever)lever(mesh,key,open);
        if(!accessory)arms(mesh,key,half,od,sides);
        return LineGeometry.overhanging(mesh);
    }

    /** The shutoff valve's lever alone, open (along the run), block-local: what a turn rotates about the stem. */
    public static List<Polygon> shutoffLever(LineGeometry.Key key,RenderDetail detail){var mesh=new Mesh(detail);lever(mesh,key,true);return LineGeometry.overhanging(mesh);}
    /** The shutoff valve's stem direction, a unit axis: the lever turns about it, a quarter turn from open to closed. */
    public static double[] shutoffStem(LineGeometry.Key key){return (key.facing()&~1)==0?new double[]{0,0,-1}:new double[]{0,1,0};}
    /** The point the lever turns about, block-local: the stem's top, where the lever's hub sits. */
    public static double[] shutoffPivot(LineGeometry.Key key){double[] stem=shutoffStem(key);double reach=shutoffRadius(PipeSizes.outsideOf(key.outside()))+shutoffRise(PipeSizes.outsideOf(key.outside()));return plus(CENTRE,scale(stem,reach));}
    private static double shutoffRadius(double od){return casting(od,.065,.64,0,.495);}
    private static double shutoffRise(double od){return Math.max(.055,.17*od);}

    /**
     * The automated shutoff valve (batch 2026-11-15-fluid-interfaces, W7): the shutoff valve's ball body without its lever, a
     * mounting bracket on its stem, a rack-and-pinion pneumatic actuator lying along the run with its end caps, the
     * safety-yellow position indicator on top and the solenoid valve box on its side, where the data cable enters
     * ({@link #actuatedSocket}). No moving part: open or closed is the valve's control, read on its page.
     */
    public static List<Polygon> actuated(LineGeometry.Key key,boolean accessory){return actuated(key,accessory,RenderDetail.NORMAL);}
    public static List<Polygon> actuated(LineGeometry.Key key,boolean accessory,RenderDetail detail) {
        var out=new ArrayList<>(shutoff(key,true,accessory,detail,false));
        var mesh=new Mesh(detail);var a=Actuator.of(key);double ar=a.radius,al=a.half;
        var body=new Frame(a.centre,a.run,a.stem);int n=Math.max(12,PipeSizes.sides(2*ar));
        // The bracket from the bonnet's neck into the actuator's underside.
        slab(mesh,a,a.top-.3*a.rise,a.top+a.bracket+.15*ar,-.55*ar,.55*ar,-.35*ar,.35*ar,Material.STEELWORK);
        mesh.cylinder(body,ar,-al,al,n,Material.ACTUATOR);
        double cap=Math.max(.012,.10*ar);
        for(int sign:new int[]{-1,1})mesh.cylinder(body,1.08*ar,sign*(al-cap),sign*(al+cap),n,Material.FLANGE);
        var stem=new Frame(a.centre,a.stem,a.run);
        mesh.cylinder(stem,.42*ar,.9*ar,ar+Math.max(.02,.3*ar),10,Material.GUARD);
        slab(mesh,a,a.top+a.bracket+.45*ar,a.top+a.bracket+1.55*ar,.15*al,.75*al,.6*ar,ar+a.depth,Material.SERVICE_CASE);
        out.addAll(LineGeometry.overhanging(mesh));
        return List.copyOf(out);
    }
    /** The automated shutoff valve's cable entry: the solenoid box's outward face, across the run. */
    public static SocketGeometry.Socket actuatedSocket(LineGeometry.Key key) {
        var a=Actuator.of(key);var side=cross(a.run,a.stem);
        var q=plus(a.centre,plus(scale(side,a.radius+a.depth+.005),scale(a.run,.45*a.half)));
        return new SocketGeometry.Socket(q[0],q[1],q[2],EquipmentServices.face(side),false);
    }
    /** The actuator's place and size: lying along the run above the bracket on the stem's top, sized from the line. */
    private record Actuator(double[] run,double[] stem,double top,double rise,double bracket,double radius,double half,double depth,double[] centre) {
        static Actuator of(LineGeometry.Key key) {
            double od=PipeSizes.outsideOf(key.outside()),radius=shutoffRadius(od),rise=shutoffRise(od),top=radius+rise;
            double[] run=LineGeometry.step((key.facing()&~1)|1),stem=shutoffStem(key);
            double ar=Math.min(.3,Math.max(.05,.7*radius)),al=Math.min(.45,Math.max(.12,1.8*radius)),bracket=Math.max(.03,.25*radius);
            return new Actuator(run,stem,top,rise,bracket,ar,al,Math.max(.03,.45*ar),plus(CENTRE,scale(stem,top+bracket+ar)));
        }
    }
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
        pressureTop(mesh,key,accessory);var out=new ArrayList<>(LineGeometry.overhanging(mesh));out.addAll(arrows);
        return List.copyOf(out);
    }
    /** A placed pressure-control valve block's casting, into the line's mesh. */
    static void pressure(Mesh mesh,LineGeometry.Key key){pressureBody(mesh,key,false);pressureTop(mesh,key,false);}
    /**
     * The casting on a host pipe, its bore open, into {@code mesh} at the mesh's transform, which places the unit cell
     * (batch 2026-11-24-test-world-desalter, D5: an equipment's built-in control valve, {@code DesalterDesign}).
     */
    static void pressureOnPipe(Mesh mesh,LineGeometry.Key key){pressureBody(mesh,key,true);pressureTop(mesh,key,true);}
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

    private static void pressureTop(Mesh mesh,LineGeometry.Key key,boolean accessory) {
        double od=PipeSizes.outsideOf(key.outside()),r=pressureRadius(od),h=pressureHalf(od);
        int axis=key.facing()&~1;var run=LineGeometry.step(axis|1);var stem=stem(key.facing());var f=new Frame(CENTRE,stem,run);
        double bonnet=Math.max(.075,.19*od),yoke=Math.max(.22,.42*od)+.14,casing=Math.min(.96,Math.max(.34,.30+.75*od));
        double shoulder=.82*r,seat=r+bonnet,top=seat+yoke,rc=casing/2;
        int n=Math.max(16,PipeSizes.sides(casing));
        mesh.frustum(f,.48*r,.30*r,shoulder,seat,12,Material.MACHINE);
        mesh.annulus(f,0,.30*r,seat,12,1,Material.MACHINE);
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
        positioner(mesh,positioner,.109,.119,.20,.209,.025,Material.VALVE_POSITIONER_COVER);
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
        if (frontMaterial == Material.VALVE_POSITIONER_COVER) {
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
