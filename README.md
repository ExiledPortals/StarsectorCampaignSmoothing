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
| The check for whether you're in comm relay range runs every frame and looks through every object in hyperspace for relays. | The check still runs every frame, but it remembers where the relays are and only looks for new ones four times a second. |

## Known differences from vanilla

- Construction, upgrades and temporary price or supply changes on markets outside your star system can finish up to about 12 in-game minutes late, or about 40 if your frame rate is low. That is well under a second in real time.
- Some market scripts from the game or other mods that count updates instead of time can run a little less often.
- If you pause or unpause at exactly the wrong moment, markets outside your system can gain or lose a split second of time.
- Uncolonised planets outside your system can react to changes up to about 0.7 in-game days late, which is about 7 seconds in real time.
- When fast-forwarding, a very busy campaign can run slightly below the speed you picked (never more than 5% below the fastest your PC can manage) in exchange for smoother frames. The market delays above can also be up to twice as long.
- NPC fleets far away from you in hyperspace and off screen can react up to about a tenth of a second late. They still move normally.
- A comm relay that's just been built or removed can take up to a quarter of a second to count.
- Mods that ask the game for a system's markets get their own copy of the list, so a mod that changes the list no longer changes it for the game and other mods.
- Combat, the monthly economy update and anything that happens while paused are unchanged.
- Overall, this should have no real effect on the mechanics of markets and hyperspace.

## Finding slow mods

I've packaged an easy Java Flight Recorder function into this mod to help identify where performance might be an issue.

Press Ctrl+Shift+F12 (lunalib toggleable) on the campaign map to start recording which mods are using the game's time, play as usual for a minute or two, then press it again. Campaign Smoothing writes a report into the profiles folder inside its mod folder and shows the three busiest mods in the message log. Recording stops by itself after 5 minutes.

For each mod, the report shows how much of the game's busy time went to work that mod started, how much ran in the mod's own code, and how much memory it used up. Mods that rewrite the game's own code, such as Prepatcher and Fast Rendering, count as Starsector. To change the key or turn the hotkey off, use Campaign Smoothing's page in LunaLib's settings, or without LunaLib, edit campaignSmoothingProfilerKey or campaignSmoothingProfilerHotkey in Campaign Smoothing's data\config\settings.json.

## Compatibility

Safe to add to or remove from an existing save. Works on Starsector 0.98.5a and 0.98a, with the vanilla launcher and with Fast Rendering. Also works with Mikohime on Java 27 and 28. Works alongside Starsector Prepatcher. While Prepatcher's market scheduler is on, Campaign Smoothing leaves market updates to it and keeps its other changes. Works with AFAP. Works with Ashes of the Domain. With LunaLib installed, each feature can be switched on or off on Campaign Smoothing's page in LunaLib's settings, and the change takes effect the next time you load a save.

## Disclaimer

This mod was created with assistance from Claude Opus 5.5.
