# Scrollbar style

Purpose: improve the black, heavily outlined scrollbar shown by the owner in both panel themes.

Lane: client (shared panel kit); documents and tools for the render sheets. Class: DEFECT (appearance only).

Status: Implementation complete on the task branch, 2026-11-21. Compilation and software renders passed; tests are deferred at the owner's request. Not merged into main.

Source: `codex/scrollbar-style`, commit `73a07799e`, based on `main` at `ec5e8cbb1` (0.35.3). Integration branch: `codex/scrollbar-integration`; requested destination: `claude/large-column-surface-shader-f22680` (previous tip `4dba7dd6a`). Worktree: `D:/Minecraft/Modding/1.21/CreateChemE/.claude/worktrees/scrollbar-style`.

## Requirements and decisions

- Improve the scrollbar in the light and dark themes shown in the two supplied screenshots.
- Reuse `PanelSkin.scrollbar`, the shared panel renderer, and its existing palette and colour-mixing method.
- Follow the project GUI workflow: render options first, show both themes and scroll positions, and build the owner's choice.
- Owner chose A, "Metal - beveled thumb with grip marks", on 2026-11-21.
- Keep the existing 8 px track and hit area, scrolling, dragging, wheel and layout behaviour.
- Use software renders; do not launch a dev client.
- Owner requested that the existing dev client remain open and tests be deferred. Compilation and render checks were explicitly accepted for this task.
- Keep the work on its task branch and commit only this task's files.

## Result

The former 6 px black thumb had only a top highlight and merged into the dark panel. The selected finish has a metal face, a thin bevel, two grip marks, a quieter recessed rail and a subdued green tint while dragged. The colours derive from each door's existing palette. The fills share one canvas batch.

Only the shared panel renderer changes in production. All users of that renderer, including the scroll view and guide page, receive the finish. Input and layout code are untouched. The discarded options were removed from the render-tool source; the original comparison image remains in the scratch folder as the owner's decision record.

## Verification

- Passed: `gradlew.bat --offline --max-workers=4 compileJava testClasses`. Production compilation succeeded and existing test classes compiled from cache.
- Passed: `GuiPrototypes -Donly=scrollbar -Dcount=true`, running on this worktree's compiled classes and the Minecraft bitmap font.
- Inspected all three sheets: the long, middle, bottom and dragged thumbs in both themes; the constructor's connections page opened and scrolled to the end at 464 by 254; the same context at 320 by 240.
- Passed: `git diff --check` before committing.
- Deferred: automated test execution, per the owner's explicit instruction to keep the running dev client open. No new test was added for this visual-only change.
- No dev client was launched or controlled, and no merge or version bump was performed.

## Artifacts and reproduction

All images are under this worktree's `tmp/scrollbar-style/`, indexed in `tmp/INDEX.md`:

- `scrollbar-options.png`: the current finish and the three original options, in both themes.
- `scrollbar-states.png`: the shipped metal finish in four thumb states, both themes.
- `equipment-constructor-nozzles.png`: the normal constructor context, both themes and both scroll positions.
- `scrollbar-constructor-narrow.png`: the narrow constructor context, both themes and both scroll positions.

From this worktree, after compilation, run the established `GuiPrototypes` recipe in `tools/heat-gui-renders/README.md` with `-Donly=scrollbar`. Include `build/classes/java/main`, `build/classes/java/test`, `build/resources/main` and the cached Gson jar on the class path. Use JDK 22 or newer for the multi-file source launcher.

## Code areas

- `src/main/java/com/wormzjl/icheme/client/gui/common/kit/PanelSkin.java`: the chosen finish in `scrollbar`.
- `tools/heat-gui-renders/GuiPrototypes.java`: the scrollbar-only dispatch before unrelated sample pages are built.
- `tools/heat-gui-renders/ScrollbarRender.java`: a render check of the shipped renderer in thumb states and constructor contexts; no alternate-style implementation.
- `documentation/reference/code-guide/client-kit.md`: the shared scrollbar's finish and unchanged input contract.

## History

- 2026-11-21: located the shared renderer, rendered three alternatives, and received the owner's choice of A. Implemented A, removed discarded prototype code, compiled production and test sources, and inspected all shipped-code sheets. Automated tests deferred at the owner's explicit request.

- 2026-11-21: owner requested the merge into `claude/large-column-surface-shader-f22680`. Prepared the merge on `codex/scrollbar-integration` in the task worktree. The code merged cleanly; resolved conflicts in the documentation index, tools index and render-tool history by preserving both branches' entries. Recompiled production and test sources, regenerated and inspected all three sheets, and confirmed that the only production change relative to the destination is the approved `PanelSkin.scrollbar` finish. Tests remain deferred at the owner's request.

## Open items

- Automated test execution is deferred while the owner keeps the dev client open.
- A release merge into main is outside this task. The owner requested integration into the shader branch only.
