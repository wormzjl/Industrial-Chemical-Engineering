# Gas turbine exterior design

## Features from the supplied images

| Image | Visible feature | Design application |
|---|---|---|
| Packaged turbine close-up | Stepped silver casing, collar bolts, wrapped hot-side connection and curved external lines | Show a distinct jacketed hot section between the turbine casing and exhaust, with large lines routed back to the casing or skid. |
| Open-skid illustration with two plenums | Round casing and flanged burner covers between the inlet and exhaust assemblies, with each major casing section seated on feet | Use an exposed stepped profile, bolted collars, short outward-angled burner covers on the heavy frames, and broad support feet. |
| Isometric machine-train illustration | Steel base, segregated support equipment, low service decks and railings | Put the cabinet and pipe headers beside or below the centerline. Give the service platforms their own legs and approach steps. |
| Outdoor installation view | Separate louvred intake and a framed stack at opposite ends | Join the intake filter to a round throat and the exhaust diffuser to a framed collector and rising transition. Keep the casing visible between them. |
| Overhead photo of the large unit | Long segmented diffuser, wide main casing, close-set bolted covers and parallel drops alongside gangways | Lengthen the visual diffuser section on HD-300, use broad collars and short covers, group the service drops, and provide lower access on both sides. The lifting gear is staging equipment. |

## HD-300 scale

Use **12.9 m for the turbine body**, approximately **5.1–5.5 m across the installed casing**, and a separate **2.5 m axial diffuser** beyond the hot-end casing flange. The body length follows the 283 MW Mitsubishi M501GAC. The diffuser length is a game design target informed by the roughly 8 ft exhaust transition in EPRI's 9FA relocation study. That transport envelope is for a removable transition. It does not define the length of every installed diffuser. [Mitsubishi Power M501GAC specifications](https://power.mhi.com/products/gasturbines/lineup/m501g) [EPRI relocation study, Table 2-2](https://restservice.epri.com/publicdownload/000000003002003656/0/Product)

| Assembly | Previous HD-300 preview | Revised proportions |
|---|---|---|
| Turbine and hot end | Approximately 14.2 m of visible casing, diffuser and intake throat were quoted as one span. The central case was about 5.3 m across. | Give the casing its own 12.9 m flange-to-flange dimension. Carry the short, wide combustor section, flanged split case and grouped drops from the owner's photos into a separate axial exhaust section. |
| Intake | The louvred face sat high on a thin blank housing, which made the cold end look like a tower. | Use a lower, deeper filter bank on a broad inlet plenum. Target a top around 7.5 m above the foundation in the concept. Leave the compressor end and access path visible. |
| Simple-cycle exhaust | The tall square collector and stack were part of the same long model. The previous revised stack reached about 23 blocks. | Use the supported insulated diffuser and a flex joint into a short, supported turn-up duct. The concept uses a 6.6 m outside stack diameter and 18 m overall height. These are compact game envelope targets. Site requirements set real stack height. |

A tall stack remains plausible on a built plant. The Aghada owner's environmental statement gives an example at about 6.5 m diameter and 70 m discharge height, with an optional bypass stack about 50 m high. Its planning envelope for the HRSG is approximately 35 × 35 × 45 m, which gives a sense of how much plant equipment the game concept compresses. The 18 m model starts from the owner's request to reduce the chimney's visual weight. It is a compact representation of the gas path and its support structure. [Aghada environmental impact statement, §2.3.3](https://www.eib.org/files/pipeline/20070106_eia_en.pdf)

The [dimension and installation review](GAS_TURBINE_MODEL_REVIEW.md#dimensional-check) compares the frame against additional actual engines and separates bare, transport and package dimensions.

## Turbines below 300 MW

Use the [smaller turbine scale review](GAS_TURBINE_MODEL_REVIEW.md#smaller-turbine-scale) as the basis for the main assemblies. The owner wants the turbine exposed at every rating. Mount the compressor, combustor and hot-section casings on an open skid. Use separate inlet filter, exhaust transition and boiler housings where their equipment calls for them.

| Models | Exposed casing lengths in the preview | Scale cues |
|---|---|---|
| IND-1, IND-5, IND-15, IND-30 | 3.6 m, 4.6 m, 5.7 m and 7.4 m, respectively | Compact flanged casings with exposed tubing and low auxiliaries. The 15 MW design has six external combustor covers following the SGT-400 arrangement. The casing lengths are design targets within the earlier driver-skid envelopes. [Solar Taurus 60 driver skid](https://s7d2.scene7.com/is/content/Caterpillar/CM20150703-52095-49158) [Siemens Energy SGT-400](https://www.siemens-energy.com/global/en/home/products-services/product/sgt-400.html) |
| AE-35, AE-50 | 6.7 m and 7.3 m, respectively | Slender stepped cores and exposed service lines. The engine lengths follow GE's marine references for the LM2500+G4 and LM6000. [GE Aerospace engine dimensions](https://www.geaerospace.com/sites/default/files/2023-11/Building-on-a-Marine-Power-Legacy.pdf) |
| HD-45, HD-130 | 7.5 m and 10.7 m, respectively | Short, wide heavy frames on low skids. Give the turbine casing, inlet and radial exhaust distinct shapes. |

Size the flue by exhaust flow and the boiler by heat-transfer duty. Set a separate stack height for each size family. Preserve a common turbine arrangement across its simple-cycle and recovery options.

### Compressor proposals for the six smaller ratings

The production compressor shares one profile across the catalog. Its bare casing grows from 0.62 to 0.75 times the reference radius along the airflow, an increase of about 21%, before the larger combustor shoulder. Follow the earlier compact and aeroderivative concepts with separate exterior profiles. The internal flow annulus contracts through compression. The outer casing follows the reference engine's silhouette and can show this as a shallow taper, a step, or a nearly straight casting with a reduced outlet. [Production model](../../src/main/java/com/wormzjl/icheme/science/equipment/PrimeMoverDesign.java#L733) [NASA axial compressor flow-path example](https://ntrs.nasa.gov/api/citations/20090033749/downloads/20090033749.pdf)

| Model | Proposed visible compressor |
|---|---|
| IND-1 · 1.2 MW | Short cast barrel with a broad inlet flange, a slight reduction toward the outlet, and a single visible casing joint. Use the compact Saturn 20 driver as the reference. [Solar Saturn 20](https://s7d2.scene7.com/is/content/Caterpillar/C10550212) |
| IND-5 · 5.7 MW | Longer, gently narrowing barrel with vertical casing joints, a small inlet-end actuator, and a short link. The Taurus 60 reference has variable inlet guide vanes and stators. [Solar Taurus 60](https://s7d2.scene7.com/is/content/Caterpillar/CM20150703-52095-49890) |
| IND-15 · 15 MW | Horizontally split, shallow-tapered case with an accessible vane drive near the inlet and a separate flange before the combustion casing. [Siemens Energy SGT-400](https://www.siemens-energy.com/global/en/home/products-services/product/sgt-400.html) |
| IND-30 · 30 MW | Longer split casting with a separate inlet frame, a compact side-mounted guide-vane drive, and more prominent service flanges at the casing joints. [Siemens Energy SGT-700](https://www.siemens-energy.com/global/en/home/products-services/product/sgt-700.html) |
| AE-35 · 35 MW | One slender axial compressor body with closely spaced module flanges and fine service tubing. Use the LM2500+ family as the form reference. [GE aeroderivative design paper, figure 8](https://www.gevernova.com/content/dam/gepower-pgdp/global/en_US/documents/technical/ger/ger-3695e-ge-aero-gas-turbine-design-op-features.pdf) |
| AE-50 · 50 MW | A broader low-pressure inlet module followed by a slimmer high-pressure compressor body. Use a distinct interstage joint and a compact bleed valve as the visual cues. [GE aeroderivative design paper, figures 5 and 9](https://www.gevernova.com/content/dam/gepower-pgdp/global/en_US/documents/technical/ger/ger-3695e-ge-aero-gas-turbine-design-op-features.pdf) |

These are exterior design proposals. The visible linkage is a design choice. The reference engine supplies the actual compressor stage count. Keep the shaft centerline level. On Low detail, retain the overall profile, major casing joints and recognizable actuator shapes. Use texture relief for small bolt rows and inspection covers.

## Shaft output

Put a visible mechanical coupling on the inlet end, below the filter louvers on the turbine centerline. A separate generator or other load connects axially through shaft blocks. Both exhaust layouts use the same coupling point. The current game uses a guarded drive coupling and uses generator geometry when setting the shaft height. The offline previews use a simplified coupling at a design datum. [Gas turbine shaft layout](../../src/main/java/com/wormzjl/icheme/science/equipment/PrimeMoverDesign.java) [Shaft coupling geometry](../../src/main/java/com/wormzjl/icheme/science/equipment/ProcessUnit.java)

The `gas-turbine-shaft-detail.png` close-up and the `turbines-elevations-with-shaft-markers.png` and `turbines-3d-with-shaft-markers.png` sheets point to the coupling face. They are in `tmp/gas-turbine-photo-design/catalog/`.

## Optional heat recovery at every rating

All nine catalog turbines shall offer **Heat recovery**, with simple cycle as the base arrangement. Use the same turbine body, intake, fuel connection and shaft position with either arrangement. Their downstream exhaust interface is common to both layouts for a given rating.

- **Simple cycle:** turbine exhaust → expansion joint → supported turn-up duct → stack.
- **With heat recovery:** turbine exhaust → expansion joint → insulated transition → heat-recovery steam generator (HRSG) → downstream stack. The boiler has its own frame and foundation. Feedwater enters at the cooler end. Steam leaves toward the hot end.
- The module is a construction option across the full size range. The concept uses one installed gas path. An additional bypass stack and diverter are separate plant options.

| Catalog ratings | Recovery module form |
|---|---|
| IND-1, IND-5, IND-15 (1.2, 5.7, 15 MW) | Compact packaged boiler on its own skid. Give the transition and stack separate supports. The IHI IM270 arrangement shows the HRSG, economizer and expansion joints even in the 2 MW class. [IHI plan and elevation](https://www.ihi.co.jp/ips/english/products_land/gt_IM_LM/IM270_GasTurbine.pdf) |
| IND-30, AE-35, HD-45, AE-50 (30, 35, 45, 50 MW) | Framed boiler casing with accessible water and steam headers. Size the duct and module to each model's exhaust flow and temperature. [John Cockerill HRSG range and layouts](https://energy.johncockerill.com/en/boilers-and-heat-recovery-steam-generators/heat-recovery-steam-generators/) |
| HD-130, HD-300 (130 and 300 MW) | Low axial transition on HD-300 into braced heat-recovery casing with service access. Model the large boiler as a separate foundation-mounted assembly. A GE Frame 9FA+ at Nehuenco entered simple-cycle operation before the downstream boiler was installed. [John Cockerill Nehuenco case study](https://johncockerill.com/wp-content/uploads/2024/06/case-study-nehuenco.pdf) |

The current constructor already supplies an integrated steam coil at all nine ratings through a saved length option. That option moves the turbine casing and its datums downstream in local coordinates as the exhaust casing grows. The current solver couples the coil water/steam path to an exhaust capacity rate within the prime mover. Implementing the separate arrangement needs a layout and save review for existing builds, with particular attention to retaining physical feedwater and steam connections on legacy machines. A later proposal for independently placeable and simulated exhaust equipment would also need a gas-side connection and a conservation design.

## Review evidence

The all-size preview sheets are `open-turbines-same-scale-elevations.png` and `open-turbines-same-scale-isometric.png` in `tmp/gas-turbine-photo-design/catalog/`. Both preserve 28 output pixels per metre at native size. Each row has the same exposed turbine and intake with either a separate stack transition or a foundation-mounted recovery boiler followed by the stack. The HD-300 carries the 12.9 m body, 2.5 m diffuser, 18 m stack height and 16.1 m boiler foundation from the dimensioned study. The smaller boiler envelopes show proposed packaging space. Detailed boiler sizing and backpressure remain open.

The draft uses the existing mesh drawing primitives and equipment textures without installing a new game layout. The local render inputs, individual views and dimension manifest are in the same preview folder. All nine side-elevation pairs were compared at a common origin, with identical rendered pixels across their shared turbine and intake. The open-skid revision keeps the overall train dimensions, stack height and boiler dimensions of the preceding design study.

The revised dimensioned side elevations are in `tmp/gas-turbine-photo-design/hd300-scale-and-heat-recovery.png`. They use the same scale and geometry upstream of the flex joint. The 16.1 m recovery foundation is an illustrative game footprint. Boiler duty, gas-side backpressure and operating clearances have no sizing calculation in this drawing. The revision is a design study.

The previous photo-based concept was an offline Java geometry overlay in `tmp/gas-turbine-photo-design/`. The renderer uses the existing game sprites. Preview sheets are `300mw-casing-detail.png`, `chimney-proportion-comparison.png`, and `turbine-variant-sheet.png`. The 5.7, 50, 130 and 300 MW simple-cycle models and the 300 MW steam-coil model were inspected at Normal and Low detail.

In that previous overlay, the horizontal bounding footprint and fuel, feedwater, steam, and shaft records match all 72 current size, option and facing combinations. The chimney changes the vertical envelope. Construction cells, collision and server behavior need qualification if the design moves into the shipped model.
