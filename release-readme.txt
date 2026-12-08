Market Stagger {VERSION} (test build)
For Starsector 0.98.5a. No other mods needed.

WHAT IT DOES

Starsector updates every market in the sector on every frame, and several times per frame at higher campaign speeds. With many colonies, or with mods that add work to each market, that becomes a large share of every frame and makes the campaign map choppy. This mod updates each market once every 8 campaign ticks instead and hands it all the time that passed since its last update, so the same work is spread evenly across frames.

INSTALL

Unzip into your Starsector mods folder so that you get mods\Market Stagger\mod_info.json, then enable Market Stagger in the launcher. After loading a save, starsector.log should contain the line "Market Stagger on".

Nothing else to install: you don't need to edit vmparams or use a special launcher, and it works with Faster Rendering's launcher too.

If you use StarsectorPrepatcher, Market Stagger switches itself off, because Prepatcher already does the same job. starsector.log then says "Market Stagger off: StarsectorPrepatcher is running". The same happens if another mod replaces the economy's market update with its own: starsector.log says "Market Stagger off" with the reason, and the game runs as it would without this mod.

SAVES

Safe to add to or remove from an existing playthrough. The game's own market update is switched back on before every save, so saves never depend on this mod.

WHAT CHANGES IN PLAY

Every market still receives exactly the time that passed, only in small chunks. Things a market tracks, such as construction and upgrades, temporary price and supply effects, and income changes after a stability change, can finish up to about 12 in-game minutes later than usual, or up to about 40 at low frame rates. Timers inside market code that fire on an interval run about 6 in-game minutes later on average. Fleets, combat, the monthly economy update and anything that happens while the game is paused are unchanged.

SETTINGS

marketStaggerTicksPerCycle in data\config\settings.json sets how many ticks each market waits between updates (default 8). Setting it to 1 turns the mod off. marketStaggerPatchPlanetMarkets (default true) lets the mod reach planet markets the game updates separately; this test build only counts those updates in starsector.log and doesn't change them yet. Restart the game after changing either setting.

REPORTING BACK

Please include your mod list, your starsector.log, and whether the campaign map felt smoother or choppier than without the mod.
