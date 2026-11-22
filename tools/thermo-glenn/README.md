# thermo-glenn

Ideal-gas thermochemistry to flame temperatures for the combustion and gasification mechanism (batch
`2026-11-16-solute-reaction-system`, package CK-0; the light compounds' cracking, T4).

- `glenn-coefficients.txt`: the NASA Glenn nine-coefficient blocks of eighteen species, copied as they stand from the CEA
  program's `data/thermo.inp` page (github.com/nasa/cea, read 2026-11-17; the eight of T4 read 2026-11-18). The source is B. J. McBride, M. J. Zehe and
  S. Gordon, NASA/TP-2002-211556, a United States government work. Each block starts with `@ <line>`, its line on that
  page. The species are CH4, CO, CO2, HCL, H2, H2O, N2, O2, SO2 and C(gr); T4 adds C2H4, C2H6, C3H6 (propylene), C3H8,
  C4H8 (1-butene, isobutene) and C4H10 (n-butane, isobutane).
- `thermochemistry.mjs`: writes the blocks into the records.

  ```
  node tools/thermo-glenn/thermochemistry.mjs src/main/resources/data/icheme/materials tmp/<name> [--replace] [--only=<name>;<name>]
  ```

  - `--only` writes only the named species (their block names, separated by `;`: a name may hold a comma). Each target
    states the date its block was read.

  - It keeps the ranges up to 6 000 K and checks that they touch.
  - It prints, per species, cp at 298.15 K and the cp, H and S from both sides of each joint (all agree to 0.000 %).
  - It computes the standard entropy at 298.15 K and 1 bar from the first range's polynomial. That holds also where the
    range starts at 300 K (SO2, HCl, graphite), and for those it prints the values that the held cp would give.
  - Each `source` names the report, the page and the data that the block's comment line cites.
  - The gases get `ideal_gas_thermochemistry`, written through `tools/compound-import/insert-subrecord.mjs`.
  - Graphite gets `carbon_thermochemistry` on `solids/coke.json`. The script inserts it itself, with the same checks,
    because the insert tool needs a viscosity line.

The block holds `source`, `revision` (`nasa-glenn-r1`), `standard_entropy_j_per_mol_kelvin` and `ranges`
(`from_kelvin`, `to_kelvin`, `coefficients` a1 to a7, b1, b2). The formation enthalpy stays the record's
`thermochemistry`. The reader is `MaterialCatalog.readIdealGasThermochemistry` and the model is
`science.material.IdealGasThermo`.
