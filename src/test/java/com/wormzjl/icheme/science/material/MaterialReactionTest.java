package com.wormzjl.icheme.science.material;

import com.google.gson.*;
import com.wormzjl.icheme.science.reaction.Reaction;
import com.wormzjl.icheme.science.reaction.Reaction.Placement;
import com.wormzjl.icheme.science.reaction.Reaction.Site;
import java.util.*;
import java.util.function.Consumer;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * The transformation records (kind {@code reactions}, batch 2026-11-16-solute-reaction-system, WP4a): the six bundled
 * records load as the brief's table states them, and each refusal of the reader names its field.
 */
class MaterialReactionTest {
    private static final String ROOT="data/icheme/materials/";
    private static final MaterialCatalog CATALOG=MaterialCatalog.bundled();
    private static Map<String,String> changed(String path,Consumer<JsonObject> edit) { return MaterialCatalogTest.changed(path,edit); }
    private static void refused(Map<String,String> resources,String path,String field) {
        var failure=assertThrows(IllegalArgumentException.class,()->MaterialCatalog.parse(resources));
        assertTrue(failure.getMessage().startsWith(ROOT+path+": "+field),failure.getMessage());
    }
    private static Reaction record(String id){return CATALOG.reaction(id).orElseThrow(()->new AssertionError(id));}
    // ALL: every site a tag-pass record can name; CATALYST_BED is a catalytic record's and thermal cracking's (K1 of batch 2026-12-12-catalyst-records).
    private static final Set<Site> ALL=EnumSet.complementOf(EnumSet.of(Site.CATALYST_BED)),VESSELS=EnumSet.of(Site.VESSEL,Site.COLUMN_BOTTOM);
    /** kg of sodium hydroxide per kg of chlorine: the two tags' molar masses. */
    private static final double CAUSTIC=0.039997/0.035453;

    @Test void theSixRecordsLoadAsTheTableStatesThem() {
        // WPK-2: the six compounds' accounts (old list: the eleven records without them). CK-1: the mechanism's eight steps
        // (old list: the seventeen records without them; then 25). T1: the thermal cracking law (old list: the 25 records; now 26). T4: eight accounts and nine cracking steps (old list: the 26; now 43).
        assertEquals(List.of("ammonia_ionisation","ammonium_chloride","asphaltene_reaction","butene_1_account","carbon_dioxide_account","carbon_dioxide_gasification","carbon_hydrogasification",
                        "carbon_monoxide_account","carbon_oxidation","carbon_steam_gasification","caustic_in_water","caustic_on_oil",
                        "chloride_hydrolysis","core_coking","ethane_account","ethane_dehydrogenation","ethylene_account","hardness_in_water","hydrogen_account","hydrogen_chloride_ionisation","hydrogen_oxidation","hydrogen_sulfide_ionisation","isobutane_account","isobutane_dehydrogenation","isobutane_to_propylene","isobutene_account","methane_account","methane_partial_oxidation",
                        "methane_steam_reforming","n_butane_account","n_butane_dehydrogenation","n_butane_to_ethylene","n_butane_to_ethylene_hydrogen","n_butane_to_propylene",
                        "oxygen_account","propane_account","propane_dehydrogenation","propane_to_ethylene","propylene_account","resin_reaction","surface_coking","thermal_cracking","water_account","water_gas_shift","water_ionisation"),
                // K1 (batch 2026-12-12-catalyst-records): the catalytic records are CatalyticRecordTest's; the amines' loss is DegradationTest's.
                CATALOG.reactions().stream().filter(r->!(r.law() instanceof Reaction.Catalytic)&&!(r.law() instanceof Reaction.Degradation)).map(Reaction::id).toList(),"sorted by id");
        // T2: core_coking at r3 (its heat none, owner's X4), asphaltene_reaction and resin_reaction at r2 (they make cracked too).
        for(var r:CATALOG.reactions()){
            if(r.law() instanceof Reaction.Catalytic||r.law() instanceof Reaction.Degradation)continue; // CatalyticRecordTest and DegradationTest hold them
            String revision=r.id().equals("core_coking")?"-r3":r.id().equals("surface_coking")||r.id().equals("ammonium_chloride")||r.id().equals("asphaltene_reaction")||r.id().equals("resin_reaction")||r.id().equals("thermal_cracking")?"-r2":"-r1";
            assertEquals(r.id()+revision,r.revision(),"surface_coking at r2 since WP4s's law, core_coking at r3 since T2 took its heat away, ammonium_chloride since its solid (WP4d-4), the asphaltenes' and resins' records since they make cracked (T2)");
            // Steam generation (plan 3.1a): hardness_in_water names its own batch (old assertion: every record names the solute batch).
            assertTrue(r.source().contains(r.id().equals("hardness_in_water")?"batch 2026-12-04-steam-generation":r.id().equals("hydrogen_sulfide_ionisation")?"batch 2026-12-25-amine-absorption":"batch 2026-11-16-solute-reaction-system"),r.id());
        }
        // The heat: none states one per kg made since T2 (old: core_coking 0.5 MJ per kg of coke fines, D-r11 of WP4c): the
        // thermal cracking law books the cracking heat, per mole made (owner's X4).
        for(var r:CATALOG.reactions())assertEquals(0,r.enthalpyJoulePerKg(),r.id());

        var hydrolysis=record("chloride_hydrolysis");
        assertEquals(List.of(new Reaction.Use("hydrolysable_chloride",1)),hydrolysis.uses());
        assertEquals(List.of(new Reaction.Make("acid_chloride",1,Placement.WATER_ELSE_LIGHTEST_CUT)),hydrolysis.makes());
        var k=(Reaction.FirstOrder)hydrolysis.law();
        for(double t:new double[]{393.15,473.15,613.15,643.15})assertEquals(180*Math.exp(-5190/t),k.k(t),1e-14*k.k(t),"180 exp(-5190 / T) at "+t);
        assertEquals(new Reaction.Window(393,true,false,false),hydrolysis.window());assertEquals(ALL,hydrolysis.sites());

        for(String id:List.of("caustic_on_oil","caustic_in_water")) {
            var r=record(id);
            assertEquals(new Reaction.Transfer(true),r.law(),id);
            assertEquals(id.equals("caustic_on_oil")?"hydrolysable_chloride":"acid_chloride",r.uses().get(0).tag());assertEquals(1,r.uses().get(0).ratio());
            assertEquals("caustic",r.uses().get(1).tag());assertEquals(CAUSTIC,r.uses().get(1).ratio(),1e-15,id+": NaOH per Cl by the molar masses (the plan's 1.13)");
            assertEquals(List.of(new Reaction.Make("salt",1,Placement.SAME)),r.makes(),id+": chlorine kept");
            assertEquals(id.equals("caustic_on_oil")?new Reaction.Window(0,true,false,false):new Reaction.Window(0,false,true,false),r.window());
            assertEquals(ALL,r.sites());
        }
        // Batch 2026-12-04-steam-generation, plan 3.1a: hardness in free water, 2 HCl per CaCO3; acid_chloride first, so a water
        // without acid takes no term.
        var hard=record("hardness_in_water");
        assertEquals(new Reaction.Transfer(true),hard.law());
        assertEquals(List.of(new Reaction.Use("acid_chloride",1),new Reaction.Use("hardness",.10009/2/.035453)),hard.uses());
        assertEquals(1.41159,hard.uses().get(1).ratio(),5e-6,"the plan's 1.41159");
        assertEquals(.10009/2/.035453,CATALOG.tag("hardness").orElseThrow().molarMass()/2/CATALOG.tag("acid_chloride").orElseThrow().molarMass(),1e-15,"by the tags' molar masses");
        assertEquals(List.of(new Reaction.Make("salt",1,Placement.SAME)),hard.makes(),"chlorine kept");
        assertEquals(new Reaction.Window(0,false,true,false),hard.window());assertEquals(ALL,hard.sites());
        // The two tags count kg of chlorine and kg of sodium hydroxide.
        assertEquals(CAUSTIC,CATALOG.tag("caustic").orElseThrow().molarMass()/CATALOG.tag("hydrolysable_chloride").orElseThrow().molarMass(),1e-15);
        assertEquals(CATALOG.tag("salt").orElseThrow().molarMass(),CATALOG.tag("acid_chloride").orElseThrow().molarMass(),"both count chlorine");

        // The cores form (owner, D-r9): asphaltenes and resins react to cores; the cores above 1.3 x resins coke at once.
        var asphaltenes=record("asphaltene_reaction");var resins=record("resin_reaction");var coking=record("core_coking");
        var ka=(Reaction.FirstOrder)asphaltenes.law();var kr=(Reaction.FirstOrder)resins.law();
        for(double t:new double[]{613.15,643.15,673.15,703.15}) {
            double arrhenius=Math.exp(-25258*(1/t-1/673.15));
            assertEquals(4.333e-4*arrhenius,ka.k(t),1e-14*ka.k(t));assertEquals(2.167e-4*arrhenius,kr.k(t),1e-14*kr.k(t));
        }
        // T2: the share that does not become cores is cracked mass of its cut (THERMAL_CRACKING_PLAN.md 5.2); the cores first
        // (SolidPlan reads the first made tag).
        assertEquals(List.of(new Reaction.Use("asphaltenes",1)),asphaltenes.uses());
        assertEquals(List.of(new Reaction.Make("asphaltene_cores",.825,Placement.SAME),new Reaction.Make("cracked",.175,Placement.SAME)),asphaltenes.makes());
        assertEquals(List.of(new Reaction.Use("resins",1)),resins.uses());
        assertEquals(List.of(new Reaction.Make("asphaltene_cores",.55,Placement.SAME),new Reaction.Make("cracked",.45,Placement.SAME)),resins.makes());
        assertEquals(List.of(new Reaction.Use("asphaltene_cores",1)),coking.uses());assertEquals(List.of(new Reaction.Make("coke_fines",.7,Placement.SAME)),coking.makes());
        // The limit factor is the catalog's (owner: 1.3).
        var limit=((Reaction.Transfer)coking.law()).limit().orElseThrow();
        assertEquals("resins",limit.tag());assertEquals(1.3,limit.factor());
        for(var r:List.of(asphaltenes,resins,coking)){assertEquals(new Reaction.Window(613,true,false,false),r.window(),r.id());assertEquals(VESSELS,r.sites(),r.id());}
        var cores=CATALOG.tag("asphaltene_cores").orElseThrow();
        assertEquals(CATALOG.tag("asphaltenes").orElseThrow().molarMass(),cores.molarMass(),"the cores' molar mass is the asphaltenes'");
        assertNull(cores.sumGroup());
        for(var row:CATALOG.contentProfile("icheme:refinery")[CATALOG.tagIndex("asphaltene_cores")])assertEquals(0,row,"no default profile: cores are only made");

        var surface=record("surface_coking");
        var law=(Reaction.ThresholdDeposit)surface.law();
        assertEquals(List.of(-.66,-.33,4811.0,.02,.04,.2,4.0,500.0),List.of(law.reynoldsExponent(),law.prandtlExponent(),law.activationKelvin(),law.referenceBoreMetres(),law.factorReference(),law.factorMinimum(),law.factorMaximum(),law.fittedProcessHours()));
        assertEquals(2.7652e-9,law.removalPerPascal()/law.deposition(),1e-4*2.7652e-9,"the plan's ratio (WP4s)");
        assertEquals(new Reaction.Window(473,true,false,false),surface.window());assertEquals(EnumSet.of(Site.HEAT_SIDE),surface.sites());
        assertEquals(List.of(new Reaction.Make("coke_fines",1,Placement.SAME)),surface.makes());
    }

    @Test void eachInvalidRecordIsRefusedNamingItsField() {
        String h="reactions/chloride_hydrolysis.json",c="reactions/caustic_on_oil.json";
        refused(changed(h,o->o.getAsJsonArray("uses").get(0).getAsJsonObject().addProperty("tag","no_such_tag")),h,"uses[0].tag: unknown tag no_such_tag");
        refused(changed(h,o->o.getAsJsonArray("makes").get(0).getAsJsonObject().addProperty("tag","no_such_tag")),h,"makes[0].tag: unknown tag");
        for(double ratio:new double[]{0,-1})refused(changed(h,o->o.getAsJsonArray("makes").get(0).getAsJsonObject().addProperty("ratio",ratio)),h,"makes[0].ratio: ");
        refused(changed(c,o->o.getAsJsonArray("uses").get(1).getAsJsonObject().addProperty("ratio",0)),c,"uses[1].ratio: ");
        refused(changed(h,o->o.getAsJsonObject("law").addProperty("type","second_order")),h,"law.type: ");
        refused(changed(h,o->o.getAsJsonObject("law").addProperty("rate_per_second",-1)),h,"law.rate_per_second: ");
        refused(changed(c,o->o.getAsJsonObject("law").addProperty("at_once",false)),c,"law.at_once: ");
        refused(changed(h,o->o.getAsJsonObject("law").add("limit",JsonParser.parseString("{\"tag\":\"resins\",\"factor\":1.3}"))),h,"law.limit: only an at-once transfer");
        refused(changed("reactions/core_coking.json",o->o.getAsJsonObject("law").getAsJsonObject("limit").addProperty("tag","no_such_tag")),"reactions/core_coking.json","law.limit.tag: unknown tag");
        refused(changed(h,o->o.addProperty("enthalpy","hess")),h,"enthalpy: ");
        // A heat (D-r11) only where the first made tag becomes a solid, finite and not 0, and one record per such tag.
        refused(changed(h,o->o.add("enthalpy",JsonParser.parseString("{\"joule_per_kg_made\":1000}"))),h,"enthalpy: a heat per kg made needs a first made tag with a solid block");
        String k="reactions/core_coking.json";
        refused(changed(k,o->o.add("enthalpy",JsonParser.parseString("{\"joule_per_kg_made\":0}"))),k,"enthalpy.joule_per_kg_made: ");
        refused(changed(k,o->o.add("enthalpy",JsonParser.parseString("{\"joule_per_kg_made\":5e5,\"per_mole\":1}"))),k,"enthalpy.per_mole: unknown field");
        refused(changed(k,o->o.add("enthalpy",JsonParser.parseString("[1]"))),k,"enthalpy: expected none or an object");
        // T2: core_coking states none since X4; with a heat of its own again, a second record's heat of coke_fines is refused.
        refused(MaterialCatalogTest.changed(changed(k,o->o.add("enthalpy",JsonParser.parseString("{\"joule_per_kg_made\":5e5}"))),"reactions/surface_coking.json",
                o->o.add("enthalpy",JsonParser.parseString("{\"joule_per_kg_made\":1000}"))),"reactions/surface_coking.json","enthalpy: core_coking already states the heat of coke_fines");
        refused(changed(h,o->o.getAsJsonObject("window").addProperty("oil","maybe")),h,"window.oil: ");
        refused(changed(h,o->o.add("sites",JsonParser.parseString("[\"pipe\"]"))),h,"sites: ");
        // A placement the made tag cannot take: coke fines ride only on the cuts, not on the water.
        refused(changed(h,o->o.getAsJsonArray("makes").get(0).getAsJsonObject().addProperty("tag","coke_fines")),h,"makes[0].placement: water_else_lightest_cut");
        // same: the first used tag rides on the water too, coke fines do not.
        refused(changed(c,o->o.getAsJsonArray("makes").get(0).getAsJsonObject().addProperty("tag","coke_fines")),c,"makes[0].placement: same");
        refused(changed(h,o->o.getAsJsonArray("uses").get(0).getAsJsonObject().addProperty("ratio",2)),h,"uses: the first used tag's ratio is 1");
        // A cycle: acid chloride made back into hydrolysable chloride.
        var cycle=changed("reactions/resin_reaction.json",o->{
            o.add("uses",JsonParser.parseString("[{\"tag\":\"acid_chloride\",\"ratio\":1}]"));
            o.add("makes",JsonParser.parseString("[{\"tag\":\"hydrolysable_chloride\",\"ratio\":1,\"placement\":\"same\"}]"));
        });
        var failure=assertThrows(IllegalArgumentException.class,()->MaterialCatalog.parse(cycle));
        assertTrue(failure.getMessage().contains("cycle"),failure.getMessage());
    }

    /** The speciation records (WP4b-1, plan 7.4; hydrogen sulfide's, W1 of batch 2026-12-25-amine-absorption) load as the brief's table states them. */
    @Test void theIonisationRecordsLoad() {
        assertEquals(List.of("ammonia_ionisation","hydrogen_chloride_ionisation","hydrogen_sulfide_ionisation","water_ionisation"),CATALOG.ionisations().stream().map(Reaction::id).toList(),"sorted by id");
        var acid=(Reaction.Ionisation)record("hydrogen_chloride_ionisation").law();
        assertEquals(new Reaction.Ionisation(Reaction.Ionisation.Kind.ACID,"HydrogenChloride","acid_chloride",2.03e6,298.15,9000,true,OptionalDouble.of(.1433)),acid);
        assertEquals(new Reaction.Ionisation(Reaction.Ionisation.Kind.ACID,"HydrogenSulfide","bisulfide",1.019e-8,298.15,-55,false,OptionalDouble.of(0)),record("hydrogen_sulfide_ionisation").law());
        var base=(Reaction.Ionisation)record("ammonia_ionisation").law();
        assertEquals(new Reaction.Ionisation(Reaction.Ionisation.Kind.BASE,"Ammonia","ammonium",1.05e11,298.15,10490,false,OptionalDouble.empty()),base);
        var water=(Reaction.Ionisation)record("water_ionisation").law();
        assertEquals(new Reaction.Ionisation(Reaction.Ionisation.Kind.WATER,null,null,1e-14,298.15,-6710,false,OptionalDouble.empty()),water);
        for(var r:CATALOG.ionisations()) {
            assertTrue(r.uses().isEmpty()&&r.makes().isEmpty(),r.id());
            assertEquals(new Reaction.Window(0,false,true,false),r.window(),r.id());assertEquals(EnumSet.of(Site.VESSEL),r.sites(),r.id());
        }
        assertEquals(2.03e6*Math.exp(9000*(1/373.15-1/298.15)),acid.constant(373.15),1e-12*acid.constant(373.15));
        // The tag pass orders the other records' tags as before: the speciation records name none.
        var tags=CATALOG.tags().stream().map(t->t.id()).toList();
        assertArrayEquals(Reaction.order(CATALOG.reactions().stream().filter(r->!(r.law() instanceof Reaction.Ionisation)).toList(),tags),Reaction.order(CATALOG.reactions(),tags));
    }

    /** The salt's equilibrium record (WP4d-1, plan 7.5) loads as the brief states it; no pass orders or applies it. */
    @Test void theAmmoniumChlorideRecordLoads() {
        var r=record("ammonium_chloride");
        assertEquals("ammonium_chloride-r2",r.revision(),"WP4d-4: the law names its solid");
        assertEquals(List.of("ammonium_chloride"),CATALOG.equilibria().stream().map(Reaction::id).toList());
        assertEquals(new Reaction.Equilibrium(34.29,21193,.05349,1530,.3,"icheme:ammonium_chloride","50"),r.law());
        // WP4d-4: its solid's record loads (the record's density, 84.1 J/mol K over 53.49 g/mol).
        var solid=CATALOG.solids().materials().get("icheme:ammonium_chloride");
        assertNotNull(solid,"the salt's solid record");
        assertEquals(1530,solid.density());
        assertEquals("ammonium_chloride_solid-r1",solid.revision());
        assertEquals(List.of(new Reaction.Use("ammonium",1),new Reaction.Use("acid_chloride",1)),r.uses());
        assertTrue(r.makes().isEmpty());
        assertEquals(new Reaction.Window(0,false,false,false,true),r.window(),"free water forbidden");
        assertEquals(EnumSet.of(Site.HEAT_SIDE,Site.VESSEL),r.sites());
        assertEquals(0,r.enthalpyJoulePerKg());
        var law=(Reaction.Equilibrium)r.law();
        assertEquals(Math.exp(34.29-21193/403.0),law.constant(403.0),1e-12*law.constant(403.0));
        var tags=CATALOG.tags().stream().map(t->t.id()).toList();
        assertArrayEquals(Reaction.order(CATALOG.reactions().stream().filter(x->!(x.law() instanceof Reaction.Equilibrium)).toList(),tags),Reaction.order(CATALOG.reactions(),tags),"it orders nothing");
    }

    @Test void anInvalidEquilibriumRecordIsRefusedNamingItsField() {
        String e="reactions/ammonium_chloride.json";
        refused(changed(e,o->o.getAsJsonArray("uses").get(0).getAsJsonObject().addProperty("tag","salt")),e,"uses[0].tag: salt is no account");
        refused(changed(e,o->o.getAsJsonArray("uses").get(1).getAsJsonObject().addProperty("tag","ammonium")),e,"uses: an equilibrium record uses two tags");
        refused(changed(e,o->o.add("uses",JsonParser.parseString("[{\"tag\":\"ammonium\",\"ratio\":1}]"))),e,"uses: an equilibrium record uses two tags");
        refused(changed(e,o->o.getAsJsonArray("uses").get(1).getAsJsonObject().addProperty("ratio",2)),e,"uses[1].ratio: an equilibrium record uses one mole of each");
        refused(changed(e,o->o.add("makes",JsonParser.parseString("[{\"tag\":\"salt\",\"ratio\":1,\"placement\":\"same\"}]"))),e,"makes: an equilibrium record makes no tag");
        refused(changed(e,o->o.getAsJsonObject("law").addProperty("slope_kelvin",0)),e,"law.slope_kelvin: ");
        refused(changed(e,o->o.getAsJsonObject("law").addProperty("salt_density_kg_per_m3",-1)),e,"law.salt_density_kg_per_m3: ");
        refused(changed(e,o->o.getAsJsonObject("law").addProperty("enthalpy",1)),e,"law.enthalpy: unknown field");
        refused(changed(e,o->o.getAsJsonObject("law").remove("intercept")),e,"law.intercept");
        refused(changed(e,o->o.getAsJsonObject("window").addProperty("free_water","sometimes")),e,"window.free_water: expected required, forbidden or absent");
        refused(changed(e,o->o.getAsJsonObject("window").addProperty("oil","forbidden")),e,"window.oil: expected required or absent");
        // Two accounts of one kind: the hydrogen chloride's ion twice is refused above; an acid's and a non-account below.
        var base=changed(e,o->o.getAsJsonArray("uses").get(0).getAsJsonObject().addProperty("tag","caustic"));
        refused(base,e,"uses[0].tag: caustic is no account");
        // WP4d-4: the law's solid block.
        refused(changed(e,o->o.getAsJsonObject("law").getAsJsonObject("solid").addProperty("material","icheme:no_such_solid")),e,"law.solid.material: unresolved icheme:no_such_solid");
        refused(changed(e,o->o.getAsJsonObject("law").getAsJsonObject("solid").remove("size_micrometres")),e,"law.solid.size_micrometres");
        refused(changed(e,o->o.getAsJsonObject("law").getAsJsonObject("solid").addProperty("flag_mass_fraction",.1)),e,"law.solid.flag_mass_fraction: unknown field");
        refused(changed(e,o->o.getAsJsonObject("law").addProperty("solid","icheme:ammonium_chloride")),e,"law.solid");
        // Absent: no solid in a vessel, the law before the field.
        var without=MaterialCatalog.parse(changed(e,o->o.getAsJsonObject("law").remove("solid")));
        var law=(Reaction.Equilibrium)without.reaction("ammonium_chloride").orElseThrow().law();
        assertNull(law.solidMaterial());assertNull(law.solidSizeMicrometres());
    }

    /** WPK-2: the six compounds' accounts load, each tag an account of its compound at the compound's molar mass. */
    @Test void theSixAccountRecordsLoad() {
        var compounds=Map.of("oxygen","Oxygen","carbon_monoxide","CarbonMonoxide","carbon_dioxide","CarbonDioxide","hydrogen","Hydrogen","methane","Methane","water","Water");
        var molar=Map.of("oxygen",.0319988,"carbon_monoxide",.0280101,"carbon_dioxide",.0440095,"hydrogen",.00201588,"methane",.0160428,"water",.01801528);
        var accounts=com.wormzjl.icheme.science.solute.TagModel.accountsOf(CATALOG.reactions(),CATALOG.tags());
        for(var e:compounds.entrySet()) {
            String tag=e.getKey()+"_account";
            var r=record(tag);
            assertEquals(tag+"-r1",r.revision());
            assertEquals(new Reaction.Account(e.getValue()),r.law());
            assertEquals(List.of(new Reaction.Use(tag,1)),r.uses());
            assertTrue(r.makes().isEmpty());
            assertEquals(new Reaction.Window(0,false,false,false,false),r.window());
            assertEquals(EnumSet.of(Site.VESSEL),r.sites());
            assertEquals(0,r.enthalpyJoulePerKg());
            var kind=CATALOG.tags().stream().filter(t->t.id().equals(tag)).findFirst().orElseThrow();
            // WPK-2b: class bound (a compound in transit moves with its carrier over every phase), on every carrier.
            assertEquals(com.wormzjl.icheme.science.solute.TagKind.TagClass.BOUND,kind.tagClass());
            assertEquals(EnumSet.allOf(com.wormzjl.icheme.science.solute.TagKind.Carrier.class),kind.carriers());
            assertEquals(com.wormzjl.icheme.science.solute.TagKind.Ion.NONE,kind.ion());
            assertEquals(molar.get(e.getKey()),kind.molarMass(),0,"the compound's dataset");
            assertTrue(accounts[CATALOG.tags().indexOf(kind)],tag+" is an account");
        }
        // The pass orders nothing new: an account makes no tag.
        var tags=CATALOG.tags().stream().map(t->t.id()).toList();
        assertArrayEquals(Reaction.order(CATALOG.reactions().stream().filter(x->!(x.law() instanceof Reaction.Account)).toList(),tags),Reaction.order(CATALOG.reactions(),tags));
    }

    @Test void anInvalidAccountRecordIsRefusedNamingItsField() {
        String a="reactions/oxygen_account.json";
        refused(changed(a,o->o.getAsJsonObject("law").addProperty("compound","NoSuchCompound")),a,"law.compound: unknown compound NoSuchCompound");
        refused(changed(a,o->o.getAsJsonObject("law").addProperty("compound","Methane")),a,"law.compound: Methane already has the account methane_account");
        refused(changed(a,o->o.getAsJsonObject("law").remove("compound")),a,"law.compound");
        refused(changed(a,o->o.getAsJsonObject("law").addProperty("rate_per_second",1)),a,"law.rate_per_second: unknown field");
        refused(changed(a,o->o.getAsJsonArray("uses").get(0).getAsJsonObject().addProperty("tag","no_such_tag")),a,"uses[0].");
        refused(changed(a,o->o.getAsJsonArray("uses").get(0).getAsJsonObject().addProperty("tag","acid_chloride")),a,"uses[0].tag: acid_chloride is the ion of hydrogen_chloride_ionisation");
        // The records are checked in id order: methane's, before oxygen's, meets the tag twice.
        refused(changed(a,o->o.getAsJsonArray("uses").get(0).getAsJsonObject().addProperty("tag","methane_account")),"reactions/methane_account.json","uses[0].tag: methane_account is already the account of oxygen_account");
        refused(changed(a,o->o.add("uses",JsonParser.parseString("[]"))),a,"uses: at least one used tag");
        refused(changed(a,o->o.add("makes",JsonParser.parseString("[{\"tag\":\"carbon_dioxide_account\",\"ratio\":1,\"placement\":\"same\"}]"))),a,"makes: an account law makes no tags");
        refused(changed(a,o->o.getAsJsonObject("law").addProperty("type","ledger")),a,"law.type: expected first_order, transfer, threshold_deposit, ionisation, equilibrium, account, kinetic, cracking, catalytic or degradation, got ledger");
    }

    /** CK-1: the mechanism's eight steps load with the law kinetic, as the brief's tables state them. */
    @Test void theMechanismsStepsLoad() {
        var gas=Map.of("methane_partial_oxidation",new double[]{2474301830.84,0,15096.586005},"methane_steam_reforming",new double[]{300000,0,15096.586005},
                "hydrogen_oxidation",new double[]{3.82392101129e13,-1,20128.78134},"water_gas_shift",new double[]{2750000,0,10064.39067});
        var surface=Map.of("carbon_oxidation",new double[]{7156857.59145,17967},"carbon_steam_gasification",new double[]{202955.663041,21060},
                "carbon_dioxide_gasification",new double[]{202955.663041,21060},"carbon_hydrogasification",new double[]{98.6019415585,17921});
        for(var r:CATALOG.reactions()) {
            if(!(r.law() instanceof Reaction.Kinetic law)) { assertFalse(gas.containsKey(r.id())||surface.containsKey(r.id()),r.id()); continue; }
            if(!law.combustion()) continue; // T4: the cracking set, LightCrackingTest
            assertEquals("kinetic",law.name());
            assertEquals(List.of(),r.uses()); assertEquals(List.of(),r.makes()); assertEquals(Set.of(Site.HEAT_SIDE),r.sites()); assertEquals(0,r.enthalpyJoulePerKg());
            if(law.phase()==Reaction.Kinetic.Phase.GAS) {
                var c=gas.get(r.id()); assertArrayEquals(c,new double[]{law.constant(),law.temperatureExponent(),law.activationKelvin()},r.id());
                assertEquals(1000,law.fittedFromKelvin()); assertEquals(r.id().endsWith("reforming")||r.id().endsWith("shift"),law.reversible(),r.id());
            } else {
                var c=surface.get(r.id()); assertArrayEquals(c,new double[]{law.constant(),law.activationKelvin()},r.id());
                assertEquals("icheme:coke",law.solid()); assertEquals(!r.id().equals("carbon_oxidation"),law.reversible(),r.id());
            }
        }
        assertEquals(8,CATALOG.reactions().stream().filter(r->r.law() instanceof Reaction.Kinetic k&&k.combustion()).count());
        assertEquals(9,CATALOG.reactions().stream().filter(r->r.law() instanceof Reaction.Kinetic k&&!k.combustion()).count());
        var oxidation=(Reaction.Kinetic)record("carbon_oxidation").law();
        assertEquals(2,oxidation.branches().size()); assertEquals(2512,oxidation.branchConstant()); assertEquals(6240,oxidation.branchKelvin()); assertEquals("Oxygen",oxidation.driving());
        assertEquals(List.of(new Reaction.Kinetic.Order("Methane",.5),new Reaction.Kinetic.Order("Oxygen",1.25)),((Reaction.Kinetic)record("methane_partial_oxidation").law()).orders());
        // No tag pass, site or order reads them: the tag order is the one without them.
        var tags=CATALOG.tags().stream().map(com.wormzjl.icheme.science.solute.TagKind::id).toList();
        assertArrayEquals(Reaction.order(CATALOG.reactions().stream().filter(x->!(x.law() instanceof Reaction.Kinetic)).toList(),tags),Reaction.order(CATALOG.reactions(),tags));
    }

    @Test void anInvalidKineticRecordIsRefusedNamingItsField() {
        String g="reactions/methane_partial_oxidation.json",s="reactions/carbon_steam_gasification.json",o2="reactions/carbon_oxidation.json";
        java.util.function.Function<JsonObject,JsonObject> law=o->o.getAsJsonObject("law");
        java.util.function.Function<JsonObject,JsonObject> first=o->law.apply(o).getAsJsonArray("species").get(0).getAsJsonObject();
        java.util.function.Function<JsonObject,JsonObject> third=o->law.apply(o).getAsJsonArray("species").get(2).getAsJsonObject();
        refused(changed(g,o->law.apply(o).addProperty("rate",1)),g,"law.rate: unknown field");
        refused(changed(g,o->third.apply(o).addProperty("compound","NoSuchCompound")),g,"law.species[2].compound: NoSuchCompound is no component with an ideal-gas thermochemistry");
        refused(changed(g,o->third.apply(o).addProperty("compound","N-pentane")),g,"law.species[2].compound: N-pentane is no component with an ideal-gas thermochemistry");
        refused(changed(g,o->first.apply(o).addProperty("coefficient",-2)),g,"law.species: the elements do not balance, C -1.0 per mole");
        refused(changed(g,o->law.apply(o).getAsJsonArray("orders").get(0).getAsJsonObject().addProperty("compound","Hydrogen")),g,"law.orders: Hydrogen is no reactant");
        refused(changed(g,o->law.apply(o).addProperty("pre_exponential",0)),g,"law.pre_exponential: above 0 and finite");
        refused(changed(g,o->law.apply(o).add("activation_kelvin",new JsonPrimitive(new java.math.BigDecimal("1e400")))),g,"law.activation_kelvin: nonfinite");
        refused(changed(g,o->law.apply(o).add("branches",new JsonArray())),g,"law.branches: only a surface step has branches");
        refused(changed(g,o->o.add("uses",JsonParser.parseString("[{\"tag\":\"acid_chloride\",\"ratio\":1}]"))),g,"uses: a kinetic record uses no tags");
        refused(changed(s,o->law.apply(o).addProperty("solid","icheme:no_such_solid")),s,"law.solid: unresolved icheme:no_such_solid, not a solids record");
        refused(changed(s,o->law.apply(o).addProperty("solid","icheme:demo_particle")),s,"law.solid: icheme:demo_particle has no carbon_thermochemistry");
        refused(changed(s,o->law.apply(o).addProperty("driving","Hydrogen")),s,"law.driving: Hydrogen is no reactant");
        refused(changed(s,o->law.apply(o).addProperty("rate_mol_per_m2_second_bar",-1)),s,"law.rate_mol_per_m2_second_bar: above 0 and finite");
        refused(changed(s,o->law.apply(o).add("branches",new JsonArray())),s,"law.species: a surface step has species or branches, one of them");
        refused(changed(s,o->law.apply(o).remove("species")),s,"law.species: a surface step has species or branches, one of them");
        refused(changed(o2,o->law.apply(o).getAsJsonArray("branches").get(1).getAsJsonObject().getAsJsonArray("species").get(1).getAsJsonObject().addProperty("coefficient",2)),
                o2,"law.branches[1].species: the elements do not balance, C 1.0 per mole");
        refused(changed(o2,o->law.apply(o).remove("branch_ratio")),o2,"law.branch_ratio: required field");
        refused(changed(o2,o->law.apply(o).addProperty("phase","liquid")),o2,"law.phase: expected gas or surface, got liquid");
    }

    @Test void anInvalidIonisationRecordIsRefusedNamingItsField() {
        String a="reactions/hydrogen_chloride_ionisation.json",b="reactions/ammonia_ionisation.json";
        refused(changed(a,o->o.getAsJsonObject("law").addProperty("volatile","NoSuchCompound")),a,"law.volatile: unknown compound NoSuchCompound");
        refused(changed(a,o->o.getAsJsonObject("law").addProperty("ion","ammonium")),a,"law.ion: an acid's ion is an anion");
        refused(changed(b,o->o.getAsJsonObject("law").addProperty("ion","acid_chloride")),b,"law.ion: a base's ion is a cation");
        refused(changed(a,o->o.add("uses",JsonParser.parseString("[{\"tag\":\"acid_chloride\",\"ratio\":1}]"))),a,"uses: an ionisation record uses no tags");
        refused(changed(a,o->o.add("makes",JsonParser.parseString("[{\"tag\":\"acid_chloride\",\"ratio\":1,\"placement\":\"same\"}]"))),a,"makes: an ionisation record makes no tags");
        refused(changed(a,o->o.getAsJsonObject("law").addProperty("kind","salt")),a,"law.kind: ");
        refused(changed("reactions/water_ionisation.json",o->o.getAsJsonObject("law").addProperty("strong",true)),"reactions/water_ionisation.json","law.strong: ");
        refused(changed(b,o->o.getAsJsonObject("law").addProperty("bromley",.1)),b,"law.bromley: ");
        // A second record for one volatile, and a second water record.
        for(String path:new String[]{a,"reactions/water_ionisation.json"}) {
            var resources=new HashMap<>(CATALOG.resources());
            var copy=JsonParser.parseString(resources.get(ROOT+path)).getAsJsonObject();copy.addProperty("id","zz_second");
            resources.put(ROOT+"reactions/zz_second.json",copy.toString());
            var failure=assertThrows(IllegalArgumentException.class,()->MaterialCatalog.parse(resources));
            assertTrue(failure.getMessage().startsWith(ROOT+"reactions/zz_second.json: law."),failure.getMessage());
            assertTrue(failure.getMessage().contains(path.equals(a)?"law.volatile: HydrogenChloride already has the record hydrogen_chloride_ionisation":"law.kind: a second water record, after water_ionisation"),failure.getMessage());
        }
    }
}
