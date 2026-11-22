# Equipment pipe reflections

The initial audit found identifiable piping in the built-in equipment reflection pass on 20 equipment kinds. The fix below covers all 20. The initial audit sampled all 41 constructor kinds using 148 distinct shapes from the layout compatibility table, including size extremes and selected options, at normal and low detail.

`ReflectionMesh.polygons` asks `ShapeRasterizer.renderBody` for fixed facets with their pipe runs excluded. The shared line, pipe, elbow and reducer builders set the run flag. A design that adds a cylinder, tee, cap, ring or flange directly to the equipment mesh can leave it eligible for reflections. This also affects insulated headers that use the cladding material.

Twenty-eight kinds returned polygons with the `PIPE` material in the reflection pass. Thirteen returned zero at both detail levels, including the air cooler. The count measures polygons after texture tiling. Equipment also uses this material for tank roof plates, grating bars, lightning rods and manway necks, so a positive count alone cannot identify a pipe defect. The table names specific parts traced to their builders.

| Equipment | Pipework identified in the original reflection pass | Model source |
|---|---|---|
| Reciprocating compressor | Cylinder-to-bottle necks and the end flanges on both headers. The shared header marks its straight run before it appends its flanges. | `CompressorDesign.build`, `ProcessUnit.header` |
| Centrifugal pump | Small external seal-pot lines into the gland | `PumpDesign.build` |
| Combustion engine, gas turbine | Engine radiator coolant lines and turbine heat-recovery coil headers | `PrimeMoverDesign.buildEngine`, `buildTurbine` |
| Steam turbine | Crossover risers, drops and horizontal runs between casings | `SteamTurbineDesign.lpNozzles` |
| Cyclone | Individual inlet branches and outlet risers adjacent to the header | `CycloneDesign.draw` |
| Adsorber | Product tees, nozzle necks, header end caps and insulated regeneration headers | `AdsorberDesign.bottomLines`, `nozzle`, `cap`, `lagged` |
| Stirred, trickle-bed and ebullated-bed reactors | Offset jacket connection fittings, quench header bends and tee junctions, and straight pipe under the plenum flange | `StirredReactorDesign.jacketNozzle`, `TrickleBedReactorDesign.build`, `EbullatedBedReactorDesign.plenumLine` |
| Fluid and gas converters | Tank roof vent neck and safety-valve stub | `ConverterDesign.vessel` |
| FCC converter, delayed coker | Ring headers and expansion bellows on the FCC unit, relief inlet neck and manifold caps on the coker | `FccConverterBuilder.header`, `bellows`, `DelayedCokerDrums.top`, `cap` |
| Fluidized-bed boiler, grate boiler | Boiler headers, downcomers and feedwater connections | `FluidizedBedBoilerLayout.roof`, `GrateBoilerDesign.build` |
| Fluidized-bed and fixed-bed gasifiers | Oxidant ring headers and ash screw jacket lines on the fluidized bed, safety-valve discharge stack on the fixed bed | `FluidizedBedGasifierLayout.vessel`, `ash`, `FixedBedGasifierDesign` |
| Flare stack, storage sphere | Pilot tubes on the flare tip and relief discharge pipes on the sphere | `FlareStackDesign.build`, `SphereDesign.crown` |

The remaining eight positive kinds were the drum, column, tank, gearbox, cabin heater, vertical heater, steel stack and brick chimney. Shared manway and panel fittings, roof steel and stack hardware account for examples in this group. The cabin and vertical heater burner lines already use the run flag. A material-wide exclusion would also change the finish of unrelated metalwork.

The thirteen zero-count kinds were the air cooler, exchanger, kettle, ejector, centrifugal compressor, both cooling towers, motor, generator, batch still, liquid-ring pump, dry-screw pump and plunger pump. This result concerns the sampled shapes and the `PIPE` material. Flanges, cladding, machine castings, optional attachments and third-party shader packs require separate interpretation.

## Fix and verification

The design now chooses the pipe finish when it draws a pipe or one of its fittings. `Mesh.pipework()` appends to the same facet list with the same transform, moving-part index, equipment detail and texture mapping, and sets the existing pipe-run flag. Each design makes that choice locally. For instance, the steam turbine's crossover and expansion joint use it while its casing joint still reflects. On the adsorber it applies to the insulated header and its end caps while the vessel cladding still reflects.

Compared the native meshes with the pre-fix commit `1e47fece2` over 139 design-based reference shapes. At each detail level every facet matched in order, material, moving-part index, vertex positions, normals and whole-facet UVs. The reflection membership changed on exactly the 20 listed kinds. In total, 35,623 fixed facets left the pass at normal detail and 25,947 at low detail. No facet entered it. Counts span multiple sizes and options.

The renderer regression exercises each of the 20 kinds at both detail levels using ordinary body polygons and the actual reflection pass. It checks pipe surfaces, flanges and fasteners, cladding, other fittings and the remaining reflection count. It includes a three-cyclone bank, a seal-pot pump, heat-recovery gas turbines and multi-casing steam turbines. All 40 cases passed. Together with the selected existing tests, 158 tests passed.
