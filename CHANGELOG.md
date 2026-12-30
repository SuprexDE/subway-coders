# Subway Coders Changelog

## [Unreleased]

### Added

- **Add clip** — **Add Clip to Category…** in the category menu saves a link to an existing or new category,
  without editing `categories.json` by hand.
- **Boss key** — `Alt+Shift+K` hides all players at once and brings the same ones back, also while typing in
  the Terminal. The shortcut can be changed under Settings > Keymap.
- **Random start** — clips from a category start at a random position instead of always at the beginning.
  Pasted links still start at the beginning. Can be turned off in the gear menu.
- **Claude mode** — **Show Players Only While Claude Works** under gear menu > Claude Code opens the players on
  every prompt and closes them when Claude is done or needs an answer. Off by default.
- **Next clip after** — the gear menu can switch to another clip of the category after 1, 5, 10 or 30 minutes.
  Only the time a player is visible counts. Off by default.
- Clips that no longer exist or may not be embedded are skipped automatically. If none can be played,
  the player says so and offers to edit the config.

### Changed

- The Claude Code options are in their own submenu of the gear menu, as one choice instead of several switches.
- Shuffle is now called **Next Clip** and has a clearer icon.

### Fixed

- Players hidden by a permission prompt now come back once Claude continues, not only after your next prompt.
- Watch time was lost when a player was hidden, and time the computer spent asleep was counted.
- Claude Code events no longer pull the focus into the Terminal when no player is open.
- A mistake in `categories.json` no longer empties the players and resets their category. The last valid
  config stays active and a notification shows where the problem is.
- The category menu closes after picking an entry.
- Editing `categories.json` no longer asks whether a non-project file may be changed.
- YouTube `/live/` and `/v/` links are recognized, and other sites' links with a `v=` parameter are no
  longer mistaken for YouTube.

## [1.3.1] - 2026-10-15

### Fixed

- Startup crash (`NoClassDefFoundError: com/fasterxml/jackson/module/kotlin/ExtensionsKt`) on
  IntelliJ 2026.3, which no longer exposes its bundled Jackson Kotlin module to plugins. The plugin
  now ships its own Jackson.
- Tool windows failing to open (`NoClassDefFoundError: com/intellij/ui/jcef/JBCefApp`) on
  IntelliJ 2026.2, where JCEF became a separate bundled plugin. The plugin now declares its
  dependency on it.

## [1.3.0] - 2026-10-15

### Added

- Saving `categories.json` now reloads the config automatically; players only switch clips when
  theirs was removed.
- A notification when Claude Code events can't be handled because another IDE window already uses
  the port.
- **Reopen after replying to Claude** — players hidden by a Claude Code event come back once you send
  your next prompt, without stealing focus from the Terminal. Players you reopened or closed yourself
  in the meantime and players that would cover the Terminal stay as they are. Can be turned off in the
  gear menu.
- **Claude banner** — before fading out, players briefly show "Claude needs you" or "Claude is done".
- **Watch time** — a status bar widget shows how long a player was visible today, with the all-time
  total in its tooltip. Toggle it via the status bar's context menu.

### Changed

- Doomscroll uses a scroll icon instead of the download icon.
- The category picker shows the custom URL as tooltip.
- The Claude bridge retries the port on every project open instead of giving up after the first try.
- Players fade out before being hidden on Claude Code events and fade back in when shown.

## [1.2.0] - 2026-07-05

### Added

- **Doomscroll mode** — a **Doomscroll (YouTube Shorts)** entry in the category selector that scrolls
  the endless YouTube Shorts feed instead of a looping clip. Loads the real feed in the embedded
  browser; no API keys or curated lists. The mode persists per window, and the feed follows the
  IDE's light/dark theme (and live theme switches).
- **Pause when hidden** — playback now pauses when a player's tool window is collapsed or another tab
  takes over its anchor, and resumes in place when it's shown again.
- **Focus terminal on Claude Code events** — when Claude Code asks a question or finishes, the four
  players are hidden and the built-in Terminal is focused so you snap back from the feed. Detection
  uses Claude Code hooks that the plugin auto-installs into `~/.claude/settings.json` (removed again
  when you turn the feature off). On by default; toggle it via the tool window's options (gear) menu.

## [1.1.0] - 2026-06-27

### Removed

- Per-window sound configuration and the unused `sound` config field.

### Changed

- Config editing moved to the tool window's options (gear) menu; the toolbar now holds
  Category, Shuffle and Open-in-Browser.
- Unknown fields in `categories.json` are now ignored instead of failing the whole config.

## [1.0.0]

### Added

- First release: looping "brain-rot" gameplay clips right inside your IDE.
- Four independent players, one per screen edge (left / right / top / bottom), each with its own category and sound.
- Config-driven categories with multiple clips; "Shuffle" picks another and re-reads your config.
- Play YouTube embeds or direct video URLs — paste any URL to override the category.
- "Open in browser" action and a built-in config-file editor.

[Unreleased]: https://github.com/SuprexDE/subway-coders/compare/v1.3.1...HEAD
[1.3.1]: https://github.com/SuprexDE/subway-coders/compare/v1.3.0...v1.3.1
[1.3.0]: https://github.com/SuprexDE/subway-coders/compare/v1.2.0...v1.3.0
[1.2.0]: https://github.com/SuprexDE/subway-coders/compare/v1.1.0...v1.2.0
[1.1.0]: https://github.com/SuprexDE/subway-coders/compare/v1.0.0...v1.1.0
[1.0.0]: https://github.com/SuprexDE/subway-coders/commits/v1.0.0
