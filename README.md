# Campaign Smoothing

Campaign Smoothing attempts to make the campaign map less choppy by spreading the game's campaign work more evenly across frames. It doesn't add or remove anything the game does. Nothing runs slower in game time: things that update less often make up the missed time in their next update. It's safe to add to or remove from a save, and doesn't need any special installation work.

## How it works (low tech explanation)

| How vanilla works | How Campaign Smoothing attempts to fix it |
|---|---|
| Starsector updates every market in the sector on every campaign tick, and several times per frame at higher campaign speeds. | Markets outside your star system update in "turns" once every 8 ticks, so that work is spread evenly across frames. Markets in the system you're in still update every tick so you don't see any direct gameplay difference. |
| The game updates uncolonised planets' markets separately. | They get the same treatment. |
| When you fast-forward (including with SpeedUp) the game repeats the whole campaign update several times per frame. | Campaign Smoothing dynamically runs fewer, longer updates instead, so each frame does less work for the same game speed. |
| In hyperspace, jump points, gravity wells, asteroids and NPC fleets update every frame, even when they're far from your fleet and off screen. | Those that are far from your fleet and off screen update every 8 frames instead. Fleets still move every frame. |
| Moving the mouse over the map checks every object in the location (over 20,000 in a busy hyperspace). | Only the objects near the cursor are checked. |
| The check for whether you're in comm relay range runs every frame. | It runs four times a second instead. |

## Known differences from vanilla

- Construction, upgrades and temporary price or supply changes on markets outside your star system can finish up to about 12 in-game minutes late, or about 40 if your frame rate is low. That is well under a second in real time.
- Some market scripts from the game or other mods that count updates instead of time can run a little less often.
- If you pause or unpause at exactly the wrong moment, markets outside your system can gain or lose a split second of time.
- Uncolonised planets outside your system can react to changes up to about 0.7 in-game days late, which is about 7 seconds in real time.
- When fast-forwarding, a very busy campaign can run slightly below the speed you picked (never more than 5% below the fastest your PC can manage) in exchange for smoother frames. The market delays above can also be up to twice as long.
- NPC fleets far away from you in hyperspace and off screen can react up to about a tenth of a second late. They still move normally.
- Intel that needs a comm relay can arrive up to a quarter of a second late.
- Combat, the monthly economy update and anything that happens while paused are unchanged.
- Overall, this should have no real effect on the mechanics of markets and hyperspace.

## Compatibility

Safe to add to or remove from an existing save. Works on Starsector 0.98.5a and 0.98a, with the vanilla launcher and with Fast Rendering. Also works with Mikohime on Java 27 and 28. Works alongside Starsector Prepatcher. While Prepatcher's market scheduler is on, Campaign Smoothing leaves market updates to it and keeps its other changes. Works with Ashes of the Domain.

## Disclaimer

This mod was created with assistance from Claude Opus 5.5.
