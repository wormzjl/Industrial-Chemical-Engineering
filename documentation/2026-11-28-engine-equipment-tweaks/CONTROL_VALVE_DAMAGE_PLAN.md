# Control valve damage: mechanisms and a design for the game

Status: package 1 built on 2026-11-28 with the defaults below; see [CONTROL_VALVE_DAMAGE_REVIEW.md](CONTROL_VALVE_DAMAGE_REVIEW.md). `PipeObservation` turned out not to be saved. Package 2 is not built.

The owner, 2026-11-28: "Investigate control valve damaging mechanism, and think about how to implement it ingame". Research and design only; nothing is built. The numbers come from `tmp/valve-damage/laws.js` and `services.js`.

## Expected: how real control valves are damaged

| Mechanism | Service | What happens | Verdict for the game |
|---|---|---|---|
| Cavitation | liquid, P2 above Pv but the vena contracta below it | Vapour bubbles form at the vena contracta and collapse as the pressure recovers; microjets and shock waves pit the plug, seat and body. Damage starts at σ_id, below the noise onset σ_i, and is worst near choking. | Build (law A) |
| Flashing | liquid with P2 below Pv, or a two-phase inlet | The vapour stays; the two-phase jet's droplets wear the trim and the outlet smooth. Emerson: "no erosion coefficient, no industry standards" predict it; velocity, the outlet's expansion and hard materials govern it. | Build (law B) |
| Solid particles | any | Erosion at the trim's jet speed. | Built already (`ErosionLaw.trim`) |
| Aerodynamic noise | gas, high drop | Above about 110 dBA, vibration fatigues stems and cracks the downstream pipe (Emerson; Masoneilan: below 95 dBA, no vibration). | Option, later: needs the IEC 60534-8-3 noise model |
| Wire drawing | near-closed throttling, a leaking seat | High-speed leakage cuts grooves in the seat. | Not built: the game's valve is an ideal regulator, with no seat, travel or leakage |
| Packing and stem wear | stroking | Wear from movement. | Not built: no actuator dynamics (no PID, no lag) |
| Corrosion, erosion-corrosion | any | Wall loss of the body. | Not built: a pipe fitting is not an integrity wall |
| Damage downstream | cavitation, flashing | Pipe pitting after the valve. | Not built: pipes have no walls |

How σ = (P1 − Pv) / (P1 − P2) reads, as ISA-RP75.23 names its levels:
- σ falls through incipient cavitation σ_i, then incipient damage σ_id, constant cavitation, choking σ_ch and maximum vibration.
- The standard corrects σ_i, σ_c and σ_id for pressure and size; the exponent at σ_id is about 0.08 to 0.11 for a single-stage globe valve. Choking has no scale effect.

Mitigation in real plants, and in the game as designed:
- Raise P2: a backpressure orifice, the valve lower or nearer the receiver.
- Split the drop over two valves in series.
- Cool the liquid, which lowers Pv.
- A multi-stage (anti-cavitation) trim.
- A hardened trim.
- For flashing, a larger outlet.

## What the game does now (code read)

- `StepObservations.cavitation` gives each flowing liquid valve a regime, PLAIN, CAVITATING or FLASHING:
  - by σ, with x_Fz = 0.3 (IEC 60534-8-4), so σ_i = 3.33;
  - water reads its saturation pressure;
  - a hydrocarbon liquid is tested by PH flashes at two pressures (P2, and the pressure at σ = 1/x_Fz), with no Pv value;
  - a liquid beside vapour takes its node's pressure as Pv.
- Only the valve sound reads the regime (`FluidWorldAuthority`, `Noise.Kind.VALVE_CAVITATING`, `VALVE_FLASHING`).
- A throttling control valve's trim has a health record in `MachineHealth`:
  - It loses `(φ/0.01) (v/30 m/s)^2.6` per corrosion year, with `v = sqrt(2 Δp/ρ)` (`ErosionLaw.trim`), from particles only.
  - It reads `ERODED TRIM` at 0.25 and `TRIM FAILED` at 0.
  - A failed trim stands open as an unconfigured valve (owner D5).
  - A repair kit renews it while no flow passes.

## The candidate laws

### A: cavitation, P2 ≥ Pv (Tullis, NUREG/CR-6031)

`I_c = ((V − V_id) / V_c)^5` for `σ_ch ≤ σ < σ_id`, in health per corrosion year. Between σ_ch and 1 it is `I_c(σ_ch) × (σ − 1)/(σ_ch − 1)`, and it is 0 from σ_id up.

- **σ** = (P1 − Pv)/(P1 − P2), the valve's own drop (Tullis eq. 2.1). σ = 1 is super cavitation: P2 = Pv.
- **The damage law** (Tullis eq. 4.1): weight loss ∝ (V − V_id)^n. Tullis measured n from 4 to 8. n = 5 is a candidate inside that range; Thiruvengadam's peak rate goes about as v^5.
  - In Tullis's test (fig. 4.2), a 13 % rise in speed raises the pitting 1000 times.
  - V is read as the water speed of the drop, `sqrt(2 Δp / 1000 kg/m³)`, and V_id the same at `Δp_id = (P1 − Pv)/σ_id`. This makes the damage a matter of pressures for every liquid (candidate reading of Tullis's water data).
  - At a fixed σ, the damage grows as (P1 − Pv)^2.5.
- **σ_id** = 1 + 0.8 × ((P1 − Pv)/5.97 bar)^0.11, with P1 − Pv taken at most 20.7 bar.
  - The base: a single-stage globe valve at mid opening, σ_id 1.8 at P1 = 87 psia (figs. 6.7 and 6.9; 1.3 to 2.6 across openings and bodies).
  - The pressure scale effect (eqs. 5.4 and 5.5, table 5.3: globe valve X = 0.11). Tullis expects it to be "overly conservative" above about 300 psi.
  - So σ_id is 1.66 at 1 bar, 1.85 at 10 bar and 1.92 from 20.7 bar. There is no size scale effect at incipient damage (table 5.1).
- **σ_ch = 1.3**, a single-stage globe valve's choking (fig. 6.8: 1.0 to 1.5 for Cd 0.03 to 0.35), with no scale effect.
  - Erosion potential is highest near choking (section 4.3.1).
  - Below it the damage moves out of the valve: "some valves can actually operate damage free when fully choked", and at super cavitation the cavity collapses in the pipe downstream (sections 4.2 and 4.3).
  - The linear fall to 0 at σ = 1 is a candidate.
- **A multi-stage trim:** the last of n equal stages, which takes Δp/n down to P2 (n = 1 for a standard trim). The law reads its σ = 1 + n(σ − 1) and its own drop. Tullis: only the last stage can choke; his trim #3 showed no cavitation down to σ = 1.07 (section 6.3).
- **V_c = 6.30 m/s** (candidate anchor): water from 10 bar at σ_ch (to 2.3 bar) through a standard trim lasts one corrosion year. Tullis gives onset and rate laws, not service lives; the life method he cites (ref. 47) was "in the developmental stage".
- The law reads water and hydrocarbons alike. A search found no source that hydrocarbon mixtures cavitate more gently. Tullis: free air (1 %) cushions the collapse (section 7.6). The game's liquids carry no free air, so no factor is proposed.

### B: flashing, P2 < Pv

`I_f = α w_l (v_m / 30 m/s)^2.6` in health per corrosion year.

- α is the vapour's volume share at P2 and w_l the liquid's mass share, both of the stream the valve passes. v_m is the two-phase mixture's speed in the valve's outlet bore. The game's 100 m/s cap still holds.
- The droplets do the damage, so `w_l` weights it as the particle law weights by the solids' share. A dry gas wears nothing, and a wet gas in proportion to its liquid. Without it, a gas carrying 1 % liquid at 25 m/s would have worn as a flashing liquid does (1.6 y instead of more than 100 y; the owner's question on a two-phase inlet).
- It goes to 0 with the vapour, so it joins law A without a jump at σ = 1. A level valve on a saturated drum liquid flashes little and wears nothing.
- 30 m/s and 2.6 are the particle trim law's reference speed and exponent, reused on the mixture (candidate). No source predicts flashing damage.

### A two-phase inlet

A valve whose inlet already holds vapour beside its liquid is in law B, never in law A.
- Its liquid stands at its bubble point, so Pv = P1 and σ = 0.
- Every drop makes more vapour, and no bubble meets a pressure above Pv that would collapse it.
- The game reads it so already: a donor holding gas takes its node's pressure as Pv and reads FLASHING.
- α and w_l count the vapour that came in with the stream and the vapour that flashes.
- Law B must read the stream the valve passes (its pipe's drawn stream), not the donor's whole state. A valve on a drum's gas port draws dry gas and wears nothing, though the drum holds liquid. Today's regime read looks at the donor's state; the sound is still right, because it takes the gas loop by the stream's density first.

| Two-phase inlet | α | w_l | v_m | Life |
|---|---|---|---|---|
| wet gas, 1 % liquid, 30 bar, 80 mm | 1.00 | 0.01 | 25 m/s | > 100 y |
| wet steam, 10 % moisture, 5 bar, 100 mm | 1.00 | 0.10 | 41 m/s | 2200 h (4.4 y) |
| two-phase line, 50 % liquid by mass, 10 bar, 80 mm | 0.98 | 0.50 | 32 m/s | 860 h (1.7 y) |

### The trim's total

`(I_solids + I_c + I_f) × f_trim`, where `f_trim` = 1 for a standard (stainless) trim and 0.25 for a hardened (Stellite) one.
- 0.25: in Tullis's flow test (fig. 7.2, a 193 ft/s cavitating jet for 28 days, ASME 1992), Stellite 6 (CrCoWC alloy 6) lost about a quarter of what 304 and 316 stainless lost (read from the bars). In his magnetostriction table 7.5, rolled Stellite loses 0.6 mg against 13 for cast 18-8 stainless. Tullis warns that the two kinds of test differ.
- Carbon steel lost more than 20 times what stainless lost in the flow test. The game's trims stand as stainless whatever the body's material, as real trims are.
- Booked as the particle law is now: `rate × Δt / year`, the year `corrosion.yearProcessHours`.

## On the game's services

Life of a standard trim; one corrosion year is 500 process h.

| Service | σ | Standard trim | Hardened | 4-stage trim |
|---|---|---|---|---|
| cooling water 30 °C, 4 → 2.5 bar | 2.64 | none | none | none |
| desalter wash water 120 °C, 15 → 10 bar | 2.60 | none | none | none |
| cold water 3 → 1 bar | 1.48 | > 100 y | > 100 y | none |
| pumped reflux (drum 1.5 bar), 6 → 1.6 bar | 1.02 | > 100 y | > 100 y | > 100 y |
| pumped reflux (drum 1.5 bar), 8 → 3 bar | 1.30 | 1900 h (3.9 y) | 16 y | none |
| cold water 10 → 2 bar | 1.25 | 610 h (1.2 y) | 4.9 y | none |
| pumped product (drum 3 bar), 20 → 5 bar | 1.13 | 210 h (0.42 y) | 840 h | > 100 y |
| subcooled LNG 120 K, 10 → 3 bar (Pv 2 bar, estimated) | 1.14 | 2100 h (4.2 y) | 17 y | > 100 y |
| cold water 40 → 10 bar | 1.33 | 14 h | 56 h | none |
| cold water 150 → 50 bar | 1.50 | 4.3 h | 17 h | none |
| boiler feedwater 150 °C, 110 → 10 bar | 1.05 | 5.0 h | 20 h | 28 h |

| Flashing service | α | w_l | v_m | Life |
|---|---|---|---|---|
| drum level valve, saturated hydrocarbon, 5 → 4.5 bar | 0.17 | 0.995 | 1.3 m/s | > 100 y |
| HP to LP separator, hydrocarbon 10 → 3 bar, DN50 / DN25 | 0.84 | 0.92 | 8.8 / 34 m/s | 32 y / 460 h |
| hot water 150 °C, 10 → 3 bar, DN80 | 0.95 | 0.97 | 22 m/s | 1200 h |
| hot water 150 °C, 10 → 1.5 bar, DN100 / DN150 | 0.99 | 0.93 | 53 / 23 m/s | 130 h / 1100 h |
| LNG 159 K, 40 bar → 1 atm (estimated flash), 50 / 100 mm | 0.99 | 0.68 | 91 / 23 m/s | 41 h / 1500 h |

Read:
- Ordinary utility and reflux valves do not wear.
- Letdowns of about 15 bar or more in cavitation, and flashing outlets above about 30 m/s, wear in hundreds of process hours. High-pressure letdowns wear in hours.
- The steep end comes from n = 5 and the (P1 − Pv)^2.5 it gives: 150 → 50 bar cold water lasts 4.3 h. This is the pump's scale too: a pump at its cavitation peak lasts 8 process h.
- A 4-stage trim cures most cavitation. Boiler feedwater at σ 1.05 needs more stages (Tullis's trim #3 ran without cavitation to σ 1.07). No trim cures flashing; a wider outlet does.

## How it would be built (package 1: the laws)

- **`StepObservations.cavitation`:**
  - Read σ and Pv: water directly, a hydrocarbon by bisection on `liquidPH`, only where the regime is CAVITATING.
  - Read α, w_l and the mixture's density at P2 from the PH flash it already makes, only where it is FLASHING, on the stream the pipe draws.
  - Carry them on `PipeObservation` (to check: whether observations are in a saved or checkpoint format).
- **`ErosionLaw`:** pure `cavitation(...)` and `flashing(...)` beside `trim`.
- **`MachineHealth.booked`:**
  - The trim's rate adds the three. Its fault is the largest: `SOLIDS`, a new `CAVITATION` row for trims, or `FLASHING`.
  - The record is made at the first wear above 0, as now. `erosion.enabled` gates all three.
- **The valve page's Trim group:** the fault named, beside health and life. Optionally σ as a reading.
- **Tests:**
  - `ErosionLawTest`: the anchor, σ_id at 1, 6, 10 and 20.7 bar, and the tables above.
  - `ValveCavitationTest`: σ and α.
  - `MachineHealthTest`: a cavitating and a flashing trim's booking and its fault.

## Package 2, optional: trim hardware

- A control valve fitting's trim kind as a new fact, saved by name and defaulting to standard: `STANDARD`, `HARDENED` (×0.25), `MULTISTAGE` (n = 4).
- Each kind needs an item, a recipe and a model. Read `rules/saves.md`, `rules/equipment.md` and the `models-and-sfx` skill first.

## For the owner

1. **Mechanisms.** Cavitation and flashing now, gas noise fatigue later, the rest not built?
2. **Time base.** The corrosion year, as the particle trim law and the walls use, so the lives above scale with `corrosion.yearProcessHours`? Or the pump's wear life (8 process h at intensity 1, `machines.wear.cavitationProcessHours`)?
3. **Trim hardware.** Build package 2 with package 1, or later?
4. **Failure.** Keep the failed trim standing open (D5), now that letdown valves will be the ones failing?
5. **Candidate constants.** Read from Tullis: σ_id and its scale effect, σ_ch, the damage form, n's range and the material ratio. Still mine:
   - n = 5 inside Tullis's 4 to 8;
   - the one-year anchor (V_c 6.30 m/s): Tullis gives no service lives;
   - the linear fall from σ_ch to σ = 1;
   - reading Tullis's speed as the water speed of the drop;
   - flashing's whole law B: no source has one.

## Sources

- ISA-RP75.23-1995, *Considerations for evaluating control valve cavitation*: the σ levels, and the pressure and size scale effects. Read through search snippets of a secondary copy.
- J. P. Tullis, *Cavitation Guide for Control Valves*, NUREG/CR-6031, US NRC, April 1993; OSTI 10155405, a public-domain report ("distribution of this document is unlimited"). Read: sections 2, 3.1, 4.1 to 4.3.2, 5.2 to 5.4, 6.3, 6.4 (table 6.4), 7.3 to 7.6. Scanned copy in `tmp/valve-damage/tullis/`, 8.0 MB, not tracked.
- A. Thiruvengadam, S. L. Rudy, M. Gunasekaran, ASTM STP 474 (1970): peak erosion rate about v^5. Read from a search snippet.
- J. F. Gülich, *Centrifugal Pumps*: the cavitation erosion form the game's pump wear uses.
- Emerson, *Control valve flashing* and *Cavitation in control valves* (web pages); Emerson in *Chemical Engineering*, valve noise above 110 to 115 dBA; the Masoneilan noise handbook, 95 dBA.
- The Stellite 6 against 13-4 stainless cavitation test (ASTM G32), from a search snippet: about 15 times, a vibratory test like Tullis's table 7.5. The flow test's 4 times is used.
- IEC 60534-8-4: x_Fz, as the game already uses it.
