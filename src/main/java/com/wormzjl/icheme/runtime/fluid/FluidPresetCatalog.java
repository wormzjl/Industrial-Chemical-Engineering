package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.fluid.thermo.FluidMaterialCatalog;
import com.wormzjl.icheme.science.material.*;
import java.util.*;

/** Catalog choices projected by identity onto the single qualified network basis. */
public final class FluidPresetCatalog {
    public static final String NETWORK_PACKAGE=FluidMaterialCatalog.NETWORK_PACKAGE;
    private FluidPresetCatalog() {}
    /**
     * A preset: its composition, its solids and its {@code contents} (batch 2026-11-16-solute-reaction-system, WP3b): per tag
     * id, per compound id the kg of tag per kg of compound, the form of {@link FluidDeviceSpec#contents} (decision D-o). An
     * assay with a {@code content} block names every tag of the tag axis, each with its non-zero entries; any other preset
     * states none (an empty map: the default contents). Contents per kg of compound hold for any composition of those
     * compounds, so a generator set from the preset takes them whatever its composition becomes.
     */
    public record Preset(String id,String name,double[] moleFractions,SlurryFeed solids,Map<String,Map<String,Double>> contents) {
        public Preset(String id,String name,double[] moleFractions){this(id,name,moleFractions,SlurryFeed.NONE);}
        public Preset(String id,String name,double[] moleFractions,SlurryFeed solids){this(id,name,moleFractions,solids,Map.of());}
        public Preset {
            Objects.requireNonNull(id);Objects.requireNonNull(name);Objects.requireNonNull(solids);moleFractions=moleFractions.clone();
            // A preset read from JSON without the field states none; the map is validated as a spec's (D-o).
            contents=new FluidDeviceSpec(1,298.15,101325,new double[]{1}).withContents(contents==null?Map.of():contents).contents();
            if(id.length()>128||name.isBlank()||name.length()>128||moleFractions.length<1||moleFractions.length>MaterialAxis.MAX_CONSERVED_COMPONENTS)
                throw new IllegalArgumentException("Invalid fluid preset descriptor");
            double sum=0;for(double v:moleFractions){if(!Double.isFinite(v)||v<0)throw new IllegalArgumentException("Invalid fluid preset composition");sum+=v;}
            if(!Double.isFinite(sum)||Math.abs(sum-1)>1e-10)throw new IllegalArgumentException("Fluid preset must be normalized");
        }
        @Override public double[] moleFractions(){return moleFractions.clone();}
    }
    public static List<Preset> resolve(MaterialCatalog catalog) {
        var config=catalog.presets().network();var target=catalog.requirePackage(config.packageId());
        var ids=new ArrayList<>(target.components());ids.remove("Water");ids.add("Water");var axis=new MaterialAxis(ids);var result=new ArrayList<Preset>();
        for(String id:config.fluidPresets()) {
            var preset=catalog.presets().fluid(id);double[] amounts;
            if(!preset.component().isEmpty()){amounts=new double[axis.size()];amounts[axis.requireIndex(preset.component())]=1;}
            // An assay is a composition by compound: it resolves on the network package's own datasets.
            else amounts=axis.project(new MaterialAxis(target.components()),MaterialPresets.moleFractions(target,preset.assayId()));
            result.add(new Preset(id,preset.label(),amounts,SlurryFeed.NONE,preset.component().isEmpty()?contents(catalog,config.packageId(),preset.assayId()):Map.of()));
        }
        if(catalog.solids().materials().containsKey("icheme:demo_particle")){double[] water=new double[axis.size()];water[axis.requireIndex("Water")]=1;result.add(new Preset("icheme:demo_slurry","Water slurry (10% solids, 100 µm)",water,SlurryFeed.demo()));}
        return List.copyOf(result);
    }
    /**
     * An assay's contents on package {@code packageId} as a preset states them ({@link Preset#contents}): every tag of the
     * tag axis by id, each with its non-zero entries by compound id; empty when the assay has no {@code content} block.
     */
    static Map<String,Map<String,Double>> contents(MaterialCatalog catalog,String packageId,String assayId) {
        var content=catalog.assayContent(packageId,assayId);
        if(content.isEmpty())return Map.of();
        var axis=catalog.conservedComponents(packageId);var values=content.get().contents();var tags=catalog.tags();
        var out=new TreeMap<String,Map<String,Double>>();
        for(int t=0;t<tags.size();t++) {
            var row=new TreeMap<String,Double>();
            for(int k=0;k<axis.size();k++)if(values[t][k]!=0)row.put(axis.get(k),values[t][k]);
            out.put(tags.get(t).id(),row);
        }
        return out;
    }
}
