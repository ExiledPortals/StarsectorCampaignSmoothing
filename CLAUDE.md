# Campaign Smoothing

Starsector mod (Java 17, no Maven) that cuts campaign frame time without changing gameplay: every staggered update gets all the time it skipped, exactly once. Compiles against `E:\Dev\Starsector Installs\Starsector-0.98.5a-RC10` and must run on every install there.

- `src/` is the mod plugin; it self-attaches the runtime patcher (never a `-javaagent` or `vmparams` edit). `patcher-src/` holds the ASM patches, `agent-src/` the hooks they call, which run per entity per step, so keep them cheap.
- The game runs with bytecode verification off, so a bad patch won't fail at load; check injected jumps against every install's game jar.
- `.\build.ps1` builds and runs all tests (plain `main` classes) and attach proofs; run `E:\Dev\Tools\maven-busy.ps1 -Wait` first. `package.ps1` only when asked; it stops unless `CampaignSmoothing.version` has the same version as `mod_info.json`, so bump both.
- To try a build, copy `jars\*.jar` and `agent\*.jar` into the RC10 install's `mods\Campaign Smoothing`.
- Keep `README.md`, `docs/forum_post.bbcode` and `CHANGELOG.md` in step when behaviour or settings change.
- Every review reads `docs/review_register.md` first and leaves its entries out, and every brief for a review agent says so. When the user rules a finding intended or won't fix, add it to the register in the same change.

## Conventions
- No code comments, except TODOs and one-line `@SuppressWarnings` justifications.
- Readability first: descriptive names (never a bare `width`, `position` or `root` for a field) and small, focused classes.
- Line endings: sources and docs are LF. Edit keeps endings; `sed -i` and scripts splitting on `\n` don't, so write scripted edits back with the file's existing ending.
