# Held-island captures (`HeldIslandCapturesTest`)

Each folder holds a held island cut out of a save with the save's own codec. It has the core record (`icheme_fluid_core.dat`) and the packs, each gzipped (`icheme_fluid/fluid-<n>.pack.gz`). Written by `tools/load-hold/HeldCaptureScratchTest.java` on 2026-12-06 (batch `2026-12-04-test-world-pump-control`, `HOLD_2056_REVIEW.md` section 10). Written again on 2026-12-08 at state format 57, where an island's state names its tags, on the 33-tag axis (batch `2026-12-04-steam-generation`, WP1, `BUILD_REVIEW.md`: the one-off tool and its command); every island's state is the same, the two added tags 0. Written again on 2026-12-12 at the new fluid data identity of P0b (batch `2026-12-12-pressure-limit-20-mpa`, `PRESSURE_LIMIT_RECORDS_REVIEW.md`). `tools/load-hold/HeldIdentityScratchTest.java` steps the twelve cut tokens and hydrogen sulfide's from `-r1` to `-r2` and recomputes the digests; every other byte and every island's state are the same. Written again on 2026-12-21 at state format 58 (batch `2026-12-11-catalyst-trickle-bed`, W2.9: the topology's state ends with the reactor units' list, empty in every capture): read once with this build's reader let to take 57 (`tmp/held-recapture` of the W2 worktree, not committed), written with this build's store; every island's state is the same.

How a capture is made:

- The whole saved world is reloaded as a server starts it (`EventPathWorld`, one synchronous worker, factor 4), and run to the online tick before the held island's retry.
- Kept: the held island; the islands that hold its exchangers' partner sides (their state is the read the retry takes); and the cut desalter of any port node among them. For that desalter, the vessel's registration, the unit's accounts and its live nozzle logs are kept; its outlet plan reads the logs back to the island's committed tick.
- The world facts are cut to those devices.
- Each capture's retry gives the same port plans, exchanger reads, flows and committed node states as the whole world's retry on the same code.
- A format change that drops these captures' state turns the gate's `EXACT` load check red: write the capture again from the save copy (`tmp/` of the batch's worktree, git-ignored), or retire the case.

| Folder | Source (a copy, never the player's save) | Island, saved state | Kept | Bytes (core + gzipped pack) |
|---|---|---|---|---|
| `owner-1801` | the owner's test world, 2026-12-04 (`tmp/feed-stop/owner-save`) | 1801, the fired heater: committed 8 800, `HELD: round deadline`, retry at 40 172 | islands 1801 and 1792 (an exchanger partner, steady), desalter 24 with 452 log entries | 3 034 + 249 684 |
| `run1-1808` | probe run 1's world, 2026-12-04 (`tmp/feed-stop/world-run1`) | 1808, the fired heater: committed 8 200, `HELD: round deadline`, retry at 11 646 | islands 1808 and 1796 (an exchanger partner, its donor at 541 K), desalter 24 with 126 log entries | 2 625 + 48 850 |
| `report-2056` | the owner's hold report of 2026-12-04 21:10 (`tmp/hold-2056`) | 2056, the drum and naphtha tank: committed 85 858, `HELD: Inventory equilibrium phase cycle`, retry at 94 898 | island 2056 alone | 2 903 + 29 245 |
| `run1-1808-stopped` | `run1-1808` reloaded, cut again without island 1796 (`tools/load-hold/StoppedPartnerScratchTest.java`, 2026-12-06, `STOPPED_PARTNER_REVIEW.md` section 7) | 1808 as in `run1-1808`; the exchanger's partner reads stopped | island 1808 alone, desalter 24 with its logs as cut (the outlet plan reads 155.21 kg/s) | 2 541 + 12 894 |
