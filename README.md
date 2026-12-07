# HeadDropGraveFix

A small Paper plugin that makes sure the player heads from [HeadDrop](https://modrinth.com/plugin/head-drop) end up **inside** the [AxGraves](https://modrinth.com/plugin/axgraves) grave instead of dropping on the ground next to it.

## Requirements

- Paper **26.3**
- Java **25**
- [HeadDrop](https://modrinth.com/plugin/head-drop) (tested with 26.6)
- [AxGraves](https://modrinth.com/plugin/axgraves) (tested with 1.32.2)

## Installation

1. Download `HeadDropGraveFix-x.y.z.jar` from the [releases](https://github.com/NotJoja/HeadDropGraveFix/releases).
2. Put it into your server's `plugins` folder next to HeadDrop and AxGraves.
3. Restart the server.

## How it works

For every player death the plugin remembers the head that HeadDrop creates (`HeadDropEvent`) and the grave that AxGraves spawns (`GraveSpawnEvent`). Then:

- If the head is already in the grave, nothing happens.
- If the head is still in the death drops after the grave was built, it is moved into the grave.
- If the head is dropped into the world as a separate item at the death spot (within 2 ticks), the item is stopped and the head goes into the grave.
- AxGraves sizes the grave inventory exactly to its items. If the grave is full, it is rebuilt one row bigger, keeping items, XP, owner and skin.
- If the head can't be found, a warning is logged to the console.

## Configuration

`plugins/HeadDropGraveFix/config.yml`:

```yaml
# Logs every player death that HeadDrop gave a head for, and where that head ended up.
debug: false
```

## Building

The AxGraves and HeadDrop jars are not included in this repository. Copy them into `libs/` first:

```
libs/AxGraves-1.32.2.jar
libs/HeadDrop-Free-26.6.jar
```

Then run:

```
./gradlew build
```

The jar ends up in `build/libs/`.
