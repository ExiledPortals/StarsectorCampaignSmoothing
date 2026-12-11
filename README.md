# Campaign Smoothing

Campaign Smoothing makes the campaign map less choppy by spreading the game's own campaign work more evenly across frames. It doesn't add or remove anything the game does: anything it updates less often still gets all the time it skipped. It's safe to add to or remove from a save, and needs nothing else installed.

Starsector updates every market in the sector on every campaign tick, and several times per frame at higher campaign speeds. Campaign Smoothing updates markets outside your star system in turns, each once every 8 ticks, so that work is spread evenly across frames. Uncolonised planets, whose markets the game updates separately, get the same treatment. Markets in the system you're in still update every tick.

When you fast-forward, including with SpeedUp, the game repeats the whole campaign update several times per frame. Campaign Smoothing runs fewer, longer updates instead, so each frame does less work for the same game speed.

In hyperspace, jump points, gravity wells, asteroids and NPC fleets that are far from your fleet and off screen update every 8 frames instead of every frame. Fleets still move every frame.

Moving the mouse over the map checks only the objects near the cursor, instead of every object in the location (over 20,000 in a busy hyperspace). The check for whether you're in comm relay range runs four times a second instead of every frame.

## Known differences from vanilla

The market differences apply only to markets outside the star system you're in.

- Every market still receives exactly the time that passed, but in fewer, larger steps. Construction, upgrades, temporary price and supply effects, and income changes after a stability change can finish up to about 12 in-game minutes later than usual, or up to about 40 at low frame rates.
- Timers inside market code that fire on an interval run about 6 in-game minutes late on average. Code that counts updates instead of adding up time runs less often.
- On a tick where the game pauses or unpauses partway through, markets lose or gain that one tick's time.
- Uncolonised planets outside your system update about once a second in vanilla and about once every 8 seconds with this mod, so their conditions can react up to about 0.7 in-game days late.
- While fast-forwarding, the whole campaign updates in steps of about 1/30 of a second, as it would at 30 FPS, and up to about 1/20 of a second in a single slow frame. At 4x and 60 FPS that is two steps per frame instead of four. The mod times each step and the rest of the frame, and runs the fewest steps that keep the game within 5% of the fastest speed it can reach, so a busy campaign can run slightly below the speed you picked in exchange for steadier frames. The number of steps only changes when that holds for about a second. The market delays above can double.
- In hyperspace, jump points, gravity wells and asteroids more than 5000 units from your fleet and off screen update once every 8 frames. NPC fleets that far away and off screen run their AI, their CR and repair upkeep, their officers, their ships' buffs and hull mod effects, and their ship counts once every 8 frames, so they react to what they see up to about a tenth of a second later. Their movement, storms, slipstreams and abilities still update every frame.
- The check for whether you're in comm relay range runs four times a second instead of every frame, so intel that needs a relay can arrive up to a quarter of a second later.
- Combat, the monthly economy update and anything that happens while paused are unchanged.

## Compatibility

Safe to add to or remove from an existing save, since the game's own market update is switched back on before every save. Works on Starsector 0.98.5a and 0.98a, with the vanilla launcher and with Fast Rendering. Also works with Mikohime on Java 27 and 28. Works alongside Starsector Prepatcher. While Prepatcher's market scheduler is on, Campaign Smoothing leaves market updates to it and keeps its other changes. Campaign Smoothing was called Market Stagger until 0.1.1, and it also turns itself off while the old Market Stagger is enabled.

## Disclaimer

This mod was created with assistance from Claude Opus 5.5.
