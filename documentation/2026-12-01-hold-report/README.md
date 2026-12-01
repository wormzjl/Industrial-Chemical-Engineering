# Hold report (2026-12-01)

Purpose: a player who meets a held fluid network is pointed to the project's GitHub issues and can write one file that
holds what a developer needs to replay the hold.

Status: **In progress since 2026-12-01.** Planned; not built.

## Documents

- [HOLD_REPORT_PLAN.md](HOLD_REPORT_PLAN.md): what the player gets (a chat line, `/icheme report`, the zip, the issue
  form), the changes by file, the pitfalls, the tests and their runs, the choices open to the owner's veto.

## Code areas

- `runtime/fluid/FluidWorldAuthority.published` (the hold's log line), `capture()` (the save's path).
- `runtime/fluid/FluidCheckpointStore` (`directory`, `prepare`, `commit`), `FluidSavedData.prepare`.
- `runtime/fluid/HeldDevicesCommand` and the four `/icheme` root registrations.
- `src/main/templates/META-INF/neoforge.mods.toml`.

## Open items

- The build of the plan.
- The owner's veto on plan section 9.
- An in-game check of the chat lines and the command.

## History

- 2026-12-01: the owner asked for the pointer and the report after the test world's hold (batch
  `2026-12-01-fouling-step-cold-restart`). Plan written from the code on branch
  `claude/test-world-column-startup-53c7e0`. No test run (documents only).
