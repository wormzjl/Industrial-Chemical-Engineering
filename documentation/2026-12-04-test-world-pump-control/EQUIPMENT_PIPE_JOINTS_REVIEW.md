# Equipment pipe joint and collision review

Status on 2026-12-06. The twin-cell cabin heater fix passed the focused geometry checks. Findings for other equipment come from the source review.

## Cabin heater

The exposed radiant inlet, radiant outlet, and rear crossover now collide along the straight runs and curved corners. The design emits cylinders and quarter-torus solids from the same dimensions used for drawing. The existing shell collision samples these solids in eighth-block increments. The cells and ports stay in place.

The two radiant nozzles start inside their respective headers and taper to the connected pipe size. The previous model started the exposed part of an oversized nozzle at full diameter, on the header centreline. The root could project past the header and leave an opening. Two regression checks cover the new collision, clearance around the header, the neck root at bare, minimum and maximum sizes, and the flange face. The port marking and layout golden gates also passed. Verification used geometry checks without opening a game client.

## Nozzle joints on other equipment

| Equipment | Risk found in the model |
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

| Equipment | Visible pipework with missing or partial collision |
| --- | --- |
| Batch still | Vapour gooseneck to the condenser and the swan-neck used without the condenser. |
| Stirred reactor | Horizontal leg of the offset jacket spool and diagonal runs of the small-vessel head spools. Their vertical legs already collide. |
| Liquid-ring vacuum pump | Cross-leg of the pump-to-separator discharge. Its longitudinal leg already collides. |
| Grate boiler | Back-pass economizer header. The associated downcomers already collide. |
| Reciprocating compressor | Cylinder-to-bottle necks. The main suction and discharge headers already collide. |
| Air cooler | Short inlet risers to the manifold. The transverse manifolds and their other main stubs already have collision. |
| Industrial engine | Charge-air crossover and the exhaust branches to the turbocharger. The main exhaust manifold already collides. |

For each nozzle joint, seat the root inside the fixed pipe or fitting and carry the transition out to the existing connection diameter and flange. The reducer starts 0.01 m outward of the nozzle base, so an end-to-end joint needs an overlap behind that point. For collision, use solids derived from the exposed pipe runs, preserving access space and the equipment's placed cells. The review distinguishes exposed process lines from small instrument and service details. The other equipment findings remain open.
