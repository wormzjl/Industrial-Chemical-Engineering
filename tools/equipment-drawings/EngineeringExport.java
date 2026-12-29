package com.wormzjl.icheme.science.equipment;
import java.nio.file.*;
import java.util.*;
import java.lang.reflect.*;
import com.google.gson.Gson;
import com.wormzjl.icheme.science.equipment.design.UnitRatings;
public class EngineeringExport {
 static Gson gson=new Gson();static Path out;static List<Map<String,Object>> entries=new ArrayList<>(),excluded=new ArrayList<>();
 static EquipmentShape.Heading heading;static Set<String> selected;static String snapshot;
 public static void main(String[] args)throws Exception{
  if(args.length!=4)throw new IllegalArgumentException("Expected geometry-directory, source snapshot, heading, comma-separated selection or *");
  snapshot=args[1];heading=EquipmentShape.Heading.valueOf(args[2]);selected=args[3].equals("ALL")||args[3].equals("*")?Set.of():Set.of(args[3].toUpperCase(Locale.ROOT).split(","));
  out=Path.of(args[0]);Files.createDirectories(out);
  for(var form:VesselPlacement.Form.values()){
   if(form==VesselPlacement.Form.CROSSWISE)continue;
   var kind=form.kind();
   var size=ConstructorDefaults.sizes(form);EquipmentShape s;
   if(kind==EquipmentShape.Kind.DRUM){double d=size.diameter();int sup=EquipmentShape.defaultSupport(d,form.orientation());s=EquipmentShape.drum(d,size.length(),form.orientation(),heading,sup);}
   else if(kind==EquipmentShape.Kind.COLUMN){
    double d=size.diameter(),small=EquipmentShape.MIN_DIAMETER,large=EquipmentShape.MAX_COLUMN_DIAMETER;
    emit(form.name(),EquipmentShape.column(d,new ColumnTrays(32,18,List.of(10,24),List.of(33),List.of(new ColumnTrays.Pumparound(26,20))),heading,EquipmentShape.minimumSkirt(d)));
    emit("COLUMN_SMALLEST",EquipmentShape.column(small,ColumnTrays.simple(20,10),heading,EquipmentShape.minimumSkirt(small)));
    emit("COLUMN_LARGEST",EquipmentShape.column(large,ColumnTrays.simple(20,10),heading,EquipmentShape.minimumSkirt(large)));
    emit("COLUMN_LOWER_ACCESS",EquipmentShape.column(7.5,new ColumnTrays(40,37,List.of(10,18,28),List.of(41),
      List.of(new ColumnTrays.Pumparound(10,8),new ColumnTrays.Pumparound(18,16),new ColumnTrays.Pumparound(28,26))),heading,4));
    continue;
   }
   else if(kind.storage())s=new EquipmentShape(kind,size.diameter(),size.length(),UnitDesign.of(kind).orientation(),heading,UnitDesign.of(kind).minSupport(size.diameter(),size.length()),null,List.of(),ProcessUnit.Bank.ONE,false,0,TowerBank.ONE,MachineDuty.NONE);
   else {int support=UnitDesign.of(kind).minSupport(size.diameter(),size.length());s=EquipmentShape.unit(kind,size.diameter(),size.length(),heading,support);}
   if(kind==EquipmentShape.Kind.MOTOR){
    var powers=MachineDuty.MOTOR_POWERS;
    emit("MOTOR_SMALLEST",EquipmentShape.unit(kind,powers.getFirst(),1,heading,0));
    emit("MOTOR_SMALL",EquipmentShape.unit(kind,250,1,heading,0));
    emit("MOTOR_LARGE_MIN",EquipmentShape.unit(kind,MachineDuty.step(powers,MotorDesign.LOW_VOLTAGE,1),1,heading,0));
    emit("MOTOR_LARGE",EquipmentShape.unit(kind,2500,1,heading,0));
    emit("MOTOR_5600",EquipmentShape.unit(kind,5600,1,heading,0));
    emit("MOTOR_LARGEST",EquipmentShape.unit(kind,powers.getLast(),1,heading,0));
   }
   else if(kind==EquipmentShape.Kind.GENERATOR){emit("GENERATOR_SMALL",EquipmentShape.unit(kind,250,1,heading,0));emit("GENERATOR_LARGE",EquipmentShape.unit(kind,2500,1,heading,0));emit("GENERATOR_TURBO",EquipmentShape.unit(kind,400000,1,heading,0).withDuty(MachineDuty.generator(400000,2)));emit("GENERATOR_LARGEST",EquipmentShape.unit(kind,200000,1,heading,0));emit("GENERATOR_TURBO_AIR",EquipmentShape.unit(kind,100000,1,heading,0).withDuty(MachineDuty.generator(100000,2)));emit("GENERATOR_LADDER_1000",EquipmentShape.unit(kind,1000,1,heading,0));emit("GENERATOR_LADDER_5000",EquipmentShape.unit(kind,5000,1,heading,0));emit("GENERATOR_LADDER_10000",EquipmentShape.unit(kind,10000,1,heading,0));emit("GENERATOR_LADDER_31500",EquipmentShape.unit(kind,31500,1,heading,0));emit("GENERATOR_LADDER2_31500",EquipmentShape.unit(kind,31500,1,heading,0).withDuty(MachineDuty.generator(31500,2)));emit("GENERATOR_LADDER2_250000",EquipmentShape.unit(kind,250000,1,heading,0).withDuty(MachineDuty.generator(250000,2)));}
   else if(kind==EquipmentShape.Kind.STEAM_TURBINE){emit("STEAM_TURBINE",EquipmentShape.unit(kind,1.6,1,heading,0).withDuty(MachineDuty.turbine(12800,MachineDuty.Steam.HP,10)));emit("STEAM_TURBINE_MP",EquipmentShape.unit(kind,1,1,heading,0).withDuty(MachineDuty.turbine(5000,MachineDuty.Steam.MP,10)));emit("STEAM_TURBINE_LP",EquipmentShape.unit(kind,1,1,heading,0).withDuty(MachineDuty.turbine(5000,MachineDuty.Steam.LP,10)));emit("STEAM_TURBINE_LP_TANDEM",EquipmentShape.unit(kind,3,1,heading,0).withDuty(MachineDuty.turbine(63000,MachineDuty.Steam.LP,10)));emit("STEAM_TURBINE_LP_DOUBLE",EquipmentShape.unit(kind,3,1,heading,0).withDuty(MachineDuty.turbine(150000,MachineDuty.Steam.LP,10)));emit("STEAM_TURBINE_TANDEM_80",EquipmentShape.unit(kind,3,1,heading,0).withDuty(MachineDuty.turbine(80000,MachineDuty.Steam.MP,10)));emit("STEAM_TURBINE_TANDEM_300",EquipmentShape.unit(kind,3,1,heading,0).withDuty(MachineDuty.turbine(300000,MachineDuty.Steam.HP,10)));}
   else if(kind==EquipmentShape.Kind.GAS_TURBINE){
    emit("GAS_TURBINE",s);
    var models=com.wormzjl.icheme.science.machine.PrimeMover.models(com.wormzjl.icheme.science.machine.PrimeMover.Family.GAS_TURBINE);
    for(int model=1;model<=models.size();model++) for(int route : new int[]{TurbineExhaustLayout.PACKAGE_STACK,TurbineExhaustLayout.PACKAGE_RECOVERY}){
     var turbine=EquipmentShape.unit(kind,model,route,heading,0);
     String id="GAS_TURBINE_"+(route==TurbineExhaustLayout.PACKAGE_STACK?"DIRECT":"RECOVERY")+"_"+models.get(model-1).name().replace('-','_');
     emit(id,turbine);
     emit(id+"_LOW",turbine,0,RenderDetail.LOW);
    }
   }
   else if(kind==EquipmentShape.Kind.COMBUSTION_ENGINE){
    var ids=List.of("COMBUSTION_ENGINE_SMALLEST","COMBUSTION_ENGINE_1MW","COMBUSTION_ENGINE_2MW",
      "COMBUSTION_ENGINE","COMBUSTION_ENGINE_MEDIUM_V","COMBUSTION_ENGINE_15MW","COMBUSTION_ENGINE_LARGEST");
    for(int i=0;i<ids.size();i++){
     var engine=EquipmentShape.unit(kind,i+1,1,heading,0);
     emit(ids.get(i),engine);
     emit(ids.get(i)+"_LOW",engine,0,RenderDetail.LOW);
    }
   }
   else if(kind==EquipmentShape.Kind.PUMP){
    emit("PUMP_OH2",EquipmentShape.unit(kind,.1,1,heading,0));
    for(double[] at:new double[][]{{.05,5},{.05,80},{.15,100},{.4,100}}){
     String id=at[0]==.15?"PUMP_OH2_FLUSH_SUPPORT":at[0]==.4?"PUMP_OH2_LARGEST":at[1]==5?"PUMP_OH2_SMALLEST":"PUMP_OH2_LOW_LIMIT";
     emit(id,EquipmentShape.unit(kind,at[0],1,heading,0).withDuty(MachineDuty.pump(UnitRatings.pumpFlow(at[0]),at[1],2)));
    }
    emit("PUMP_OH2_65",EquipmentShape.unit(kind,.065,1,heading,0));
    emit("PUMP_OH2_80",EquipmentShape.unit(kind,.08,1,heading,0));
    emit("PUMP_OH2_125",EquipmentShape.unit(kind,.125,1,heading,0));
    emit("PUMP_OH2_65_LOW_HEAD",EquipmentShape.unit(kind,.065,1,heading,0).withDuty(MachineDuty.pump(UnitRatings.pumpFlow(.065),5,2)));
    emit("PUMP_BB2",EquipmentShape.unit(kind,.5,1,heading,0));
    for(double[] at:new double[][]{{.05,600},{.25,2411},{.6,3000}})
     emit(at[0]==.05?"PUMP_BB5_SMALLEST":at[0]==.25?"PUMP_BB5_HYDROTREATER":"PUMP_BB5_LARGEST",
       EquipmentShape.unit(kind,at[0],1,heading,0).withDuty(MachineDuty.pump(UnitRatings.pumpFlow(at[0]),at[1],2)));
   }
   else if(kind==EquipmentShape.Kind.BATCH_STILL){emit("BATCH_STILL",s);emit("BATCH_STILL_SMALL",EquipmentShape.unit(kind,100,1,heading,0));emit("BATCH_STILL_LIQUID_COLUMN",s.withStill(new BatchStillOptions(BatchStillOptions.Heater.LIQUID,BatchStillOptions.Condenser.BUILT_IN,5)));emit("BATCH_STILL_ELECTRIC_VAPOUR",s.withStill(new BatchStillOptions(BatchStillOptions.Heater.ELECTRIC,BatchStillOptions.Condenser.NONE,0)));emit("BATCH_STILL_LARGE_COLUMN",EquipmentShape.unit(kind,2000,1,heading,0).withStill(new BatchStillOptions(BatchStillOptions.Heater.SOLID,BatchStillOptions.Condenser.BUILT_IN,8)));}
   else if(kind==EquipmentShape.Kind.AIR_COOLER){
    var design=UnitDesign.of(kind);
    double width=design.minSize();
    int length=design.minLength(width);
    emit("AIR_COOLER_SMALLEST",EquipmentShape.unit(kind,width,length,heading,design.minSupport(width,length)));
    emit("AIR_COOLER",EquipmentShape.unit(kind,2.5,5,heading,design.minSupport(2.5,5)));
    emit("AIR_COOLER_3X4",EquipmentShape.unit(kind,3,4,heading,design.defaultSupport(3,4)));
    emit("AIR_COOLER_LONG",EquipmentShape.unit(kind,3,12,heading,design.defaultSupport(3,12)));
    emit("AIR_COOLER_MAX",EquipmentShape.unit(kind,6,12,heading,design.defaultSupport(6,12)));
    emit("AIR_COOLER_BANK_MAX",EquipmentShape.unit(kind,6,12,heading,design.defaultSupport(6,12),new ProcessUnit.Bank(2,1)));
    emit("AIR_COOLER_BANK_MAX_PIPE",EquipmentShape.unit(kind,3,4,heading,design.defaultSupport(3,4),new ProcessUnit.Bank(2,2)),PipeSizes.code(PipeSizes.MAX_OUTSIDE));
   }
   else if (kind.coolingTower()) {
    emit(form.name(), s);
    emit(form.name() + "_LOW", s, 0, RenderDetail.LOW);
   }
   else if (kind == EquipmentShape.Kind.EXCHANGER) {
    emit("EXCHANGER_STANDARD", s);
    emit("EXCHANGER_CROSSFLOW", s.withExchangerType(ExchangerType.CROSSFLOW));
    // The body flanges' bolts at the small shells (batch 2026-12-01-equipment-visual-refinements).
    emit("EXCHANGER_SMALLEST", EquipmentShape.unit(kind, .75, 3, heading, 2));
    emit("EXCHANGER_1M", EquipmentShape.unit(kind, 1, 3, heading, 2));
    var small = EquipmentShape.unit(kind, .75, 3, heading, 2);
    var large = EquipmentShape.unit(kind, 2.5, 12, heading, 2);
    exchangerBypass("EXCHANGER_TUBE_PAIRED", s, EquipmentShape.ExchangerBypass.TUBE_PAIRED);
    exchangerBypass("EXCHANGER_SHELL_PAIRED", s, EquipmentShape.ExchangerBypass.SHELL_PAIRED);
    exchangerBypass("EXCHANGER_CROSSFLOW_PAIRED", s.withExchangerType(ExchangerType.CROSSFLOW), EquipmentShape.ExchangerBypass.SHELL_PAIRED);
    exchangerBypass("EXCHANGER_TUBE_PAIRED_SMALL", small, EquipmentShape.ExchangerBypass.TUBE_PAIRED);
    exchangerBypass("EXCHANGER_SHELL_PAIRED_SMALL", small.withExchangerType(ExchangerType.CROSSFLOW), EquipmentShape.ExchangerBypass.SHELL_PAIRED);
    exchangerBypass("EXCHANGER_TUBE_PAIRED_LARGE", large, EquipmentShape.ExchangerBypass.TUBE_PAIRED);
    exchangerBypass("EXCHANGER_SHELL_PAIRED_LARGE", large, EquipmentShape.ExchangerBypass.SHELL_PAIRED);
   }
   else if(kind==EquipmentShape.Kind.PLUNGER_PUMP){emit("PLUNGER_PUMP",s);emit("PLUNGER_PUMP_LARGEST",EquipmentShape.unit(kind,4,1,heading,0));}
   else if(kind==EquipmentShape.Kind.VERTICAL_HEATER){
    emit(form.name(),s);
    var design=UnitDesign.of(kind);
    emit("VERTICAL_HEATER_SMALLEST",EquipmentShape.unit(kind,design.minSize(),design.minLength(design.minSize()),heading,3));
    emit("VERTICAL_HEATER_LARGEST",EquipmentShape.unit(kind,design.maxSize(),design.maxLength(design.maxSize()),heading,3));
   }
   else if(kind==EquipmentShape.Kind.CABIN_HEATER){
    emit(form.name(),s);
    emit("CABIN_HEATER_SINGLE",EquipmentShape.unit(kind,8,16,heading,3));
    emit("CABIN_HEATER_SMALLEST",EquipmentShape.unit(kind,4,6,heading,3));
    emit("CABIN_HEATER_TWIN_PLATFORM",EquipmentShape.unit(kind,11,45,heading,3));
    emit("CABIN_HEATER_LARGEST",EquipmentShape.unit(kind,12,48,heading,3));
   }
   else if(kind.converter()){emit(form.name(),s);emit(form.name()+"_SMALLEST",EquipmentShape.unit(kind,1,2,heading,0));emit(form.name()+"_LARGEST",EquipmentShape.unit(kind,20,24,heading,0));if(kind==EquipmentShape.Kind.FLUID_CONVERTER){var cd=UnitDesign.of(kind);for(int cs:new int[]{3,4,5})emit(form.name()+"_"+cs+"M",EquipmentShape.unit(kind,cs,cd.defaultLength(cs),heading,0));}}
   else if (kind == EquipmentShape.Kind.STIRRED_REACTOR || kind == EquipmentShape.Kind.TRICKLE_BED_REACTOR) {
    emit(form.name(), s);
    var design = UnitDesign.of(kind);
    double small = design.minSize(), large = design.maxSize();
    int shortLength = design.minLength(small), longLength = design.maxLength(large);
    emit(form.name() + "_SMALLEST", EquipmentShape.unit(kind, small, shortLength, heading, design.minSupport(small, shortLength)));
    emit(form.name() + "_LARGEST", EquipmentShape.unit(kind, large, longLength, heading, design.minSupport(large, longLength)));
    if (kind == EquipmentShape.Kind.TRICKLE_BED_REACTOR) {
     emit(form.name() + "_LARGEST_MIRRORED", EquipmentShape.unit(kind, large, longLength, heading,
             design.minSupport(large, longLength), ProcessUnit.Bank.ONE, 1));
     // The pilot sizes (PilotReactorLook): the one-bed reactor the constructor builds, the shortest and the tallest stated.
     for (double d : TrickleBedReactorDesign.PILOT_SIZES) {
      String id = form.name() + "_PILOT_" + Math.round(d * 10);
      emit(id, EquipmentShape.unit(kind, d, 1, heading, design.minSupport(d, 1)));
      var low = java.util.List.of(.5);
      emit(id + "_SHORTEST", EquipmentShape.unit(kind, d, 1, heading, design.minSupport(d, 1)).withStated(TrickleBedReactorDesign.leastSupport(d, 1, low, EquipmentShape.ALL_QUENCH), low, EquipmentShape.ALL_QUENCH));
      var tall = java.util.List.of(7., 7., 7., 7.);
      // Zones and skirt at once: the computed four beds may need a taller skirt than the stated zones (the one least-support rule).
      emit(id + "_TALLEST", EquipmentShape.unit(kind, d, 4, heading, design.minSupport(d, 4)).withStated(TrickleBedReactorDesign.leastSupport(d, 4, tall, EquipmentShape.ALL_QUENCH), tall, EquipmentShape.ALL_QUENCH));
     }
     var close = java.util.List.of(.5, .5);
     emit(form.name() + "_PILOT_CLOSE", EquipmentShape.unit(kind, .4, 2, heading, design.minSupport(.4, 2)).withStated(TrickleBedReactorDesign.leastSupport(.4, 2, close, EquipmentShape.ALL_QUENCH), close, EquipmentShape.ALL_QUENCH));
     emit(form.name() + "_PILOT_8_FOUR_BEDS_MIRRORED", EquipmentShape.unit(kind, .8, 4, heading, design.minSupport(.8, 4), ProcessUnit.Bank.ONE, 1));
    }
   }
   else if(kind==EquipmentShape.Kind.GRATE_BOILER || kind==EquipmentShape.Kind.FLUIDIZED_BED_BOILER
     || kind==EquipmentShape.Kind.EBULLATED_BED_REACTOR || kind==EquipmentShape.Kind.FLARE_STACK
     || kind==EquipmentShape.Kind.ADSORBER || kind==EquipmentShape.Kind.COMPRESSOR || kind==EquipmentShape.Kind.FCC_CONVERTER
     || kind==EquipmentShape.Kind.FIXED_BED_GASIFIER || kind==EquipmentShape.Kind.FLUIDIZED_BED_GASIFIER){
    emit(form.name(),s);
    var design=UnitDesign.of(kind);
    double first=kind==EquipmentShape.Kind.GRATE_BOILER?GrateBoilerDesign.BI_DRUM_WIDTH+design.sizeStep():design.minSize();
    for(double d:new double[]{first,design.maxSize()}){
     int length=d==first?design.minLength(d):design.maxLength(d);
     String suffix=d==first?(kind==EquipmentShape.Kind.GRATE_BOILER?"_BACK_PASS_SMALLEST":"_SMALLEST"):"_LARGEST";
     emit(form.name()+suffix,EquipmentShape.unit(kind,d,length,heading,design.minSupport(d,length)));
    }
    // An adsorber set at its other bed counts, its data case on the first bed's skirt (batch 2026-12-25-pressure-swing-adsorption, W3).
    if(kind==EquipmentShape.Kind.ADSORBER)for(int beds=3;beds<=4;beds++)
     emit(beds==3?"ADSORBER_THREE_BEDS":"ADSORBER_FOUR_BEDS",EquipmentShape.unit(kind,s.diameter(),beds,heading,design.defaultSupport(s.diameter(),beds)));
   }
   else {emit(form.name(),s);if(kind==EquipmentShape.Kind.TANK){emit("TANK_COMPACT",new EquipmentShape(kind,4,4,s.orientation(),s.front(),0,null,List.of(),ProcessUnit.Bank.ONE,false,0,TowerBank.ONE,MachineDuty.NONE));emit("TANK_SLENDER",new EquipmentShape(kind,4,8,s.orientation(),s.front(),0,null,List.of(),ProcessUnit.Bank.ONE,false,0,TowerBank.ONE,MachineDuty.NONE));}if(kind==EquipmentShape.Kind.SPHERE)emit("SPHERE_SMALL",new EquipmentShape(kind,6,1,s.orientation(),s.front(),2,null,List.of(),ProcessUnit.Bank.ONE,false,0,TowerBank.ONE,MachineDuty.NONE));}
  }
  // The electric desalter (batch 2026-11-16-solute-reaction-system, WP6): its smallest, one with two transformers, its largest.
  emit("DESALTER_DEFAULT",EquipmentShape.unit(EquipmentShape.Kind.DESALTER,3.5,16,heading,0));emit("KETTLE_SMALLEST",EquipmentShape.unit(EquipmentShape.Kind.KETTLE,.5,UnitDesign.of(EquipmentShape.Kind.KETTLE).minLength(.5),heading,2));
  emit("DESALTER_SMALLEST",EquipmentShape.unit(EquipmentShape.Kind.DESALTER,2,6,heading,0));emit("DESALTER_LONG",EquipmentShape.unit(EquipmentShape.Kind.DESALTER,3.5,24,heading,0));emit("DESALTER_LARGEST",EquipmentShape.unit(EquipmentShape.Kind.DESALTER,5,32,heading,0));emit("DESALTER_V101",EquipmentShape.unit(EquipmentShape.Kind.DESALTER,4.5,11,heading,0));emit("DESALTER_3M",EquipmentShape.unit(EquipmentShape.Kind.DESALTER,3,10,heading,0));emit("DESALTER_2_5M",EquipmentShape.unit(EquipmentShape.Kind.DESALTER,2.5,8,heading,0));
  emit("DESALTER_WASH_SMALL_PIPE", EquipmentShape.unit(EquipmentShape.Kind.DESALTER, 4.5, 11, heading, 0), 7);
  // The shell boiler (steam generation batch, WP4): each heater at its start size, and the smallest and largest drums.
  {var k=EquipmentShape.Kind.SHELL_BOILER;var design=UnitDesign.of(k);double d=design.startSize();int l=design.defaultLength(d);
   emit("SHELL_BOILER_FUEL_VALVES",EquipmentShape.unit(k,d,l,heading,0).withBoilerHeater(EquipmentShape.BoilerHeater.FUEL));
   emit("SHELL_BOILER_ELECTRIC",EquipmentShape.unit(k,d,l,heading,0).withBoilerHeater(EquipmentShape.BoilerHeater.ELECTRIC));
   emit("SHELL_BOILER_SOLID_VALVES",EquipmentShape.unit(k,d,l,heading,0).withBoilerHeater(EquipmentShape.BoilerHeater.SOLID));
   // One size since batch 2026-12-09-boiler-revision: the length follows the diameter.
   emit("SHELL_BOILER_SMALLEST",EquipmentShape.unit(k,design.minSize(),design.defaultLength(design.minSize()),heading,0).withBoilerHeater(EquipmentShape.BoilerHeater.FUEL));
   emit("SHELL_BOILER_SMALLEST_SOLID",EquipmentShape.unit(k,design.minSize(),design.defaultLength(design.minSize()),heading,0).withBoilerHeater(EquipmentShape.BoilerHeater.SOLID));
   emit("SHELL_BOILER_LARGEST",EquipmentShape.unit(k,design.maxSize(),design.defaultLength(design.maxSize()),heading,0));
   emit("SHELL_BOILER_LARGEST_FUEL",EquipmentShape.unit(k,design.maxSize(),design.defaultLength(design.maxSize()),heading,0).withBoilerHeater(EquipmentShape.BoilerHeater.FUEL));}
  // The kettle with its bundle on the shell's bottom, in both services (batch 2026-12-09-boiler-revision, D2 and D10).
  {var k=EquipmentShape.Kind.KETTLE;var design=UnitDesign.of(k);
   emit("KETTLE_REBOILER",EquipmentShape.unit(k,1,design.minLength(1),heading,2));
   emit("KETTLE_STEAM_VALVES",EquipmentShape.unit(k,1,5,heading,2).withService(EquipmentShape.Service.STEAM_GENERATOR));
   emit("KETTLE_STEAM_LARGEST",EquipmentShape.unit(k,2,10,heading,2).withService(EquipmentShape.Service.STEAM_GENERATOR));}
  // The electrical substation (batch 2026-12-01-control-system): each of its eight sizes.
  {String[] ids={"SMALLEST","2_5MW","6MW","16MW","40MW","100MW","250MW","LARGEST"};double[] kw={1000,2500,6300,16000,40000,100000,250000,630000};for(int i=0;i<kw.length;i++)emit("SUBSTATION_"+ids[i],EquipmentShape.unit(EquipmentShape.Kind.SUBSTATION,kw[i],1,heading,0));}
  var horizontal=ConstructorDefaults.sizes(VesselPlacement.Form.LENGTHWISE);double bd=horizontal.diameter(),bl=horizontal.length();int bs=EquipmentShape.minimumBootSupport(bd,bl);
  emit("LENGTHWISE_BOOT",EquipmentShape.drum(bd,bl,EquipmentShape.Orientation.HORIZONTAL,heading,bs,EquipmentShape.defaultConnections(bd,bl,EquipmentShape.Orientation.HORIZONTAL,bs,true),true));
  // A standing and a lying drum with the gas blanketing valve on its first top flange (batch 2026-11-11-gas-blanketing).
  for(var form:new VesselPlacement.Form[]{VesselPlacement.Form.VERTICAL,VesselPlacement.Form.LENGTHWISE}){var z=ConstructorDefaults.sizes(form);emit(form.name()+"_BLANKET",EquipmentShape.drum(z.diameter(),z.length(),form.orientation(),heading,EquipmentShape.defaultSupport(z.diameter(),form.orientation())));}
  var small=EquipmentShape.drum(1.5,4,EquipmentShape.Orientation.HORIZONTAL,heading,EquipmentShape.defaultSupport(1.5,EquipmentShape.Orientation.HORIZONTAL));emit("LENGTHWISE_BLANKET_SMALL",small);
  extra("GAS_BLANKETING_VALVE",ShapeRasterizer.blanketValve(small),false,false);
  // Both valves (same batch, the pressure safety valve on the second top flange): a standing and a lying drum, the small lying
  // drum, and a standing drum 3 m across, whose safety valve takes the next free roof cell; the valve alone and on a pipe.
  for(var form:new VesselPlacement.Form[]{VesselPlacement.Form.VERTICAL,VesselPlacement.Form.LENGTHWISE}){var z=ConstructorDefaults.sizes(form);emit(form.name()+"_VALVES",EquipmentShape.drum(z.diameter(),z.length(),form.orientation(),heading,EquipmentShape.defaultSupport(z.diameter(),form.orientation())));}
  emit("LENGTHWISE_VALVES_SMALL",small);
  emit("VERTICAL_VALVES_WIDE",EquipmentShape.drum(3,6,EquipmentShape.Orientation.VERTICAL,heading,EquipmentShape.defaultSupport(3,EquipmentShape.Orientation.VERTICAL)));
  extra("PRESSURE_SAFETY_VALVE",ShapeRasterizer.reliefValve(small),false,false);
  extra("PRESSURE_SAFETY_VALVE_ON_PIPE",ShapeRasterizer.reliefValveOnPipe(2,1,0,PipeSizes.outside(.15)),false,false);
  var line=new LineGeometry.Key(com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind.PIPE,5,48,PipeSizes.code(PipeSizes.outside(.15)),0,0,false);
  extra("INLINE_PUMP",InlineMoverGeometry.polygons(line,false,false),true,true);
  extra("INLINE_COMPRESSOR",InlineMoverGeometry.polygons(line,true,false),true,true);
  extra("CONTROL_VALVE",ValveGeometry.pressure(line,false),false,false);
  // Batch 2026-11-15-fluid-interfaces: the one-block generators, a pipe joined below at 0.05 m bore.
  var generator=new LineGeometry.Key(com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind.GENERATOR,2,1,PipeSizes.code(PipeSizes.outside(.05)),0,0,false);
  extra("GAS_INTAKE",IntakeGeometry.polygons(generator,RenderDetail.NORMAL),false,false);
  extra("LIQUID_HOPPER",HopperGeometry.polygons(generator,RenderDetail.NORMAL),false,false);
  // Batch 2026-11-18-water-intake-outfall: the option sheets of the water intake (a pipe joined above, 100 mm) and the waste outfall (a pipe joined from the north, 100 mm).
  var riser=new LineGeometry.Key(com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind.GENERATOR,2,2,PipeSizes.code(PipeSizes.outside(.1)),0,0,false);
  var discharge=new LineGeometry.Key(com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind.VOID,2,4,PipeSizes.code(PipeSizes.outside(.1)),0,0,false);
  extra("WATER_INTAKE_BASKET",WaterIntakeGeometry.polygons(riser,RenderDetail.NORMAL,WaterIntakeGeometry.BASKET),false,false);
  extra("WATER_INTAKE_BELL",WaterIntakeGeometry.polygons(riser,RenderDetail.NORMAL,WaterIntakeGeometry.BELL),false,false);
  extra("WATER_INTAKE_TEE",WaterIntakeGeometry.polygons(riser,RenderDetail.NORMAL,WaterIntakeGeometry.TEE),false,false);
  extra("WASTE_OUTFALL_GOOSENECK",OutfallGeometry.polygons(discharge,RenderDetail.NORMAL,OutfallGeometry.GOOSENECK),false,false);
  extra("WASTE_OUTFALL_APRON",OutfallGeometry.polygons(discharge,RenderDetail.NORMAL,OutfallGeometry.APRON),false,false);
  extra("WASTE_OUTFALL_HEADWALL",OutfallGeometry.polygons(discharge,RenderDetail.NORMAL,OutfallGeometry.HEADWALL),false,false);
  // Batch 2026-11-15-fluid-interfaces, pipe fittings (W6, W7): the orifice plate and the automated shutoff valve, on a 150 mm and a 50 mm line.
  var narrow=new LineGeometry.Key(com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind.PIPE,5,48,PipeSizes.code(PipeSizes.outside(.05)),0,0,false);
  extra("ORIFICE_PLATE",OrificeGeometry.polygons(line,false),false,false);
  extra("ORIFICE_PLATE_SMALL",OrificeGeometry.polygons(narrow,false),false,false);
  actuatedValve("AUTOMATED_SHUTOFF_VALVE",line,.15);
  actuatedValve("AUTOMATED_SHUTOFF_VALVE_SMALL",narrow,.05);
  var wide=new LineGeometry.Key(com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind.PIPE,5,48,PipeSizes.code(PipeSizes.outside(.45)),0,0,false);actuatedValve("AUTOMATED_SHUTOFF_VALVE_LARGE",wide,.45);
  // Batch 2026-12-01-equipment-visual-refinements: the in-line filter (a cast basket strainer; a tee strainer from about 350 mm) on a 50, 150 and 450 mm line.
  extra("FILTER_SMALL",LineGeometry.filterPolygons(narrow),false,false);
  extra("FILTER",LineGeometry.filterPolygons(line),false,false);
  extra("FILTER_LARGE",LineGeometry.filterPolygons(wide),false,false);
  // The largest basket strainer (300 mm) and the tee strainer above it (owner 2026-12-01: "Tee strainer"), to the largest line.
  for(var size:new double[][]{{.3,0},{.9,1}}){var key=new LineGeometry.Key(com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind.PIPE,5,48,PipeSizes.code(PipeSizes.outside(size[0])),0,0,false);extra(size[1]==0?"FILTER_BASKET_LARGEST":"FILTER_HUGE",LineGeometry.filterPolygons(key),false,false);}
  rackGrids();
  for(boolean level:new boolean[]{false,true}){var sensor=new ArrayList<Mesh.Polygon>();for(var q:InstrumentGeometry.transmitter(level)){var v=q.vertices();double[] uv=new double[v.length/3*2],n=new double[v.length];sensor.add(new Mesh.Polygon(v,uv,n,Mesh.Material.MACHINE));}extra(level?"LEVEL_SENSOR_HOUSING":"SENSOR_HOUSING",sensor,false,false);}
  var instrumentAssets=new LinkedHashMap<String,Object>();
  for(boolean thermometer:new boolean[]{false,true})instrumentAssets.put(thermometer?"temperature_connection":"pressure_connection",InstrumentGeometry.connection(new double[]{0,-.4,0},true,thermometer).stream().map(q->Map.of("v",q.vertices(),"colour",q.colour())).toList());
  for(boolean thermometer:new boolean[]{false,true})instrumentAssets.put(thermometer?"temperature_back":"pressure_back",InstrumentGeometry.connection(new double[]{0,0,-.17},false,thermometer).stream().map(q->Map.of("v",q.vertices(),"colour",q.colour())).toList());
  for(boolean level:new boolean[]{false,true})instrumentAssets.put(level?"digital_level":"digital",InstrumentGeometry.transmitter(level).stream().map(q->Map.of("v",q.vertices(),"colour",q.colour())).toList());
  instrumentAssets.put("dial",InstrumentGeometry.housing().stream().map(q->Map.of("v",q.vertices(),"colour",q.colour())).toList());
  Files.writeString(out.resolve("instrument-assets.json"),gson.toJson(instrumentAssets));
  if(entries.isEmpty())throw new IllegalArgumentException("No equipment matched "+selected);
  Files.writeString(out.resolve("manifest.json"),gson.toJson(Map.of("snapshot",snapshot,"profile","native-current-model","heading",heading.name(),"units","m; one Minecraft block = one metre","entries",entries,"excluded",excluded)));
 }

 private record RackBay(int x, int y, int z) {
  RackBay adjacent(int face) {
   var step = LineGeometry.step(face);
   return new RackBay(x + (int) step[0], y + (int) step[1], z + (int) step[2]);
  }
 }

 private static void rackGrids() throws Exception {
  var aligned = new LinkedHashMap<RackBay, RackGeometry.Lane>();
  addRackBays(aligned, 0, 0, 5, 4);
  addRackBays(aligned, 1, 0, 5, 4);
  rackGrid("PIPE_RACK_GRID_ALIGNED", aligned, Map.of("bay arrangement", "Two aligned 5 by 4 tiers"));

  var empty = new LinkedHashMap<RackBay, RackGeometry.Lane>();
  addRackBays(empty, 0, 0, 3, 4);
  addRackBays(empty, 1, 1, 2, 3);
  rackGrid("PIPE_RACK_GRID_EMPTY", empty, Map.of("bay arrangement", "3 by 4 base, 2 by 3 upper tier"));

  var regular = new LinkedHashMap<RackBay, RackGeometry.Lane>();
  addRackBays(regular, 0, 0, 3, 4);
  addRackBays(regular, 1, 1, 3, 2);
  int alongZ = (1 << 2) | (1 << 3), alongX = (1 << 4) | (1 << 5);
  for (int z = 0; z < 4; z++) {
   int joined = (z > 0 ? 1 << 2 : 0) | (z < 3 ? 1 << 3 : 0);
   regular.put(new RackBay(0, 0, z), rackLane(1, .25, alongZ, joined));
   regular.put(new RackBay(2, 0, z), rackLane(0, .6, alongZ, joined));
  }
  for (int x = 0; x < 3; x++) {
   int joined = (x > 0 ? 1 << 4 : 0) | (x < 2 ? 1 << 5 : 0);
   regular.put(new RackBay(x, 1, 2), rackLane(RackGeometry.POSITIONS + 1, .12, alongX, joined));
  }
  rackGrid("PIPE_RACK_GRID_REGULAR", regular, Map.of("lanes", "Two lower runs and one transverse upper run"));

  var wide = new LinkedHashMap<RackBay, RackGeometry.Lane>();
  addRackBays(wide, 0, 0, 2, 4);
  addRackBays(wide, 1, 0, 2, 4);
  // A raised tier as the reaction test world has them: at 5 over the ground, a leg of stacked bays every six.
  var raised = new LinkedHashMap<RackBay, RackGeometry.Lane>();
  addRackBays(raised, 5, 0, 3, 13);
  for (int z = 0; z <= 12; z += 6) for (int y = 0; y < 5; y++) for (int x = 0; x <= 2; x += 2) raised.put(new RackBay(x, y, z), null);
  rackGrid("PIPE_RACK_GRID_RAISED", raised, Map.of("bay arrangement", "A tier at 5, legs every six bays"));

  // A piled rack as a unit of the reaction test world has it: tiers at 5 and 7 with their lines, the legs' columns between them.
  var piled = new LinkedHashMap<RackBay, RackGeometry.Lane>();
  addRackBays(piled, 5, 0, 3, 13);
  addRackBays(piled, 7, 0, 3, 13);
  for (int z = 0; z <= 12; z += 6) for (int x = 0; x <= 2; x += 2) {
   for (int y = 0; y < 5; y++) piled.put(new RackBay(x, y, z), null);
   piled.put(new RackBay(x, 6, z), null);
  }
  for (int z = 0; z < 13; z++) {
   int joined = (z > 0 ? 1 << 2 : 0) | (z < 12 ? 1 << 3 : 0);
   piled.put(new RackBay(0, 5, z), rackLane(0, .3, alongZ, joined));
   piled.put(new RackBay(1, 5, z), rackLane(1, .2, alongZ, joined));
   piled.put(new RackBay(2, 5, z), rackLane(0, .15, alongZ, joined));
   piled.put(new RackBay(0, 7, z), rackLane(1, .25, alongZ, joined));
   piled.put(new RackBay(2, 7, z), rackLane(2, .1, alongZ, joined));
  }
  rackGrid("PIPE_RACK_GRID_PILED", piled, Map.of("bay arrangement", "Tiers at 5 and 7, three bays wide, legs every six bays"));

  // Two tiers one on the other: the upper frame is as deep as the lower bay's tall line leaves room for.
  var stacked = new LinkedHashMap<RackBay, RackGeometry.Lane>();
  addRackBays(stacked, 0, 0, 2, 5);
  addRackBays(stacked, 1, 0, 2, 5);
  for (int z = 0; z < 5; z++) {
   int joined = (z > 0 ? 1 << 2 : 0) | (z < 4 ? 1 << 3 : 0);
   stacked.put(new RackBay(0, 0, z), rackLane(0, .7, alongZ, joined));
   stacked.put(new RackBay(1, 0, z), rackLane(1, .2, alongZ, joined));
   stacked.put(new RackBay(1, 1, z), rackLane(0, .3, alongZ, joined));
  }
  rackGrid("PIPE_RACK_GRID_STACKED", stacked, Map.of("bay arrangement", "Two tiers one on the other, a 700 mm line in the lower"));

  // Placements a player may build: one bay, one leg, a portal, runs on legs of several heights and widths, a corner.
  var ground = new LinkedHashMap<RackBay, RackGeometry.Lane>();
  ground.put(new RackBay(0, 0, 0), rackLane(1, .2, alongZ, 0));
  rackGrid("PIPE_RACK_PLACE_GROUND", ground, Map.of("bay arrangement", "One bay on the ground"));
  var oneLeg = new LinkedHashMap<RackBay, RackGeometry.Lane>();
  for (int y = 0; y < 3; y++) oneLeg.put(new RackBay(0, y, 0), null);
  oneLeg.put(new RackBay(0, 3, 0), rackLane(1, .2, alongZ, 0));
  rackGrid("PIPE_RACK_PLACE_ONE_LEG", oneLeg, Map.of("bay arrangement", "One bay on one leg"));
  rackGrid("PIPE_RACK_PLACE_PORTAL", rackRun(1, 4, 4, 3, false), Map.of("bay arrangement", "A run on two legs"));
  rackGrid("PIPE_RACK_PLACE_RUN", rackRun(1, 10, 4, 3, false), Map.of("bay arrangement", "A run on four legs"));
  rackGrid("PIPE_RACK_PLACE_LOW", rackRun(1, 7, 1, 3, false), Map.of("bay arrangement", "A run one block over the ground"));
  rackGrid("PIPE_RACK_PLACE_TALL", rackRun(1, 7, 7, 3, false), Map.of("bay arrangement", "A run on legs of seven"));
  rackGrid("PIPE_RACK_PLACE_WIDE", rackRun(3, 10, 4, 3, false), Map.of("bay arrangement", "Three bays wide on legs under its outer rows"));
  rackGrid("PIPE_RACK_PLACE_INNER_LEGS", rackRun(3, 5, 4, 4, true), Map.of("bay arrangement", "Three bays wide, a leg under every bay of a bent"));
  var corner = new LinkedHashMap<RackBay, RackGeometry.Lane>();
  for (int z = 0; z <= 5; z++) corner.put(new RackBay(0, 4, z), null);
  for (int x = 1; x <= 5; x++) corner.put(new RackBay(x, 4, 5), null);
  for (int y = 0; y < 4; y++) {
   corner.put(new RackBay(0, y, 0), null);
   corner.put(new RackBay(0, y, 5), null);
   corner.put(new RackBay(5, y, 5), null);
  }
  rackGrid("PIPE_RACK_PLACE_CORNER", corner, Map.of("bay arrangement", "A run that turns a corner"));
  var tee = new LinkedHashMap<RackBay, RackGeometry.Lane>();
  for (int x = 0; x <= 6; x++) tee.put(new RackBay(x, 4, 0), null);
  for (int z = 1; z <= 3; z++) tee.put(new RackBay(3, 4, z), null);
  for (int y = 0; y < 4; y++) {
   tee.put(new RackBay(0, y, 0), null);
   tee.put(new RackBay(3, y, 0), null);
   tee.put(new RackBay(6, y, 0), null);
   tee.put(new RackBay(3, y, 3), null);
  }
  rackGrid("PIPE_RACK_PLACE_TEE", tee, Map.of("bay arrangement", "A run with a branch"));

  int westSeam = java.util.stream.IntStream.range(0, RackGeometry.OPTIONS)
    .filter(option -> RackGeometry.seamSide(option) == 4).findFirst().orElseThrow();
  for (int z = 0; z < 4; z++) {
   int joined = (z > 0 ? 1 << 2 : 0) | (z < 3 ? 1 << 3 : 0);
   wide.put(new RackBay(1, 0, z), rackLane(westSeam, PipeSizes.MAX_LINE_OUTSIDE, alongZ, joined));
   wide.put(new RackBay(0, 0, z), rackLane(0, .25, alongZ, joined));
  }
  rackGrid("PIPE_RACK_GRID_WIDE", wide, Map.of("lanes", "Maximum-size run and a flanking line on the lower tier", "opening", "Two bays wide and two tiers high"));

  var junction = new LinkedHashMap<RackBay, RackGeometry.Lane>();
  for (int z = -14; z <= -12; z++) {
   junction.put(new RackBay(-34, 0, z), null);
   junction.put(new RackBay(-33, 0, z), null);
  }
  junction.put(new RackBay(-32, 0, -13), null);
  rackGrid("PIPE_RACK_GRID_JUNCTION", junction, Map.of("bay arrangement", "Seven bays with a one-bay branch"));
  var opening = new LinkedHashMap<>(junction);
  opening.put(new RackBay(-34, 0, -12), rackLane(RackGeometry.seamLane(2, .8).option(), .8, alongX, 1 << 5));
  opening.put(new RackBay(-33, 0, -12), rackLane(RackGeometry.seamLane(2, .8).option(), .8, alongX, 1 << 4));
  rackGrid("PIPE_RACK_GRID_OPENING", opening, Map.of("bay arrangement", "Branched rack", "lanes", "800 mm seam pipe"));
 }

 /** A tier at {@code height} with a line, on legs every {@code pitch} bays: under its two outer rows, or under every row. */
 private static Map<RackBay, RackGeometry.Lane> rackRun(int width, int length, int height, int pitch, boolean inner) {
  var bays = new LinkedHashMap<RackBay, RackGeometry.Lane>();
  for (int z = 0; z < length; z += pitch)
   for (int x = 0; x < width; x += inner ? 1 : Math.max(1, width - 1))
    for (int y = 0; y < height; y++) bays.put(new RackBay(x, y, z), null);
  for (int z = 0; z < length; z++) for (int x = 0; x < width; x++)
   bays.put(new RackBay(x, height, z), x > 0 ? null
     : rackLane(1, .2, (1 << 2) | (1 << 3), (z > 0 ? 1 << 2 : 0) | (z + 1 < length ? 1 << 3 : 0)));
  return bays;
 }

 private static void addRackBays(Map<RackBay, RackGeometry.Lane> bays, int y, int startZ, int sizeX, int sizeZ) {
  for (int z = startZ; z < startZ + sizeZ; z++) {
   for (int x = 0; x < sizeX; x++) bays.put(new RackBay(x, y, z), null);
  }
 }

 private static RackGeometry.Lane rackLane(int option, double outside, int arms, int joined) {
  int size = PipeSizes.code(outside);
  return new RackGeometry.Lane(option, RackGeometry.width(PipeSizes.outsideOf(size)), arms, joined, size);
 }

 private static void rackGrid(String id, Map<RackBay, RackGeometry.Lane> bays, Map<String, String> parameters) throws Exception {
  if (!selected.isEmpty() && !selected.contains(id) && !selected.contains("PIPE_RACK")) return;
  var plain = new RackGeometry.Rack(RackGeometry.GRID_FACING, RackGeometry.GRID);
  var scene = new ArrayList<Mesh.Polygon>();
  int originX = bays.keySet().stream().mapToInt(RackBay::x).min().orElseThrow();
  int originZ = bays.keySet().stream().mapToInt(RackBay::z).min().orElseThrow();
  var positions = new HashSet<PipeRoute.Cell>();
  for (var bay : bays.keySet()) positions.add(new PipeRoute.Cell(bay.x(), bay.y(), bay.z()));
  var alignments = RackGeometry.gridAlignments(positions, originX, originZ);
  // Each bay's frame, lines, spans and headroom first, so that a lane's flanges can read the bays round it.
  var frames = new LinkedHashMap<RackBay, RackGeometry.FlangeBay>();
  for (var entry : bays.entrySet()) {
   var bay = entry.getKey();
   var lane = entry.getValue();
   var own = lane == null ? List.<RackGeometry.Lane>of() : List.of(lane);
   var spans = new ArrayList<RackGeometry.Lane>();
   var below = bay.adjacent(0);
   int lowerSeam = rackSeam(bays.get(below));
   int headroom = lowerSeam < 0 ? 0 : 1 << lowerSeam;
   for (int face = 2; face < 6; face++) {
    var neighbourLane = bays.get(bay.adjacent(face));
    if (rackSeam(neighbourLane) == (face ^ 1)) spans.add(neighbourLane);
    if (rackSeam(bays.get(below.adjacent(face))) == (face ^ 1)) headroom |= 1 << face;
   }
   // A bay's hung frame keeps clear of the lines of the bay under it.
   headroom = RackGeometry.headroom(headroom, plain, bays.get(below) == null ? List.<RackGeometry.Lane>of() : List.of(bays.get(below)));
   var neighbours = rackNeighbours(bays, bay, plain);
   var upperNeighbours = rackNeighbours(bays, bay.adjacent(1), plain);
   int alignment = alignments.getOrDefault(new PipeRoute.Cell(bay.x(), bay.y(), bay.z()), 0);
   int steel = RackGeometry.gridSteel(neighbours, upperNeighbours, bay.x() - originX, bay.z() - originZ, 0, alignment);
   frames.put(bay, new RackGeometry.FlangeBay(RackGeometry.framed(plain, steel, RackGeometry.beam(plain, own)), own, List.copyOf(spans), headroom));
  }
  for (var entry : frames.entrySet()) {
   var bay = entry.getKey();
   var frame = entry.getValue();
   var rack = frame.rack();
   appendRackPolygons(scene, bay, RackGeometry.polygons(rack, frame.lanes(), frame.spanning(), frame.headroom()));
   for (var lane : frame.lanes()) {
    // A grid lane carries no directional spool; its spools and blind flanges are the game's grid flanges.
    appendRackPolygons(scene, bay, RackGeometry.laneSlice(rack, lane, false, RenderDetail.NORMAL, 0, 0));
    var flanges = RackGeometry.gridFlanges(frame, lane, bay.x(), bay.y(), bay.z(), rackSurroundings(frames, bay));
    if (!flanges.equals(RackGeometry.GridFlanges.NONE))
     appendRackPolygons(scene, bay, RackGeometry.gridFlangePolygons(rack, lane, flanges, RenderDetail.NORMAL));
   }
   for (var span : frame.spanning()) {
    var offset = LineGeometry.step(RackGeometry.seamSide(span.option()));
    appendRackPolygons(scene, bay, RackGeometry.laneSlice(rack, span, false, RenderDetail.NORMAL, (int) offset[0], (int) offset[2]));
   }
  }
  var data = base(id, scene);
  data.put("kind", "PIPE_RACK");
  data.put("parameters", parameters);
  data.put("power", false);
  data.put("builtIn", false);
  finish(id, data);
 }

 private static RackGeometry.Neighbours rackNeighbours(Map<RackBay, RackGeometry.Lane> bays, RackBay origin, RackGeometry.Rack rack) {
  return new RackGeometry.Neighbours() {
   @Override
   public RackGeometry.Rack rack(int face) {
    return bays.containsKey(origin.adjacent(face)) ? rack : null;
   }

   @Override
   public RackGeometry.Rack diagonal(int first, int second) {
    return bays.containsKey(origin.adjacent(first).adjacent(second)) ? rack : null;
   }

   /** The ground lies under the lowest level. */
   @Override
   public boolean footing() {
    return origin.y() == 0;
   }
  };
 }

 /**
  * What stands round {@code bay} in a drawing, as the game's grid flanges read a world: the other bays, each colliding as
  * its block entity's shape does (its steel, its lanes' boxes, the part of a seam lane spanning into it), and the ground
  * under the lowest tier as a full block.
  */
 private static RackGeometry.Surroundings rackSurroundings(Map<RackBay, RackGeometry.FlangeBay> frames, RackBay bay) {
  return new RackGeometry.Surroundings() {
   @Override
   public List<double[]> collisions(int dx, int dy, int dz) {
    var at = new RackBay(bay.x() + dx, bay.y() + dy, bay.z() + dz);
    var other = frames.get(at);
    if (other == null) return at.y() < 0 ? List.of(new double[]{dx, dy, dz, dx + 1, dy + 1, dz + 1}) : List.of();
    var out = new ArrayList<double[]>();
    for (var box : rackCollision(other)) out.add(new double[]{box[0] + dx, box[1] + dy, box[2] + dz, box[3] + dx, box[4] + dy, box[5] + dz});
    return out;
   }

   @Override
   public RackGeometry.FlangeBay bay(int dx, int dz) {
    return frames.get(new RackBay(bay.x() + dx, bay.y(), bay.z() + dz));
   }
  };
 }

 /** A bay's collision boxes as {@code PipeRackBlockEntity.shape} builds them, without cables. */
 private static List<double[]> rackCollision(RackGeometry.FlangeBay bay) {
  var plain = new RackGeometry.Rack(RackGeometry.GRID_FACING, RackGeometry.GRID);
  var out = new ArrayList<>(RackGeometry.members(bay.rack(), bay.lanes(), bay.spanning(), bay.headroom()));
  for (var lane : bay.lanes()) out.addAll(RackGeometry.boxes(bay.rack(), lane));
  for (var lane : bay.spanning()) {
   var step = LineGeometry.step(RackGeometry.seamSide(lane.option()));
   for (var box : RackGeometry.drawnEnvelope(plain, lane)) {
    double x0 = Math.max(0, box[0] - step[0]), z0 = Math.max(0, box[2] - step[2]);
    double x1 = Math.min(1, box[3] - step[0]), z1 = Math.min(1, box[5] - step[2]);
    double y0 = Math.max(0, box[1]), y1 = Math.min(1, box[4]);
    if (x0 < x1 && y0 < y1 && z0 < z1) out.add(new double[]{x0, y0, z0, x1, y1, z1});
   }
  }
  return out;
 }

 private static int rackSeam(RackGeometry.Lane lane) {
  return lane == null ? -1 : RackGeometry.seamSide(lane.option());
 }

 private static void appendRackPolygons(List<Mesh.Polygon> scene, RackBay bay, List<Mesh.Polygon> polygons) {
  for (var polygon : polygons) scene.add(polygon.shifted(bay.x(), bay.y(), bay.z()));
 }

 static void exchangerBypass(String id, EquipmentShape shape, EquipmentShape.ExchangerBypass bypass) throws Exception {
  var configured = shape.withExchangerBypass(bypass);
  emit(id, configured, 0, RenderDetail.NORMAL);
  emit(id + "_LOW", configured, 0, RenderDetail.LOW);
 }
 /** The last {@link #raw} body's facets tiled as the game draws them, and how many leading whole polygons they replace. */
 static List<Mesh.Polygon> tiled=List.of();static int tiledReplaces;
 static List<Mesh.Polygon> raw(EquipmentShape s,int pipeCode,RenderDetail detail,ExchangerBypassRoute bypass)throws Exception{
  var method=ShapeRasterizer.class.getDeclaredMethod("geometry",EquipmentShape.class,RenderDetail.class);method.setAccessible(true);var geometry=method.invoke(null,s,detail);var cls=geometry.getClass();var mf=cls.getDeclaredField("mesh");mf.setAccessible(true);var mesh=(Mesh)mf.get(geometry);
  var out=new ArrayList<Mesh.Polygon>();for(var f:mesh.facets())out.add(Mesh.whole(f));
  // The body as the game tiles its sprites (Mesh.tiled: split where a texture repeats), for textured.py; the polygons above
  // keep one whole facet each for the engineering sheets.
  tiled=new ArrayList<>();for(var f:mesh.facets())tiled.addAll(Mesh.tiled(f));tiledReplaces=out.size();
  var nf=cls.getDeclaredField("nozzles");nf.setAccessible(true);var ns=(List<?>)nf.get(geometry);var nozzle=cls.getDeclaredMethod("nozzle",int.class,int.class);nozzle.setAccessible(true);
  double[] attached = bypass == null ? null : bypass.nozzleOutside(s);
  for (int i = 0; i < ns.size(); i++) {
   int code = attached != null && attached[i] > 0 ? PipeSizes.code(attached[i]) : pipeCode;
   for (var f : ((Mesh) nozzle.invoke(geometry, i, code)).facets()) out.add(Mesh.whole(f));
   if (s.kind() == EquipmentShape.Kind.EXCHANGER) out.addAll(PortMarkings.nozzlePreview(s, i, code));
  }
  var floating=ShapeRasterizer.floating(s);if(floating!=null){double level=s.levelHeight()*.5,lift=floating.underside(level)-floating.landed();for(var p:floating.roof()){var v=p.positions().clone();for(int i=1;i<v.length;i+=3)v[i]+=lift;out.add(new Mesh.Polygon(v,p.uvs(),p.normals(),p.material()));}for(var p:floating.ladder()){var v=p.positions().clone();var ax=floating.axis();var along=floating.along();double down=ax[2]*along[0]-ax[0]*along[2]>0?-1:1,angle=down*floating.pitch(level),co=Math.cos(angle),si=Math.sin(angle);for(int i=0;i<v.length;i+=3){var q=new double[]{v[i],v[i+1],v[i+2]};var cross=Mesh.cross(ax,q);double dot=Mesh.dot(ax,q);for(int k=0;k<3;k++)v[i+k]=floating.pivot()[k]+q[k]*co+cross[k]*si+ax[k]*dot*(1-co);}out.add(new Mesh.Polygon(v,p.uvs(),p.normals(),p.material()));}}

  // The optional tank gauge is not installed on a newly constructed native reference.
  return out;
 }
 static void emit(String id,EquipmentShape s)throws Exception{
  emit(id,s,0);
 }
 static void emit(String id,EquipmentShape s,int pipeCode)throws Exception{
  emit(id,s,pipeCode,RenderDetail.NORMAL);
 }
 static void emit(String id,EquipmentShape s,int pipeCode,RenderDetail detail)throws Exception{
  if(!selected.isEmpty()&&!selected.contains(id)&&!selected.contains(s.kind().name()))return;
  var bypass = ExchangerBypassRoute.of(s);
  var polygons=raw(s,pipeCode,detail,bypass);
  if (bypass != null) polygons.addAll(bypass.preview(detail));
  var probePlan=EquipmentInstruments.of(s);var active=new HashSet<String>();for(var p:probePlan.probes())if(p.manual())active.add(p.id());var wiring=ShapeRasterizer.instrumentWiring(s,active,detail,Collections.nCopies(s.nozzles().size(),pipeCode));polygons.addAll(wiring.polygons());
  for(var p:probePlan.probes())if(p.manual()||p.display())polygons.addAll(InstrumentGeometry.previewHead(p));
  if(id.contains("_BLANKET")||id.contains("_VALVES"))polygons.addAll(ShapeRasterizer.blanketValve(s));
  if(id.contains("_VALVES"))polygons.addAll(ShapeRasterizer.reliefValve(s));
  if(!wiring.unresolved().isEmpty())throw new IllegalStateException(id+" has unresolved native instrument wiring: "+wiring.unresolved());
  System.out.println(id+" wiring "+wiring.runs().size()+" runs; unresolved="+wiring.unresolved());var data=base(id,polygons);data.put("tiled",tiled.stream().map(EngineeringExport::polygon).toList());data.put("tiledReplaces",tiledReplaces);data.put("instrumentPlan",probePlan);data.put("instrumentWiring",Map.of("runs",wiring.runs(),"unresolved",wiring.unresolved()));data.put("serviceEnclosures",ShapeRasterizer.services(s).enclosures());data.put("safetySigns",ShapeRasterizer.signs(s).plates());data.put("kind",s.kind().name());data.put("parameters",Map.of("size",s.diameter(),"length",s.tangentLength(),"support",s.support(),"orientation",s.orientation().name(),"heading",s.front().name(),"power_kw",s.duty().power()));
  data.put("axis",s.axis());if(s.kind()==EquipmentShape.Kind.TANK)data.put("planAxis",FloatingRoofParts.Plan.of(s.diameter(),(int)s.tangentLength()).a());if(s.kind()==EquipmentShape.Kind.SPHERE)data.put("planAxis",SphereDesign.Plan.of(s.diameter(),s.support()).a());
  if(s.kind()==EquipmentShape.Kind.SPHERE){var plan=SphereDesign.Plan.of(s.diameter(),s.support());var legs=new ArrayList<double[]>();for(int i=0;i<plan.n();i++)legs.add(s.transform().point(plan.at(plan.legs(),plan.leg(i),0)));data.put("supportLegs",legs);data.put("legRadius",plan.wl()/2);}
  data.put("shaftPorts",ShapeRasterizer.shafts(s));
  data.put("processPorts",ShapeRasterizer.ports(s).stream().map(p->{var n=s.nozzles().get(p.nozzle());return Map.of("role",n.role().name(),"cell",p.cell(),"normal",new int[]{p.dx(),p.dy(),p.dz()},"face",s.transform().point(n.face()),"base",s.transform().point(n.base()),"outsideDiameter",pipeCode==0?n.defaultOd():PipeSizes.outsideOf(pipeCode));}).toList());
  if (bypass != null) pairedExchanger(data, s, bypass);
  if(s.bootPlace()!=null){var b=s.bootPlace();double a=s.axis(),r=s.radius();data.put("boot",Map.of("axis",s.transform().point(new double[]{a,b.station(),a}),"top",s.transform().point(new double[]{a-r,b.station(),a}),"bottom",s.transform().point(new double[]{a-r-b.length()-b.diameter()/4,b.station(),a}),"diameter",b.diameter(),"length",b.length()));}
  if(s.kind()==EquipmentShape.Kind.SPHERE){var plan=SphereDesign.Plan.of(s.diameter(),s.support());data.put("topPlatform",Map.of("centre",s.transform().point(new double[]{plan.a(),plan.level()+Access.DECK,plan.a()}),"radius",plan.rp()));}
  if(s.kind()==EquipmentShape.Kind.TANK){data.put("mechanicalLevelBounds",TankGaugeGeometry.bounds(s));data.put("optionalGaugePolygons",ShapeRasterizer.tankGauge(s).stream().map(p->Map.of("v",p.positions(),"m",p.material().name())).toList());}
  var access=new ArrayList<Object>();for(var climb:ShapeRasterizer.climbs(s)){double[] min={Double.POSITIVE_INFINITY,Double.POSITIVE_INFINITY,Double.POSITIVE_INFINITY},max={Double.NEGATIVE_INFINITY,Double.NEGATIVE_INFINITY,Double.NEGATIVE_INFINITY};for(var corner:climb.footprint())for(double y:new double[]{climb.base()-.1,climb.top()+1.8}){var point=s.transform().point(new double[]{corner[0],y,corner[1]});for(int a=0;a<3;a++){double room=a==1?0:.3+1.0/(2*ShapeRasterizer.SOLID_RESOLUTION);min[a]=Math.min(min[a],point[a]-room);max[a]=Math.max(max[a],point[a]+room);}}access.add(Map.of("min",min,"max",max,"basis","native climb footprint plus standing player body and half collision voxel"));}data.put("accessClearance",access);
  data.put("power",EquipmentServices.powered(s));
  data.put("builtIn",EquipmentInstruments.automatic(s.kind()));
  var socket=SocketGeometry.data(s);if(socket!=null)data.put("existingData",socket);
  var power=SocketGeometry.power(s);if(power!=null)data.put("existingPower",power);
  var taps=new ArrayList<InstrumentGeometry.Socket>();for(var node:ShapeRasterizer.fluidCells(s))taps.addAll(InstrumentGeometry.sockets(s,node));taps.addAll(InstrumentGeometry.levelSockets(s));data.put("sensorMounts",taps.stream().distinct().toList());
  if(s.designed()&&s.kind().unit()){var u=ProcessUnit.of(s);if(u.terminalBox!=null)data.put("terminal",s.transform().point(u.terminalBox));}
  appendServiceGeometry(data,socket,power==null?List.of():List.of(power),false);
  finish(id,data);
 }
 static void pairedExchanger(Map<String,Object> data,EquipmentShape shape,ExchangerBypassRoute bypass) {
  var ports = ExchangerPlantPorts.of(shape, bypass).stream().map(port -> {
   var normal = LineGeometry.STEPS[port.face().ordinal()];
   var cell = port.cell();
   var face = new double[]{cell.x()+.5+.5*normal[0], cell.y()+.5+.5*normal[1], cell.z()+.5+.5*normal[2]};
   int sign = port.id().inlet() ? -1 : 1;
   var flow = new int[]{sign*normal[0], sign*normal[1], sign*normal[2]};
   return Map.of("id", port.id().name(), "role", port.id().role().name(), "cell", cell,
     "face", face, "outward", normal, "flowDirection", flow, "firstPipeCell", port.firstPipe());
  }).toList();
  data.put("plantConnections", ports);
  data.put("trimValves", List.of(
    Map.of("id", "CV1", "cell", bypass.pipes().get(bypass.exchangerValveIndex()).cell()),
    Map.of("id", "CV2", "cell", bypass.pipes().get(bypass.valveIndex()).cell())));
 }
 // A one-block device's gland is the compact one, as the game draws it (DataControlRenderer.portMesh).
 static void appendServiceGeometry(Map<String,Object> data,SocketGeometry.Socket socket,List<SocketGeometry.Socket> powers,boolean compact){
  var example=new ArrayList<Map<String,Object>>();
  var glands=new ArrayList<SocketGeometry.Socket>();glands.add(socket);glands.addAll(powers);for(int g=0;g<glands.size();g++){boolean electrical=g>0;var gland=glands.get(g);if(gland==null)continue;var q=new double[]{gland.x(),gland.y(),gland.z()};var n=LineGeometry.step(gland.face());var pieces=SocketGeometry.polygons(q,n,false,electrical?CableMedium.POWER:CableMedium.DATA,RenderDetail.NORMAL,compact);
   @SuppressWarnings("unchecked") var body=(List<Map<String,Object>>)data.get("polygons");for(var p:pieces)body.add(Map.of("v",p.positions(),"m",p.material()==Mesh.Material.GUARD?"DATA":p.material()==Mesh.Material.ACTUATOR?"FE":p.material().name()));
   var away=Mesh.plus(q,Mesh.scale(n,.55));var down=away.clone();down[1]=Math.max(.18,q[1]-.65);var end=Mesh.plus(down,Mesh.scale(n,.65));for(var p:ConduitGeometry.path(List.of(q,away,down,end)))example.add(Map.of("v",p.positions(),"m",electrical?"CABLE_FE":"CABLE_DATA"));
  }data.put("cableExamplePolygons",example);
 }
 /** The automated shutoff valve on the line {@code key} of bore {@code bore}, with its data gland on the solenoid coil, at every drawn size. */
 static void actuatedValve(String id,LineGeometry.Key key,double bore)throws Exception{if(!selected.isEmpty()&&!selected.contains(id))return;var data=base(id,ValveGeometry.actuated(key,false));data.put("kind",id);data.put("parameters",Map.of("line_bore",bore));data.put("power",false);data.put("builtIn",false);var socket=ValveGeometry.actuatedSocket(key);data.put("existingData",socket);appendServiceGeometry(data,socket,List.of(),true);finish(id,data);}
 static void extra(String id,List<Mesh.Polygon> polygons,boolean power,boolean builtin)throws Exception{if(!selected.isEmpty()&&!selected.contains(id))return;var data=base(id,polygons);data.put("kind",id);data.put("parameters",Map.of("line_bore",.15));data.put("power",power);data.put("builtIn",builtin);if(Set.of("INLINE_PUMP","INLINE_COMPRESSOR","CONTROL_VALVE").contains(id)){var key=new LineGeometry.Key(com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind.PIPE,5,48,PipeSizes.code(PipeSizes.outside(.15)),0,0,false);var dataSocket=id.equals("CONTROL_VALVE")?ValveGeometry.socket(key):InlineMoverGeometry.socket(key,id.equals("INLINE_COMPRESSOR"),false);var powerSocket=power?InlineMoverGeometry.socket(key,id.equals("INLINE_COMPRESSOR"),true):null;data.put("existingData",dataSocket);if(powerSocket!=null)data.put("existingPower",powerSocket);appendServiceGeometry(data,dataSocket,powerSocket==null?List.of():List.of(powerSocket),true);}finish(id,data);}
 static Map<String,Object> base(String id,List<Mesh.Polygon> polygons){var d=new LinkedHashMap<String,Object>();d.put("id",id);d.put("polygons",new ArrayList<>(polygons.stream().map(EngineeringExport::polygon).toList()));return d;}
 /** A polygon for the drawings: its corners, material and, for the textured views (textured.py), its sprite coordinates and normals. */
 static Map<String,Object> polygon(Mesh.Polygon p){var m=new LinkedHashMap<String,Object>();m.put("v",p.positions());m.put("m",material(p));if(p.uvs()!=null)m.put("uv",p.uvs());if(p.normals()!=null)m.put("n",p.normals());return m;}
 // Flow badges sample one yellow or black texel from the atlas. Give those flat swatches their colour in the drawings.
 static String material(Mesh.Polygon polygon) {
  var material = polygon.material();
  if (!PortMarkings.isStencil(polygon)) return material.name();
  return material == Mesh.Material.GUARD ? "ARGB_CBA52D" : "ARGB_191C1A";
 }
 static void finish(String id,Map<String,Object> data)throws Exception{Files.writeString(out.resolve(id+".json"),gson.toJson(data));entries.add(Map.of("id",id,"file",id+".json","kind",data.get("kind"),"power",data.get("power"),"builtIn",data.get("builtIn")));System.out.println(id+" exported "+((List<?>)data.get("polygons")).size()+" polygons");}
}
