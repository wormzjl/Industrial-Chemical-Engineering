# reflection-render

Software renders of the equipment reflection pass (batch `2026-11-18-equipment-reflections`): a drum (2 x 6 m), a
column (2 m, 12 trays), a clad column (4 m, 30 trays), an exchanger (1.5 m) and the smallest pump, each from two views
(azimuth 35 degrees, 22 up; azimuth 215 degrees, 25 down), side by side as the chunk mesh draws them today (directional shade plus the baked sheen 0.2)
and with the pass (shade without the sheen, composited through `ReflectionLawMirror.sample`). The renderer uses the production table
and constants (`client/model/ReflectionClass`, `ReflectionLaw`), the shader's Java twin in the test sources
(`src/test/.../client/model/ReflectionLawMirror`) and the drawn body (`ShapeRasterizer.renderBody`), so the picture and
the shader share one law. The booted drum preview uses the contact shadow where its neck meets the barrel in both looks.

Simplifications: each material in its sprite's mean colour (painted ones in the default paint, RAL 9006 / RAL 7031), no
textures, full lightmap and sky light, no fog, the mirror's preview horizon (`HORIZON`) at full daylight, the sun at
44 degrees in the east (`SUN_ANGLE` -0.8 rad), no nozzles (the pass draws none). Only a dev client shows the real look.

## Run

From the repository root (one Gradle invocation; it compiles `src/main`, `src/test` and this tool, starts no client):

```
./gradlew --init-script tools/reflection-render/render.init.gradle renderReflections --no-configuration-cache --max-workers=4
```

Without Gradle, when `build/classes/java/main` and `build/classes/java/test` are current (Git Bash, JDK 21; a few
seconds):

```
javac -proc:none -encoding UTF-8 -cp "build/classes/java/main;build/classes/java/test" -d tmp/reflection-render/classes tools/reflection-render/ReflectionRender.java
java -Djava.awt.headless=true -cp "tmp/reflection-render/classes;build/classes/java/main;build/classes/java/test;build/resources/main" com.wormzjl.icheme.client.model.ReflectionRender tmp/reflection-render
```

Writes `tmp/reflection-render/<drum|column|large-column|exchanger|pump>.png` (four panels each) and `sheet.png` (all
five rows); `-PreflectionRenderOut=<folder>` (Gradle) or the program argument writes elsewhere. The images are git-ignored scratch; keep them under `tmp/`.

## Files

- `ReflectionRender.java`: the scenes, a z-buffer rasterizer with perspective-correct normals, the two looks.
- `render.init.gradle`: the `reflectionRenderTool` source set, on the main and test classes, and the `renderReflections` task.

## History

- 2026-11-18: written for the reflection pass review (`REFLECTION_PASS_REVIEW.md`).
- 2026-12-06: the law's Java twin left `src/main` for `ReflectionLawMirror` in the test sources; the tool compiles against the test classes. Run once without Gradle against them: five scenes rendered, no missing class.
