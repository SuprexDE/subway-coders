<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="branding/png/subway-coders-logo-dark.png">
    <img src="branding/png/subway-coders-logo.png" alt="Subway Coders" width="520">
  </picture>
</p>

<p align="center">
  <a href="https://plugins.jetbrains.com/plugin/32509"><img src="https://img.shields.io/jetbrains/plugin/v/32509?label=Marketplace&logo=jetbrains" alt="JetBrains Marketplace"></a>
  <a href="https://plugins.jetbrains.com/plugin/32509"><img src="https://img.shields.io/jetbrains/plugin/d/32509?label=Downloads" alt="Downloads"></a>
</p>

# Subway Coders

Subway Surfers gameplay in your IDE. Started as a joke, now I actually keep it open.

There's a player on each edge of the IDE. Pick a category (Subway Surfers, Temple Run, Minecraft
parkour, ...), or paste your own YouTube or video link. There's also a Doomscroll mode that just
loads YouTube Shorts.

Alt+Shift+K hides all players at once and brings them back (Settings > Keymap to change it). Clips
start at a random position; you can turn that off in the gear menu,
or have the next clip start on its own after a few minutes there.

If you use Claude Code, the videos get hidden and the terminal is focused when Claude needs an
answer. You can turn that off in the gear menu.
There you can also have the players open only while Claude is working.

## Install

Search for "Subway Coders" in Settings > Plugins > Marketplace, or get it
[here](https://plugins.jetbrains.com/plugin/32509).

## Your own clips

Category menu > Add Clip to Category saves a link to an existing or new category.

To edit everything by hand, gear menu > Edit Config opens `categories.json`. Add your links, save, hit Shuffle.

```json
{
  "categories": [
    { "name": "Minecraft Story", "clips": ["https://youtu.be/n_Dv4JMiwK8"] }
  ]
}
```

## Building

Needs JDK 21.

```
./gradlew runIde
./gradlew buildPlugin
```

## License

[MIT](LICENSE)
