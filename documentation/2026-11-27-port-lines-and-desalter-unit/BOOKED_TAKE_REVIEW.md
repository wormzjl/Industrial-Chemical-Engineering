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
