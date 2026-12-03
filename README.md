# Cassette Mate

A music player for the HiBy R4 where every album is a cassette: pick a spine from the rack, the case slides out,
the tape loads and plays as an animated cassette. It can also follow another player (Namida, HiByMusic and others)
and show its track on the cassette.

No ads, no analytics, no accounts. The code is public so the APK can be downloaded without signing in.

## Status

| Phase | What | State |
| --- | --- | --- |
| 0 | Browser mock-ups (`mockups/index.html`) | done |
| 1 | Bare app: viewer controls, diagnostics, signed releases | in progress |
| 2 | Cassette drawing, reels, piano keys, art and colours | |
| 3 | Library and own playback | |
| 4 | Case and tape-loading animations | |
| 5 | Artwork hunting, band logos, genre fonts, Namida playlists | |

## Download and install on the R4

1. On the R4, open the browser and go to this repo's **Releases** page (no sign-in needed):
   https://github.com/ItsJizzle/cassette-mate/releases
2. Download the newest `CassetteMate-x.y.z.apk`.
3. Open it from the download notification or the Files app. If Android asks, allow your browser or Files app to
   **install unknown apps**, then go back and tap **Install**.
4. Updates install over the top, and your settings stay, because every release is signed with the same key.

## Permissions

- **Notification access** (for viewer mode). Android only lets an app see other players' tracks this way. Cassette
  Mate never reads or keeps notifications. In the app: Viewer tab → **Open notification access** → switch on
  Cassette Mate → **Allow** → Back.
- **Read music files** (from Phase 3). Read only. The app never changes, moves or deletes music or playlists.
  The one planned exception, agreed for Phase 5: it may *add* `cover.jpg`, `cassette.jpg` or `clearlogo.png` next
  to music that has none, never overwriting anything.

## Troubleshooting

- **"App not installed"** when updating: the new APK was signed with a different key. Uninstall the old one first
  (only happens if the signing key is ever lost).
- **Viewer says nothing is playing**: start playback in the other player first, then check notification access is
  still on. Some players only publish a media session while playing.
- **Anything else**: Diagnostics tab → **Copy report**, and paste it into the conversation.

## How the APK is built

GitHub Actions (`.github/workflows/build.yml`) builds a signed APK on every push to `main` (look under the run's
*Artifacts*). Pushing a tag such as `v0.1.0` also publishes a Release with the APK and the notes from
`release-notes/v0.1.0.md`.

The signing key is a PKCS#12 file kept **outside** the repo. GitHub only holds it as three Actions secrets:
`CM_KEYSTORE_BASE64`, `CM_KEYSTORE_PASSWORD` and `CM_KEY_ALIAS`. **Back the key file and its password up somewhere
safe** (a password manager plus a USB stick). If they're lost, future builds can't update the installed app.
