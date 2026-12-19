# HELNoMobGriefing

A modified fork of [NoMobGriefing by PinkNeonDinosaur (MeonStudios)](https://github.com/MeonStudios/NoMobGriefing).
This version targets Paper 26.3 and adds per-world controls, configuration
migrations and tests. See [NOTICE](NOTICE) for attribution and changes.

## Build and install

With JDK 25, run `./gradlew clean build`. Install
`build/libs/HEL-NoMobGriefing-3.1.0-paper26.3.jar` in the server's `plugins/`
directory and restart. Install only one plugin handling `/nmg`.

The plugin uses `plugins/HEL-NoMobGriefing/config.yml`. **An unversioned
configuration is replaced with defaults on startup.** When migrating from
`NoMobGriefing`, save your old settings separately and apply the desired rules
to the new file. Versioned configurations retain existing choices.

## Rules and commands

`true` allows vanilla behavior. `false` blocks that behavior. In `world`, the
default rules block creeper, ender dragon, enderman, ghast and wither griefing
and zombie door breaking. Other worlds allow vanilla behavior by default.
See [all 22 rules](src/main/resources/config.yml).

| Command | Effect |
| --- | --- |
| `/nmg list [world]` | Show the world's current rules. |
| `/nmg creeper disable [world]` | Block creeper griefing. |
| `/nmg creeper enable [world]` | Allow creeper griefing. |
| `/nmg source` | Show the source link to any player or console user. |

Players default to their current world. The console must specify a world
for rule commands. Changes apply immediately and are saved. `nmg.list` and
`nmg.<rule>` default to operators; `nmg.*` grants all rule permissions.

## License and source

[GNU Affero General Public License version 3](LICENSE). Anyone can obtain the
[source code](https://github.com/Dragonswithin/HELNoMobGriefing) free of charge.
If you modify this plugin and run it for players, update the in-game source
link and plugin website to offer the corresponding source for your version.
