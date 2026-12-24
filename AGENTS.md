# Agent instructions: Wrought

This repository holds one Minecraft mod, Wrought (NeoForge, Minecraft 26.3, Java 25). It is public, so never commit private specs, notes, briefs or keys here.

- **Full rules:** `../mod-specs/ASTRA_RULES.md` and `../mod-specs/wrought/principles.md`. mod-specs is a private repository cloned next to this one. If you can't open it, stop and tell AL.
- **Your job:** only what the brief says, only in the folders it names, only in this repository. If the brief has no spec path, folder, limits or check, ask.
- **Branch:** work on your own branch. Never commit to, push to or merge into the default branch, and never start a release: both need AL's OK.
- **On AL's laptop:** no Gradle and no Minecraft. Check art with `../mod-specs/preview-tool/`. Cloud threads build, test and take the in-game pictures.
- **In the cloud:** `./gradlew build`, then `./gradlew runGameTestServer`, once at the end.
- **Art:** item sprites come from `tools/art/sprites.py`. The furnace's signs are frames in `src/main/resources/assets/wrought/textures/sign/`, found by name (`<name>_<n>.png`), so adding frames needs no code change. No vanilla pixels in the repository.
- **Finish:** commit to your branch, then say what you changed, what you tested, and what is not done.
