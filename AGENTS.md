# Project Instructions for AnimCue (`kltyton/AnimCue`)

## 1. Standalone Blockbench Plugin Repository (Hard Constraint)

- **Do NOT maintain, recreate, update, or bundle any Blockbench plugin source code, build scripts, or plugin artifacts inside this repository** (`tools/blockbench/` has been permanently removed and MUST NOT be recreated here).
- All updates, bug fixes, builds, README/Wiki edits, and releases for **AnimCue Studio** (`animcue_studio`) MUST be performed exclusively in the standalone repository:
  - <https://github.com/kltyton/AnimCue-Studio>
- All README, Example, and Wiki references in `kltyton/AnimCue` that mention **AnimCue Studio** or Blockbench plugin installation MUST link directly to `https://github.com/kltyton/AnimCue-Studio` (or the Blockbench Plugin Store).

## 2. Optional Ecosystem Soft-Compatibility & Metadata Hygiene

- Third-party runtime/library integrations (GeckoLib, PAL, PAL More Rotation, PlayerAnimator, bendy-lib, SimpleBedrockModel / SBM, Kltyton Bedrock Runtime / KBR) MUST remain strictly optional soft compatibility:
  - Use `compileOnly` / `modCompileOnly` with `{ transitive = false }` (or isolated compile-only stubs excluded from release JARs/sources/POMs).
  - Never add hard or required dependencies to `fabric.mod.json`, `mods.toml`, `neoforge.mods.toml`, or published `.pom` files.
  - Never use reflection (`Class.forName` / `Method.invoke`) to invoke third-party mod APIs; isolate third-party type references inside dedicated bridge classes gated by loaded-mod checks and strict client/server classloading boundaries.
- Release metadata MUST declare compatible dependency version ranges (never hard-pin single exact versions), and MUST NOT embed third-party dependencies via Jar-in-Jar.

## 3. Multi-Target Build & Example Isolation

- `common/build.gradle` generates `BuildInfo.java` during configuration; therefore a clean build across targets MUST be invoked in two separate commands (`clean` first, then `build verifyDistribution ...`), never combined into a single `clean build` Gradle invocation.
- Standalone `.bbmodel` / `.animation.json` reference projects live under `examples/` and MUST never be packaged into library `.jar` or `-sources.jar` artifacts.
