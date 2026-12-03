# Single-use tools

Purpose: remove the folders of `tools/` that served one task and that nothing live uses.

Lane: documentation and `tools/` only (a documentation-only merge).

Status: merged into `main` 2026-12-03 (documentation only). 75 folders removed on `claude/remove-single-use-tools-1c9b4c`.

## Documents

- [SINGLE_USE_TOOLS_REVIEW.md](SINGLE_USE_TOOLS_REVIEW.md): the rule used, what stayed and why, the removed folders and how to restore one.

## History

- 2026-12-03: 200 tool folders surveyed (index status, live references, uses between folders); 75 removed, `tools/INDEX.md` rows dropped and a restore note added.
- 2026-12-03: merged into `main` as a documentation-only merge; no test run (owner).
- 2026-12-03: owner: single-use tool removal joins the merge preparation. `AGENTS.md` ("Merging to main") and the `merge-prep` skill ("Tooling cleanup") now remove single-use tools instead of moving them to `tools/`, and sweep the batch's `tools/` folders with this review's rule.
