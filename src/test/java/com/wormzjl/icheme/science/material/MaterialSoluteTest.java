package com.wormzjl.icheme.science.material;

import com.google.gson.*;
import com.wormzjl.icheme.science.solute.TagKind;
import com.wormzjl.icheme.science.solute.TagKind.Carrier;
import com.wormzjl.icheme.science.solute.TagKind.Distribution;
import com.wormzjl.icheme.science.solute.TagKind.Ion;
import com.wormzjl.icheme.science.solute.TagKind.Stranded;
import com.wormzjl.icheme.science.solute.TagKind.TagClass;
import java.util.*;
import java.util.function.Consumer;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * The solute data layer (batch 2026-11-16-solute-reaction-system, WP1, plan sections 5.1 and 5.2): the thirteen tag records
 * of kind {@code solutes} and their refusals; the cuts' default profile ({@code content} sub-records, with the aliases from
 * the {@code corrosion} blocks) and its anchors on the medium crude; an assay's {@code content} block.
 */
class MaterialSoluteTest {
    private static final String ROOT="data/icheme/materials/";
    /** The network package, which holds the twelve crude cuts and the medium crude. */
    private static final String WORLD="icheme:refinery";
    /** The five tags of tools/crude-grades/content-profile.mjs and the medium crude's whole-crude anchors, kg per kg. */
    private static final Map<String,Double> ANCHORS=Map.of("nitrogen",.0015,"resins",.06,"asphaltenes",.04,"nickel",15e-6,"vanadium",40e-6);

    private static Map<String,String> changed(String path,Consumer<JsonObject> edit) { return MaterialCatalogTest.changed(path,edit); }
    private static void refused(Map<String,String> resources,String path,String field) {
        var failure=assertThrows(IllegalArgumentException.class,()->MaterialCatalog.parse(resources));
        assertTrue(failure.getMessage().startsWith(ROOT+path+": "+field),failure.getMessage());
    }
    /** One row of the brief's table: id, carriers, class, stranded, ion, distribution, cap. */
    private record Row(String id,Set<Carrier> carriers,TagClass tagClass,Stranded stranded,Ion ion,Distribution distribution,double cap) {}
    private static final Set<Carrier> P=EnumSet.of(Carrier.PSEUDOCOMPONENTS),PW=EnumSet.of(Carrier.PSEUDOCOMPONENTS,Carrier.WATER),W=EnumSet.of(Carrier.WATER),
            PWC=EnumSet.allOf(Carrier.class);
    /** The table, in id order. */
    private static final List<Row> ROWS=List.of(
            new Row("acid",P,TagClass.BOUND,null,Ion.NONE,Distribution.PROFILE,.02),
            new Row("acid_chloride",PW,TagClass.ACID_GAS,null,Ion.ANION,Distribution.PROFILE,.5),
            new Row("ammonium",W,TagClass.DISSOLVED,Stranded.HEAVIEST_CUT,Ion.CATION,Distribution.PROFILE,.5),
            new Row("asphaltene_cores",P,TagClass.DISSOLVED,Stranded.STAY,Ion.NONE,Distribution.PROFILE,.6),
            // K1 (batch 2026-12-12-catalyst-records): the parts of the metals held in asphaltenes, of the hindered and refractory
            // sulfur, and the hydrogen a catalyst gives a cut.
            new Row("asphaltene_nickel",P,TagClass.DISSOLVED,Stranded.STAY,Ion.NONE,Distribution.PROFILE,.002),
            new Row("asphaltene_vanadium",P,TagClass.DISSOLVED,Stranded.STAY,Ion.NONE,Distribution.PROFILE,.005),
            new Row("asphaltenes",P,TagClass.DISSOLVED,Stranded.STAY,Ion.NONE,Distribution.PROFILE,.6),
            // Batch 2026-12-25-amine-absorption, W1: hydrogen sulfide's ion, as the ammonium.
            new Row("bicarbonate",W,TagClass.DISSOLVED,Stranded.HEAVIEST_CUT,Ion.ANION,Distribution.PROFILE,.5),
            new Row("bisulfide",W,TagClass.DISSOLVED,Stranded.HEAVIEST_CUT,Ion.ANION,Distribution.PROFILE,.5),
            // Package W: sulfur dioxide's ions, as the bisulfide.
            new Row("bisulfite",W,TagClass.DISSOLVED,Stranded.HEAVIEST_CUT,Ion.ANION,Distribution.PROFILE,.5),
            // T4: the light compounds' accounts, as the six.
            new Row("butene_1_account",PWC,TagClass.BOUND,null,Ion.NONE,Distribution.PROFILE,.5),
            // WPK-2: the six compounds' accounts; WPK-2b: class bound, on every carrier.
            new Row("carbon_dioxide_account",PWC,TagClass.BOUND,null,Ion.NONE,Distribution.PROFILE,.5),
            new Row("carbon_monoxide_account",PWC,TagClass.BOUND,null,Ion.NONE,Distribution.PROFILE,.5),
            new Row("caustic",PW,TagClass.DISSOLVED,Stranded.HEAVIEST_CUT,Ion.CATION,Distribution.PROFILE,.5),
            new Row("coke_fines",P,TagClass.DISSOLVED,Stranded.STAY,Ion.NONE,Distribution.PROFILE,.5),
            // T2: the thermal cracking law's progress (bound: it moves with its cut's molecules) and the hydrogen its products took.
            new Row("cracked",P,TagClass.BOUND,null,Ion.NONE,Distribution.PROFILE,1),
            // T3 stage 2: what a hot coil cracked and paid the heat of (bound, as cracked).
            new Row("cracked_paid",P,TagClass.BOUND,null,Ion.NONE,Distribution.PROFILE,1),
            // Batch 2026-12-25-amine-absorption, L1: the amine hot solvent has lost.
            new Row("degraded_amine",W,TagClass.DISSOLVED,Stranded.WATER,Ion.NONE,Distribution.PROFILE,1),
            // Batch 2026-12-04-steam-generation, WP1: the water's neutral salts and its hardness, stranded on the water.
            new Row("dissolved_salts",W,TagClass.DISSOLVED,Stranded.WATER,Ion.NONE,Distribution.PROFILE,.05),
            new Row("ethane_account",PWC,TagClass.BOUND,null,Ion.NONE,Distribution.PROFILE,.5),
            // Package W: the mercaptans' ions, as the bisulfide.
            new Row("ethyl_mercaptide",W,TagClass.DISSOLVED,Stranded.HEAVIEST_CUT,Ion.ANION,Distribution.PROFILE,.5),
            new Row("ethylene_account",PWC,TagClass.BOUND,null,Ion.NONE,Distribution.PROFILE,.5),
            new Row("hardness",W,TagClass.DISSOLVED,Stranded.WATER,Ion.NONE,Distribution.PROFILE,.05),
            new Row("hindered_sulfur",P,TagClass.BOUND,null,Ion.NONE,Distribution.PROFILE,.08),
            new Row("hydrogen_account",PWC,TagClass.BOUND,null,Ion.NONE,Distribution.PROFILE,.5),
            new Row("hydrogen_given",P,TagClass.DISSOLVED,Stranded.STAY,Ion.NONE,Distribution.PROFILE,1),
            new Row("hydrogen_taken",P,TagClass.BOUND,null,Ion.NONE,Distribution.PROFILE,1),
            new Row("hydrolysable_chloride",PW,TagClass.DISSOLVED,Stranded.HEAVIEST_CUT,Ion.NONE,Distribution.HOLDUP,.05),
            new Row("isobutane_account",PWC,TagClass.BOUND,null,Ion.NONE,Distribution.PROFILE,.5),
            new Row("isobutene_account",PWC,TagClass.BOUND,null,Ion.NONE,Distribution.PROFILE,.5),
            new Row("methane_account",PWC,TagClass.BOUND,null,Ion.NONE,Distribution.PROFILE,.5),
            new Row("methyl_mercaptide",W,TagClass.DISSOLVED,Stranded.HEAVIEST_CUT,Ion.ANION,Distribution.PROFILE,.5),
            new Row("n_butane_account",PWC,TagClass.BOUND,null,Ion.NONE,Distribution.PROFILE,.5),
            new Row("nickel",P,TagClass.DISSOLVED,Stranded.STAY,Ion.NONE,Distribution.PROFILE,.002),
            new Row("nitrogen",P,TagClass.BOUND,null,Ion.NONE,Distribution.PROFILE,.02),
            new Row("oxygen_account",PWC,TagClass.BOUND,null,Ion.NONE,Distribution.PROFILE,.5),
            new Row("propane_account",PWC,TagClass.BOUND,null,Ion.NONE,Distribution.PROFILE,.5),
            new Row("propylene_account",PWC,TagClass.BOUND,null,Ion.NONE,Distribution.PROFILE,.5),
            new Row("refractory_sulfur",P,TagClass.BOUND,null,Ion.NONE,Distribution.PROFILE,.08),
            new Row("resins",P,TagClass.DISSOLVED,Stranded.STAY,Ion.NONE,Distribution.PROFILE,.6),
            new Row("salt",PW,TagClass.DISSOLVED,Stranded.HEAVIEST_CUT,Ion.NONE,Distribution.HOLDUP,.05),
            new Row("sulfur",P,TagClass.BOUND,null,Ion.NONE,Distribution.PROFILE,.08),
            new Row("vanadium",P,TagClass.DISSOLVED,Stranded.STAY,Ion.NONE,Distribution.PROFILE,.005),
            new Row("water_account",PWC,TagClass.BOUND,null,Ion.NONE,Distribution.PROFILE,.5));

    /**
     * Case 1: the twenty-three tags load in id order with the table's fields; coke_fines becomes icheme:coke at 50 µm (WP4a
     * added asphaltene_cores, the thirteen of WP1 and the cores of the owner's cores form D-r9; WPK-2 the six accounts; T2
     * cracked and hydrogen_given, old list: the twenty without them; T3 stage 2 cracked_paid, old list: the twenty-two
     * without it).
     */
    /** WPK-2b: the word {@code compounds} reads, and on a model each account rides on every compound, each other tag on none of them. */
    @Test void anAccountRidesOnTheCompoundsThatAreNeitherACutNorTheWater() {
        assertEquals(Carrier.COMPOUNDS,TagKind.parse(Carrier.class,"carriers","compounds"));
        var model=com.wormzjl.icheme.fluid.support.FluidTestSupport.model(MaterialCatalog.bundled(),"icheme:refinery").on(List.of("Nitrogen","Oxygen","crude_pc05"));
        var axis=model.tagModel();int pc=model.components().indexOf("crude_pc05"),w=model.componentCount()-1;
        for(int t=0;t<axis.tagCount();t++) {
            var id=axis.tags().get(t).id();boolean account=id.endsWith("_account");
            for(String gas:List.of("Nitrogen","Oxygen"))assertEquals(account,axis.carriesAt(t,model.components().indexOf(gas)),id+" on "+gas);
            assertEquals(axis.tags().get(t).carriers().contains(Carrier.PSEUDOCOMPONENTS),axis.carriesAt(t,pc),id+" on the cut");
            assertEquals(axis.tags().get(t).carriers().contains(Carrier.WATER),axis.carriesAt(t,w),id+" on the water");
        }
    }

    @Test void theTwentyThreeTagsLoadInIdOrderWithTheirFields() {
        var catalog=MaterialCatalog.bundled();var tags=catalog.tags();
        assertEquals(ROWS.stream().map(Row::id).toList(),tags.stream().map(TagKind::id).toList());
        for(int t=0;t<ROWS.size();t++) {
            var row=ROWS.get(t);var tag=tags.get(t);
            assertEquals(t,catalog.tagIndex(row.id()));assertSame(tag,catalog.tag(row.id()).orElseThrow());
            assertEquals(row.carriers(),tag.carriers(),row.id());assertEquals(row.tagClass(),tag.tagClass(),row.id());
            assertEquals(row.stranded(),tag.stranded(),row.id());assertEquals(row.ion(),tag.ion(),row.id());
            assertEquals(row.distribution(),tag.distribution(),row.id());assertEquals(row.cap(),tag.maximumPerKgCarrier(),row.id());
            // WP3b bumped the two tags of the sum group; WPK-2b the six accounts (a compound may carry them); T4's eight are new, r1;
            // the holdup weight bumped salt and hydrolysable chloride to r3.
            boolean light=java.util.List.of("ethane","ethylene","propane","propylene","n_butane","isobutane","butene_1","isobutene").contains(row.id().replace("_account",""));
            boolean holdup=row.id().equals("salt")||row.id().equals("hydrolysable_chloride");
            assertEquals(row.id()+(holdup?"-r3":row.id().equals("resins")||row.id().equals("asphaltenes")||row.id().equals("sulfur")||row.id().endsWith("_account")&&!light?"-r2":"-r1"),tag.revision());
            assertEquals(row.id().equals("sulfur")?java.util.Optional.of(new com.wormzjl.icheme.science.solute.TagKind.BurnsTo("SulfurDioxide",1)):java.util.Optional.empty(),tag.burnsTo(),row.id()+": burns_to (WP9 P5)");
            // WPK-2b: only an account rides on the compounds that are neither a cut nor the water.
            assertEquals(row.id().endsWith("_account"),tag.carriers().contains(Carrier.COMPOUNDS),row.id());
            boolean water=row.id().equals("hardness")||row.id().equals("dissolved_salts");
            boolean catalyst=CATALYST_TAGS.containsKey(row.id());
            assertTrue(tag.source().contains(row.id().equals("degraded_amine")||row.id().equals("bisulfide")||row.id().equals("bisulfite")||row.id().endsWith("_mercaptide")||row.id().equals("bicarbonate")?"batch 2026-12-25-amine-absorption":water?"batch 2026-12-04-steam-generation":catalyst?"batch 2026-12-12-catalyst-records":"batch 2026-11-16-solute-reaction-system"),row.id());
            assertEquals(java.util.Optional.ofNullable(CATALYST_TAGS.get(row.id())).filter(p->!p.isEmpty()),tag.partOf(),row.id()+": part_of (K1)");
            assertEquals(row.id().equals("coke_fines"),tag.particulate(),row.id());
            assertEquals(row.id().equals("coke_fines"),tag.solid().isPresent(),row.id());
            assertTrue(tag.hazard().isEmpty(),row.id());
        }
        var solid=catalog.tag("coke_fines").orElseThrow().solid().orElseThrow();
        assertEquals("icheme:coke",solid.material());assertEquals("50",solid.sizeMicrometres());
        // The fluid layer makes the population's size from the text: every bundled tag's size is one it accepts.
        for(var tag:tags)tag.solid().ifPresent(s->assertEquals(50e-6,com.wormzjl.icheme.science.fluid.state.ParticleSize.micrometres(s.sizeMicrometres()).diameterMetres(),1e-18,tag.id()));assertEquals(1e-6,solid.flagMassFraction());
        var coke=catalog.solids().require("icheme:coke");
        assertEquals("coke-r1",coke.revision());assertEquals(1200,coke.density());assertEquals(1300,coke.heatCapacity());
        assertEquals(.032065,catalog.tag("sulfur").orElseThrow().molarMass());
        // WP1: hardness counts calcium carbonate, the dissolved salts sodium chloride.
        assertEquals(.10009,catalog.tag("hardness").orElseThrow().molarMass());assertEquals(.05844,catalog.tag("dissolved_salts").orElseThrow().molarMass());
        assertEquals(-1,catalog.tagIndex("chlorine"));assertTrue(catalog.tag("chlorine").isEmpty());
    }

    /** The tags of K1 (batch 2026-12-12-catalyst-records) and the parent of each part; "" for a whole tag. */
    private static final Map<String,String> CATALYST_TAGS=Map.of("hindered_sulfur","sulfur","refractory_sulfur","sulfur","asphaltene_nickel","nickel",
            "asphaltene_vanadium","vanadium","hydrogen_taken","");

    /** K1: a part has its parent's class, carriers, molar mass; it names an existing whole tag. */
    @Test void aPartTagIsRefusedWhereItDiffersFromItsParent() {
        String h="solutes/hindered_sulfur.json",n="solutes/asphaltene_nickel.json";
        refused(changed(h,o->{o.addProperty("class","dissolved");o.addProperty("stranded","stay");}),h,"class: a part has its parent's");
        refused(changed(h,o->o.addProperty("molar_mass_kg_per_mol",.032)),h,"molar_mass_kg_per_mol: a part has its parent's");
        refused(changed(n,o->o.addProperty("stranded","heaviest_cut")),n,"stranded: a part has its parent's");
        refused(changed(h,o->o.addProperty("part_of","no_such_tag")),h,"part_of: unknown tag");
        refused(changed(h,o->o.addProperty("part_of","refractory_sulfur")),h,"part_of: refractory_sulfur is itself a part");
        refused(changed(h,o->o.addProperty("part_of","hindered_sulfur")),h,"part_of: ");
        // A part takes no factor of its own: it follows its parent.
        refused(withAssay("bad","{\"factors\":{\"hindered_sulfur\":2}}"),"assays/bad.json","content.factors.hindered_sulfur: a part follows its parent");
    }

    /** K1: on a cut's content block a part's value is a share of its parent, 0 to 1, and the parts of one parent sum to at most 1. */
    @Test void aPartsShareOutsideZeroToOneOrPartsAboveOneAreRefused() {
        String cut="properties/crude_pc12.json";
        refused(changed(cut,o->o.getAsJsonObject("content").addProperty("hindered_sulfur",1.2)),cut,"content.hindered_sulfur: a part's share of sulfur");
        refused(changed(cut,o->o.getAsJsonObject("content").addProperty("hindered_sulfur",-.1)),cut,"content.hindered_sulfur: ");
        refused(changed(cut,o->{o.getAsJsonObject("content").addProperty("hindered_sulfur",.7);o.getAsJsonObject("content").addProperty("refractory_sulfur",.4);}),cut,"content.parts of sulfur: ");
        refused(changed(cut,o->o.getAsJsonObject("content").addProperty("saturable_hydrogen",1.5)),cut,"content.saturable_hydrogen: ");
    }

    /**
     * K1: a cut's parts follow its sulfur: on the medium crude at 1.5 wt% sulfur (a target), each cut's hindered_sulfur is its
     * share times that cut's sulfur, to 1e-12, and the default profile's is its share times the corrosion block's sulfur.
     */
    @Test void aCutsPartsScaleWithAnAssaysSulfurTarget() {
        var catalog=MaterialCatalog.parse(withAssay("sulfured","{\"targets\":{\"sulfur_mass_percent\":1.5}}"));
        var names=catalog.conservedComponents(WORLD);var content=catalog.assayContent(WORLD,"icheme:sulfured").orElseThrow();var profile=catalog.contentProfile(WORLD);
        int s=catalog.tagIndex("sulfur");
        assertEquals(.015,content.reached()[s],1e-12*.015);
        int checked=0;
        for(String part:List.of("hindered_sulfur","refractory_sulfur")) {
            int t=catalog.tagIndex(part);
            for(int k=0;k<names.size();k++) {
                if(!names.get(k).startsWith("crude_pc"))continue;
                double share=JsonParser.parseString(catalog.resources().get(ROOT+"properties/"+names.get(k)+".json")).getAsJsonObject().getAsJsonObject("content").get(part).getAsDouble();
                assertEquals(share*content.contents()[s][k],content.contents()[t][k],1e-12*content.contents()[s][k],part+" on "+names.get(k));
                assertEquals(share*profile[s][k],profile[t][k],1e-12*profile[s][k],part+" in the profile on "+names.get(k));
                if(share>0&&content.contents()[s][k]>0)checked++;
            }
            assertFalse(content.capped()[t],part);
        }
        assertTrue(checked>=12,"parts on the heavy cuts: "+checked);
        // The cut that holds no hindered sulfur at a boiling point under 270 C, and the residue at 0.6 of its sulfur together.
        assertEquals(0,profile[catalog.tagIndex("hindered_sulfur")][names.indexOf("crude_pc03")]);
        int pc12=names.indexOf("crude_pc12");
        assertEquals(.6*profile[s][pc12],profile[catalog.tagIndex("hindered_sulfur")][pc12]+profile[catalog.tagIndex("refractory_sulfur")][pc12],1e-6*profile[s][pc12]);
        // saturable_hydrogen: read on every cut, 0 on the light compounds and the water.
        var hydrogen=catalog.saturableHydrogen(WORLD);
        for(int k=0;k<names.size();k++)assertEquals(names.get(k).startsWith("crude_pc"),hydrogen[k]>0,names.get(k));
    }

    /** Case 2: an invalid tag record is refused with its file and field. */
    @Test void anInvalidTagIsRefusedWithItsFileAndField() {
        refused(changed("solutes/sulfur.json",o->o.addProperty("stranded","stay")),"solutes/sulfur.json","stranded: ");
        refused(changed("solutes/nickel.json",o->o.remove("stranded")),"solutes/nickel.json","stranded: ");
        refused(changed("solutes/coke_fines.json",o->o.getAsJsonObject("solid").addProperty("material","icheme:soot")),"solutes/coke_fines.json","solid.material: ");
        refused(changed("solutes/nitrogen.json",o->o.addProperty("ion","cation")),"solutes/nitrogen.json","ion: ");
        refused(changed("solutes/sulfur.json",o->o.addProperty("maximum_per_kg_carrier",1.5)),"solutes/sulfur.json","maximum_per_kg_carrier: ");
        refused(changed("solutes/hardness.json",o->o.remove("maximum_per_kg_carrier")),"solutes/hardness.json","maximum_per_kg_carrier: ");
        refused(changed("solutes/sulfur.json",o->o.addProperty("class","solid")),"solutes/sulfur.json","class: ");
        refused(changed("solutes/sulfur.json",o->o.add("carriers",new JsonArray())),"solutes/sulfur.json","carriers: ");
        refused(changed("solutes/sulfur.json",o->{var a=new JsonArray();a.add("water");a.add("water");o.add("carriers",a);}),"solutes/sulfur.json","carriers: ");
        refused(changed("solutes/sulfur.json",o->o.addProperty("id","Sulfur")),"solutes/sulfur.json","id: ");
        refused(changed("solutes/sulfur.json",o->o.addProperty("molar_mass_kg_per_mol",0)),"solutes/sulfur.json","molar_mass_kg_per_mol: ");
        refused(changed("solutes/coke_fines.json",o->o.remove("particulate")),"solutes/coke_fines.json","solid: ");
        refused(changed("solutes/coke_fines.json",o->o.getAsJsonObject("solid").addProperty("size_micrometres","-5")),"solutes/coke_fines.json","solid.size_micrometres: ");
        refused(changed("solutes/coke_fines.json",o->o.getAsJsonObject("solid").addProperty("flag_mass_fraction",1)),"solutes/coke_fines.json","solid.flag_mass_fraction: ");
    }

    /** The mass shares of an assay on a package's conserved axis (the components, then the water), from its mole fractions. */
    static double[] massShares(MaterialCatalog catalog,String packageId,String assayId) {
        var p=catalog.requirePackage(packageId);var x=MaterialPresets.moleFractions(p,assayId);var names=catalog.conservedComponents(packageId);
        var out=new double[names.size()];double total=0;
        for(int i=0;i<x.length;i++)total+=x[i]*p.properties().get(i).molecularWeight();
        for(int i=0;i<x.length;i++)out[names.indexOf(p.components().get(i))]=x[i]*p.properties().get(i).molecularWeight()/total;
        return out;
    }

    /** Case 3: the profile's sulfur and acid rows are the corrosion arrays bit for bit; the five tags sit on cuts only; the water's column is 0. */
    @Test void theProfileAliasesTheCorrosionBlocksAndPutsTheFiveTagsOnCuts() {
        var catalog=MaterialCatalog.bundled();
        for(String pkg:List.of(WORLD,"icheme:tjl20_methane")) {
            var names=catalog.conservedComponents(pkg);var profile=catalog.contentProfile(pkg);
            assertEquals(catalog.tags().size(),profile.length);
            double[] sulfur=catalog.sulfurShares(pkg),acid=catalog.acidNumbers(pkg);
            var s=profile[catalog.tagIndex("sulfur")];var a=profile[catalog.tagIndex("acid")];
            for(int k=0;k<names.size();k++) {
                assertEquals(Double.doubleToRawLongBits(sulfur[k]/100),Double.doubleToRawLongBits(s[k]),names.get(k));
                assertEquals(Double.doubleToRawLongBits(acid[k]*1e-3),Double.doubleToRawLongBits(a[k]),names.get(k));
            }
            for(int t=0;t<profile.length;t++) {
                var tag=catalog.tags().get(t).id();assertEquals(names.size(),profile[t].length,tag);
                assertEquals(0,profile[t][names.size()-1],tag+": the water's column");
                for(int k=0;k<names.size();k++) {
                    assertTrue(profile[t][k]>=0,tag);
                    if(profile[t][k]>0)assertTrue(names.get(k).startsWith("crude_pc"),tag+" on "+names.get(k));
                }
                boolean any=Arrays.stream(profile[t]).anyMatch(v->v>0);
                // K1: a part has the rows its parent and its shares give.
                assertEquals(ANCHORS.containsKey(tag)||tag.equals("sulfur")||tag.equals("acid")||catalog.tags().get(t).part(),any,tag+": a row of the profile");
            }
            assertEquals(0,profile[catalog.tagIndex("asphaltenes")][names.indexOf("crude_pc09")]);
            assertTrue(profile[catalog.tagIndex("asphaltenes")][names.indexOf("crude_pc10")]>0);
        }
        assertNotSame(catalog.contentProfile(WORLD),catalog.contentProfile(WORLD),"a new array on every call");
    }

    /** Case 4: the medium crude's whole values from the bundled profile and the bundled assay meet the anchors (6-digit data). */
    @Test void theMediumCrudeMeetsTheProfilesAnchors() {
        var catalog=MaterialCatalog.bundled();var w=massShares(catalog,WORLD,"icheme:medium_crude");var profile=catalog.contentProfile(WORLD);
        double sum=0;for(double v:w)sum+=v;assertEquals(1,sum,1e-12);
        for(var anchor:ANCHORS.entrySet()) {
            double whole=0;var row=profile[catalog.tagIndex(anchor.getKey())];
            for(int k=0;k<w.length;k++)whole+=w[k]*row[k];
            assertEquals(anchor.getValue(),whole,1e-5*anchor.getValue(),anchor.getKey());
        }
    }

    /** The bundled medium crude as a new assay {@code icheme:<id>} with a {@code content} block, added to the bundled set. */
    private static Map<String,String> withAssay(String id,String content) {
        var resources=new HashMap<>(MaterialCatalog.bundled().resources());
        var assay=JsonParser.parseString(resources.get(ROOT+"assays/medium_crude.json")).getAsJsonObject();
        assay.addProperty("id","icheme:"+id);assay.add("content",JsonParser.parseString(content));
        resources.put(ROOT+"assays/"+id+".json",assay.toString());
        return resources;
    }

    /** {@code resources} with the bundled medium crude added as a new assay {@code icheme:<id>} without a {@code content} block. */
    private static Map<String,String> withPlainAssay(Map<String,String> resources,String id) {
        var assay=JsonParser.parseString(resources.get(ROOT+"assays/medium_crude.json")).getAsJsonObject();
        assay.addProperty("id","icheme:"+id);assay.remove("content");
        resources.put(ROOT+"assays/"+id+".json",assay.toString());
        return resources;
    }

    /** Case 5: an assay's targets are met on its own cut amounts, the chloride at one content on every cut it holds; factors scale the profile; bad blocks are refused. */
    @Test void anAssaysContentBlockMeetsItsTargetsOrScalesTheProfile() {
        var targets=MaterialCatalog.parse(withPlainAssay(withAssay("targeted","{\"targets\":{\"sulfur_mass_percent\":1.2,\"nitrogen_mg_per_kg\":2000,"
                +"\"nickel_mg_per_kg\":20,\"vanadium_mg_per_kg\":30,\"asphaltenes_mass_percent\":4,\"resins_mass_percent\":8,"
                +"\"acid_number\":0.5,\"chloride_mg_per_kg\":10,\"hydrolysable_share\":0.25}}"),"plain"));
        var expected=Map.of("sulfur",.012,"nitrogen",2e-3,"nickel",20e-6,"vanadium",30e-6,"asphaltenes",.04,"resins",.08,"acid",5e-4,
                "salt",7.5e-6,"hydrolysable_chloride",2.5e-6);
        for(String pkg:List.of(WORLD,"icheme:tjl20_methane")) {
            var content=targets.assayContent(pkg,"icheme:targeted").orElseThrow();var names=targets.conservedComponents(pkg);
            var w=massShares(targets,pkg,"icheme:targeted");
            for(var e:expected.entrySet()) {
                int t=targets.tagIndex(e.getKey());
                assertEquals(e.getValue(),content.reached()[t],1e-12*e.getValue(),pkg+" "+e.getKey());
                double whole=0;for(int k=0;k<w.length;k++)whole+=w[k]*content.contents()[t][k];
                assertEquals(e.getValue(),whole,1e-12*e.getValue(),pkg+" "+e.getKey()+" from the contents");
                assertFalse(content.capped()[t],pkg+" "+e.getKey());
            }
            // The chloride stands on the cuts by their holdup weight (dispersed brine belongs to the oil as a whole, the holdup
            // weight): target * h / H on every cut with a share, H the cuts' summed share times their weights (the light ends
            // carry none), split by the share.
            var salt=content.contents()[targets.tagIndex("salt")];var hydrolysable=content.contents()[targets.tagIndex("hydrolysable_chloride")];
            var h=targets.holdupWeights(pkg);
            double cuts=0;int held=0;
            for(int k=0;k<names.size();k++)if(targets.name(names.get(k)).kind().equals("petroleum_fraction")&&w[k]>0){cuts+=w[k]*h[k];held++;}
            assertTrue(held>=12,pkg+": twelve cuts");
            for(int k=0;k<names.size();k++) {
                boolean cut=targets.name(names.get(k)).kind().equals("petroleum_fraction")&&w[k]>0;
                assertEquals(cut?7.5e-6*h[k]/cuts:0,salt[k],1e-18,names.get(k));assertEquals(cut?2.5e-6*h[k]/cuts:0,hydrolysable[k],1e-18,names.get(k));
            }
            // A tag without a target keeps factor 1: its default profile.
            var profile=targets.contentProfile(pkg);int fines=targets.tagIndex("coke_fines");
            assertArrayEquals(profile[fines],content.contents()[fines]);
            // WP3b: every bundled assay has a block now, so the case is the medium crude's amounts without one.
            assertTrue(targets.assayContent(pkg,"icheme:plain").isEmpty(),"an assay without content has the default contents");
        }
        var factors=MaterialCatalog.parse(withAssay("scaled","{\"factors\":{\"nitrogen\":2,\"nickel\":0.5}}"));
        var content=factors.assayContent(WORLD,"icheme:scaled").orElseThrow();var profile=factors.contentProfile(WORLD);
        for(int t=0;t<profile.length;t++) {
            var tag=factors.tags().get(t);String own=tag.partOf().orElse(tag.id());
            // K1: a part scales with its parent's factor.
            double f=own.equals("nitrogen")?2:own.equals("nickel")?.5:1;
            for(int k=0;k<profile[t].length;k++)
                assertEquals(tag.distribution()==TagKind.Distribution.HOLDUP?0:f*profile[t][k],content.contents()[t][k],tag.id());
            assertFalse(content.capped()[t],tag.id());
        }
        assertNotSame(content.contents(),factors.assayContent(WORLD,"icheme:scaled").orElseThrow().contents(),"a copy on every call");
        String path="assays/bad.json";
        refused(withAssay("bad","{\"factors\":{\"nitrogen\":2},\"targets\":{\"acid_number\":1}}"),path,"content.factors/targets: ");
        refused(withAssay("bad","{}"),path,"content.factors/targets: ");
        refused(withAssay("bad","{\"targets\":{\"chlorine_ppm\":1}}"),path,"content.targets.chlorine_ppm: ");
        refused(withAssay("bad","{\"factors\":{\"salt\":2}}"),path,"content.factors.salt: ");
        refused(withAssay("bad","{\"factors\":{\"nitrogen\":-1}}"),path,"content.factors.nitrogen: ");
        refused(withAssay("bad","{\"targets\":{\"chloride_mg_per_kg\":10,\"hydrolysable_share\":1.5}}"),path,"content.targets.hydrolysable_share: ");
    }

    /**
     * The holdup weight (CONTENTS_DISPLAY_REVIEW.md): the twelve bundled cuts state one, crude_pc12's 1, rising with the
     * boiling point; the medium crude's salt by them, its whole what the assay reached (91 mg/kg chloride, 0.1667 of it
     * hydrolysable); a compound with no content record and the water weigh 1.
     */
    @Test void theCutsHoldupWeightsSpreadTheMediumCrudesSalt() {
        var catalog=MaterialCatalog.bundled();var names=catalog.conservedComponents(WORLD);var h=catalog.holdupWeights(WORLD);
        double last=0;
        for(int i=1;i<=12;i++) {
            String cut=String.format(java.util.Locale.ROOT,"crude_pc%02d",i);int k=names.indexOf(cut);
            assertTrue(k>=0,cut);assertTrue(h[k]>last,cut+" rises: "+h[k]);last=h[k];
        }
        assertEquals(1,h[names.indexOf("crude_pc12")]);
        assertEquals(1,h[names.size()-1],"the water");
        for(int k=0;k<names.size()-1;k++)if(!catalog.name(names.get(k)).kind().equals("petroleum_fraction"))assertEquals(1,h[k],names.get(k));
        var content=catalog.assayContent(WORLD,"icheme:medium_crude").orElseThrow();var w=massShares(catalog,WORLD,"icheme:medium_crude");
        var salt=content.contents()[catalog.tagIndex("salt")];
        double whole=0,first=Double.NaN;var line=new StringBuilder("HOLDUP medium crude salt mg/kg:");
        for(int k=0;k<names.size();k++) {
            whole+=w[k]*salt[k];
            if(!(salt[k]>0))continue;
            if(Double.isNaN(first))first=salt[k]/h[k];
            assertEquals(first,salt[k]/h[k],1e-12*first,names.get(k)+": in the ratio of the weights");
            line.append(String.format(java.util.Locale.ROOT," %s=%.2f",names.get(k),salt[k]*1e6));
        }
        System.out.println(line);
        double target=91e-6*(1-.1667);
        assertEquals(content.reached()[catalog.tagIndex("salt")],whole,1e-12*whole,"the whole is what the assay reached");
        assertEquals(target,whole,1e-3*target,"the medium crude's salt target");
        assertTrue(salt[names.indexOf("crude_pc12")]>5*salt[names.indexOf("crude_pc06")],"the residue holds the most per kg");
    }

    /** Case 6: a content block that names an unknown tag, a holdup tag, a tag without the carrier pseudocomponents, a value above the cap or a holdup weight not above 0 is refused. */
    @Test void anInvalidContentBlockIsRefusedWithItsFileAndTag() {
        String cut="properties/crude_pc12.json";
        refused(changed(cut,o->o.getAsJsonObject("content").addProperty("holdup_weight",0)),cut,"content.holdup_weight: ");
        refused(changed(cut,o->o.getAsJsonObject("content").addProperty("holdup_weight",-1)),cut,"content.holdup_weight: ");
        refused(changed(cut,o->o.getAsJsonObject("content").addProperty("chlorine",.001)),cut,"content.chlorine: ");
        refused(changed(cut,o->o.getAsJsonObject("content").addProperty("salt",.001)),cut,"content.salt: ");
        refused(changed(cut,o->o.getAsJsonObject("content").addProperty("ammonium",.001)),cut,"content.ammonium: ");
        refused(changed(cut,o->o.getAsJsonObject("content").addProperty("nickel",.003)),cut,"content.nickel: ");
        refused(changed(cut,o->o.getAsJsonObject("content").addProperty("nickel",-1e-9)),cut,"content.nickel: ");
        refused(changed(cut,o->o.getAsJsonObject("content").remove("revision")),cut,"content.revision: ");
        // A content block that states sulfur overrides the corrosion alias on that cut alone.
        var stated=MaterialCatalog.parse(changed(cut,o->o.getAsJsonObject("content").addProperty("sulfur",.05)));
        var names=stated.conservedComponents(WORLD);var row=stated.contentProfile(WORLD)[stated.tagIndex("sulfur")];
        assertEquals(.05,row[names.indexOf("crude_pc12")]);assertEquals(.0375187,row[names.indexOf("crude_pc11")],1e-15);
    }

    // ---------------- the sum bound on resins and asphaltenes (WP3b) ----------------

    /** The bundled bound: one group, its maximum on both records, read from the catalog. */
    @Test void theResinsAndAsphaltenesShareOneSumGroup() {
        var catalog=MaterialCatalog.bundled();
        var resins=catalog.tag("resins").orElseThrow();var asphaltenes=catalog.tag("asphaltenes").orElseThrow();
        assertEquals("resins_asphaltenes",resins.sumGroup());assertEquals(resins.sumGroup(),asphaltenes.sumGroup());
        assertEquals(resins.sumMaximum(),asphaltenes.sumMaximum());assertTrue(resins.sumMaximum()>0&&resins.sumMaximum()<=1);
        for(var tag:catalog.tags())if(tag!=resins&&tag!=asphaltenes){assertNull(tag.sumGroup(),tag.id());assertEquals(0,tag.sumMaximum(),tag.id());}
        // Every cut's default content is under the bound.
        var names=catalog.conservedComponents(WORLD);var profile=catalog.contentProfile(WORLD);
        int r=catalog.tagIndex("resins"),a=catalog.tagIndex("asphaltenes");
        for(int k=0;k<names.size();k++)assertTrue(profile[r][k]+profile[a][k]<=resins.sumMaximum(),names.get(k));
    }

    /** A sum group with one field missing, a maximum outside (0, 1], two maxima in one group, or a cut over its bound is refused. */
    @Test void anInvalidSumGroupIsRefused() {
        refused(changed("solutes/resins.json",o->o.remove("maximum_sum_per_kg_carrier")),"solutes/resins.json","maximum_sum_per_kg_carrier: ");
        refused(changed("solutes/resins.json",o->o.remove("sum_group")),"solutes/resins.json","sum_group: ");
        refused(changed("solutes/resins.json",o->o.addProperty("maximum_sum_per_kg_carrier",1.5)),"solutes/resins.json","maximum_sum_per_kg_carrier: ");
        refused(changed("solutes/resins.json",o->o.addProperty("maximum_sum_per_kg_carrier",0)),"solutes/resins.json","maximum_sum_per_kg_carrier: ");
        double bound=MaterialCatalog.bundled().tag("resins").orElseThrow().sumMaximum();
        var split=assertThrows(IllegalArgumentException.class,()->MaterialCatalog.parse(changed("solutes/asphaltenes.json",o->o.addProperty("maximum_sum_per_kg_carrier",bound/2))));
        assertTrue(split.getMessage().contains("sum group resins_asphaltenes"),split.getMessage());
        // crude_pc12 with both tags at their own caps: the pair sums above the bound.
        String cut="properties/crude_pc12.json";var bundled=MaterialCatalog.bundled();
        double resins=bundled.tag("resins").orElseThrow().maximumPerKgCarrier(),asphaltenes=bundled.tag("asphaltenes").orElseThrow().maximumPerKgCarrier();
        assertTrue(resins+asphaltenes>bound,"the caps allow a sum above the bound");
        var over=assertThrows(IllegalArgumentException.class,()->MaterialCatalog.parse(changed(cut,o->{o.getAsJsonObject("content").addProperty("resins",resins);o.getAsJsonObject("content").addProperty("asphaltenes",asphaltenes);})));
        assertTrue(over.getMessage().startsWith(ROOT+cut+": content.sum group resins_asphaltenes"),over.getMessage());
    }

    // ---------------- the bundled crudes' contents (WP3b) ----------------

    /** A target key of an assay's content block: its tag and its scale to kg per kg of crude (as the catalog reads it). */
    private static final Map<String,Object[]> TARGET_KEYS=Map.of("sulfur_mass_percent",new Object[]{"sulfur",.01},
            "resins_mass_percent",new Object[]{"resins",.01},"asphaltenes_mass_percent",new Object[]{"asphaltenes",.01},
            "acid_number",new Object[]{"acid",1e-3});

    /**
     * Each bundled crude states its contents: every target its block states is reached within 1e-9 relative and no tag is
     * capped; the chloride is split by the hydrolysable share; tags without a target keep factor 1 on the grade's own cuts.
     */
    @Test void eachBundledCrudeReachesItsContentTargets() {
        var catalog=MaterialCatalog.bundled();var names=catalog.conservedComponents(WORLD);int pc12=names.indexOf("crude_pc12");
        double bound=catalog.tag("resins").orElseThrow().sumMaximum();
        for(String assay:List.of("light_crude","medium_crude","heavy_crude","oil_sand_dilbit")) {
            var block=JsonParser.parseString(catalog.resources().get(ROOT+"assays/"+assay+".json")).getAsJsonObject().getAsJsonObject("content").getAsJsonObject("targets");
            var content=catalog.assayContent(WORLD,"icheme:"+assay).orElseThrow();
            var line=new StringBuilder("WP3B_ASSAY "+assay+":");
            for(var e:TARGET_KEYS.entrySet()) {
                int t=catalog.tagIndex((String)e.getValue()[0]);double target=block.get(e.getKey()).getAsDouble()*(double)e.getValue()[1];
                line.append(' ').append(e.getValue()[0]).append(" target ").append(target).append(" reached ").append(content.reached()[t]).append(" capped ").append(content.capped()[t]);
                assertFalse(content.capped()[t],assay+" "+e.getValue()[0]);
                assertEquals(target,content.reached()[t],1e-9*target,assay+" "+e.getValue()[0]);
            }
            double chloride=block.get("chloride_mg_per_kg").getAsDouble()*1e-6,share=block.get("hydrolysable_share").getAsDouble();
            int salt=catalog.tagIndex("salt"),hydrolysable=catalog.tagIndex("hydrolysable_chloride");
            assertEquals(chloride*(1-share),content.reached()[salt],1e-9*chloride,assay+" salt");
            assertEquals(chloride*share,content.reached()[hydrolysable],1e-9*chloride,assay+" hydrolysable chloride");
            assertFalse(content.capped()[salt]||content.capped()[hydrolysable],assay);
            int r=catalog.tagIndex("resins"),a=catalog.tagIndex("asphaltenes");
            for(int k=0;k<names.size();k++)assertTrue(content.contents()[r][k]+content.contents()[a][k]<=bound*(1+1e-15),assay+" "+names.get(k)+" under the sum bound");
            for(String tag:List.of("nitrogen","nickel","vanadium")) {
                int t=catalog.tagIndex(tag);assertFalse(content.capped()[t],assay+" "+tag);
                assertArrayEquals(catalog.contentProfile(WORLD)[t],content.contents()[t],assay+" "+tag+": factor 1 on the default profile");
                line.append(' ').append(tag).append(' ').append(content.reached()[t]);
            }
            line.append("; crude_pc12 resins ").append(content.contents()[r][pc12]).append(" asphaltenes ").append(content.contents()[a][pc12]);
            System.out.println(line);
        }
    }
}
