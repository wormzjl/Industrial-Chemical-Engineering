# Gas turbine exterior design

## Features from the supplied images

| Image | Visible feature | Design application |
|---|---|---|
| Packaged turbine close-up | Stepped silver casing, collar bolts, wrapped hot-side connection and curved external lines | Show a distinct jacketed hot section between the turbine casing and exhaust, with large lines routed back to the casing or skid. |
| Open-skid illustration with two plenums | Round casing and flanged burner covers between the inlet and exhaust assemblies, with each major casing section seated on feet | Use an exposed stepped profile, bolted collars, short outward-angled burner covers on the heavy frames, and broad support feet. |
| Isometric machine-train illustration | Steel base, segregated support equipment, low service decks and railings | Put the cabinet and pipe headers beside or below the centerline. Give the service platforms their own legs and approach steps. |
| Outdoor installation view | Separate louvred intake and a framed stack at opposite ends | Join the intake filter to a round throat and the exhaust diffuser to a framed collector and rising transition. Keep the casing visible between them. |
| Overhead photo of the large unit | Long segmented diffuser, wide main casing, close-set bolted covers and parallel drops alongside gangways | Lengthen the visual diffuser section on HD-300, use broad collars and short covers, group the service drops, and provide lower access on both sides. The lifting gear is staging equipment. |

## Scale and exhaust

The HD-300 proposal has approximately **14.2 m of exposed casing and diffuser up to the intake throat** and a **5.3 m major casing diameter**. The supplied overhead photo sets relative proportions using railings and service platforms as scale cues. Manufacturer data bracket that choice. Siemens lists a 10.8 m long, 5.2 m wide, 4.8 m high SGT5-4000F core for its 329 MW version. Mitsubishi lists the 385 MW M701F turbine itself at 14.3 × 5.8 × 6.1 m. The mod's 14.2 m includes the exposed diffuser and is a design measurement. [Siemens Energy core dimensions](https://www.siemens-energy.com/global/en/home/products-services/product/sgt5-4000f.html) [Mitsubishi Power turbine dimensions](https://power.mhi.com/products/gasturbines/lineup/m701f)

The proposed chimney shell diameter is 70% of the first preview's size. On HD-300 this is **6.61 m**, down from **9.45 m**. The revised collector is lower and the stack above it is shorter. The projected envelope drops from **35 to 23 blocks** for simple cycle and from **42 to 32 blocks** with the coil. An F-class installation submittal uses a 6.7 m outlet diameter as one real comparison. The in-game outlet is a design preview. Using its area with the existing rated hot exhaust flow would imply approximately 51 m/s at the original design thermodynamic conditions. [AGL application stack sample, Table 4-4](https://majorprojects.planningportal.nsw.gov.au/prweb/PRRestService/mp/01/getContent?AttachRef=EXH-1834%2120190805T071709.386+GMT)

The steam-coil variant routes the diffuser into an expanding duct and braced heat-recovery casing with insulated panels. The chimney rises at its downstream end. The roof feedwater and steam faces retain their current elevations.

## Review evidence

The concept is an offline Java geometry overlay in `tmp/gas-turbine-photo-design/`. The renderer uses the existing game sprites. Preview sheets are `300mw-casing-detail.png`, `chimney-proportion-comparison.png`, and `turbine-variant-sheet.png`. The 5.7, 50, 130 and 300 MW simple-cycle models and the 300 MW steam-coil model were inspected at Normal and Low detail.

The horizontal bounding footprint and fuel, feedwater, steam, and shaft records match all 72 current size, option and facing combinations. The chimney changes the vertical envelope. Construction cells, collision and server behavior need qualification if the design moves into the shipped model.
