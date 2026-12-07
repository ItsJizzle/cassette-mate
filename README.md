# Cassette Mate

A music player for the HiBy R4 where every album is a cassette: pick a spine from the rack, the case slides out,
the tape loads and plays as an animated cassette. It can also follow another player (Namida, HiByMusic and others)
and show its track on the cassette.

No ads, no analytics, no accounts. The code is public so the APK can be downloaded without signing in.

## Status

The current release is **0.6.5** (see [Releases](https://github.com/ItsJizzle/cassette-mate/releases)).

| Phase | What | State |
| --- | --- | --- |
| 0 | Browser mock-ups (`mockups/index.html`) | done |
| 1 | Bare app: viewer controls, diagnostics, signed releases | done (0.1.0) |
| 2 | Cassette drawing, reels, piano keys, art and colours | done (0.2.0) |
| 3 | Library and own playback | done (0.3.0) |
| 4 | Case and tape-loading animations | done (0.4.0) |
| 5 | Artwork hunting, band logos, genre fonts, Namida playlists | done (0.5.0) |
| 6 | Made-up cassette fronts for albums with no scan | done (0.6.0) |

Since 0.6.0: media keys on the deck, a library button, smoother case and tape loading, a more real-looking cassette (paper labels, wound tape, moulded plastic), and a new app icon you can pick from 21 in Settings.

## Using it

- **Library:** tap the green screw at the cassette's top left (through the lid too, if one is shut). It slides out the
  way you're holding the player, from the bottom when upright and from the left on its side. Tap a spine and
  its case slides out; tap the case, or a track on its insert, to load the tape and play.
- **On the cassette:** tap to play or pause, swipe right for the next track or left for the one before, double-tap for the next label
  style. The red screw at the top right opens the track list.
- **Eject:** tap the amber button on the deck's left plate (or EJECT in the keys tray). The tape's top edge tilts up,
  it slides out, and the library comes out. Close it without picking and the tape goes back in.
- **Tapes and mixtapes:** tap one and it slides down into the deck, its top edge presses home, and it plays.
- **Keys tray:** swipe in from the right side of the deck. Its `⋯` button opens the menu (Viewer, Artwork,
  Diagnostics).
- **Following another player:** when Namida, HiByMusic or another app starts playing, the cassette shows its track
  and the keys control it. Whatever you play in Cassette Mate itself stays on the deck, paused or not.
- **Turned end for end:** the deck turns to match.
- **Held upright:** the deck stays sideways, and a home bar appears on the player's real bottom edge. The volume
  buttons show an upright volume bar there too (drag along it, or keep pressing).
- **Tape motion:** the playing tape is redrawn 30 times a second, to go easy on the battery. The menu's settings
  can set it to 60 for slightly smoother reels.

## Download and install on the R4

1. On the R4, open the browser and go to this repo's **Releases** page (no sign-in needed):
   https://github.com/ItsJizzle/cassette-mate/releases
2. Download the newest `CassetteMate-x.y.z.apk`.
3. Open it from the download notification or the Files app. If Android asks, allow your browser or Files app to
   **install unknown apps**, then go back and tap **Install**.
4. Updates install over the top, and your settings stay, because every release is signed with the same key.

## Permissions

- **Read music files.** Read only. The app never changes, moves or deletes music or playlists.
- **Notification access** (to follow other players). Android only lets an app see other players' tracks this way.
  Cassette Mate never reads or keeps notifications. In the app: keys tray → `⋯` → **Viewer** → **Open notification
  access** → switch on Cassette Mate → **Allow** → Back.
- **Saving art into your music folders** is optional and off until you allow it in the **Settings** tab. It only ever
  *adds* `cassette.jpg`, `cover.jpg` (for albums with no cover at all) and `clearlogo.png`, never replacing anything.

## Going online

Cassette Mate only goes online to look up missing artwork (MusicBrainz and the Cover Art Archive, TheAudioDB, and
Discogs if you add your own token in the Settings tab). Everything it finds is kept on the player, and lookups can be
switched off in the Settings tab. No ads, no analytics, no accounts.

## Troubleshooting

- **"App not installed"** when updating: the new APK was signed with a different key. Uninstall the old one first
  (only happens if the signing key is ever lost).
- **Viewer says nothing is playing**: start playback in the other player first, then check notification access is
  still on. Some players only publish a media session while playing.
- **Anything else**: Diagnostics tab → **Copy report**, and paste it into the conversation.

## How the APK is built

GitHub Actions (`.github/workflows/build.yml`) runs the unit tests and builds a signed APK on every push to `main`
(look under the run's *Artifacts*). Pushing a tag such as `v0.6.4` also publishes a Release with the APK and the
notes from `release-notes/v0.6.4.md`. The tests run under Robolectric, whose Android jars come through Gradle and
are cached between runs (see `app/build.gradle.kts`).

The signing key is a PKCS#12 file kept **outside** the repo. GitHub only holds it as three Actions secrets:
`CM_KEYSTORE_BASE64`, `CM_KEYSTORE_PASSWORD` and `CM_KEY_ALIAS`. **Back the key file and its password up somewhere
safe** (a password manager plus a USB stick). If they're lost, future builds can't update the installed app.
