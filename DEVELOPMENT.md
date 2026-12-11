# Development

For what the mod is and how it plays, see [README.md](README.md).

## Building and testing

```
./gradlew build
mc-test --full illager-miners
```

Compiles against Pandorical's working tree as a subproject. The client gametests (`src/gametest`) run their bodies only at `-Ptest.level=full`; `-Ppictures` retakes the readme's screenshots through `Showcase`. Version targets live in `gradle.properties`.

## Installing

Server-side, alongside Pandorical. Players with Pandorical see the miners' skins and hard hats; without it they see plain vindicators and pillagers. [Loot Ender](https://github.com/fatlard1993/loot-ender) is a `suggests`, never a dependency.

## How it works

### The miners (`miner/`)

Three entity types on vanilla illagers (`Miners`), drawn by Pandorical's entity models over the base mob, sent as the base mob to vanilla clients. Each fights as its base does: the base's health and speed, and its armour (none) except the foreman's 4, and an `ATTACK_DAMAGE` base set so that its held tool brings the blow to a vindicator's with its iron axe (5 + 8): a digger's from `Digger.TOOLS` (stone or copper picks, +2, and shovels, +2.5) on 11, the foreman's diamond pickaxe (+4, and a drop chance of 0) on 9. The lookout keeps the pillager's crossbow: a pillager has no melee goal, so with a tool it could not fight. Follow ranges are the base's too (12 for the vindicators, 32 for the lookout); the digger's 15 seconds of memory for a target it cannot see is the mod's own, and holds only within those 12 blocks.

`DistantDig` is the crew heard from afar. Each miner's `tick` looks once a second: alive, with AI and no target, it checks its crew's schedule (per level and 32-block cell, 3 to 8 seconds apart, cleared on `SERVER_STOPPED`) and, if due, sends one sound (an illager murmur at low pitch, the stone or deepslate hit sound, a stone or gravel break, or a minecart) as a `ClientboundSoundPacket` to each player within 48 blocks of it who is farther than 12, or nearer without line of sight. The sound is placed 6 blocks from the player toward the miner, so it is in earshot and reads from the crew's way, at a volume falling from 0.6 to about a third of that with distance, in `AMBIENT`. `DistantDig.watch` and `reset` are for the test. `MinerCrew` is the alarm: the first miner to take a player as a target calls every `Miner` within its role's radius; a foreman's bell also makes them glow.

`MiningRoutineGoal` (digger only, priority 6: after the fighting goals, before `RandomStrollGoal`) runs only while the digger has no target. It looks at random spots within 6 blocks of where the goal first ran (its room, near enough; not saved, so after a reload it is wherever the digger stands) for a block in `#illager-miners-justfatlard:work_faces` with somewhere to stand in front of it, preferring `#c:ores`; walks there; sets `aggressive` so the illager raises its arms (a vindicator's arms are crossed otherwise, hiding the swing); and swings every 8 to 14 ticks for 3 to 7 seconds, each swing sending block particles of the face and its hit sound; then rests and stops. It never calls anything that changes a block. Nothing in the mod breaks blocks: the vindicator's own door-breaking goal needs an active raid, and miners cannot join one.

### The rooms (`worldgen/`)

`MineshaftStructureMixin` calls `MinerRooms.attach` once vanilla has laid out a normal mineshaft's pieces and before it moves them down. Rolled on a random of its own (world seed, chunk, salt) so vanilla's rolls are untouched: 60% get a room, 35% of those a second, never more than one office or one hoard per mineshaft (`RoomKind.onePerMine`). Each room is a `MinerRoom` structure piece off a corridor, a block clear of every other piece.

Chests are written with `createChest`, which leaves the loot table on the block entity unrolled; the depot's cart gets `setLootTable`. Loot Ender treats any chest, barrel or chest minecart still carrying an unrolled table as its own, whatever the table's namespace, so these qualify without either mod naming the other. The tables are under `data/illager-miners-justfatlard/loot_table/chests/`.

### The hoard (`hoard/`)

A hoard room hands itself to `Hoards.found` from `postProcess` (every chunk of it, on the worldgen thread). Those go into a concurrent queue that the server thread empties at the end of each tick, and once more on `SERVER_STOPPING`, into `Hoards`, per-level `SavedData` keyed by the room's box. Saved data because the structure piece lives in the mineshaft's start chunk, which can be far from the room and unloaded; a block entity would need a block vanilla clients cannot draw; and the count toward the next block must survive a restart. The ore already grown is in the world.

Every 20 ticks each known room is checked: all its chunks loaded, its centre entity-ticking, and a live `Miner` within `CREW_RANGE` (8) of its box. If so it gains 20 ticks of running; at `INTERVAL` (6000, five minutes) times a spread of 75 to 125% it grows one block into a random free cell and draws a new spread. A free cell is one of the room's 72 (`MinerRoom.hoardCells`: wall faces up to the beams, posts left out, and heaps along the foot of the walls), loaded, holding air or one of `Hoards.ROCK`, with no entity in it. The ore is `Hoards.pick`: `HoardOre` weights out of 100, emerald 30, coal 18, copper 16, iron 14, redstone 8, lapis 7, gold 6, diamond 1; the deepslate variant below y 0.

`Hoards.useInterval` sets the interval for a test.
