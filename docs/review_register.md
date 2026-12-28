# Review register

Findings the owner has ruled intended or won't fix, or that were checked and found not to be bugs. Reviews and audits read this first and leave these out of their findings. Accepted differences players should know about are in the README's "Known differences from vanilla" instead.

A listed item may be raised again only when the code has changed so that its reason no longer holds; the finding must name the entry and say what changed.

## Gameplay

- Distant hyperspace fleets lose the few frames of time they hold when the game is saved, about 0.01 days per fleet per save. Won't fix: keeping it would mean saving four stores keyed by the fleets' AI and logistics objects.
- If the game pauses partway through a step (a dialog raised inside a market's update or inside a non-current location's entity loop), markets and uncolonised planets handed their held time later in that step lose its memory part, up to about a day for planets, because `Memory.advance` does nothing while paused. Won't fix: the trigger is rare and the fix isn't simple. The same goes for an economy-tick listener pausing inside `Economy.advance`, where markets lose that one step.
- Fleets a mod creates with AI mode off (`createEmptyFleet(..., false)`) burn fuel at their speed when their held logistics time is released, not their speed over the held frames. Won't fix: vanilla creates no such NPC fleets, and the error is tiny and goes both ways.
- Held planet market time from vanilla's new-game time pass is dropped when the new game's `onGameLoad` restores held time, at most about 0.05 days of memory per uncolonised planet. Won't fix.
- Markets now advance at the end of the step (MarketStaggerScript is a transient script) instead of before locations. Checked: no gameplay effect found.
- With Prepatcher's market scheduler on, uncolonised planets are not staggered twice: Prepatcher removes the direct `MarketAPI.advance` call from `BaseCampaignEntity`, so PlanetMarketPatch finds nothing to patch and skips.

## Other mods

- Random Assortment of Things: a few timers (exoship blink, abyss ambient sounds, the Primordial Catalyst delay, the AI core item animation) run 30 to 50% faster during fast-forward. They undo fast-forward by dividing every step but the first by the speed, which already gives 1.5x instead of 1x in vanilla, and CS runs fewer, longer steps. Won't fix: cosmetic only.
- Knights of Ludd: the Stormrider hull mod steers its fleet's storm boost from `advanceInCampaign`, which runs every 8 frames on far, off-screen fleets in hyperspace, so the boost keeps the storm's direction for up to about 0.13 s. Won't fix: negligible.
- Prepatcher: with its `commRelaySystemIndex` and `mapHitTest` patches on, CS's comm relay and hover check patches find a non-vanilla method and stand aside. Intended. Both mods slow far jump points and gravity wells; Prepatcher only sleeps those with no scripts and no expiring memory, so they don't conflict.

## Code

- `attachPatcherOnce()` is called from `onGameLoad` as well as at startup. Intended: when the game starts from AFAP's startup cache, the startup call never runs (fixed in 0.4.2).
- A few members only tests use stay in the main code: `StaggeredScheduler.pendingAmountFor` and `trackedItemCount`, `FrameProfiler.recordedSeconds` and PlanetMarketHook's test accessors.
- The patcher setup (`configurePatcher` and the `configure*Patch` steps with their setting names) stays in CampaignSmoothingModPlugin instead of its own class.
- Each agent access class (`ProfilerAccess`, `LoadedSaveAccess`, `PlanetMarketHookAccess`) does its own agent-loaded check and class lookup instead of sharing a helper.
- The plugin, agent and patch tests each keep their own check helpers (`test/Checks`, `test-agent/Checks`, `PatchTestKit`) instead of one shared test source folder.
- `AttachSupport` stays its own class although only RuntimePatcher uses it.
