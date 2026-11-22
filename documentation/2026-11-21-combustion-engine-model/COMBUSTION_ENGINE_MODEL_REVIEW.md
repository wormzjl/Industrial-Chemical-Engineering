# Combustion engine model review

Cold coolant enters a radiator header, flows through finned tubes, and leaves through a second header. Fans draw air through the core. The package ends at the turbo exhaust flange. An installed exhaust duct and silencer attach downstream of that flange.

| Finding | Cause | Repair |
|---|---|---|
| A chimney appeared to float above the turbo | The model added a tall stack and silencer to the engine package. | End the engine at a short cast neck and open flange. On twin-turbo sets, both necks feed one compact collector with an outlet flange. Move the plume origin to that flange. |
| Exhaust header looked capped near the front | A capped round manifold ended next to a square diagonal connector. | Use a continuous round pipe rising through elbows into the turbine housing. Close the opposite end of the manifold. |
| Coolant pipe ends under the side radiator | The horizontal and vertical cylinders used different join coordinates. On compact sets, the radiator had no visible coolant route to the block. | Use one connected coolant run per header with curved elbows. Route the compact set's pipes between the engine and the end radiator. |
| Stipple flicker on the fan's inner wall | The cowl ring and motor-style recess drew coplanar bores. | Give the radiator fan cowl sole ownership of the inner wall. Keep the existing animated blades and fixed guard. |
| Radiator looked like a slab | A uniform closed panel served as coil, tanks and fan deck. | Build header tanks, perimeter rails and a recessed fin pack using the existing fin and header materials. Keep the compact set's end-mounted radiator and the medium-speed set's raised side bank. |

## Reference basis

- The Wärtsilä 32 product photo shows the bare generating package. Caterpillar's exhaust application guide shows the connection between turbos and the downstream, separately supported exhaust equipment. Following the owner's correction, the mod stops at the package flange and retains the short twin collector as a game-layout choice. [Wärtsilä 32 product photo](https://www.wartsila.com/energy/solutions/engine-power-plants/wartsila-32-diesel-engine/) [Caterpillar exhaust guide, section 4.5.2](https://emc.cat.com/n/api/pubdirect?media_string_id=LEBW4970-)
- Caterpillar's 3516B drawing shows an end-mounted vertical radiator with guarded fans on the compact skid. Energy Fiji's QSK60 remote-radiator drawing shows a raised frame, individually guarded fans, a finned coil and flanged coolant connections, which inform the larger mod radiator. [Cat 3516B dimensional drawing](https://emc.cat.com/n/api/pubdirect?media_string_id=LEHE1297-) [Energy Fiji, Figure 1](https://efl.com.fj/wp-content/uploads/2018/07/MR-255-2018-Tender-Specs.pdf) [Air Radiators horizontal module photo](https://airradiators.com/wp-content/uploads/2019/03/Horizontal.jpg)
- Wärtsilä's 46TS power plant drawing shows the medium-speed engine, cooling equipment and exhaust stacks as distinct assemblies. It supports the separation between the engine and its auxiliaries. The mod keeps the radiator in the engine's footprint and omits the separate exhaust system. [Wärtsilä 46TS brochure, p. 5](https://www.wartsila.com/docs/default-source/energy-docs/technology-products/product-leaflets/2025-01_w46-ts-engine-family-brochure-a4_br_e_pe_web.pdf)

## Verification

The model export compiles the production geometry. Before and after layouts were compared by model and heading. The owner reserved model tests and in-game checks.

The model render covered the compact set, the inline and V medium-speed sets, and the twin-turbo set. It included normal and low detail for the compact, inline, and twin sets. Comparing all seven models in four headings kept the footprint and every fuel and shaft connection cell. The default 5 MW set went from 11 blocks tall to 6. The 20 MW set went from 16 to 9. Layout revision 2 lets placed engines refresh on load.

The exported normal-detail polygon counts changed from 1,638 to 2,329 for the compact set, 2,526 to 2,766 for the 5 MW set, and 6,347 to 5,977 for the 20 MW set.

Local drawings are under `tmp/equipment-drawings/combustion-engine-package/`. The untextured previews show geometry but cannot verify the in-game material finish or the original fan flicker.

## Owner's generating-set reference

The supplied photo is the basis for the current arrangement. The radiator is upright at the non-drive end of the skid. The cooler's headers feed two short coolant runs into the engine. Individual castings, raised head covers and pipe runners sit above the crankcase, with round exhaust headers feeding the turbocharger above the shaft end. The crankcase has removable doors, a narrower sump and separate mounting feet. The game's generator continues to mate with the engine's shaft and coupling as a separately constructed machine.

The upward exhaust fitting is a standard attachable nozzle on the pipe grid. A connecting pipe takes up the flange, and the plume at the engine mouth stops when a pipe is attached. The exhaust transport and backpressure are outside the existing engine process model. The engine retains its fuel void and existing fuel valve.

Layout revision 3 keeps the horizontal bounds and the existing fuel and shaft cells for all seven sizes in four headings. The upward connection has a clear pipe cell directly above the model. The smallest model remains three cells high. The 5 MW and 20 MW layouts are each one cell taller than revision 2.

The final native drawings are under `tmp/equipment-drawings/combustion-engine-photo-final/`. Normal-detail polygon counts changed from 2,329 to 2,561 for the 0.5 MW set, from 2,766 to 3,173 for the 5 MW set, and from 5,977 to 4,509 for the 20 MW set. The drawings cover the normal and low detail levels. There was no model test or in-game run.

## 5 MW inline casting correction

Wärtsilä lists the inline nine-cylinder 9L32 at 5,220 kW engine output and 5,010 kW generator output at 750 rpm. Its outline shows a continuous body with a line of cylinder covers, a side manifold and a drive-end turbocharger that can discharge upwards. The mod retains the end radiator requested for its generating package. [Wärtsilä ratings](https://www.wartsila.com/marine/products/engines-and-generating-sets/generating-sets/wartsila-gensets) [W9L32 outline](https://www.wartsila.com/docs/default-source/drawings/wartsila-32/9l32/w32_engine_9l-cyl_dry-sump_tc-driving-end_fixed-mouting.pdf)

The previous preview rendered the inline upper engine as isolated castings and exposed the exhaust runners above them. The replacement uses a continuous casting with low individual covers and short runners into a side-mounted manifold. Layout revision 4 keeps the boxes and connection cells for every size and heading. The inline layout changes from 193 to 186 shell cells. The mesh loses 100 machine polygons and six plain motor polygons at each detail level. Revised native drawings are under `tmp/equipment-drawings/combustion-engine-inline-block/`.

The owner specified an inclined cylinder bank. The 5 MW model uses the same 25° bank angle as the V-engine models, with the bank leaning toward the fuel side. Its covers and exhaust runners follow the bank's angle. The crankcase retains a level mounting face. The final offline drawings are under `tmp/equipment-drawings/combustion-engine-inclined-final/`. The occupied cells, layout revision, fuel, shaft and exhaust interfaces match the previous layout in every heading. Polygon counts by material match at both detail levels.

## Top assembly from the second owner reference

The 5 MW inline set adopts the new photo's long raised clad housing, beveled individual cylinder covers and large swept piping near the turbo. The model uses the housing as a jacket over its exhaust manifold. It ends before the turbo takeoff to expose the connection. The compressor's charge-air return has two swept bends to reach the side of the bank.

The normal and low detail exports add 164 polygons each, comprising eight cladding, 18 plain motor and 138 pipe polygons. All 28 saved layout rows match revision 4. Native views are under `tmp/equipment-drawings/combustion-engine-top-reference/`. The owner retains model tests and in-game checks.

## Range-wide top assembly

All six V-bank sizes use the same beveled cover profile as the 5 MW inline set, scaled to their head spacing. Each inclined row stands on a continuous casting. The V headers run between the head rows under a central jacket. Each turbocharger has a swept charge-air return. The 15 and 20 MW sets use a separate curved exhaust takeoff per bank under their common upward outlet. The inline set keeps its side jacket.

Layout revision 5 records the changed shell cells while preserving the bounding boxes and the fuel, exhaust and shaft positions across all seven sizes and four headings. Re-exporting the previous and revised geometry showed an increase of 180–356 polygons for each V-bank size at both detail levels. These come from the cladding, bank castings, beveled covers and curved pipework. The 5 MW counts match the previous model. The fourteen native drawings are under `tmp/equipment-drawings/combustion-engine-all-sizes-final/`.

## 5 MW V8

The owner identified the 5 MW inline package as the visual outlier. The new model uses two inclined rows of four cylinder heads and a centered jacket covering both exhaust headers. The real Wärtsilä 8V31 provides a configuration reference in this class. At 750 rpm its listed outputs are 5.20 MW at the shaft and 4.99 MW electrical. The game's catalogue retains its established fuel, power and speed values. [Wärtsilä 31 generating-set data](https://www.wartsila.com/marine/products/engines-and-generating-sets/generating-sets/wartsila-gensets)

Layout revision 6 records 208 shell cells for the 5 MW set, up from 186. The bounding box and the fuel, exhaust and shaft connection coordinates match revision 5 at all seven sizes and four headings. The other six meshes match polygon for polygon at both detail levels. The V8 adds 100 machine and 112 pipe polygons and removes 62 plain motor polygons at each detail level. The final drawing book is under `tmp/equipment-drawings/combustion-engine-v8-range/`. Model tests and in-game checks are reserved for the owner.

## Medium-speed radiator fan scale

The old fan grid added columns as the engine grew, which kept each rotor about a meter across. The 5–20 MW radiators now use two guarded fans stacked on the centerline. The rotor diameter follows the radiator width and the space available per fan. The deeper fin recess gives the larger rotors room behind the guards.

| Set | Previous fan count and diameter | Updated fan count and diameter |
|---|---|---|
| 5 MW | 4 × 1.05 m | 2 × 1.73 m |
| 10 MW | 6 × 0.86 m | 2 × 2.19 m |
| 15 MW | 6 × 0.97 m | 2 × 2.50 m |
| 20 MW | 6 × 1.06 m | 2 × 2.75 m |

The native export compiled and produced all seven sizes at Normal and Low detail. Face, side and isometric views were inspected for the four revised models. All 28 placement records match layout revision 6, including occupied cells and connection coordinates. The 0.5–2 MW models match polygon for polygon at both detail levels. Native drawings are under `tmp/equipment-drawings/combustion-engine-radiator-fan-scale/`. Model tests and in-game checks are reserved for the owner.

## Radiator finish and animation

Each radiator has a recessed tube-and-fin pack between coolant headers and steel rails. A fitted front shroud has a round aperture on the same angular grid as each cowl. Only the cowl forms the inner wall. The steel guard, shroud and core are fixed, with blades and hub inside. Folded aluminium fins and horizontal tubes use a dedicated baked relief sprite and a flat albedo with LabPBR normal and specular maps.

The rotor is a driven auxiliary. Its client clock uses the engine’s own published RPM as a fraction of design speed, capped at 1.5 clockwise turns per second when viewed from outside the guard. At zero or unpublished speed, or with animation disabled, the clock holds the rotor angle. The engine’s shaft remains on the existing shaft clock.

The source compiled. Native drawings and game-sprite software renders cover all seven sizes at Normal and Low detail. The radiator mesh adds 12–56 polygons, depending on size and detail. Layout revision 6 matches all 28 previous placement records. Each configuration exposes one or two independently drawable fan rotors as designed. A 20 MW offline animation renders the rotor in motion behind its fixed guard. The model tests and in-game check remain with the owner.
