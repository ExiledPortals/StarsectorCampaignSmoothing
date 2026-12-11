Campaign Smoothing {VERSION} (test build)
For Starsector 0.98.5a and 0.98a. No other mods needed.

Campaign Smoothing makes the campaign map less choppy by spreading the game's own campaign work more evenly across frames. It doesn't add or remove anything the game does: anything it updates less often still gets all the time it skipped. It's safe to add to or remove from a save.

Starsector updates every market in the sector on every campaign tick, and several times per frame at higher campaign speeds. Campaign Smoothing updates markets outside your star system in turns, each once every 8 ticks, so that work is spread evenly across frames. Uncolonised planets, whose markets the game updates separately, get the same treatment. Markets in the system you're in still update every tick.

When you fast-forward, including with SpeedUp, the game repeats the whole campaign update several times per frame. Campaign Smoothing runs fewer, longer updates instead, so each frame does less work for the same game speed.

In hyperspace, jump points, gravity wells, asteroids and NPC fleets that are far from your fleet and off screen update every 8 frames instead of every frame. Fleets still move every frame.

Moving the mouse over the map checks only the objects near the cursor, instead of every object in the location (over 20,000 in a busy hyperspace). The check for whether you're in comm relay range runs four times a second instead of every frame.

INSTALL

Unzip into your Starsector mods folder so that you get mods\Campaign Smoothing\mod_info.json, then enable Campaign Smoothing in the launcher. If you had Market Stagger, this mod's old name, delete its folder first: Campaign Smoothing stays off while Market Stagger is enabled. After loading a save, starsector.log should contain the line "Campaign Smoothing on".

Nothing else to install: you don't need to edit vmparams or use a special launcher, and it works with Fast Rendering's launcher too. It also works with Mikohime on Java 27 and 28.

Campaign Smoothing works alongside StarsectorPrepatcher. While Prepatcher's market scheduler is on, Campaign Smoothing leaves market updates to it and keeps everything else, and starsector.log says "Campaign Smoothing market updates off" instead of "Campaign Smoothing on". To have Campaign Smoothing spread out market updates instead, set patch.marketScheduler=false in Prepatcher's prepatcher.properties. If another mod replaces the economy's market update with its own, Campaign Smoothing leaves market updates alone: starsector.log says "Campaign Smoothing off" with the reason, and markets update as they would without this mod.

SAVES

Safe to add to or remove from an existing playthrough. The game's own market update is switched back on before every save, so saves never depend on this mod.

WHAT CHANGES IN PLAY

Markets in the star system you're in are unchanged. Every other market still receives exactly the time that passed, only in small chunks. Things a market tracks, such as construction and upgrades, temporary price and supply effects, and income changes after a stability change, can finish up to about 12 in-game minutes later than usual, or up to about 40 at low frame rates. Timers inside market code that fire on an interval run about 6 in-game minutes later on average. Uncolonised planets outside your system update about once every 8 seconds instead of once a second, so their conditions can react up to about 0.7 in-game days late. While fast-forwarding, the whole campaign updates in steps of about 1/30 of a second, as it would at 30 FPS, and up to about 1/20 of a second in a single slow frame. The mod times each step and the rest of the frame, and runs the fewest steps that keep the game within 5% of the fastest speed it can reach, so a busy campaign can run slightly below the speed you picked in exchange for steadier frames. The number of steps only changes when that holds for about a second. The market delays above can double. In hyperspace, jump points, gravity wells and asteroids more than 5000 units from your fleet and off screen update once every 8 frames. NPC fleets that far away and off screen run their AI, their CR and repair upkeep, their officers, their ships' buffs and hull mod effects, and their ship counts once every 8 frames, so they react to what they see up to about a tenth of a second later. Their movement, storms, slipstreams and abilities still update every frame. The check for whether you're in comm relay range runs four times a second instead of every frame. Combat, the monthly economy update and anything that happens while the game is paused are unchanged.

SETTINGS

campaignSmoothingTicksPerCycle in data\config\settings.json sets how many ticks each market waits between updates (default 8). Setting it to 1 turns market staggering off. campaignSmoothingPatchPlanetMarkets (default true) lets the mod also stagger uncolonised planets, whose markets the game updates separately. campaignSmoothingFastForwardMaxStepSeconds (default 0.0333) is the usual campaign update step length while fast-forwarding, at most 0.0333 (1/30 of a second, the longest step the game itself ever uses); 0 turns that off. campaignSmoothingFastForwardMaxSpeedLoss (default 0.05, at most 0.5) is how much of the fastest reachable game speed fast-forwarding may give up for steadier frames; 0 gives up none. campaignSmoothingDistantStepsPerUpdate (default 8, at most 60) is how many frames distant hyperspace jump points, gravity wells, asteroids and fleets wait between updates; 1 turns that off. campaignSmoothingDistantRange (default 5000) is how far from your fleet that starts. campaignSmoothingDistantFleets (default true) includes NPC fleets, campaignSmoothingCacheCommRelay (default true) reuses the comm relay range check, and campaignSmoothingFastHoverCheck (default true) limits the mouse-over check to objects near the cursor. Restart the game after changing any of these settings.

REPORTING BACK

Please include your mod list, your starsector.log, and whether the campaign map felt smoother or choppier than without the mod.

DISCLAIMER

This mod was created with assistance from Claude Opus 5.5.
