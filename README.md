# Illager Miners

<a href="https://fatlard1993.github.io/ender-index/mod/github/fatlard1993/illager-miners"><img src="https://fatlard1993.github.io/ender-index/badge.svg" alt="Get it on ender index"></a>

Illagers have gone underground.

Some of the abandoned mineshafts are not as abandoned as they look. A crew of illagers in hard hats is working them: swinging at the rock face, sorting the ore, piling it up, and keeping the foreman's pay in a vault at the back. They have dug rooms of their own off the side of the old corridors, and what they have taken out of the rock is still in them. Leave a crew at it long enough and there is more.

![Three illager miners side by side: a digger in a yellow hard hat and overalls, the foreman in a white hat and a high-visibility vest, and a lookout in orange with a crossbow and a lantern](screenshots/crew.jpg)

## The few things worth knowing

- **A crew is a digger or two, a lookout and their foreman.** In a fight every miner is exactly as strong as the illager it is; what makes one worse to meet is the crew: the horn and the bell bring the rest.
- **You hear a crew before you see it**, within about fifty blocks, even through the rock.
- **A digger never breaks a block**, not while it works and not while it is after you. Anything you build down there stays put.
- **A hoard keeps growing** for as long as its crew is at work, mostly emeralds. Clear the crew and mine what is there, or leave them to it and come back for a bigger haul.
- **Feed a digger a poisonous potato** and it is dazed for good: it works with no foreman, piles up ore round it, and lets you be.

## Learn more

- [The miners](docs/miners.md): the digger, the lookout and the foreman, how strong each is, the alarm, the sound of a crew at work, and what a digger does with no foreman.
- [The rooms](docs/rooms.md): the dig camp, ore depot, foreman's office and hoard, how many a mineshaft has, and how a hoard grows.
- [A dazed crew](docs/dazed.md): feeding a digger a poisonous potato, and what a dazed digger does.
- [The loot](docs/loot.md): the camp chest, the ore cart, the foreman's vault, what each miner drops, and the spawn eggs.

## For server owners

### Pandorical

Illager Miners goes on the server, and needs [Fabric API](https://modrinth.com/mod/fabric-api) and [Pandorical](https://github.com/fatlard1993/pandorical) there. Players see the hard hats, the lamps and the work clothes with Pandorical on their own client too, and a Java client needs it to join at all: the miners and their spawn eggs are new to the game's registries. A Bedrock player let in through [Pandorical Geyser](https://github.com/fatlard1993/pandorical-geyser) sees a miner as an ordinary vindicator or pillager, holding the same tools, crossbow and lantern, and fighting exactly the same.

### Rooms from before the foremen

Rooms written into the world before every crew had a foreman keep the crew they were made with: only the office has one. Those crews' diggers wander rather than work, and their hoards stop growing, until somebody feeds them a poisonous potato. Rooms in newly explored ground have their foremen.

### Compatibility

Targets the versions in this mod's `gradle.properties`.

### License

MIT
