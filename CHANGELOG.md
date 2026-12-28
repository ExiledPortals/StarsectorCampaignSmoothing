# Campaign Smoothing Changelog

Version 0.4.4 (2026-12-28)

Save compatible.

- Markets outside your star system no longer lose a little time when you pause or an encounter opens. Their held time now waits through pauses and is kept in the save instead.
- People at markets outside your star system no longer have their timers run slightly fast.
- With "Stagger market updates" switched off, mods get the game's own market lists again, as in vanilla.
- Fast-forward no longer runs updates longer than the game itself ever does. After a slow frame it catches up over the next few frames instead.
- The frame profiler now stops after 5 minutes wherever you are, not only on the campaign map, and writes its report then.
- A profiler key code of 256 or higher in the settings now switches the profiler hotkey off instead of crashing the game.
- Jump points, gravity wells and asteroids far away in hyperspace that run a script, such as hyperspace-linked jump points from What We Left Behind, now update every frame, so the script runs as often as in vanilla.
- If the runtime patcher can't attach, for example because antivirus software blocks it, it now loads from inside the game instead of leaving every patch off.

Version 0.4.3 (2026-12-22)

Save compatible.

- Fixed a crash, mostly right after leaving a system with your colonies, when Ashes of the Domain: Seats of Power and Industrial Evolution are both installed and the system has an Industrial Evolution relay and a hidden market. Mods that ask the game for a system's markets now each get their own copy of the list, so one mod changing it can no longer crash another.

Version 0.4.2 (2026-12-21)

Save compatible.

- The comm relay range check runs every frame again and only looks for new comm relays four times a second, so intel no longer arrives up to a quarter of a second late.
- Fixed the game closing at startup every second launch with AFAP installed. When the game starts from AFAP's cache, Campaign Smoothing now turns on its changes when you load a save.

Version 0.4.1 (2026-12-18)

Save compatible.

- Fixed a crash when hovering over Campaign Smoothing in LunaLib's settings list.

Version 0.4.0 (2026-12-13)

Save compatible.

- Added a frame profiler: press Ctrl+Shift+F12 on the campaign map to record which mods are using the game's time, and again to get a report in the mod's profiles folder.
- With LunaLib installed, each Campaign Smoothing feature and the profiler hotkey can now be switched on or off in LunaLib's settings. Changes take effect the next time you load a save.

Version 0.3.8 (2026-12-11)

Save compatible.

- Added version checker support.

Version 0.3.7 (2026-12-11)

Save compatible.

- The runtime patcher now also works on Starsector 0.98a, whose Java has no attach support. There it loads from inside the game instead, so 0.98a gets the planet market, fast-forward, distant hyperspace, comm relay and hover check changes too.

Version 0.3.6 (2026-12-11)

Save compatible.

- Campaign Smoothing now runs alongside StarsectorPrepatcher instead of switching itself off. While Prepatcher's market scheduler is on, Campaign Smoothing leaves market updates to it and keeps its fast-forward, distant hyperspace, comm relay and tooltip changes. With patch.marketScheduler=false in Prepatcher's settings, Campaign Smoothing spreads out market updates itself.
- Fast-forward now tells other patches how many steps it actually runs, so Prepatcher's fast-forward savings keep working alongside it.

Version 0.3.5 (2026-12-11)

Save compatible.

- Fixed a likely crash on Java 27 and 28 (Mikohime), which reject the patched game classes because of their obfuscated method names. Patched classes now look those methods up while the game runs, so the patches work on Java 17, 27 and 28.
- If a patched class would still be rejected on a newer Java, that patch is now skipped and logged instead of stopping the game.
- A game class the Java runtime refuses to patch no longer stops the other patches from being installed, and the game log now names it.

Version 0.3.4 (2026-12-11)

Save compatible.

- Jump points, gravity wells and asteroids more than 5000 units away in hyperspace and off screen now also update their map markers once every 8 frames.
- Finding out which hyperspace objects are far away is faster: a distant object reuses its last distance check while your fleet couldn't have come close enough, and is checked again at least every 8 frames.
- Removed the hull mod update skip added in 0.3.3, along with its campaignSmoothingSkipEmptyHullModUpdates setting, as it cost more time than it saved.

Version 0.3.3 (2026-12-11)

Save compatible.

- NPC fleets more than 5000 units away in hyperspace and off screen now also update their officers, their ships' buffs and hull mod effects, and their ship counts once every 8 frames, with all the time they held, like their AI and CR upkeep already did.
- Fleets now skip the campaign update of hull mods that don't have one instead of looking each one up every frame. Nothing changes in play.
- New campaignSmoothingSkipEmptyHullModUpdates setting in dataconfigsettings.json (default true); false turns that off.

Version 0.3.2 (2026-12-10)

Save compatible.

- Fixed a crash when saving in 0.3.1 if a market's stability changed or its construction finished shortly before the save.
- Markets outside your star system now receive the time they were holding when the game pauses, instead of during the save, so loading a save made from the menu still loses none of their time.

Version 0.3.1 (2026-12-10)

Save compatible.

- Markets outside your star system now receive the time they were holding before every save, so loading a save no longer loses up to 8 ticks of their time.
- A setting missing from data\config\settings.json now uses its default instead of stopping the game from starting.
- In hyperspace, time held for an object that has left the game is now dropped after about 600 updates, instead of slowing every later update of jump points, gravity wells and asteroids slightly until the next load.

Version 0.3.0 (2026-12-10)

Save compatible.

- While fast-forwarding, the mod now times each campaign update step and the rest of the frame, and runs the fewest steps per frame that keep the game within 5% of the fastest speed it can reach. Before, a slow frame could add a step that made every frame longer without making the game any faster.
- New campaignSmoothingFastForwardMaxSpeedLoss setting in data\config\settings.json (default 0.05, at most 0.5) sets how much speed fast-forwarding may give up for steadier frames; 0 gives up none.
- When the mouse moves over the campaign map, the game's check for what's under the cursor now looks only at objects near the cursor instead of every object in the location. It finds the same object, and in a busy hyperspace saves about 2.5 ms on every frame the mouse moves.
- New campaignSmoothingFastHoverCheck setting in data\config\settings.json (default true); false turns that off.

Version 0.2.0 (2026-12-10)

Save compatible.

- In hyperspace, jump points, gravity wells and asteroids far from your fleet and off screen now update once every 8 frames instead of every frame, receiving all the time they skipped. On the frames in between they also skip the rest of their per-frame work, such as lighting.
- In hyperspace, NPC fleets far from your fleet now run their AI and their CR and repair upkeep once every 8 frames instead of every frame, receiving all the time they skipped. Their movement, storms, slipstreams and abilities still update every frame, and fleets in a battle or slowing down for a storm aren't staggered.
- The game's check for whether you're in comm relay range now runs four times a second instead of every frame.
- New settings in data\config\settings.json: campaignSmoothingDistantStepsPerUpdate (default 8, at most 60; 1 turns the hyperspace staggering off), campaignSmoothingDistantRange (default 5000), campaignSmoothingDistantFleets (default true) and campaignSmoothingCacheCommRelay (default true).

Version 0.1.1 (2026-12-09)

Save compatible.

- Renamed from Market Stagger to Campaign Smoothing, since it now smooths fast-forward too. Delete the old Market Stagger folder from your mods folder, because Campaign Smoothing stays off while Market Stagger is enabled. Its settings now start with campaignSmoothing.
- Markets in the star system you're in update every tick again, as in vanilla. Only markets elsewhere are staggered.
- Turns itself off when StarsectorPrepatcher is running, since Prepatcher already spreads out market updates.
- Uncolonised planets outside your star system are now staggered too. This attaches a small patcher to the running game and works with both the vanilla and Fast Rendering launchers.
- When fast-forwarding, including with SpeedUp, the campaign now runs fewer, longer updates per frame instead of repeating every update at its normal length. At 4x and 60 FPS that is two updates per frame instead of four. Each update covers about 1/30 of a second, as at 30 FPS. The number of updates only changes when the frame rate stays higher or lower for a few seconds, so it doesn't change from one frame to the next.
- New campaignSmoothingFastForwardMaxStepSeconds setting in data\config\settings.json sets that step length, up to 1/30 of a second; 0 turns it off.
- New campaignSmoothingPatchPlanetMarkets setting in data\config\settings.json switches the planet stagger off.

Version 0.1.0 (2026-12-05)

Save compatible.

- Updates each market once every 8 campaign ticks instead of every tick, handing it all the time that passed, so the per-frame market work is spread evenly across frames.
- Market timers such as construction, upgrades, temporary price and supply effects, and income after a stability change can finish up to about 12 in-game minutes later than usual.
- Turns itself off, and says so in starsector.log, if another mod replaces the economy's market update.
