# Market Stagger (prototype)

Vanilla calls `Market.advance` on every market on every campaign tick, and 4 times per frame at 4x. This mod turns that loop off through the economy's private `skipMarketAdvance` flag and advances each market once every `marketStaggerTicksPerCycle` ticks (default 8) instead, passing it all the time that passed since its last turn. That is the same trick vanilla uses for star systems you aren't in.

## Runtime patcher

Some market work has no switch to turn it off: `BaseCampaignEntity.advance` calls `market.advance` for every planet's condition-only market. Market Stagger reaches that code without a `-javaagent` line in `vmparams`. On application load the mod attaches a small agent to the running game:

- It first attaches to its own process, which works on the vanilla 0.98.5a launcher because its `vmparams` sets `-Djdk.attach.allowAttachSelf=true`.
- Otherwise, as on Fast Rendering's `fr.vmparams`, it starts a helper with the game's own Java (`agent\MarketStaggerAgent.jar`, class `marketstagger.agent.AttachHelper`) that attaches for it.
- The agent loads its patches and ASM through a private class loader (`agent\MarketStaggerPatcher.jar`, `agent\asm.jar`), so another agent's ASM on the system class path can't clash with ours.
- Patches only change method bodies of classes the game has loaded, since runtime retransformation can't add fields or methods.

For now the only patch sends the planet call through `marketstagger.agent.PlanetMarketHook`, which still advances every market every tick and only counts the calls in `starsector.log`. It proves the route works before planet markets get staggered. `marketStaggerPatchPlanetMarkets` in `data\config\settings.json` turns the runtime patcher off.

## StarsectorPrepatcher

If StarsectorPrepatcher's agent is running (its `PrepatcherAgent` class is on the system class path, or its `-javaagent` argument is on the command line), Market Stagger does nothing at all: no economy stagger and no runtime patcher. Prepatcher's market scheduler already covers the same work. Each runtime patch also checks for the exact vanilla bytecode it expects and leaves the class alone if anything else has changed it.

## Build

`.\build.ps1` compiles against `E:\Dev\Starsector-0.98.5a-RC9\starsector-core` and writes `jars\MarketStagger.jar` and the `agent\` folder. It also:

- checks that the mod jar uses no class that Starsector's script class loader blocks (`java.io` file access, `java.lang.reflect` and similar);
- runs the scheduler and Prepatcher-detection checks;
- runs the planet patch against the RC9 and 0.98a-RC8 game jars;
- runs an attach proof twice with the game's Java, once self-attaching and once through the helper.

It needs ASM 9.9.1 in the local Maven repository. `.\package.ps1` builds and writes the tester zip to `dist\MarketStagger-<version>.zip`, with `release-readme.txt` as its `README.txt`. `jars\`, `agent\`, `build\` and `dist\` are generated and not committed.

## Install

Copy `mod_info.json`, `data\`, `jars\` and `agent\` into `C:\Games\Starsector-0.98.5a-RC9\mods\Market Stagger\` and enable it in the launcher. `starsector.log` shows `Market Stagger on` after loading a save. Set `marketStaggerTicksPerCycle` to 1 in `data\config\settings.json` to turn the whole mod off without removing it (needs a game restart).

## Safe to remove

The flag is set back to false before every save, so saves never store it switched on. The runtime patch lives only in memory for that game session. Removing the mod restores vanilla market updates on the next launch.

## Known differences from vanilla

- A market's stability-change reapply, temporary modifier expiry and industry progress happen up to 7 ticks (about a tenth of a second at 1x) later.
- Market conditions and industries get one larger time step instead of several small ones. Code that counts calls instead of summing time would run less often.
- On a tick where the game pauses or unpauses partway through, markets lose or gain that one tick's time.
