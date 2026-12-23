# HELNoMobGriefing

A modified fork of [NoMobGriefing by PinkNeonDinosaur (MeonStudios)](https://github.com/MeonStudios/NoMobGriefing).
This version targets Paper 26.3 and adds per-world controls, configuration
migrations, [AI tools](#ai-tools) that are off by default, and tests. See
[NOTICE](NOTICE) for attribution and changes.

## Build and install

With JDK 25, run `./gradlew clean build`. Install
`build/libs/HEL-NoMobGriefing-3.2.0-paper26.3.jar` in the server's `plugins/`
directory and restart. Install only one plugin handling `/nmg`. Stop the server
before replacing an older jar, and delete that one: the file name holds the
version, so the new jar does not overwrite it.

When migrating from `NoMobGriefing`, set your rules again for each world. That
plugin keeps one set for all worlds under `mob`, which this one does not read.

## Configuration

The plugin uses `plugins/HEL-NoMobGriefing/config.yml`. When the server starts or
a world loads, missing worlds and rules are added with their default. Existing
choices stay as they are. A `config-version` that is missing or not a whole
number counts as version 0: the plugin writes the current number and keeps your
rules. A world whose name has dots stands there under its whole name, such as
`my.world:`.

You can edit the file while the server runs. An edit counts from the next start,
and a command or a new world changes only its own rules in the file. An editor
saves the whole file, so load it again if a command has changed it since you
opened it.

A file that is not valid YAML at a start, for example because of a tab, is kept
as `config-damaged-1.yml`, or with the next free number, and the server starts
with a new file that holds the default rules. The server log says what is wrong
and in which line. Repair the kept file, put it back as `config.yml` and restart.
A file that breaks while the server runs is left alone: a command then counts
until the server stops, and its answer says why it is not saved. The same goes for
a name that stands twice at one place, such as a second `worlds:`. Only the last
one counts, and the plugin saves nothing until you have repaired the file.

## Rules and commands

`true` allows vanilla behavior. `false` blocks that behavior. In `world`, the
default rules block creeper, ender dragon, enderman, ghast and wither griefing
and zombie door breaking. Other worlds allow vanilla behavior by default.
`item_pickup` never stops players.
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

## AI tools

While the server runs, an AI assistant on the same computer can ask the plugin
which griefing is allowed or blocked in which world, why, and what each rule
covers. If you allow it, the assistant can also change a rule.

**The tools are off until you switch them on.** Set `ai-tools.access` in
`plugins/HEL-NoMobGriefing/config.yml` and restart the server.

| `ai-tools.access` | What an assistant may do |
| --- | --- |
| `"off"` | Nothing. This is the default, also when the word is missing or unknown. |
| `"read"` | Use the reads below. |
| `"full"` | Use the reads and `set_rule`. |

A `config.yml` from before version 3.2.0 gets this setting by itself at the first
start, with the tools off:

```yaml
ai-tools:
  access: 'off'
```

**What an assistant learns.** Answers name your worlds and their rules and give
the plugin's version. They hold nothing about players. An assistant whose model
runs on somebody else's computers, as Claude's does, sends the answers to the
company that runs it.

### Reads

| Read | What it answers |
| --- | --- |
| `status` | The plugin and configuration version, and each world that is loaded or has settings, with how many rules are blocked there. |
| `rules` | Whether each rule is `allowed` or `blocked` in each world. `/nmg list` shows the same as `enabled` and `disabled`. |
| `explain` | Whether one rule is allowed or blocked in one world and why, who causes the griefing, what the rule covers, what it does not cover, and the command that changes it. |

No read changes anything. The answers show the rules in force, so an edit to the
file shows after the next start.

### Changes

| Change | What it does | How to undo it |
| --- | --- | --- |
| `set_rule` | Allows or blocks one rule in one world, at once and without a restart, and saves it, like `/nmg <rule> <enable\|disable> [world]`. | The same with the other value. |

Calling `set_rule` changes nothing yet. The assistant gets a plan that says what
the rule covers in that world from then on, the state before and how to undo it.
Applying the plan is a second step, which is refused when that rule has changed
since, in the game or in the file. The plugin cannot see whether you agreed, so have your assistant's
program ask you before each `plugin_apply`. Each change by an assistant is a line
in the server log, with the state before and after. No tool can bring back what
mobs destroyed while a rule was allowed.

### Connect an assistant

The plugin's jar is also the program that an assistant starts to reach the
running plugin: an MCP
([Model Context Protocol](https://modelcontextprotocol.io)) server on standard
input and output. It opens no port. With Claude Code, for example:

```bash
claude mcp add hel-nomobgriefing -- java -jar /path/to/server/plugins/HEL-NoMobGriefing-3.2.0-paper26.3.jar mcp
```

Other assistants take the same command in their MCP settings. It needs Linux or
macOS, the Java version that runs the server, and the system account that runs
the server. The assistant gets three tools: `plugin_tools` lists the operations,
`plugin_call` reads or plans a change, and `plugin_apply` makes a planned change.
So you can allow the first two for good and be asked each time for the third. To
test the connection, run the `java` command with `check` in place of `mcp`.

The file name holds the version, so the command changes with an update unless you
rename the file. The running plugin decides what is allowed, and no tool can
change `ai-tools.access`. The program reaches it through `ai-tools.sock`, a
private file in the plugin's folder that is there while the server runs with the
tools on. It looks for that folder beside the jar; if you keep the jar elsewhere,
add `--folder` and the path of `plugins/HEL-NoMobGriefing` to the command. Where
the file cannot be opened, for example on Windows, the plugin logs a warning and
protects your worlds as usual without the tools.

## License and source

[GNU Affero General Public License version 3](LICENSE). Anyone can obtain the
[source code](https://github.com/Dragonswithin/HELNoMobGriefing) free of charge.
If you modify this plugin and run it for players, update the in-game source
link and plugin website to offer the corresponding source for your version.
