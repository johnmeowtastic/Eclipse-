# Eclipse

Singleplayer and LAN only. Weapon in slot 1.

- B: menu
- F6: start or stop the hunt
- F10: mark the looked-at mob as your boss
- J: drop a waypoint

With the hunt off and Learn Cave on, the mod records the cave, your walking routes and mob spawns. Exports go to `config/eclipse/caves/<world>.json`. A file in that folder is loaded when the world has no saved map. Put it in `src/main/resources/assets/eclipse/caves/` to build it into the jar.

Mob names, boss name and chat patterns are in `eclipse/hunt.txt`.

Build with `gradle build`.
