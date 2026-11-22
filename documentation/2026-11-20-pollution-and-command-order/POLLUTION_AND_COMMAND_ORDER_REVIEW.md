# Pollution and command order review

## Pollution

The handheld meter and fixed monitor read the installed pollution field. They divide each cube's channel amount by its available air moles. For an individual gas at concentration `y`, Toxic contributes `y / health reference` and Combustible contributes `y / lower flammability limit` (LFL). Each channel sums its compounds' contributions. A combustible index of 0.1 produces the first warning. Ignition eligibility starts at 1 with an ignition source.

The shipped catalog assigned several NIOSH fire-capped IDLH values to Toxic. Propane at 2,100 ppm is at 10% of the mod's 21,000 ppm LFL. The old catalog gave the same gas Toxic 1.00 because it divided by 2,100 ppm there too. The corrected index uses an acute health reference. [NIOSH propane IDLH rationale](https://www.cdc.gov/niosh/idlh/74986.html)

| Compound | Previous toxic reference, ppm | Current toxic reference, ppm | Health basis |
|---|---:|---:|---|
| Propane | 2,100 | 33,000 | [EPA 60-minute AEGL-3](https://www.epa.gov/aegl/propane-results-aegl-program) |
| n-Butane | 1,600 | 53,000 | [EPA 60-minute AEGL-3](https://www.epa.gov/aegl/butane-results-aegl-program) |
| n-Pentane | 1,500 | 200,000 | [DOE PAC-3, rev. 29a](https://edms3.energy.gov/pac/docs/Revision_29A_Table3.pdf) |
| 1,3-Butadiene | 2,000 | 22,000 | [EPA interim 60-minute AEGL-3](https://www.epa.gov/aegl/13-butadiene-results-aegl-program) |
| Ethylbenzene | 800 | 1,800 | [EPA interim 60-minute AEGL-3](https://www.epa.gov/aegl/ethyl-benzene-results-aegl-program) |
| n-Hexane | 1,100 | 2,500 | [NIOSH health estimate](https://www.cdc.gov/niosh/idlh/110543.html) |
| Cyclohexane | 1,300 | 3,000 | [NIOSH health estimate](https://www.cdc.gov/niosh/idlh/110827.html) |
| Ethanol | 3,300 | 10,000 | [NIOSH health estimate](https://www.cdc.gov/niosh/idlh/64175.html) |
| Twelve crude cuts | 1,100 | 4,000 | [NIOSH naphtha health estimate](https://www.cdc.gov/niosh/idlh/8002059.html), used as the existing petroleum-distillate proxy |

At their first combustible warning, the modeled Toxic index for a fresh release drops from 1.00 to 0.064 for propane, 0.030 for n-butane and 0.0075 for n-pentane. Hydrogen sulfide still adds 1.00 at 100 ppm. The flammability limits and ignition calculation remain as before.

The same health weights also contribute to the ground's combined hazard index. The crude-cut contribution to newly deposited ground hazard is 27.5% of its previous value for the same quantity. The deposit still carries the cut's moles in its compound inventory. Saved air and ground hazard totals keep their existing values and decay on the usual schedule. Saved air plumes hold channel totals, so there is no component inventory with which to recompute them.

The server no longer emits colored dust around polluted cubes. The removed configuration key was `pollution.particles`. Maps and meters read the installed field, with air and swimmer effects controlled by `pollution.effects` and ground block changes controlled by `pollution.groundBlocks`.

## Command order

The former device and column queue started one request per physical target per interval. An early switch state could reach the engine for an entire interval before the latest request ran. Controller and alarm full-form queues also advanced the settings revision before processing another form admitted against the original revision.

The cadence now folds device and column settings and applies the latest valid write for each conflicting field. For example, Start → Apply setpoints → Stop installs the setpoints and applies Stop. Local Assembly and DCS routes share the column queue. Converter settings and shaft settings apply their final state before waking ports or rearming the driver. Controller and alarm Apply commands are complete forms. The last valid form for each target is persisted as one revision. Each accepted request still receives a scheduled reply. Ordered actions such as cleaning, repair, and acknowledgement retain their sequence boundaries.

Existing device and column form payloads infer a field edit by comparing it to the menu's baseline or previous submission. A value repeated unchanged in a different menu is treated as untouched. A run-switch command sent explicitly by the column names the intended position.

## Verification

The 193 focused material and pollution tests passed across the initial run and the affected outfall rerun. The crude-cut outfall fixture continues to check the accepted phase split and deposited component inventory. The 230 focused command tests covered the queue, settings folds, shaft state and scheduled publication. After updating the two headless assertions for the new cadence semantics, all 141 required GameTests passed. They include remote column operation and the latest pipe edit applying after its menu closes.
