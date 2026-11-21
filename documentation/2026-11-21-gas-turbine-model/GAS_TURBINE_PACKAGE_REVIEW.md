# Combined gas turbine package

## Casing, fuel and supports

The angled housings are the combustor cans. Each outside cap represents the bolted end cover that carries the fuel nozzles. The original mesh skipped lower positions and ended its fuel stub at the footprint of a narrower casing. The new mesh has a full ring of cans, a skid-mounted fuel valve housing at the external fuel connection and a circumferential header with branches ending at the covers. It represents the manifold with one visible circuit. Real staged turbine combustors may have several fuel circuits and several nozzles in each cover. [GE heavy-duty combustion system, Figures 13–15](https://www.gevernova.com/content/dam/gepower-pgdp/global/en_US/documents/technical/ger/ger-3568g-dry-low-nox-for-hdgt.pdf) [GE fuel nozzle and manifold design](https://patents.google.com/patent/US10605171B2/en)

Paired casing mounts, sole plates and braces transfer the casing weight to longitudinal rails, leaving space around the lower can ring. The exhaust transition uses a flat rectangular-to-round adapter plate and a short circular collar. The plate closes the corners of the duct at the diffuser. [Gas turbine casing and foundation supports](https://patents.google.com/patent/US8001790B2/en)

## Inlet and equipment choices

The former HD-130 and HD-300 preview connected the filter plenum and compressor with an offset taper. Both completed turbine meshes now have a level inlet neck on the compressor centerline. The round neck holds the same height and diameter up to the inlet plenum wall.

The Gas Turbine constructor builds the complete package. Direct stack vents the turbine exhaust. Heat recovery uses that exhaust to heat feedwater and adds the steam connection. Both options come from the same caller for live construction and simulator sizing. The 45 MW model and the previous turbine layouts and standalone exhaust have been retired at the owner's request. Existing turbine structures and simulator selections from those layouts have no compatibility migration.

Production and test sources compiled. The offline exporter produced 12 views of the 1.2, 130 and 300 MW packages across both exhaust options and both detail levels. The profile views show the level inlet necks. Additional three-quarter views show both sides of the 300 MW package. Model and in-game testing are owner-run.

## Stack connection

The low outlet box turns the exhaust upward into the stack. The previous taper ended in a square small enough to disappear inside the round stack wall, so the stack looked like a pipe poked through the roof. Direct stack and Heat recovery now use a rectangular-to-round hood, a flange at the wide round connection and a conical reducer into the stack barrel. The 1.2 MW takeoff is about 45% wider than the barrel. On the 130 and 300 MW frames the difference is 0.84 m, which fits inside the width of the existing package. The arrangement follows square-to-round transitions used on industrial turbine exhaust systems. [SVI BREMCO stack layouts](https://svi-bremco.com/gas-path-solutions/exhaust/free-standing-stacks/) [Aarding exhaust plenum and duct arrangements](https://www.cecoenviro.com/wp-content/uploads/2024/02/Aarding-Gas-Turbine-Exhaust-Brochure.pdf)

Production compilation passed. The offline exporter produced twelve drawings at 1.2, 130 and 300 MW across both exhaust options and Normal and Low detail. The three-quarter and orthographic views show the reducer and flange at every sampled size. Exported shaft and pipe coordinates match the previous package in all twelve cases. The layout reference rows keep their box dimensions and pipe cells. The wider joint changes some shell cells and advances the gas turbine layout to revision 3. The exported meshes gained 59 to 319 faces in Normal and 59 to 119 in Low, from the hood, flange and reducer. Model tests and the live client check are reserved for the owner.
