# Sulfur dioxide and the mercaptans in the water chemistry

2026-12-28, `claude/amine-column-proof-c4b33c`, package W of the batch. [M] measured, [R] reasoned.

## In short
- **Sulfur dioxide ionises alone in water, and the law meets its table** in all six rows. Ammonia, caustic or an amine hold it for good.
- **The mercaptans stay in the gas over plain water and go into caustic**, which gives them back when hot.
- **The cubic held none of the three rightly in water.** All three property records now carry the law's Henry constant, and of the package's 1,891 pairs only their three with water changed.
- **No printed number of any of the six units moved.** Four stored cases and the crude example are made again for their longer compound lists.
- **Four screen faults are looked into**: three cured, one was the render tool's.
- **In the game**: the build review and the joined world pass, with no job cut off.

## What was built
- **Records**: the master `sulfur_dioxide` with its Henry constant, two ionisations, the ions bisulfite and sulfite, a set without pair terms, and the tag `bisulfite` (kg of sulfur, as the bisulfide's).
- **One rule** (S40): a master alone in water is solved where the constant of its first ion in pure water at 298.15 K is above 1e-4 mol/kg (`AqueousPlan.ionises`). `AqueousExchange` and `TopSplit` read it where they read "a strong acid" before.
- **A vessel says it is due** where such a master stands all as its molecule (`AqueousExchange.shows`). Without it an island could rest on a water that was never split.
- **The cubic holds the molecule by the law's constant** (S38), as ammonia's.

The constants the rule reads, mol/kg at 298.15 K [M]:

| Master | First ion |
|---|---|
| Carbon dioxide | 4.4e-7 |
| Hydrogen sulfide | 1.0e-7 |
| Methyldiethanolamine | 3.4e-6 |
| Diethanolamine | 7.6e-6 |
| Ammonia | 1.8e-5 |
| Monoethanolamine | 3.1e-5 |
| Sulfur dioxide | 1.3e-2 |
| Hydrogen chloride | 2.0e6 (solved alone already) |
| Methyl mercaptan, ethyl mercaptan | 4.5e-11, 2.5e-11 (new; not solved alone) |

## The constants and their sources
- Edwards, Maurer, Newman and Prausnitz, AIChE J. 24 (1978) 966-976. Its Table 1 prints the first ionisation's coefficient as -637.396. That is a misprint: it gives 1.82e-4 mol/kg at 25 °C, where Maahs's review of the data (NASA, 1982) recommends 0.0132. With the plus sign it gives 0.0131.
- **The ions' sizes are cited, not read.** They are 4 and 4.5 Å, after Kielland, J. Am. Chem. Soc. 59 (1937) 1675. No open copy of the table was found, and one that reproduces it could not be fetched. The records say so.
- The second ionisation has one value, at 18 °C.

## The law against the table of the brief [M]
| mol/kg | °C | Ions, share: table, law | Pressure, mmHg: table, law | pH: table, law |
|---|---|---|---|---|
| 0.1561 | 20 | 0.306, 0.304 | 56.1, 56.2 | 1.40, 1.39 |
| 0.0780 | 20 | 0.394, 0.392 | 24.5, 24.6 | 1.58, 1.57 |
| 0.0156 | 20 | 0.641, 0.640 | 2.9, 2.91 | 2.04, 2.04 |
| 0.0031 | 20 | 0.859, 0.860 | 0.2, 0.225 | 2.60, 2.60 |
| 0.1561 | 30 | 0.275, 0.276 | 81.8, 81.6 | 1.44, 1.43 |
| 0.1561 | 50 | 0.224, 0.229 | 156.3, 155.3 | 1.52, 1.51 |

- **With ammonia, 1 mol/kg of each at 25 °C**: pH 4.04, bisulfite 0.991, sulfite 0.004, 354 Pa. An independent script gives 4.03 with activity coefficients and 4.44 without.
- That is the ion's activity, not a fault: in a water of bisulfite pH = (pK1 + pK2)/2 + log10(gamma of sulfite)/2 = 4.44 - 0.41. The brief's band of 4.2 to 4.7 was the ideal solution's; the test holds 3.9 to 4.2 (ruled).
- **In an amine**: 0.2 mol/kg in 4 mol/kg of MDEA with 0.4 of hydrogen sulfide at 40 °C raises that gas's pressure from 1,036 to 1,802 Pa. All but 4e-10 of the sulfur dioxide is ions.

## The cubic's own solubility [M]
Henry's constant of the molecule over water, kg atm/mol:

| °C | Record | Cubic before | Cubic now |
|---|---|---|---|
| 25 | 0.808 | 1.391 (+72 %) | 0.808 |
| 60 | 2.182 | 2.407 (+10 %) | 2.202 (+0.9 %) |
| 100 | 4.864 | 3.734 (-23 %) | 4.864 |

The pair with water was E-PPR78's (k -0.079) and is now the constant's (k -0.103 at 25 °C, -0.062 at 100 °C). The nine other pairs of sulfur dioxide that were printed are unchanged.

## The mercaptans
- **Records**: two masters with their Henry constants (Sander's compilation: 3.8e-3 and 2.8e-3 mol/(m3 Pa) at 25 °C), their ionisation (Tsonopoulos, Coulson and Inman, J. Chem. Eng. Data 21 (1976) 190), their ions with the tags `methyl_mercaptide` and `ethyl_mercaptide`, and sets without pair terms.
- Ethyl mercaptan's pKa is within 0.055 of the paper's six measured values. The methyl row is the paper's own estimate: one constant, the slope ethyl's.
- The ions' size, 4.5 Å, is taken as the acetate ion's: no source prints one.
- A mercaptide is a tag, so it has no mass and no heat, as caustic has none. That is right for traces in a sour water or a wash, not for a caustic treating unit.

The cubic held practically none of either in water, so both property records take `henry_in_water` (ruled). kg atm/mol [M]:

| °C | Methyl: record, cubic before, now | Ethyl: record, cubic before, now |
|---|---|---|
| 25 | 2.59, 1.35e5, 2.59 | 3.51, 2.2e12, 3.51 |
| 60 | 8.58, 2.9e4, 9.50 (+11 %) | 12.9, 2.7e10, 14.7 (+14 %) |
| 100 | 25.6, 7.0e3, 25.6 | 42.6, 4.9e8, 42.6 |

Of the package's 1,891 pairs exactly three differ from the build before this package: sulfur dioxide, methyl and ethyl mercaptan, each with water. The mercaptans' pairs with hydrocarbons stay (owner, 2026-11-12).

## What moved [M]
- **No number of a unit.** All six units solved afresh on both builds print the same digits: U-300 242 lines, U-400 312, U-500 492, U-600 102, U-700 68, U-800 41.
- **Four stored cases and the crude example are made again.** A sheet with a crude feed lists every acid and base that has an ion tag, so U-300, U-400, U-500, U-700 and the crude example now list the three new compounds, at zero. U-600's and U-800's cases are the same bytes.
- `DerivedPairsTest`: methyl mercaptan with water is `HENRY`, was `EPPR78`; its notice of a missing group pair is gone.
- `MaterialSoluteTest`: three more tags. `AqueousPlanTest`: 64 record files, were 47.
- **Old saves**: the three property revisions moved, so a save that holds one of the compounds drops its state and is rebuilt, by the rule. `HeldIslandCapturesTest` needs its captures' own data, so `FluidTestSupport.beforeTheAmines` takes the three fields out.
- No other reference moved: the whole selection passes at its old bounds.

**Open to a veto**: the three compounds stand at zero on every sheet with a crude, though nothing in a crude turns into them. Listing only what a crude's tags can turn into would drop them.

## The screens
- The Solver page says what the trays hold where they hold a water ("Trays hold: Water with Methyldiethanolamine, Hydrogen sulfide"), in the place of "Wet trays: none".
- The four composition keys take the width of their texts, so "Pumparound" is whole at 464 by 254 (`KeyStrip`).
- At 320 by 240 the Feed page's phase keys stand two by two, and a long component name wraps or stands over its numbers.
- **The absorber's title was right in the game**: the server names it "Absorption column". Only the render tool wrote the other; the tool is corrected.

## U-400's hold
Not traced, by ruling: it goes to the next package. The capture to start from is `tmp/u400-hold/` in this worktree, save 15,501, the last before the first cut-off.

## An older fault, not cured
A vessel whose amine binds gas can stay due for ever. The law has an answer, but closing the vessel on the moved amounts finds none, so it keeps its split and is asked again at every interval. Its amounts stay right; its island does not rest.

- Without sulfur dioxide the build before this package and this one agree: 6 of 3,600 random vessels [M]. With it, 8 of 3,600, for the same causes: Newton without an answer, a liquid root absent, a third liquid.
- The class comment of `AqueousExchange.pending` says this cannot happen. The random test did not meet it, by its seed.
- The random test of this package therefore holds no amine.

## Runs
| Run | On | Result |
|---|---|---|
| First selection, 708 classes and the named left-out tests | sulfur dioxide | 2,578 tests, 9 failed: 4 `HeldIslandCapturesTest`, 3 stored cases, the crude example, the Chinese line |
| Second selection, 710 classes | both parts and the screens | 2,539 tests, 2 failed: `StreamFlowBasisTest` (a phase key now shows its whole name at 240 px; the test follows, passes) and the Chinese line |
| `review-reaction-build` | the same | Passes: 0 jobs cut off, 0 held |
| `review-reaction-world` | the same | Passes: all units good at tick 16,759, 0 jobs cut off, 0 held (17,950 before this package) |

The Chinese line (`SimulatorColumnsTest`) waits for the translation commit. New English lines: three tags' names and `gui.icheme.column.solved_trays_hold`.
