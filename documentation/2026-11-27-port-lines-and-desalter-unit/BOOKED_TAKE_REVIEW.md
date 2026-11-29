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
