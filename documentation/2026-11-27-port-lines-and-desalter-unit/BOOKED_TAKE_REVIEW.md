# BOOKED-TAKE (Route B, the take is a mint, booked): review

## Step 1 expectations, written before the run (2026-11-29)

G3's rig (CLOSURE-1's ring: 1 m3 tank charged with water at 10 kg/s from slice 0, the pump started at slice 10, the
supply shut at slice 20, three fittings on 0.1 m) on the take as built: the four production files at `498fc3963`.
- Slices 0 to 9: the pump is stopped and its fittings stay placeholders. The tank fills 1 kg a slice (10 kg at slice 10).
- Slice 10: at the pump's start the three fittings take water at the tank's state, 0.05 x 997 x 7.854e-3 x 100 =
  39.15 kg each, 117.5 kg in all, with nothing booked. The tank keeps its content plus the slice's 1 kg (11 kg).
- The pump primes: a buffer's mass enters no hydraulic row and only sets the mixing lag (0.79 s at 49.4 kg/s, against
  0.034 s on Route D's 1.667 kg buffers). The ring runs near G3's 49.43 kg/s, against a tank that holds a tenth of the
  ring's fittings: the tank's liquid level, not the fittings, decides the suction. Risk: the tank's 11 kg is a thin layer,
  about 11 mm deep in 1 m3, so whether its outlet stays liquid is not certain.
- After slice 20 (supply shut) the tank holds 20 kg and the ring keeps circulating.
- Verdict: passes = every slice commits whole, the pump primes, and the ring flows above 1 kg/s to the end (slice 29).

## Step 1 measured: the pump does not prime (one run, scratch `64737e205` on `claude/booked-take-ring-baseline-scratch`)

**Route B fails K3 on the take's own hydraulics. By the brief: stop, no fix.**
- Every slice commits whole, with no hold. Slice 10 took 3 accepted and 2 refused substeps (1 Newton limit, 1 line-search stall).
- Slices 0 to 9: the pump is INLET_WRONG_PHASE and the fittings are placeholders, 0.0450 kg of 1 atm N2 each. The tank
  fills 1 kg a slice, 10.000 kg at slice 9, liquid only (1.0030e-2 m3).
- Slice 10 (the pump's start): all three fittings are taken, at **9.7463, 9.7569 and 9.7517 kg** (29.25 kg in all, nothing
  booked), not the 39.15 kg expected.
  - Each stands at 1 atm and 298.19 K, two-phase: 1.26e-4 to 1.63e-4 m3 of vapour beside 1.0029e-3 m3 of liquid per state
    (about 11 to 14 % vapour by volume).
  - The buffer at the two-phase state's density and velocity limit gives 9.75 kg (C: read from the rule, not traced). The
    expectation took water's 997 kg/m3 at 100 m/s.
  - The tank keeps 11.000 kg (its own 10 plus the slice's 1 kg), now with 2.89e-4 m3 of vapour.
- The pump: CLOSED from slice 10 to 17. At slice 18 it went PUMP_SUCTION_LIMIT at 20.10 kg/s for one slice, then CLOSED
  again to the end. Flow at slice 29: 0. The fittings' masses are unchanged from slice 10 to 29.
- Against the expectations: whole, yes; buffers 29.25 kg, not 117.5 kg; prime, **no** (expected yes).
- Beside G3 under Route D (`82b5392d0`): 1.667 kg buffers, the tank debited 5 kg, the ring at 49.43 kg/s. D's buffer is
  0.5 x tank / 3 whatever the full size (0.5 x 10 / 3 = 1.667 kg), so G3's 1.667 kg was never evidence about full buffers.
- Mechanism, not traced (C): a two-phase fitting at the pump's suction keeps the pump shut. With no flow, nothing washes
  the 9.75 kg buffer to the tank's liquid. A 1.667 kg buffer at a 34 ms lag washed in Route D's take step.
  What would verify it: one traced run of slice 10 to 18 printing the suction fitting's phase and the pump's mode reasons.

## Ring trace (the parent's decision (a); one run, prints only, scratch `72bd01133`; 2026-11-29)

**The pump stays shut because the take puts the placeholders' own nitrogen into the fittings: the vapour lock, not the
buffer's mass.** M = measured in this run, R = read, C = candidate. The expectations were committed with the prints.
- **Q1, why a fitting is two-phase.** The vapour is N2 (M).
  - The tank held no N2 at slice 9's end: 10.000 kg of water, aqueous only (M).
  - In slice 10 the pass before the take ran the pump at 0.0821 kg/s on a suction of placeholder N2 gas (199.9 K, M). On
    that pass's point the tank's state held 7.32e-2 mol of N2 in 10.25 kg, all aqueous, with no vapour (M).
  - Every arrival read that state (R: `taken` takes `current.get(donor)`): 7.142e-3 mol of N2 per kg, at h -2.4423e6 J/kg
    and 298.21 K (M). Fittings 2 and 3 are donors to the next while placeholders, but `current` already holds their taken
    state, so the stream per kg is the tank's (M). Candidate (A) refuted; (B) confirmed in a form I had not written: the
    tank's pass state, not its port.
  - The PH split at the seed's 1 atm leaves 6.36e-4 mol/kg dissolved, N2's solubility at 1 atm. The other 6.51e-3 mol/kg
    (91 %) goes to a gas of 1.64e-4 m3 per kg, 14 % by volume (M).
  - Sizing: rho 856.8 kg/m3 (against 997, a factor 1.16) and a velocity limit of 28.97 m/s (against 100, a factor 3.45)
    give 9.746 kg (M). Mostly the velocity limit, as expected.
- **Q2, why the pump stays shut: D16 A's vapour lock** (R `MoverSuction.vapourLocks`, `DeviceModes.nextMode`).
  - In slice 10 the lock read the placeholder (N2 gas): head 9.81e4 Pa over a 3.18 kPa floor, not locked (M). The take's
    step then ran at 49.43, then 42.3 kg/s, with a two-phase suction at 84 to 89 kPa (M).
  - Two steps later the lock read the suction fitting at 87.9 kPa against a floor of 101.325 kPa (its liquid saturated
    with N2 at 1 atm): head 0, locked, CLOSED for the solve (M).
  - Slices 11 to 17, every solve: the fitting stands at 101.325 kPa holding 6.356e-4 mol/kg, the floor is 101.325 kPa,
    head 0, locked (M).
  - Slice 18: the floor was 98.29 kPa, head 3.03 kPa, unlocked; MOVER_LAW, then PUMP_SUCTION_LIMIT at 44.3 and 20.1 kg/s
    (M). The tank's N2 rose from 1.84e-2 to 2.93e-2 mol (M), and the pump was CLOSED again from slice 19 (M, untraced).
    Why the floor fell 3 kPa is not traced (C).
  - So my expectation held except its slice-10 reading: the lock came after the take, not before it.
- **Q3, why G3 under Route D primed** (R, no stored trace of the passing run; gates-5 traced only G4):
  - D re-minted each buffer from the root's stream per kg, with `owned` zeroing every component the tank's inventory
    holds none of (R `StartSeeds.owned`, `bill`). At the take the inventory held no N2 (M tonight: 0 at slice 9; D's
    slices 0 to 9 are the same code).
  - So D's 1.667 kg buffers held water only (C: read, not printed). The suction then holds no dissolved gas, its floor is
    water's 3.2 kPa, and nothing locks.
  - The difference is the N2 that `owned` left out, not the buffer's mass (C). Nothing was lost by it: that N2 stood on
    the pass point, never in the tank's inventory (R: the bill debits the inventory).
- **`main` (95484a59b), by reading:** there is no placeholder. `balanceStarts` gives every junction the balance's state,
  its round 0 the supplier composition (R: the lines `813955557` replaced). Here that is the empty tank's ambient, so
  1 atm N2 at 0.045 kg a fitting, pinned (C). When water reaches them the 0.135 kg of N2 washes through into the tank.
  Whether the suction then locks on N2-saturated water is not known (C).
- **For any route:** the take as built draws its composition from a pass point that already moved the placeholders'
  ambient into the vessel (M). The ambient that "never leaves" (R `taken`'s javadoc) partly does, and returns in the take.

## TAKE-FILL: expectations, written before the run (2026-11-29)

The change, in `taken` only: each arrival's stream is read from the donor's node in the graph the stage is handed (its
state at the step's start), not from the pass point. A donor taken earlier in the same call is read at its taken state.
A donor vessel that held no fluid at the step's start delivers nothing.
- **Ring.** The tank's start state at the take (slice 10, the step from t = 0) is slice 9's end: 10.000 kg of water, no N2
  (M, the trace). So each fitting takes water only, liquid at 1 atm and 298.19 K, sized 0.05 x 997 x 7.854e-3 x 100 =
  39.15 kg (117.5 kg, no vapour). The suction's floor is water's 3.2 kPa, nothing locks, and the ring runs near 49 kg/s
  to the end. The tank keeps 10 kg plus 1 kg a slice.
  Refuted by: a fitting with N2, a floor above 10 kPa, or a pump CLOSED after slice 10.
- **CO2 rig, 80 slices.** The take comes in slice 11, at the step from t = 0.06875 s.
  - Tank: start state 707.10 kg, liquid-full at 5.84 MPa; pass state 710.53 kg at 6.27 MPa (M, stage 1).
  - N2: I expect none in the start state (C: the tank's inventory never received the placeholders' N2 before the pump
    ran), and some in the pass state. That amount is what the take as built minted.
  - Buffers within 2 % of the baseline's 27.78, 27.79, 1.00 and 23.54 kg (liquid CO2 at about 707 against 710 kg/m3).
  - No hold; the baseline's hydraulics, 27.7 kg/s.
  - Refuted by: a hold, or buffers off by more than 2 %.
- **Fixed roots** (LiquidHighPointTest, PlaceholderJunctionTest): the generator's node state is the object the seeds hold
  (R `StartSeeds.java:59-61` at `498fc3963`), so every digit is unmoved: 3177.7857732209404 Pa and 42.79968254439787 kg/s
  into the vessel, the void and gas lines as stored.

## TAKE-FILL measured (one run, scratch `8f446eb1f` with the change, prints `2067b6c45`; stopped on a digit)

**Both kill checks pass. A fixed-root digit moved in the last place, so by the stop rule this is a stop for the parent.**
Neither the CO2 loop GameTest, seed 431 nor the port line in a world is certified.
- **The ring primes.** The tank's start state is 10.000 kg of water with no N2. Its pass state held 7.32e-2 mol of N2
  (M). Each fitting takes water only, liquid, vapour fraction 0, at rho 997.04 kg/m3 and 100 m/s: 39.1538 kg each, 117.46 kg
  in all (M, as expected). The pump runs MOVER_LAW from slice 10, 49.4309 kg/s to slice 29. Every slice is whole (slice 10:
  3/2 substeps). The tank holds water only (M).
- **The CO2 rig does not hold.** 80 slices whole; the take in slice 11 (13/6 substeps); 27.79 kg/s at the pump (M).
  - At the take the tank's start state is 707.10 kg of CO2 at 5.84 MPa, no N2. Its pass state is 710.53 kg at 6.27 MPa
    with **0.8404 mol of N2** (M). That N2 is what the take as built minted into the buffers, about 0.1 mol over 80 kg (C,
    computed).
  - Buffers 27.764, 27.779, 1.000 and **25.088 kg**, against the baseline's 27.785, 27.786, 1.000 and 23.542 (M). The
    fourth is +6.6 %, outside my 2 % expectation; it is fed through the heater and cooler from the third fitting, and the
    cause is not traced (C).
  - Transits 2.34 in 80 slices (baseline 2.38): the rig's length, as before, not a hold.
- **Fixed roots.** PlaceholderJunctionTest: 5 of 5 pass. LiquidHighPointTest: 5 of 5 pass. Its four plain lines and their
  digits are identical to the stored output. **Its three placeholder lines moved in the last one or two digits:**
  - into the vessel: top 3177.7857732209404 -> 3177.7857732208445 Pa; flow 42.79968254439787 unchanged;
  - into the void: 3177.7857726779635 -> 3177.7857726778393 Pa; flow +1 ulp;
  - with N2: 12036.28873281008 -> 12036.288732810017 Pa; flow 42.39424390360953 -> ...951.
  - Every change is 3e-14 relative or less, within every bound (3,170 +- 60 Pa, 42.8 +- 0.2 kg/s).
  - **Confound:** the stored lines are from the Route D tree (`82b5392d0`), whose bill re-mints a fixed root's buffer from
    the root's per-kg stream. No full-digit output of the take as built exists. So the move may be D against `498fc3963`,
    or the change (a fitting fed by a fitting taken in an earlier call reads that donor's start state, not its pass state).
- **The three reads (R at `498fc3963`):**
  1. The stage reads `graph`. At the solve's first seeds that is balanceStart's graph (PSS:557, 570), which restates
     junction states only and keeps inventories (BalanceStart:710-721). Later sites read `original` or its emptying graph
     (PSS:596, 606): the takes adopted (808, 815, 847), and an emptying vessel kept at its state as a JUNCTION
     (PhaseActiveSet:193). So a vessel donor is read at its input state everywhere. That also drops the 1e-12 entry traces
     the vessel seeds carry (SS:63-66). An ordinary junction donor is read at the balance's or the step's start state; its
     inventory is the truer composition (C). After a cold rate seed: not read (C).
  2. An empty source: without a guard the ambient's state would be read. The change therefore skips a donor vessel that
     holds no fluid at the step's start (`holdsNoFluidVessel`). Then `mass` is 0, `taken` returns null, and nothing is
     taken in that pass (R). **This guard is part of the one change.**
  3. A fixed node's seed is its node state (SS:59-61), the same object at the first site. At the converged-pass site the
     point's object may differ (C). The plain lines are identical (M).

## TAKE-FILL: the reference of the take as built, and step 2 (2026-11-29)

**The reference** (one run of LiquidHighPointTest on `cb8445654`, the four production files at `498fc3963`; 5 of 5 pass).
Its printed lines at full digits:
```
LIQUID_HIGH_POINT_PLACEHOLDERS into=vessel top=3177.7857732209404Pa/298.18638852484526K vapour=8.738140200622843E-5 liquid=0.00100300558141762 column=917.1055920531712kg/m3 flow=42.79968254439787 accepted=12 refused=7 fittingN2=0.0 placeholders=0
LIQUID_HIGH_POINT_PLACEHOLDERS into=void top=3177.7857726779635Pa/298.1863885219813K vapour=8.738140199359928E-5 liquid=0.0010030055814168818 column=917.1055920644143kg/m3 flow=42.79968254442563 accepted=12 refused=7 fittingN2=0.0 placeholders=0
LIQUID_HIGH_POINT into=vessel top=3179.144947582641Pa/298.193555786171K vapour=8.741304135007592E-5 liquid=0.001003007428076265 column=917.0774284217994kg/m3 flow=42.79958504002429 accepted=19 refused=14 fittingN2=0.0 placeholders=0
LIQUID_HIGH_POINT into=void top=3179.144947678828Pa/298.19355578667836K vapour=8.741304135230904E-5 liquid=0.001003007428076396 column=917.077428419811kg/m3 flow=42.799585040022635 accepted=19 refused=14 fittingN2=0.0 placeholders=0
LIQUID_HIGH_POINT_PLACEHOLDERS_GAS top=12036.28873281007Pa/298.1816903736696K vapour=1.9411021636664934E-4 liquid=0.0010029783849793837 column=835.360055116704kg/m3 flow=42.39424390360951 accepted=12 refused=7 fittingN2=0.135863045817879 placeholders=0
LIQUID_HIGH_POINT_GAS top=7583.185281303893Pa/298.1912397551046K vapour=1.5845885670392622E-4 liquid=0.001002992338974969 column=860.9893184765283kg/m3 flow=42.59836313078032 accepted=18 refused=13 fittingN2=0.04182422129237485 placeholders=0
LIQUID_HIGH_POINT_LOW top=0.0 top=210181.28066651337Pa/298.1318685780879K vapour=0.0 liquid=1.806752081713946E-5 column=997.1085785555093kg/m3 flow=44.043944898193885 accepted=5 refused=0 fittingN2=0.0 placeholders=0
LIQUID_HIGH_POINT_LOW top=6.0 top=151514.30557798047Pa/298.1372368351991K vapour=0.0 liquid=1.806802431100799E-5 column=997.0807925592698kg/m3 flow=44.04372316743388 accepted=5 refused=0 fittingN2=0.0 placeholders=0
LIQUID_HIGH_POINT_LOW top=12.0 top=92848.3535542517Pa/298.1731939128153K vapour=0.0 liquid=0.0010029635898844503 column=997.0451670286535kg/m3 flow=44.04345651965705 accepted=20 refused=15 fittingN2=0.0 placeholders=0
```
- **Take-fill against it:** the six lines without placeholders are identical. The three placeholder lines move, the
  largest by -3.91e-14 relative:
  - into the vessel: top -3.02e-14, liquid -2.16e-16, flow identical;
  - into the void: top -3.91e-14, flow +3.32e-16;
  - with N2: top -4.38e-15, fittingN2 -8.17e-16.
  The bounds are the test's own, 3,170 +- 60 Pa and 42.8 +- 0.2 kg/s; the parent's condition was 1e-12.
- **Which change moved them:** the start-state read. Route D's tree (`82b5392d0`) printed the vessel and void lines identical
  to the take as built, and only the gas line's top in its last digit (12036.28873281008 against ...81007) (M).
- Kept untraced:
  - The CO2 rig's fourth buffer: 25.088 kg against the baseline's 23.542 kg (+6.6 %). Candidate: it is fed through the
    heater and cooler from the third fitting. Its arrival now reads that donor's step-start state, not its heated pass
    state, so its density moves (C).
  - The pass point's 0.8404 mol of N2 at the tank is what the take as built minted into the CO2 buffers.

**Step 2, a port root's record against its account (reading; R = read at the batch head, C = candidate):**
1. **The account at the first opening, against the take's record.**
   - `PortLineFirstOpeningTest` drives the solver directly: no DesalterCut, no account, so the record goes nowhere (R).
   - DesalterOperationTest and DesalterFieldWorldTest use the small desalter: 20 kg/s, 0.05 m outlet lines (R :47-77). The
     outlet's first plan is the account over one cycle (R `outletRate`), and a cycle is 100 ticks (R `PortAccounts:20`).
     The first full cycle credited 88.6 kg of oil (R, the comment at `DesalterCut.java:355-358`). One 0.05 m fitting of
     that oil mints about 6 kg (C, by the rule), a ratio of about 0.07.
   - Island 1587 in a world: the take mints 0.7 to 3.2 t (R README WP4) against a first cycle's credit of about 420 kg at
     83.5 kg/s (C). That is a ratio of 1.7 to 7.7: **it overdraws.**
2. **When the record exceeds the account**, `PortAccounts.take` clamps each component at 0, counts the moles made
   (`clamped`) and logs `OVERDRAWN` (R `PortAccounts:115-118`, `DesalterCut.credit`). The island keeps the whole take, so
   the excess is minted unpaid. These assert zero: DesalterOperationTest:242-243 (`overdrawn`, `clamped`),
   CertifiedReactionsTest:832 (salt) and ColumnTagsTest:222,561 (tags) (R).
3. **Energy and tags.**
   - The account is debited the record's energy in full (`energy-=joule`, R). Unclamped, the take's energy per mole is the
     stream's, which is the account's own plan h, so the temperature stays right (C). Clamped, the account keeps
     -(record - held) x h: on 1587 that is 0.3 to 2.8 t worth of enthalpy, with no moles to carry it (C).
   - A taken buffer carries no tags (R `mintedJunction`). An untagged island's record debits default-profile tags (R
     `DesalterCut.java:425-426`). In a tagged island the account keeps the salt of what left: +7 % salt per kg for the small
     unit's 6 of 89 kg; on 1587 the account is emptied, so its salt has no carrier (C).
4. **No reader can tell the two apart.** `booked` sums every EXCHANGE at the port node into one entry per interval (R
   `:410-416`), logged as a gift. `rate(key,t,false)` and `room` read those gifts, so for RATE_TICKS the take reads as flow
   and raises the outlet's gift rate (R `:182-208`; the effect on the unit's cycle is C).

## Step 3 expectations, written before the run (the parent's rule: a take is a mint, booked at its fitting, 2026-11-29)

The build: `217495f7d` (the four files back to `498fc3963`), `cbae6c358` (TAKE-FILL), then the booking. The booking is one
EXCHANGE per taken fitting, at the fitting: the buffer less the placeholder's ambient. The step's ledger reads the pre-take
nodes with the records merged. Nothing is charged at any fixed node, vessel or port.
- **G1:** two fittings take 19.0123 kg (the take's arithmetic is unchanged and the generator's start state is the pass
  state's object). Records 19.0123 - 0.0225 kg (0.8028 mol of N2) = 18.990 kg. The generator is charged 0. Closure at
  most 1e-12 / 1e-10. No N2 is left in the fittings.
- **G5** (G1's line behind a port's valve, planned at 2 kg/s): the same buffers, the port charged 0. Risk: the planned
  valve regulates into placeholders that send nothing before the opening. A hold there would be this rig's.
- **G2:** four fittings, about 156.66 kg (rig) and 156.64 kg (slow), all declared. Top 3,185.49 Pa and 42.7995 kg/s, and
  3,181.89 Pa and 24.9707 kg/s, as the take as built (the records move no state).
- **G3:** 3 x 39.1538 kg declared, the tank charged 0, ring 49.4309 kg/s (the probe's 49.430894223565986).
- **G4, 120 slices:** buffers 27.764, 27.779, 1.000 and 25.088 kg; the pump at about 27.79 kg/s; the tank about 10.3 MPa
  at slice 119 (+0.49 MPa over the probe's 9.795 MPa at slice 79, at its 12 kPa a slice); about 3.7 transits.
- **Pinned classes**, by name, in the same run: all pass. DesalterOperationTest:242-243 (`overdrawn`, `clamped` 0) hold
  untouched, since no port is charged. Risk: PortLineFirstOpeningTest's attempt bounds (6, 2, 14), where the fill changes
  what its fittings take.

## Step 3 report: a take is a mint, booked at its fitting (2026-11-29)

**Built and passing:** G1 to G5 pass, and so do the seven pinned classes. The rule built is the parent's restatement of
the owner's ruling: every take is a mint, booked at its own fitting, and it charges no source. It replaced "a fixed root
pays" (amendments 2 and 4), because in the solver a unit's port is a GENERATOR node and a generator would pay only
through a walk no gate had run. Neither the CO2 loop GameTest nor coking seed 431 is certified, nor the port line in a
world, nor any lane.
- **Commits:**
  - `217495f7d`: the four production files back to `498fc3963`.
  - `cbae6c358`: TAKE-FILL. Its code is identical to the measured scratch `8f446eb1f`; its javadoc says an empty vessel
    sends nothing.
  - `31f6d90e2`: the booking and the gates.
  - `e4b37547a`: a compile fix of the gates.
  - `eb7a66997`: G5's one fix. The plan named pipe 10, but `PortPlan.valve` is a node id, so `ports` found no valve.
- **The record:** one EXCHANGE per taken fitting, at the fitting: the buffer (`sizeJunctionHoldups` on the take-fill
  state) less the placeholder's ambient (`StartSeeds.minted`). `PassiveStepSolver.TakeLedger` keeps the pre-take
  nodes, and the step's ledger is read from them with the records merged into the projection and the Result.
  **Why EXCHANGE:** the codec saves the kind by ordinal (`FluidCheckpointCodec:756`), so a MINT kind would change state
  format 56. Both failed gates' ledgers sum every kind (DenseFluidGameTests:150-153; the lane's HoldFuzzTest :457), and
  IslandCertificate:133 refuses a certificate to a material EXCHANGE at a node that is not fixed.
- **Expected beside measured:** see the table below. Every gate also asserts that no vessel and no fixed node is charged
  by the take, and that no fitting holds a component its sources did not hold.
- **The pinned classes** (one run on `e4b37547a`): PlaceholderJunctionTest 5/5, LiquidHighPointTest 5/5,
  JunctionWaterTraceTest 4/4, PassiveStepSolverTest 10/10, DesalterOperationTest 9/9 (:242-243, `overdrawn` and
  `clamped` 0, untouched), DesalterFieldWorldTest 4/4, PortLineFirstOpeningTest 3/3 (holdGates). G5 then failed on its
  rig; after the fix PlaceholderTakeClosureTest ran alone, 5/5.
- **Unmoved:**
  - G1's buffers, 19.012276959572855 kg, are identical. G3's three buffers and its ring (49.430894223565986 kg/s) are
    identical to the TAKE-FILL probe's digits. G4's buffers and its slice-79 tank (9,794,647.2 Pa) match the probe.
  - G2 rig: top 3185.4908275634 Pa against 3185.4908275633934 on the Route D tree, -1.5e-14 relative, the start-state
    read, within item 1's -3.91e-14; flow 42.79948267615035, identical. G2 slow: top identical; flow 1 ulp.
  - **LiquidHighPointTest's printed lines were not kept.** Its pass stands, but the class-only rerun after G5's fix
    cleared the results folder before I read them. Its digits against TAKE-FILL rest on reading: the records change no
    node state. Verifying them needs one rerun of that class, which is yours to allow.
- **Untraced:**
  - the CO2 rig's fourth buffer, 25.088 against 23.542 kg (+6.6 %). Candidate: its arrival now reads its donor's
    step-start state, not the heated pass state.
  - the vapour lock's one-slice opening on the old take (slice 18).
- **Not run:** G6 and G7; seed 431; the CO2 GameTest; the port line in a world; any lane; the code guide, CHANGELOG and
  translation steps of a merge.

| Gate | Expected | Measured |
|---|---|---|
| G1 | 19.0123 kg taken, 18.990 kg declared, generator 0 | 19.012276959572855 taken, 18.989788004310164 declared (ambient 0.02248895526269116), generator 0.0; closure 0 / 1.4e-18 |
| G2 rig | 156.66 kg, 3,185.49 Pa, 42.7995 kg/s | 156.6584536057537 taken, 156.47869158311926 declared; 3185.490827563442 Pa; 42.79948267615035 kg/s; closure 1.7e-15 / 2.9e-16 |
| G2 slow | 156.64 kg, 3,181.89 Pa, 24.9707 kg/s | 156.6387328376051 taken, 156.45897081497066 declared; 3181.8851136796097 Pa; 24.9707018718025 kg/s |
| G3 | 3 x 39.1538 kg, tank 0, 49.4309 kg/s | 39.15381249478844, 39.15381455216419, 39.15381353314081; recordKg 117.3265; tank charged 1.8e-15 kg; 49.430894223565986 kg/s; closure 3.6e-16 / 5.1e-16 |
| G4 | 27.764, 27.779, 1.000, 25.088 kg; 27.79 kg/s; about 10.3 MPa at slice 119; about 3.7 transits | 27.76442471493343, 27.77909107315377, 1.0, 25.088202113863506 (81.632 kg); tank charged -2.4e-13 kg; 27.676 kg/s from slice 79; 10,286,670 Pa at slice 119; 109 slices x 0.1 / 2.950 s = 3.70 transits; closure 4.5e-13 / 9.8e-16 |
| G5 | as G1, port 0 | 19.012276959572855 taken, 18.989788004310164 declared, port charged 0.0; closure 0 / 1.6e-16 |

| File | Against `498fc3963` (+/-) | Against the batch head before step 3, `357ee01a6` (+/-) |
|---|---|---|
| `StartSeeds.java` | 36 / 8 | 39 / 211 |
| `PassiveStepSolver.java` | 49 / 16 | 18 / 25 |
| `PassiveNetwork.java` | 5 / 3 | 6 / 6 |
| `ConservativeTransport.java` | 0 | 7 / 25 (back to its `498fc3963` text) |
| `PlaceholderTakeClosureTest.java` | 314 / 0 | 114 / 89 |

## TWO-GATES: the reads, and a stop before the runs (2026-11-29)

**Stopped before any run: no allowed form runs the CO2 loop GameTest alone.** `runFluidGameTestServer` takes only
`-PfluidGameTestNamespaces` (R build.gradle:119-122). The loop's namespace, `icheme_dense_test`, holds four GameTests
(R DenseFluidGameTests :230, 374, 466, 539). A single seed can be replayed: lane.sh's coking line (R lane.sh:94) with
`-PholdFuzzSeeds=431`. `LANE_SEEDS=431 lane.sh head campaign` would also replay 431 on the cold and bundled lines (R :88-94).
- **(a) G4's 4.5e-13** (R the stored output of `eb7a66997`): the take's interval closed at 3.9e-16, so the worst is a later
  interval. The worst is exactly 4.547473508864641e-13 = 2^-41, a rounding signature. The gate prints no per-slice
  closure, so its slice and component are not known (C).
- **(b) The GameTest's ledger** (R :125-158) sums every node, fixed ones included, and every boundary of any kind, so the
  fitting records count. It is cumulative from the revision's first accepted interval (that one skipped), normalised by
  max(1, origin) and by max(1, |energyOrigin|, through). Expected: at "the charge", the take falls inside the revision
  (the tank must hold fluid at a step's start, so not its first interval), and the closure is 1e-15 to 1e-13 against the
  first lane's 0.9965 / 0.063. Risk: origin is the early, small charge (C). At "the closed loop", a new revision with no
  take: about 1e-15 (C).
- **(c) Seed 431:** junctions fed straight from the crude generator are taken at 1,374, as before. A fitting fed through a
  tank placed empty is taken only after a step that started with fluid in that tank, 1,375 or later. Every interval
  closes at the campaign's level (about 1e-15; C). The baseline's end: tick 2,110, no hold.
- **(d) The replay's report** prints only the worst interval's totals (vessels, junctions and fluid in, `closureAt`), no
  record and no mark (R harness :455-470). The 431 mint question stays open; the harness is not edited.
- **(e) The selection since `60d5e946a`** (`affected.mjs select`, listed only):
  - test 484/677. The seven pinned classes are among them, plus PlaceholderTakeClosureTest, EmptyVesselStepTest,
    **ConvertersTest** (two methods left out by left-out.txt) and 474 others. 255 of the 484 are in `fluid.network` or
    `runtime.fluid`.
  - holdGates 11/11: PortLineFirstOpeningTest, plus HoldClassWorldsTest, JunctionSeedingGateTest,
    ExtremeTopologyIslandTest, IslandSchedulerTest and the flowsheet gates.
  - equipmentGates 1/38: EquipmentShapeCompatTest. fluidSolverRegression 1/1 (chain-100). gametest and campaign due.

## TWO-GATES measured (the parent's decision (a); one run each, the tree at `ce4468369`, code `eb7a66997`)

**The dense GameTests pass, 4 of 4. Seed 431 fails with an exception in the tag pass: a stop, no fix.**
- **Dense namespace** (`runFluidGameTestServer -PfluidGameTestNamespaces=icheme_dense_test`, run id `booked-dense-1129`;
  only idle Gradle workers on the machine): "All 4 required tests passed".
  - **The loop:** closed-loop revision, 30 intervals, component closure 1.83e-16, energy 3.22e-16, no hold, slot changes 0,
    amount drift 1.83e-16. Expected about 1e-15: met. The charge wait passed its own 1e-12 / 1e-10 (its figure is not
    printed). The first lane had 0.9965 / 0.063.
  - **Siblings:** the letdown 4.7e-16 / 1.9e-16 (3 intervals); the plunger 0 / 1.9e-16 (15); the two nozzles 3.4e-16 /
    2.4e-16 (7). No holds.
- **Seed 431** (lane.sh's coking line run directly, `-PholdFuzzSeeds=431`, coking only): it ends at tick 1,377, class
  `x:exception`, 0 holds, 0 refused. The baseline ended at 2,110 with no hold.
  - **What the code did** (M): `IllegalStateException: Tag transport: an exchange of amounts at 1, neither a scheduled
    transfer nor a fixed node`, at `TagTransport.run` (`TagTransport.java:426`), from `PassiveIntervalSolver.solve:117`.
  - **Why** (R `TagTransport.java:414-426`): the tag pass reads an EXCHANGE carrying amounts as either a scheduled
    transfer or a pipe's flow at a fixed node. The take's record is an EXCHANGE at a junction (node id 1), so the pass
    throws. It runs only on an island that holds tags, as the coking crude does. G1 to G5 and the dense GameTests carry no
    tags, so none reached it.
  - **Expected:** the take at 1,374 or later, each interval closing at about 1e-15. The record's kind meets the tag pass's
    rule first.
  - This is the open item "a minted buffer and the tag ledger", met in a run.
  - Options for the parent, not chosen: (1) the tag pass books a take's record at a junction as a mint of amounts with no
    tags (a taken buffer carries none, R `mintedJunction`); (2) the record takes another kind the pass places at a node
    (read REMOVALS first); (3) a MINT kind, at the cost of a format row (the codec saves kinds by ordinal).
- **Still open:**
  - 431's mint question: the replay's report shows no record or mark, and the seed now ends before it.
  - LiquidHighPointTest's digits on the final tree (no run has printed them).
  - The empty-source guard, which has no gate of its own.
  - The tag ledger and a minted buffer (above).
  - The selection: 484 of 677 in `test`, holdGates 11 of 11, gametest and campaign due. Not run; the lane waits for the
    owner's word.

## TAKE-KIND: expectations, written before the runs (2026-11-30; the change at `02e67febf`)

- **Run 1:** PlaceholderTakeClosureTest, plus the classes `affected.mjs select` names that load `StartSeeds` or
  `TagTransport`: 374 test classes and 7 holdGates classes (the selection of `HEAD~1` crossed with the load map's
  loaders of those two files). The chain-100 regression and ConservativeTransport's other loaders wait for the lane.
  - All pass. The gates print the same digits as step 3 (G1 record 18.989788004310164 kg, G3 49.430894223565986 kg/s,
    G4 81.632 kg taken), now with each record a MINT.
  - No other printed number moves. An island without a take adds a zero to `REMOVALS`. An island with a take but no
    tags skips the tag pass (R `TagTransport.java:332-337`). A tagged island with a take threw before, and no pinned
    class did.
- **Run 2, seed 431:**
  - Fittings fed by the crude generator are taken at 1,374, as before. Those behind the tanks placed empty at 1,332 and
    1,353 are taken after a step that starts with fluid in their tank (1,375 or later).
  - Minted: at most the old 325.68 kg. Tags minted at the defaults x minted kg, booked as MINT tag boundaries. If the
    defaults are the campaign's stated contents (C), that is resins 0.2791 kg/kg and asphaltenes 0.2525 kg/kg: about
    90.9 and 82.2 kg on 325.68 kg.
  - The tag ledger exact; every interval within the campaign's bound. The end: tick 2,110 with no hold, as the baseline,
    unless the later takes behind the empty tanks change its course. Any difference is reported, not explained away.
- **Run 3, the dense namespace:** 4 of 4 pass, the loop at about 1e-16, as on `081f1f813`. These islands hold no tags, so
  MINT reaches no reader there other than the ledgers, which sum every kind.
- **The tag effect, three options** (C):
  - **None** (the buffer holds only what arrived): it under-states the source. On seed 431, by the minted kg x the
    contents: about 90.9 kg of resins and 82.2 kg of asphaltenes.
  - **The default** (built): equal to the source where the source stands at the defaults (431's generator, if its
    stated contents are the defaults). After a desalter it over-states salt by the minted kg x (default - actual): on
    island 1587, 0.7 to 3.2 t x (S0 - S1), where S0 is the model's default salt and S1 is V-101's outlet. That is about
    0.9 S0 x 0.7 to 3.2 t at a typical 90 % removal.
  - **The source's own** (the physics; not built): exact at every fitting.

## TAKE-KIND measured (2026-11-30; code `02e67febf`; one run each)

**All three runs pass. MINT closes seed 431's mass and tags. Island 40's hold is the seed's own (the parent's (c)).**
- **Reads** (R): the only exhaustive switch on `BoundaryTransfer.Kind` is TagTransport's removal switch, now
  `case FLUSH, MINT`; `Releases`' has a default (MINT not released). IslandCertificate (`rate`, `cracks`: SOLUTE only;
  :133 counts MINT at a junction as a flush), Integrity (DEPOSIT only), DesalterCut, ColumnOperation, Stills (EXCHANGE
  only) ignore MINT. IslandSets copies kinds and ids. PIS keeps boundaries as a list (:306, 399, 449); `TakeLedger.merged`
  prepends the records with their kind. A placeholder's tags are null, read as the defaults (TT:360); an untagged island
  skips the pass (TT:332-337). Both GameTest ledgers sum every kind.
- **Diff** (17+/7-): ConservativeTransport +4/-1 (MINT appended, ordinal 10); StartSeeds +3/-2 (records of kind MINT);
  TagTransport +6/-3 (`REMOVALS` + MINT, `case FLUSH, MINT`); PlaceholderTakeClosureTest +3 (one MINT per fitting);
  FORMATS state 56 row.
- **Run 1** (expected all pass, step 3's digits): test 374 classes, 2,327 tests; holdGates 7 classes (11 result files,
  CrudeUnitSampleTest's 5 nested), 89 tests; 0 failed. G1 18.989788004310164 kg, G3 49.430894223565986 kg/s, G2's and
  G4's digits as step 3: met. Limit: chain-100 and ConservativeTransport's other loaders wait for the lane.
- **Run 2, seed 431** (coking line, `-PholdFuzzSeeds=431`, 240 slices; `tmp/two-gates/coking-431-mint-report.txt`):
  - Expected: no exception, each interval within the campaign's bound. The report cannot show takes or minted kg.
  - Measured (M): no exception, refused 0. Mass closure 3.3e-16, tags 3.5e-16 (worst ticks 1,504-1,508, island 33,
    -3.6e-13 kg of 1,065 kg). End 2,110, holds 1, e:new: island 40, committed 2,010, alone "Newton line search stalled
    at residual 155.6" (stalls 15, Newton limit 4, one BE state change). Island 28 STEADY.
  - **Two baselines, both with the same hold** (R): commit 92009e62c
    (`solute-t2-ab78eb/tmp/final-lane/hold-trace/head/campaign-coking-random-report.txt:190`) and main's last lane, the
    0.37.3 tree (`engine-equipment-tweaks-1a734d/tmp/merge-lane/head/campaign-coking-random-report.txt:191-193`, 34
    seeds on 8 threads): end 2,110, holds 1, e:new, island 40 committed 2,010, "wall deadline"; closure 3.737e-16, tags
    3.587e-16, worst ticks 1,508-1,516. That lane merged with it. The brief's "no hold" was a misreading.
  - **Moved result** (M; bound: the campaign's closure, met): island 40 at 2,010 against the baselines. Generator ->
    junction 3: 76.1 against 77.9 kg/s. Tank 26: 518.9 against 528.3 kg. Tank 10: 45.2 against 42.6 kg. The course
    moved after the take (the empty-source guard; C).
- **Run 3, the dense namespace** (run id `booked-mint-1130`; expected 4 of 4, the loop about 1e-16): "All 4 required
  tests passed", no HELD. Loop: 30 intervals, components 1.83e-16, energy 3.77e-16, slot changes 0. Letdown 4.7e-16 /
  1.9e-16; plunger 0 / 2.0e-16; two nozzles 3.4e-16 / 2.4e-16. Met.
  - Moved against `081f1f813` (M; bound 1e-12 / 1e-10, met): loop energy 3.22e-16 -> 3.77e-16 and heat 6.97138e8 ->
    6.97096e8 J; plunger 15 -> 16 intervals, energy 1.90e-16 -> 1.97e-16. These islands hold no tags. Cause not traced
    (C: the GameTest's interval timing).
- **Open:**
  - island 40's hold, pre-existing and not traced: alone "Newton line search stalled at residual 155.6", in the lanes
    "wall deadline"; no traced replay in this batch;
  - the 431 mint question (no record in the report); LiquidHighPointTest's digits on the final tree; the empty-source
    guard has no gate of its own; the three-option tag effect is the owner's; the CO2 rig's fourth buffer (+6.6 %); the
    lock's one-slice opening; chain-100 and the lane.
