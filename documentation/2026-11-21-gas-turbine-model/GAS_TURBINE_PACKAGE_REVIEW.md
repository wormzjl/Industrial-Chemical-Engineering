# Combined gas turbine package

## Casing, fuel and supports

The angled housings are the combustor cans. Each outside cap represents the bolted end cover that carries the fuel nozzles. The original mesh skipped lower positions and ended its fuel stub at the footprint of a narrower casing. The new mesh has a full ring of cans, a skid-mounted fuel valve housing at the external fuel connection and a circumferential header with branches ending at the covers. It represents the manifold with one visible circuit. Real staged turbine combustors may have several fuel circuits and several nozzles in each cover. [GE heavy-duty combustion system, Figures 13–15](https://www.gevernova.com/content/dam/gepower-pgdp/global/en_US/documents/technical/ger/ger-3568g-dry-low-nox-for-hdgt.pdf) [GE fuel nozzle and manifold design](https://patents.google.com/patent/US10605171B2/en)

Paired casing mounts, sole plates and braces transfer the casing weight to longitudinal rails, leaving space around the lower can ring. The exhaust outlet and stack connections are described below. [Gas turbine casing and foundation supports](https://patents.google.com/patent/US8001790B2/en)

## Inlet and equipment choices

The former HD-130 and HD-300 preview connected the filter plenum and compressor with an offset taper. Both completed turbine meshes now have a level inlet neck on the compressor centerline. The round neck holds the same height and diameter up to the inlet plenum wall.

The Gas Turbine constructor builds the complete package. Direct stack vents the turbine exhaust. Heat recovery uses that exhaust to heat feedwater and adds the steam connection. Both options come from the same caller for live construction and simulator sizing. The 45 MW model and the previous turbine layouts and standalone exhaust have been retired at the owner's request. Existing turbine structures and simulator selections from those layouts have no compatibility migration.

Production and test sources compiled. The offline exporter produced 12 views of the 1.2, 130 and 300 MW packages across both exhaust options and both detail levels. The profile views show the level inlet necks. Additional three-quarter views show both sides of the 300 MW package. Model and in-game testing are owner-run.

## Stack connection and exhaust diffuser

The low outlet box turns the exhaust upward into the stack. The original square neck disappeared inside the round stack wall. The first wider takeoff replaced it with angled sheets that produced a triangular crease in the side view. The next revision levelled the outlet deck and used a flanged straight spool below the stack taper. Industrial stack layouts use both round-to-round and square-to-round transitions to join different exhaust sections. [SVI BREMCO stack layouts](https://svi-bremco.com/gas-path-solutions/exhaust/free-standing-stacks/)

A separate pinch at the turbine exhaust outlet came from the shallow rectangular neck between the round casing and the expanding duct. The round outlet now holds its diameter to the rectangular adapter, then the duct expands into the exhaust module. That joins the round outlet to the wider module without the previous throat. [Aarding exhaust plenum and duct arrangements](https://www.cecoenviro.com/wp-content/uploads/2024/02/Aarding-Gas-Turbine-Exhaust-Brochure.pdf)

Production compilation passed. Three-quarter and orthographic views covered twelve drawings at 1.2, 130 and 300 MW over both exhaust options and Normal and Low detail. Exported pipe and shaft coordinates match the preceding drawings. The five reference rows retain their box dimensions and pipe cells. Shell cell changes advance the gas turbine layout revision to 4. That revision used four fewer polygons than the first wide-takeoff version in each rendered case. The owner handles model tests and the live client check.

## Intake and side-entry stack references

The owner supplied a photo of a raised intake filter with two banks of projecting weather blades and braced steel supports. The model now puts both banks on the shaft end, facing away from the stack. The blades slope down and out over a recessed filter screen. On the clean-air side, a taper and straight duct run down to the compressor plenum. The four supports and side braces leave the shaft approach clear. Low detail keeps both banks and reduces the blade count on the larger frames.

The stack photo shows a horizontal exhaust duct entering a round stack carried down to its own footing. Both exhaust configurations use that arrangement on the six smaller ratings. The duct edges follow the circular shell opening. The lower barrel sits on an anchor flange and pad and has one conical taper into the upper barrel, above the duct joint. Where needed, the heat-recovery end wall was moved toward the turbine by at most 0.70 m to expose the connection. The water and steam header positions matched the preceding layout.

Production compilation passed. Twelve offline drawings cover 1.2, 130 and 300 MW, both exhaust options and Normal and Low detail. The side, end and three-quarter views show the intake louvres facing out and the stack on its separate base. All 64 combinations of the eight sizes, the two exhaust options and the four headings retain their box dimensions and pipe, shaft and stack mouth coordinates. Shell cells change and the layout advances to revision 5. Relative to the previous model, the rendered cases range from 5 fewer to 71 additional polygons. Model tests and the live client check stay with the owner.

## Heavy-frame stack connection

The owner supplied another photo for the large exhausts. It shows a tall rectangular outlet housing with a stiffened rectangular-to-round shoulder and a short round collar beneath the stack. The 130 MW and 300 MW turbines now use that geometry for Direct stack and Heat recovery. The horizontal exhaust duct enters the rectangular housing. Three raised stiffeners brace each broad shoulder panel, with a bolted collar above it. Low detail retains the shoulder, stiffeners and collar with simplified bolt faces.

Production compilation passed. Eight native drawings and stack close-ups cover both ratings, both exhaust configurations and both detail levels. Placement comparisons for all eight ratings, both configurations and all four headings retain equipment bounds and pipe, shaft and stack mouth coordinates. The sixteen heavy-frame placements change shell cells. The shared gas turbine layout advances to revision 6 and the five gas turbine reference rows were regenerated. Relative to the side-entry version, the new connection adds 169 polygons in Normal on HD-130, 183 on HD-300, and 89 in Low on either size. The owner handles model tests and the live client check.

## Heat-recovery stack base proportions

The heavy-frame Heat recovery stack housings now take their width and roof height from the adjacent exchanger casing. The concrete pads span the wider housings. The shorter shoulders keep the three raised stiffeners and bolted collars and allow about 3.26 m of straight upper barrel beneath the existing stack mouth.

| Rating | Stack housing width before | Shared casing width | Stack housing roof before | Shared roof height above ground |
|---|---:|---:|---:|---:|
| 130 MW | 5.86 m | 6.75 m | 6.12 m | 8.73 m |
| 300 MW | 7.63 m | 8.41 m | 8.17 m | 11.32 m |

Production compilation passed. The four offline drawings cover both ratings at Normal and Low detail. Measurements taken from both render meshes give matching width and roof height on each rating. Polygon counts by material match the preceding version in all four cases. All 64 placement combinations retain their bounds, pipe ports, shaft positions and stack mouths. Shell cells change only on the two heavy Heat recovery variants across their four headings. The shared gas turbine layout advances to revision 7 and the five gas turbine reference rows were regenerated. The owner handles model tests and the live client check.

## 300 MW stack height

The 300 MW version gains 3 m of straight barrel in Direct stack and Heat recovery. Its mouth moves from about 18 m to 21 m above the foundation. The 130 MW version provides the scale comparison at about 15.08 m total height. The 300 MW Heat recovery barrel is about 6.61 m across. Its straight length above the collar increases from about 3.26 m to 6.26 m, giving a height-to-diameter ratio of about 0.95. This is a visual proportion for the model. The angled reference shows stepped side landings, a caged ladder and a barrel platform. They give relative scale and access locations. Absolute reference dimensions require a surveyed elevation or known scale at the stack.

Production compilation passed. Four drawings cover both 300 MW exhaust configurations at Normal and Low detail. All 64 placement combinations keep their pipe ports and shaft positions. The eight 300 MW combinations gain 3 m in height and keep their horizontal bounds. Polygon counts by material match the preceding drawings. The shared gas turbine layout advances to revision 8 and the five reference rows were regenerated. The owner handles model tests and the live client check.

## Large stack access design preview

The proposed 130 MW and 300 MW stacks follow the access route in the owner’s aerial photo. Three staggered cage flights reach two rest landings and a shoulder landing. A shorter flight connects the shoulder landing to a guarded ring platform halfway up the round section. The preview uses the existing native ladder, grating, rail, and bracket geometry. Its access steel is darkened in the drawing for legibility.

The shoulder is about 0.42 barrel diameters high. The round section including the collar is 1.20 diameters tall. The Heat recovery roofline stays aligned with its exchanger. In this proposal the Direct stack housing rises to the same roof height as the Heat recovery version so the two exhaust routes share the same stack proportions. The photo is angled, so these are approximate visual proportions for the game.

| Frame | Barrel diameter | Shoulder rise | Rest landings | Shoulder landing | Ring platform | Stack mouth |
|---|---:|---:|---:|---:|---:|---:|
| 130 MW | 4.84 m | 2.03 m | 3.90 and 7.81 m | 11.71 m | 13.67 m | 16.57 m |
| 300 MW | 6.61 m | 2.78 m | 5.13 and 10.25 m | 15.38 m | 18.06 m | 22.03 m |

The preview compiled a scratch copy of the model and exported all eight scenes for both sizes, both exhaust routes and both detail levels. The prototype increases the native mesh by 2,096 faces on the 130 MW frame and 2,488 on the 300 MW frame, mostly rails and cages. The preview extends all sixteen heavy-frame placement boxes by one axial block and both Heat recovery widths by one block. Normalizing the wider geometry shifts pipe and shaft coordinates in ten placements. Production work requires a placement solution that preserves those coordinates or owner approval for a move. The production model, layout revision and fixtures remain at the preceding revision while the owner reviews the drawings.

## Single-ladder and full-width junction preview

The owner chose one continuous caged ladder. The revision has a single straight climb on the exhaust-facing wall from ground level to a walk-through opening on the guarded ring. The walking surface sits 2 m below the stack rim, at about 14.57 m on the 130 MW stack and 20.03 m on the 300 MW stack. The ring is 1.30 m wide. Brackets follow the housing, shoulder, collar and barrel, while the staggered flights and intermediate landings are removed. The two mouth heights and rectangular-to-round shoulder proportions from the first preview are retained.

The earlier Heat recovery rendering still narrowed the outlet into a short rectangular duct inside the gap between the exchanger and stack housing. The revision joins both housings over a common concrete base and carries the exchanger width and roof height to the stack housing. The internal joining end faces are open. Measurements on the rendered casing faces show the 0.80 m gap reduced to zero on both ratings and both detail levels. The shoulder above the housing still connects the rectangular casing to the round barrel.

The scratch model compiled and exported eight scenes. The simplified Heat recovery preview uses 119 fewer native polygons on 130 MW and 65 fewer on 300 MW, at both detail levels. The revised 64-placement comparison retains the production widths. The projecting ladder and ring produce one additional axial block and the raised stack adds one height block on all sixteen heavy-frame placements. Eight placements still show an axial shift of both pipe and shaft coordinates after normalization. The production model and layout fixtures retain their preceding revisions during the visual review.

## Complete turbine package design drawing

The 2026-11-22 proposal sheet shows the complete 300 MW Heat recovery model, including the outward-facing filter house, guarded shaft coupling, fuel inlet and combustor cans, casing and skid, expanding diffuser, feedwater and steam connections, full-section casing joint and upper stack. The compressor-end detail shows the louvres and coupling together. A second sheet compares all four HD-130 and HD-300 Direct stack and Heat recovery layouts at one scale. The 300 MW Heat recovery mesh is 47.53 m long and 10.55 m wide, with its stack mouth 22.03 m above ground.

The separate service-detail sheet calls out sampling taps, sealed inspection doors, full-section expansion bellows, housing stiffeners and anchors, the ring gate and toe plate, a short rim liner, a low-point drain and the instrument cabinet and conduit. The perforation pattern is drawn in an enlarged inset. The preview depicts service hardware. Instrument readings and interactions require a separate implementation.

The scratch model compiled and exported eight scenes. The proposed hardware adds 389 to 534 faces over the single-ladder preview across the two ratings, routes and detail levels. The 64-placement comparison shows matching bounds, pipe ports, shaft positions and stack mouths relative to that preview. The previous axial shift relative to the installed design still applies to eight placements. The drawings remain in the worktree drawing folder for owner review.


## Turbine casing and skid design preview

The 2026-11-22 proposal adds service hardware to the exposed HD-130 and HD-300 turbine on both Direct stack and Heat recovery layouts. A hydraulic actuator acts on a unison ring at the compressor inlet neck. A duplex lube-oil filter set sits on the skid with separate supply and return lines to the compressor-end and turbine-end bearing galleries. A local junction box connects to two compressor casing pickups through protected conduit. Four open lifting eyes sit on the upper turbine casing. The details use a common body layout for the two exhaust options and appear at both detail levels.

The guide-vane assembly and service hardware follow published equipment features. The placement and silhouette are modeled for this package, using the owner’s exposed-turbine photos as the visual reference. The guide vanes, auxiliary oil circuit and instrumentation are geometry in this proposal. [Siemens Energy SGT5-4000F](https://www.siemens-energy.com/global/en/home/products-services/product/sgt5-4000f.html) · [GE Vernova heavy-duty gas turbine maintenance considerations](https://www.gevernova.com/content/dam/gepower-new/global/en_US/downloads/gas-new-site/resources/reference/GER-3620-P.pdf)

The annotated close-up includes a matched before-and-after pair. Companion sheets show both detail levels, the full 300 MW Heat recovery package, and the four complete package elevations at one scale. The scratch source compiled and exported eight meshes. Compared with the preceding design preview, all 64 placement combinations retain their dimensions, pipe and shaft connections and stack mouth coordinates. The new geometry changes the shell-cell signature of the 16 heavy-frame placements only. The body adds 735 Normal and 583 Low polygons on HD-130, and 777 Normal and 595 Low on HD-300. Instrument fittings and linework account for most additions. The existing eight axial connection shifts from the prior stack ladder proposal remain an open production-layout item. The render package and scratch sources are under `tmp/gas-turbine-body-detail-drawing/`.


## Heavy-frame surface finish preview

The finish proposal uses the same HD-130 and HD-300 meshes as the turbine casing and skid drawings. The intake is cool-grey satin paint with darker filter recesses. The casing has fine cast grain and a broad soft highlight, with cleaner machined edges and combustor caps. The hot-side housing, shoulder and barrel share an aluminium-grey finish. The supports are blue-grey, with galvanized access steel and a safety-colour accent confined to the coupling guard. The oil supply, return and conduit read separately, with filter access and lube-oil markings on existing parts.

The offline renderer samples grain from existing project sprites and blends it in equipment coordinates with lower-frequency variation. Grain strength and direction vary by surface type. The proposal adds no faces or repeated weld marks, and the finish thresholds use the same geometry references in Normal and Low. The render uses its own studio lighting to illustrate the material proposal. In-game texture bindings, player paint, native reflections and shader-pack behavior are outside this preview.

The three review sheets are in `tmp/gas-turbine-finish-preview/`. They show the full 300 MW Heat recovery package and intake face, a matched casing and oil-skid comparison, and all eight combinations of heavy-frame size, exhaust layout and detail level. The comparison reads the same native mesh for both halves of the sheet.


## Reference-based casing and injector preview

The owner supplied two close-up photos of an exposed heavy gas turbine. The long compressor now meets a fuller combustion casing, with a taper on the power-turbine casing toward the diffuser. The table gives bare casing diameters in the new model, excluding combustor cans, flanges and service parts. These are estimates from the perspective reference. The diffuser mates to the existing full-bore exhaust interface.

| Casing section | HD-130 previous to revised | HD-300 previous to revised |
|---|---:|---:|
| Compressor barrel, maximum | 2.91 m to 2.88 m | 3.63 m to 3.58 m |
| Combustor housing | 3.50 m to 4.20 m | 4.36 m to 5.23 m |
| Power turbine, narrow end | 3.89 m to 3.57 m | 4.84 m to 4.45 m |
| Diffuser at exhaust flange | 4.47 m to 4.47 m | 5.57 m to 5.57 m |

The external fuel nozzle feeds a common circumferential header through the skid valve. Each of the 12 or 14 combustor end covers has a formed branch to a side-entry union on its offset boss. The enlarged housing, accessible end covers and curved takeoffs follow the reference photos. The common header represents the mod's single gas fuel circuit. OEM systems can use multiple circuits and distribute gas inside each cover. [GE Vernova combustion-system design reference, Figure 15](https://www.gevernova.com/content/dam/gepower-pgdp/global/en_US/documents/technical/ger/ger-3568g-dry-low-nox-for-hdgt.pdf)

The cylindrical 2048 × 1024 atlas carries four stationary bolted casing joints, eight flush screw-fastened service covers and four cast pad locations. The albedo, LabPBR normal and specular maps and baked fallback come from one height field. The axial UV follows the casing stations. The angular UV wraps seamlessly around the shaft and keeps the existing split flange and combustor ring clear. The authoring script regenerated the assets byte for byte. The atlas contributes no mesh faces. Each combustor end cover uses six existing BOLT_FACE relief sprites at both detail levels. On HD-300 Normal this replaces 672 prism faces with 84 flat faces.

The scratch models compiled and exported eight scenes. Across 64 placements, the bounds, pipe ports, shaft location and stack mouth match the preceding preview. Sixteen heavy-frame placements have different shell cells. Relative to the previous body mesh, the new geometry adds 456 Normal and 384 Low faces at 130 MW, and 532 Normal and 448 Low faces at 300 MW.

The scratch package and close-up sheets are in `tmp/gas-turbine-normal-preview/`. They include the full 300 MW Heat recovery view, matched before-and-after profile and diameter table, annotated injector branches, and Normal-map and baked fallback comparison. Production texture bindings and in-game behavior are beyond the scope of this visual preview.


## Second-photo casing and connection match

The owner asked to follow the second photo's visible scale and connections more closely. The proportional check used the near-side cover bank in the 442 × 376 image. Several reasonably face-on covers span about 40–47 pixels across, with adjacent centers about 45–50 pixels apart. A typical central boss spans about one third of the cover. These are projected measurements from an oblique photo. They support the close-set cover bank and layered circular plates, with the concealed supply path and absolute sizes represented by the model.

| Item | Previous HD-300 preview | Revised HD-300 preview |
|---|---:|---:|
| Cover OD and adjacent center pitch | 0.81 m / 1.29 m | 1.07 m / 1.20 m |
| Cover OD as a fraction of pitch | 0.63 | 0.89 |
| Inlet collar outside diameter | 3.00 m | 4.26 m |
| Compressor shoulder at the cover bank | 3.58 m | 5.04 m |
| Power-turbine barrel diameter at the downstream end | 4.45 m | 5.33 m |

The casing retains a level centerline. A wide cold-side collar steps into the narrow compressor, then a short flared shoulder reaches the covers. The hot casing follows a substantially fuller, near-parallel profile up to the existing exhaust flange. The 130 MW frame uses the same proportional approach with twelve cover stations. Its cover measures 1.00 m across and the pitch is 1.12 m. The 300 MW frame has fourteen cover stations.

The photo shows short fittings to the side of a dark central boss and portions of formed tube between the assemblies. The retained internal gas circuit is fed at the existing nozzle. On the drawing, each slim branch rises near the gap beside its cover, then returns around the rim and terminates at a separate off-axis union. The representative near-side fitting is called out on the photo crop and the model. The hidden supply path is modeled for the game's single circuit. The photo shows portions of the approach runs and visible fittings.

The machined end-cover sprite has 24 perimeter relief fasteners in a 512 × 512 face atlas. It supplies flat albedo, LabPBR normal and specular, and a baked fallback. The added inlet collar has a separate bolt band in the cylindrical casing atlas. Eight Normal and Low geometry exports compiled and rendered for the two sizes and exhaust options. In 64 placement combinations, the bounds, process pipe positions, shaft positions and stack mouths match the previous preview. The 16 heavy-frame shell signatures differ. Sampled nominal tubes clear opposing can/cover hardware by at least 44 mm across the two sizes. The revised mesh adds 1,696 Normal and 788 Low faces at 130 MW, and 1,938 Normal and 888 Low faces at 300 MW, relative to the earlier preview.

The drawings and both texture families are in `tmp/gas-turbine-photo-preview/`. These are scratch models and software previews.


## Uniform combustor nozzle orientation

The owner asked to give the injector nozzles the same orientation. Every off-center fitting now sits 35° from the local preceding-can tangent toward the local side vector. The side-entry union follows that direction. The cover faces still follow the circumference of the casing. The two tubes alongside the horizontal casing split have more radial stand-off at their shoulder waypoint to clear the flange ledge and studs. Sampled tube envelopes at both detail levels give conservative clearance bounds of 12 mm at the ledge and 42 mm at the studs.

The scratch source compiled and the eight geometry exports confirmed the actual fitting positions and union axes of all 104 nozzles across 130 MW and 300 MW, Direct stack and Heat recovery, and both detail levels. Cover centers and face counts match the preceding preview. The 64 placement combinations have matching bounds, shell cells, process ports, shafts and stack mouths. The offline drawing is in `tmp/gas-turbine-uniform-nozzle-preview/`.


## Compressor vane-linkage preview

The owner asked for more detail on the compressor in the photo-matched heavy-frame preview. The reference shows a dense band of external hardware just behind the broad inlet collar. The revised HD-130 and HD-300 meshes use three variable-stator unison rings on the cold end of the narrow compressor. Spindle cranks connect to the rings, and a supported axial link and tangential actuator give the visible drive a continuous mechanical path. This is an interpretation of the photographed mechanism. Heavy-frame compressors can have several variable-vane rows in addition to the inlet guide vanes. [Siemens Energy SGT6-5000F compressor description](https://www.siemens-energy.com/global/en/home/products-services/product/sgt6-5000f.html) · [GE Vernova variable-stator ring and clevis reference](https://www.gevernova.com/gas-power/services/gas-turbines/upgrades/remote-vsv-monitoring)

The additional cutaway reference shows the blade span and casing diameter reducing along the compressor. In the revised layout, airflow runs from the wide inlet collar through a compressor casing that tapers from 0.75 to 0.62 of the reference radius. The larger discharge shoulder begins after the narrow end. The 130 MW casing tapers from 2.91 m to 2.41 m and the 300 MW casing from 3.63 m to 3.00 m. These are outside diameters in the game model. [NASA tapered-tip axial compressor flow-path example](https://ntrs.nasa.gov/api/citations/20090033749/downloads/20090033749.pdf)

The new hardware groups close to the inlet collar. The wider shoulder and the bearing-oil and instrument access farther toward the combustor are visible in the comparison. Low detail keeps the ring and drive silhouettes with simplified small links. The existing inlet guide-vane actuator remains on the collar. The surfaces use the proposed casing, steelwork and instrument finishes from the preceding preview. This drawing represents the geometry in a static pose.

The updated fuel-tube leads follow the resized shoulder and retain the 35° cover fittings. Three cradles seat the shoulder fuel header. The static compressor drive arcs over the two casing split ledges, and the instrument enclosure bracket seats at the revised casing surface.

The scratch model compiled and exported at both detail levels in both layouts. The eight exports retain the same 104 injector fitting positions and axes. Across the 64 placements, bounding boxes, external process ports, mechanical shafts and stack-mouth coordinates match the preceding preview. The 16 heavy-frame shell signatures change. The 130 MW model adds 675 Normal or 381 Low faces, and the 300 MW model adds 681 Normal or 385 Low faces.

The comparison, airflow diagram, full package and detail-level render sheets are in `tmp/gas-turbine-compressor-preview/`.

## Smaller compressor previews

The six smaller ratings use the [case profiles in the model plan](GAS_TURBINE_MODEL_PLAN.md#compressor-proposals-for-the-six-smaller-ratings). IND‑1 and IND‑5 use shorter flanged casings. IND‑15 and IND‑30 have split castings, with a separate inlet frame on IND‑30. AE‑35 has a slender case with two formed service tubes. AE‑50 has a low-pressure inlet module, a narrower high-pressure section and an interstage bleed valve. The compressor cases narrow in the direction of airflow before their separate combustor shoulders. The 50 MW preview shows a 2.55 m bare inlet diameter and a 1.57 m bare high-pressure discharge diameter.

The offline source compiled and was exported for both routes and both detail levels. The comparison of 32 exported views found matching visible bounds and process and shaft coordinates. The eight HD‑130 and HD‑300 meshes match the previous heavy-frame preview. Compared with the earlier model, the six smaller previews add 32–358 faces at Normal and 32–202 at Low. Narrow service tubing accounts for 180 of the additional faces on AE‑35 at Normal and 88 at Low. These counts describe the preview mesh. The model suite and the game client are reserved for the owner's checks.

The elevation sheet compares all six ratings at one scale. The close-up sheet pairs the previous casing with the revised Normal and Low meshes. The package sheet shows IND‑5 and AE‑50 with Direct stack and Heat recovery. The images and source overlay are in `tmp/gas-turbine-small-compressor-preview/`.

### Exhaust outlet finish and drawing labels

The short circular sleeve passes turbine exhaust from the diffuser to the rectangular duct. Use the same casing material and finish on the circular sleeve and the turbine body. The adapter plate and rectangular duct retain their separate finishes.

The revised offline drawings identify each rating by rated shaft duty in MW. The 50 MW heat-recovery close-up compares the outlet finish from the same viewpoint. Across the 32 exports for all ratings, both exhaust routes and both detail levels, only the outlet sleeve material changed. Mesh vertices, face counts and exported connections matched the preceding preview.

### Turbine exhaust joint

With the diffuser and outlet sleeve drawn in one casing finish, the horizontal split flange ended visibly on a smooth surface without a mating part. The revised preview seats both split flanges against a pair of shallow circumferential flanges where the diffuser and round sleeve meet. The flange rims and recessed gasket sit outside the existing gas opening. The fasteners use the equipment mesh's relief bolt faces. The round sleeve still meets the rectangular duct at the existing adapter. Bolted rear exhaust interfaces appear in the manufacturer examples. [GE Energy exhaust system service guide](https://www.gevernova.com/content/dam/gepower-pgdp/global/en_US/documents/technical/ger/ger-4610-exhaust-system-upgrade-options-for-hdgt.pdf)

The offline source compiled and exported for all eight ratings, both exhaust routes and both detail levels. The 32 export comparisons retain the rectangular duct geometry, package envelope, and process and shaft connection coordinates. The joint and revised split ledge add 126–372 faces at Normal detail and 126–204 at Low. The 50 MW before-and-after drawing is `tmp/gas-turbine-small-compressor-preview/turbine-exhaust-outlet-joint.png`.

### Production exhaust joint

The turbine package now draws the approved full-bore flange joint and paints the round sleeve with the same body material as the casing. Both flange faces share one bolt circle. The joint uses the production diffuser dimensions for each rating.

Placement comparisons covered all 64 combinations of rating, exhaust route and heading. Package dimensions, interior cells, process ports, shafts and stack mouths match revision 8. The ring adds three shell cells at 15 MW and six at 30, 130 and 300 MW per placement. Layout revision 9 enables the existing refresh path. The five turbine reference rows use the new revision.

The standard drawing launcher could not write the sandboxed Gradle cache lock. The changed production source compiled directly for Java 21 and the native exporter produced 32 meshes across both exhaust routes and detail levels. The 50 MW close-up and package drawings are in `tmp/gas-turbine-installed-joint/`. Model tests and the client were deferred to the owner.

### Final production models

The six smaller ratings use the approved compact or aeroderivative compressor profiles. The 130 and 300 MW frames use the exposed casing, variable-stator linkage, large circumferential combustor bank, uniformly oriented fuel connections, lube-oil skid, instrument fittings and lifting eyes from the package previews. The heavy stacks use one continuous caged ladder and a guarded upper platform. The ladder is on the open side and the rear deck arc is trimmed inside the installed envelope. The two heavy heat-recovery packages use a full-section boiler-to-stack joint on a shared foundation. The bolted exhaust joint remains fitted to every rating.

The heavy casing has one 1024 × 512 paintable relief atlas across the body and inlet collar. Each machined end cover uses the existing disc mesh with a 256 × 256 relief sprite. Both surfaces have baked and LabPBR variants. The cast outlet and joint use the same body paint channel and cast finish. Texture reproduction matched all eight committed PNGs byte for byte.

Native exports covered all 32 combinations of rating, exhaust route and render detail. The 64-placement comparison against revision 9 retained the package dimensions, pipes, shafts and stack mouths. Shell signatures changed for 5.7, 35, 130 and 300 MW, so the five turbine reference rows now use layout revision 10. The 300 MW heat-recovery export went from 4,696 to 11,379 faces at Normal detail and 2,708 to 7,699 at Low. These are offline polygon counts.

The equipment sources and client material bindings compiled for Java 21. The same-scale software views label the eight models by rated shaft duty and are in `tmp/gas-turbine-final-models/`. In-game shader and model tests remain for the owner.

### Rounded exhaust outlet and support preview

The installed round sleeve ends against a flat plate at the rectangular duct. Compare a formed sheet-metal adapter with a rounded adapter that gradually changes from the existing circular bore to the same rectangular opening. The rounded version reads as one shoulder and carries the turbine casting finish from the bolted cuff toward the duct. The two duct routes use the same interface. Round and rectangular sections are both used in manufacturer exhaust packages. [Aarding exhaust systems brochure](https://www.cecoenviro.com/wp-content/uploads/2024/02/Aarding-Gas-Turbine-Exhaust-Brochure.pdf)

The proposed skid has recessed beam webs, tapered steel pedestals, bolted sole plates and casing-colored cast mounting shoes. The intake frame gains matching feet. The blue shown in the installed-side preview is the locally remembered RAL 5010 Structure color. The proposed side uses the shared RAL 7031 blue-gray default, `#5B686D`. The same Structure paint channel remains usable.

The six smaller ratings get shallow access covers and one or two casing pickups with conduits brought down to a skid-mounted junction box. The 5.7 MW rating and larger compact units also get lifting eyes. The 130 and 300 MW casings get a shallow inspection cover on each flank. The combined preview keeps the drawing details legible at Low detail.

The preview compiled with Java 21 and exported all 32 meshes. Compared with the current stock source, the combined preview adds 217–449 faces at Normal detail and 154–315 at Low. All 64 placement combinations preserve package dimensions, process and shaft connections, and stack mouth coordinates. Occupied shell signatures differ at 30, 35 and 50 MW across both routes and all headings. The rounded outlet expands from the circular cuff over 0.709 m at 50 MW and 0.999 m at 300 MW. All 31 sampled cross-sections per mesh preserve at least the starting bore area. The changes are offline previews. The source overlays and views are in `tmp/gas-turbine-outlet-transition/`.

### Compressor and combustor transitions, casing relief and metallic exhaust preview

The previous 50 MW compressor has a 0.65 m bare diameter step at its interstage flange. The revised case tapers continuously from the existing 2.55 m intake diameter to the existing 1.57 m combustor-side diameter. It retains the inlet collar and bleed station, and reduces the interstage collar from 2.77 to 2.34 m. Matched elevations show the 50 MW change next to the 15, 30 and 35 MW cases.

A separate tapered casing shoulder connects the narrow compressor outlet to the wider combustor on all six compact models. It replaces the flat annular face and starts beyond the injector roots. The shoulders run 0.40–0.77 m axially. At 50 MW the adapter opens from 1.57 to 2.77 m in the direction of airflow. The 130 and 300 MW designs retain their existing adapter.

The stock 35 and 50 MW injector banks both use 55° from the shaft, with less foundation clearance on the wider 50 MW case. The 50 MW preview sweeps all ten injectors to 49°, with the previous root and circumferential positions. Each fuel branch follows its revised cover. The lowest cover clears the foundation by 131 mm at Normal detail and 152 mm at Low, up from 91 and 109 mm. The existing fuel connection stays in place.

Both paintable finish choices put shallow cast diffuser ribs and compressor access pads on the main casing skins, including the six compact models. The reinforced option adds machined mounting lands with four recessed fasteners. The relief uses the existing 1024 × 512 casing texture binding, with both LabPBR and baked maps. Native face UVs drive the software close-ups.

The heat-recovery housing and the attached stack share a seamless brushed stainless steel finish with the ductwork and transition pieces. The barrel and cladding use the same unpainted metal. The concrete plinths, open stack mouth and access steelwork retain their respective finishes.

The combined preview compiled for Java 21 and exported 32 meshes. All 64 placement records match the preceding preview, including the shell signature, process connections, shafts and stack mouths. The 50 MW revision uses 26 fewer faces at Normal detail and 18 fewer at Low in each exhaust route. The other compact ratings vary by −4 to +6 faces with the new shoulder. Both texture options and the exhaust material assignments leave face counts unchanged. The assets and both software detail levels are in `tmp/gas-turbine-compressor-finish/`. Model tests and the client were left for the owner.

### Installed turbine refinement

The approved production model combines the rounded full-bore exhaust adapter, plant-standard skid and mounts, compact service hardware, tapered compressor-to-combustor shoulders, and the revised 50 MW compressor and 49° injector bank. The reinforced casing finish is installed on the main skins for all eight ratings. The recovery enclosure, exhaust duct, transition and attached stack use the same unpainted brushed stainless steel sprite. The revised skid and posts use the shared Structure paint channel.

Production Java 21 compilation and native export matched the approved 32 meshes. Compared with layout revision 10, occupied shell cells change on the 30, 35 and 50 MW ratings. All 64 placements retain their dimensions, process connections, shafts and stack-mouth coordinates. Layout revision 11 updates the existing refresh path and the five turbine layout reference rows. The installed export has 223–455 more faces at Normal detail and 154–321 more at Low than revision 10. Most of the change comes from the rounded outlet and service hardware. The finish itself adds no geometry.

The tracked texture generator reproduced the four approved 1024 × 512 casing maps and the four existing machined end covers byte for byte. The Gradle drawing launcher could not open its cache lock in the sandbox. Standalone compilation and export of the production sources supplied the model evidence in `tmp/gas-turbine-installed-refinement/`. Model test suites and in-game checks were left to the owner.

### Stack, fuel tubing and finish corrections

The six compact turbines have a wider stainless stack above the original lower barrel and duct join. The upper barrel grows by 20–39% in diameter and the stack top rises by 1.59–2.44 m, depending on rating. Both exhaust layouts use the same larger stack. The 130 and 300 MW stack envelopes and the gas-side sizing remain as before. Native heat-recovery nozzle stencils point out of the steam outlet and into the feedwater inlet.

Compact fuel branches now leave identically clocked fittings in straight axial runs before bending into the fuel ring. The previous diagonal runs could cross the face of the fitting or its cover. The turbine load shaft uses a formed steel hood with open viewing slots and broader feet on the skid. It retains its shaft spin and the separate coupling guard.

The turbine's support steel uses the same fixed gray sprite as exchanger pipe supports, including the skid, pedestals and intake frame. Casing paint and existing paint data remain intact. The exhaust access hatches, oil filter body and bridge, and mechanical pickup fittings use plain metal surfaces. The casing atlas drops the pair of streak-like diffuser ribs while retaining the reinforced access pads and recessed fasteners. The four end-cover maps regenerated byte for byte.

Standalone Java 21 compilation and native mesh comparison covered 32 exports and 64 placements. All placements retained their plan dimensions and external process and shaft positions. The compact stack mouths rose vertically. The updated placement envelopes and hood geometry use layout revision 12. All 32 heat-recovery stencils for those two ports had the expected arrowhead direction. The before-and-after views are in `tmp/gas-turbine-stack-and-ports/`. Model test suites and the client were left to the owner.

### Instrument tube elbow joints

The instrument pickups on both turbine families use tangent sweeps with shared vertex rings. The old overlapping straight sections left triangular wedges at the corners. The compact tube ends seat into the fitting bores at both detail levels. Native export inspection covered 32 meshes and found only the intended boundary rings inside the end fittings. All 64 placement records match revision 12. The comparison is in `tmp/gas-turbine-instrument-bends/`.

### Full-width heat-recovery stack junction

The six compact heat-recovery packages carry the casing's full width and roofline into the stack housing, on one concrete plinth. The narrow rectangular side-entry duct is gone from these packages. The rectangular-to-round shoulder sits above the housing. At 5.7 MW the housing meets the casing at a width of 3.405 m. The compact direct stacks retain their side-entry duct, now with a wider lower barrel and anchor on a resized plinth. The 5.7 MW direct barrel grows from 1.643 to 2.053 m.

The underside of the heat-recovery casing bears on its plinth. Removing the internal posts eliminates their overlapping roof caps, the source of the flickering squares. All 16 heat-recovery exports have continuous side-wall junctions and zero coplanar support caps.

Java 21 compilation and native geometry inspection covered 32 meshes across Normal and Low. All 64 placement combinations retain the same dimensions, shaft and process ports, and stack mouths. The compact shell signature changes in 48 placements, recorded under layout revision 13 in the five existing reference rows. The before-and-after views are in `tmp/gas-turbine-stack-base/`. The owner is handling model tests and in-game checks.
