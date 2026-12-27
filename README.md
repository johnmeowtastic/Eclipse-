<div align="center">

# 🌘 Eclipse

**Taunahi Style T5 Sven Macro For Hypixel Skyblock**

![Minecraft](https://img.shields.io/badge/Minecraft-26.2-62B47A)
![Loader](https://img.shields.io/badge/Loader-Fabric-DBD0B4)
![Side](https://img.shields.io/badge/Side-Client-blue)
![License](https://img.shields.io/badge/License-MIT-lightgrey)

</div>

## ✨ Features

- ⚔️ **Auto hunting** of the mobs you choose
- 👹 **Slayer boss fights** with automatic target switching
- 🗺️ **Cave learning** of your routes and mob spawns
- 🧭 **Pathfinding** with custom waypoints
- 🔧 **Extras:** dynamic weapon, power orb and target highlight
- 🔔 **Alerts** for unexpected activity (voice alerts on Windows only)

## 📦 Installation

1. Install [Fabric Loader](https://fabricmc.net/use/) 0.19.3 or newer for Minecraft 26.2. You'll also need Java 25.
2. Download [Fabric API](https://modrinth.com/mod/fabric-api).
3. Download the Eclipse jar from this repository's **Releases** page.
4. Put both jars in your `mods` folder.
5. Launch the game with the Fabric profile.

## 🎮 Getting started

1. Open a singleplayer or LAN world and put your weapon in **slot 1**.
2. Look at a mob you want to hunt.
3. Press `F6` to start. Press it again to stop.

| Key | Action |
| --- | --- |
| `B` | Open the menu |
| `F6` | Start or stop the hunt |
| `F10` | Mark the looked-at mob as your boss |
| `J` | Drop a waypoint |

With **Dynamic Weapon** on, slot 2 is used for regular mobs and to finish off a low-health boss.

## ⚙️ Configuration

| File | Purpose |
| --- | --- |
| `eclipse/hunt.txt` | Mob names, boss names and chat patterns |
| `eclipse/warn.txt` | Alert settings and wording |
| `config/eclipse/caves/` | Exported cave maps |

## 📄 License

MIT
