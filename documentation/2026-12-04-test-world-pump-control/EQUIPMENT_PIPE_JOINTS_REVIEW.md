# Equipment pipe joint and collision review

Status on 2026-12-06. The cabin heater fix and the corrections identified in the wider review are implemented on the batch branch.

## Cabin heater

The exposed radiant inlet, radiant outlet, and rear crossover now collide along the straight runs and curved corners. The design emits cylinders and quarter-torus solids from the same dimensions used for drawing. The existing shell collision samples these solids in eighth-block increments. The cells and ports stay in place.

The two radiant nozzles start inside their respective headers and taper to the connected pipe size. The previous model started the exposed part of an oversized nozzle at full diameter, on the header centreline. The root could project past the header and leave an opening. Two regression checks cover the new collision, clearance around the header, the neck root at bare, minimum and maximum sizes, and the flange face. The port marking and layout golden gates also passed. Verification used geometry checks without opening a game client.

### Upper walkway access

The saved player position and equipment cells identify the front end of H-101's convection walkway on the 11 m by 45 m twin-cell heater. The two side guards at the short gallery connection each reserved 0.20 m of collision. With the inner edge set back 0.05 m, the eighth-block collision grid left 0.50 m clear for a 0.60 m player.

The upper walkway uses the existing 0.13 m narrow fence collision. At the short front join, the deck extends one eighth of a block into the header's inset and carries the inner guard with it. This gives the replayed section 0.875 m of clear collision width and keeps the exterior rail and the gallery end guards in place. The regression test starts beside the casing on each side, enters the front gallery and turns into it while staying on the deck.

All 70 selected geometry, rasterizer and equipment layout checks passed. The native drawings were regenerated and inspected for the saved heater and the smallest and largest cabin heaters.

## Nozzle joints on other equipment

| Equipment | Joint corrected |
| --- | --- |
| Reciprocating compressor | Both process ports can begin at full connected diameter on fixed suction and discharge headers. The headers already have collision. |
| Vertical and cabin heaters | The separate fuel connections start inside narrow burner headers. A wide fuel nozzle can extend beyond the header. |
| Batch still | The charge, drain, condenser water, vent, distillate, and external vapour connections start at the ends of much smaller fixed tubes. Some tubes meet the generic nozzle end to end, so their reducers need a buried overlap at the seam. |
| Adsorber | The feed, product, vent, regeneration, drain, and nitrogen connections start inside fixed capped headers. A small cap cannot cover a larger connected neck. |
| Stirred reactor | The offset jacket and small-vessel head nozzles begin on fixed bends. Their ends can be exposed when the connected lines exceed the spool sizes. The direct connections on larger vessels already begin under the vessel surface. |
| Desalter | The wash-water inlet begins at the centre of the fixed feed tee. Its connected neck can exceed the tee diameter. The crude inlet and boot drain use separate roots into the vessel. |
| Cyclone and cyclone bank | The gas inlet and outlet can exceed the fixed single-unit transition or elbow, or the bank's header diameter. |
| Grate boiler | The mono-drum economizer feedwater neck begins on a 0.24 m header. The lower boiler drain also ends at a much narrower tube than the largest allowed connected line. |
| Trickle-bed reactor | The quench port starts on a fixed trunk, and the feed and hydrogen ports begin at the fixed top feed run. These necks can exceed their landings. |
| Ebullated-bed reactor | Feed and hydrogen begin at the fixed feed tee. The effluent neck starts at the fixed outlet elbow. |
| Delayed coker drums | The feed, water and steam connections meet small under-table pipes. The vapour, blowdown, relief, cutting water and quench connections can also exceed their overhead pipework. |
| Ejector | The motive steam chest and discharge diffuser are fixed. Their small sizes can leave a larger nozzle rim exposed. |
| Exchanger and kettle | The smallest exchanger shell is 0.75 m across, and the smallest kettle tube channel is 0.50 m across. The largest allowed nozzle can extend beyond either. |

The air cooler, steam turbine, centrifugal compressor, and pump casing ports already use a bounded root or a reducer at their main connections. Cooling tower nozzles seat in the basin or an intake panel. Curved wall clearances were outside this check.

## Collision on other equipment

| Equipment | Pipework given collision |
| --- | --- |
| Batch still | Vapour gooseneck to the condenser and the swan-neck used without the condenser. |
| Stirred reactor | Horizontal leg of the offset jacket spool and diagonal runs of the small-vessel head spools. Their vertical legs already collide. |
| Liquid-ring vacuum pump | Cross-leg of the pump-to-separator discharge. Its longitudinal leg already collides. |
| Grate boiler | Back-pass economizer header. The associated downcomers already collide. |
| Reciprocating compressor | Cylinder-to-bottle necks. The main suction and discharge headers already collide. |
| Air cooler | Short inlet risers to the manifold. The transverse manifolds and their other main stubs already have collision. |
| Industrial engine | Charge-air crossover and the exhaust branches to the turbocharger. The main exhaust manifold already collides. |

The corrected joints seat their roots inside the carrier and taper to the diameter at the existing flange. End-to-end connections use a 0.02 m overlap behind the nozzle base. Each correction retains the original maximum nozzle footprint and packed bore slots, which are read back from equipment saves. The reducer length scales with the diameter change and shares its radius calculation with the flow markings and collision.

The collision changes use fitted cylinders for straight runs, including diagonal sections, and quarter-torus turns for smooth pipework. Small selected tubes have enough width to meet a sample on the existing eighth-block grid.

The focused geometry gate passed all 20 checks. The same placement golden data still applies. The checks include the supported neck sizes and flange faces for 15 equipment kinds, the cabin heater collision and seams, flow markings, and fine detail. The pipe reflection source checks also passed during implementation. Fresh software renders show the compressor discharge, still condenser outlet, and adsorber regeneration inlet with 0.50 m connected nozzles.

## OH2 seal-flush tube support

The saved test-world camera points at P-105, the DN350 OH2 pump. Its Plan 11 flush tube turned directly above the casing-foot cap without a fixture. The shared OH2 model now draws a steel saddle seated on that cap and a strap around the straight 30 mm tube just beyond the elbow. The strap fits within the available cap clearance even at the DN150 threshold. Two fastener faces mark the base plate. The fixture is part of the drawn equipment mesh.

Before-and-after exports preserve every existing face on the rendered DN125, DN150, DN350 and DN400 pumps. The three pumps with flush tubing add 28 steel facets and two fastener faces at each draw detail. The software comparison uses P-105's saved duty, diameter, heading and paint.

All 96 selected equipment layout, compatibility, unit geometry and rasterizer checks passed. The DN150 and DN400 reference drawings were rebuilt and inspected.

## Fixtures on other equipment

The follow-up checked fixed auxiliary tubes and conduits for straight spans beside a usable mounting face. The OH2 saddle and strap now share one drawing routine. Each design supplies the tube section and the mounting face, so the support seats on its equipment independently of paint.

| Equipment | Fixture placement |
| --- | --- |
| BB5 multistage pump | Two skid mounts along the drain header and one under the low lube-oil suction line where it is present. |
| Substation transformer | An end-wall clamp above the breather canister. |
| Fluid and gas converters | Slab-mounted square clamps along the cabinet-to-meter conduit, spaced at up to 2 m. |
| Desalter | Straps on the FE conduit where it wraps the vessel, and on the longitudinal runs along the crown. |
| AE-35 gas turbine | A casing-mounted saddle for each compressor service tube on its straight span. |
| Ebullated-bed reactor | A spacer and clamp between the motor's lower casing band and the next band up. |
| Flare stack | Three pilot-tube mounts on the tip shield. |
| Back-pass grate boiler | Two saddles on the side wall for the economizer inlet header, clear of the feedwater connection. |
| Fluidized-bed boiler | Two clamps on the windbox panel alongside the drain. |

The level gauge and large gas-turbine bearing-oil tubes already carry clips. Exchanger and kettle nozzles and short compressor bottle necks attach directly to their adjoining components. The long drops and risers that pass through platforms or extend beyond a nearby carrier call for different supports.

Native comparison renders retained every original polygon in the representative scenes. The added geometry per mount is 22, 28 or 46 steel facets for four-, six- or twelve-sided sections, plus two fastener faces. The BB5 fittings follow its auxiliary pipework detail level. All 111 selected equipment geometry, layout, saved-shape, desalter-port and conduit checks passed.

The native drawing tool exported 21 reference scenes. Inspection covered isometric and both side views at the supported size extremes, and both AE-35 exhaust packages.

## Reactor connections and the desalter wash valve

The stirred reactor's jacket offsets and small-head nozzle spools use the shared tangent sweep. The reducer drawing and flow arrows start where each sweep meets the existing nozzle. The radius is set by the fixed tube and the available offset. The original collision envelope and registered cells are retained, including the cell swept by the 3.4 m reactor's raised vapour bend. A direct comparison matched the layout of all 165 supported stirred-reactor configurations.

The trickle-bed quench risers use tangent sweeps into the reactor shell. At the multi-bed risers the sweep starts on the upper valve flange, leaving a straight leg below the valve. The intentional branch cores at the lower header remain.

The desalter drawing uses the general pressure-control valve casting. The built-in mounting used its slide-over bore, designed around a 0.25 m valve body on the reported desalter. The wash-water pipe was drawn at 7/64 m OD. The 0.22 m opening in the casting was visible around the smaller pipe. The built-in valve now uses the inline casting shoulders and joins the nozzle geometry drawn by the equipment. Valve position, valve settings, nozzle position and pipe diameter are preserved.

Four fixed positioner cover textures identify oil in, water in, oil out and brine out. The oil connections use the same amber as the desalter's tool markers, while wash water and brine use cyan. The covers retain the normal positioner mesh and have matching ordinary and LabPBR textures.

The native geometry comparison at the sampled sizes changed the stirred reactor's pipework from 1,122 to 786 facets and the four-bed reactor's from 888 to 1,032. The four desalter cover labels replace the existing cover faces. The closed built-in valve shoulders remove the bore faces and use one disc per shoulder.

Forty-four focused geometry, marking, rasterizer and layout tests passed. Native drawings covered both stirred-reactor sizes, the single-bed and mirrored four-bed trickle-bed configurations, and the small attached desalter pipe. The player-facing model checks used offline renders.
