# Cassette Mate

![Cassette Mate: every album, a cassette. A yellow cassette playing in the deck](docs/showcase/01-hero.jpg)

A cassette deck for Android. Whatever is playing on the device (Spotify, YouTube Music, Namida, a podcast app, anything
that shows its track on the lock screen) turns up as an animated cassette, and the deck's keys control it. If you
keep music files on the device, Cassette Mate can also play them itself: every album is a cassette, you pick a spine
from the rack, the case slides out, and the tape loads and plays.

It was made on a HiBy R4 and works on any Android 10 or newer phone, tablet, foldable or player that can install an
APK from a file (see [Works on](#works-on)).

No ads, no analytics, no accounts. The code is public so the APK can be downloaded without signing in.

## Showcase

> **About the pictures:** the albums, bands and covers in these pictures are made-up replacement media for the page. They
> stand in for your own album artwork, which the app takes from the music that's playing or from your library, so your
> tapes are made from your music. The page's albums have a wide run of covers so the tapes show the range of colours the app picks from art.

![Picking an album: its case slides out of the rack, opens, and the tape drops into the deck and starts](docs/showcase/load.gif)

<table>
  <tr>
    <td width="50%"><img src="docs/showcase/eject.gif" alt="Eject: the left guide clicks in, the tape lifts out, and later drops back in"><br><b>Eject.</b> The left guide clicks in and the tape lifts out.</td>
    <td width="50%"><img src="docs/showcase/labels.gif" alt="Double-tapping the cassette steps through the label styles"><br><b>Labels.</b> Double-tap for the next style, remembered for each album.</td>
  </tr>
  <tr>
    <td width="50%"><img src="docs/showcase/lids.gif" alt="Choosing a lid from the lids menu, opening it by its latch and shutting it again"><br><b>Lids.</b> The right guide opens the menu; a latch opens the lid.</td>
    <td width="50%"><img src="docs/showcase/keys.gif" alt="Swiping in the tray of piano keys and pressing pause and play"><br><b>Keys.</b> Swipe in from the right for the deck's own keys.</td>
  </tr>
</table>

![The level meter at the end of a long phone screen, switched off and on by its button](docs/showcase/meter.gif)

**Level meter.** Left and right lamps on screens with room to spare, for music the app plays itself.

![The deck: the green screw opens the library, the red one the track list; the black guides hold the moon (sleep timer), the cog (settings), eject and the lids menu. Tap to play or pause, double-tap for the next label style, swipe to skip or rest there to wind, swipe in from the right for the keys](docs/showcase/02-deck.jpg)

![Eject and load: the tape's top edge tilts up and it slides away, showing the deck underneath](docs/showcase/03-eject.jpg)

![The rack: albums as spines, an artist's drawer, the artists, mixtapes from playlists and a wall of tapes, across four organisers](docs/showcase/04-rack.jpg)

![The case: its front with the track list beside it, the lid open with the tape coming out, and the six made-up cassette fronts](docs/showcase/05-case.jpg)

![The player lids: tap the right-hand guide, choose from the lids menu (each lid drawn over your deck and tape), and the eleven lids with one swinging open](docs/showcase/06-lids.jpg)

The bands, albums and covers in these pictures are made up. Every screen is drawn by the app's own code
(`ShowcaseShots.kt`), so they show `main` as it is now.

## Works on

- **Any Android 10 or newer** (API 29) device that can install an APK from a file: phones, tablets, foldables, audio
  players like the HiBy R4. It needs no Google services.
- **Any screen size, shape or sharpness.** The app measures the screen when it starts and scales everything to it: a
  16:9 player, a tall 20:9 phone, a 4:3 tablet and a foldable's squarish inner screen all get the whole deck, rack
  and case on screen at the right proportions. Long screens get extra room along their length, and squarer ones
  scale the scene down so none of it is cut off. The Diagnostics tab's report has a **Layout** line saying what
  it found.
- **Held either way up, and turned round.** The deck stays landscape. The library and case come out the way you're
  holding the device (upright or on its side), including on tablets whose natural orientation is landscape.
- **Any music player, for the deck.** Once notification access is on (see below), the cassette follows whatever app has
  a media session and the keys control it. No music files are needed for this.
- **Music files, for the rack and the app's own player.** The library, the rack of albums, artists and mixtapes need
  music stored on the device or its SD card. Without any, those screens say so, and the deck still follows other
  players.

How this has been checked: it is built and used on the HiBy R4. For other screens, the app's own code draws the deck, the
lids, the rack and the case at nine screen shapes and sizes (from 480 × 854 up to 3200 × 1440, upright and sideways; see
`DisplayTest.kt` and `ShowcaseShots.kt`), and those pictures were looked over for cut-off or squashed parts. It hasn't
been run on a physical phone or tablet yet, so if something looks wrong on yours, please send the report described
under [Troubleshooting](#troubleshooting).

## Status

The current release is **0.11.0** (see [Releases](https://github.com/ItsJizzle/cassette-mate/releases)).

| Phase | What | State |
| --- | --- | --- |
| 0 | Browser mock-ups (`mockups/index.html`) | done |
| 1 | Bare app: viewer controls, diagnostics, signed releases | done (0.1.0) |
| 2 | Cassette drawing, reels, piano keys, art and colours | done (0.2.0) |
| 3 | Library and own playback | done (0.3.0) |
| 4 | Case and tape-loading animations | done (0.4.0) |
| 5 | Artwork hunting, band logos, genre fonts, Namida playlists | done (0.5.0) |
| 6 | Made-up cassette fronts for albums with no scan | done (0.6.0) |

**0.6.1 to 0.6.5** added media keys on the deck, a library button, smoother case and tape loading, a more real-looking cassette (paper labels, wound tape, moulded plastic), and a new app icon you can pick from 21 in Settings.

**0.11.0** adds a **sleep timer** and a **Settings** cog to the deck, and lets you hear the tape wind: swipe and hold,
or hold a side button. See `release-notes/v0.11.0.md`.

**0.10.0** adds audiobooks and podcasts, with a **Books** button and a place kept for each, and turns the screen with a
phone held upright so Android's swipes work again. See `release-notes/v0.10.0.md`.

**0.9.0** adds a left and right level meter on screens with room to spare: tall phones, 4:3 tablets and foldables'
inner screens. See `release-notes/v0.9.0.md`.

**0.8.0** makes the deck's two black guides the eject and lid buttons, with a menu to choose a lid by sight, and
makes the app suit any Android device: the case fits squarer screens, the picture lids keep their
proportions on any screen, tablets turn the right way, a welcome page that doesn't need music files, and a note for
the "restricted settings" step Android 13 and newer asks for. See `release-notes/v0.8.0.md`.

**0.7.0** added a titanium deck with a lamp behind the tape, the eject button and its animation, artist drawers with
their own heading, a clear pocket in the case, an upright volume bar, a library that fills at once and eight new
photo-real player lids (Sport ’89 and Metal ’02 made way for them). See `release-notes/v0.7.0.md`.

## Using it

- **Library:** tap the green screw at the cassette's top left (through the lid too, if one is shut). It slides out the
  way you're holding the player, from the bottom when upright and from the left on its side. Tap a spine and
  its case slides out; tap the case, or a track on its insert, to load the tape and play.
- **On the cassette:** tap to play or pause, swipe right for the next track or left for the one before, double-tap for the next label
  style. The red screw at the top right opens the track list. Swipe and keep your finger down to wind the tape that way
  until you lift it.
- **Side buttons:** with the deck on screen, press next or previous to skip and hold to wind. With the screen off or
  another app in front they skip as usual.
- **Eject:** tap the black guide on the deck's left (the eject sign is pressed into it, and it clicks like a key; or EJECT in the keys tray). The tape's top edge tilts up,
  it slides out, and the library comes out. Close it without picking and the tape goes back in.
- **Tapes and mixtapes:** tap one and it slides down into the deck, its top edge presses home, and it plays.
- **Audiobooks and podcasts**: they sit in the rack with your albums, and a **Books**
  button along the bottom shows just them. Each one stays where you put it down, whatever you play in between. In a
  book, REW and FF (or a swipe, or headphone buttons) move 30 seconds instead of changing track, and STOP keeps the
  place. They're recognised by Android's own mark, `.m4b` files, the genre tag, or an **Audiobooks** or **Podcasts**
  folder; press and hold any spine to file it under Books yourself, or take it out.
- **Settings:** tap the cog at the deck's top right. The Viewer and Diagnostics tabs are beside it, and **← Back** at the
  top left (or Android's back) returns to the deck.
- **Sleep timer:** tap the moon at the deck's top left and pick 15 to 90 minutes, or the end of this track. The moon
  lights amber with the minutes left, and when they're up whatever's playing is paused (Cassette Mate's own player
  fades out over the last 15 seconds). One slot in the menu is your own: make any time from 1 to 600 minutes, and it
  stays there for next time.
- **Keys tray:** swipe in from the right side of the deck (held upright: swipe down from the top). Hold REW or FF to
  wind. Winding, however you do it, sounds like a tape going past the head: your own music when Cassette Mate is playing
  it (backwards on REW), a stand-in chatter over another app, which is paused while you hold. Settings can switch the
  sound off. The tray's `⋯` button also opens Settings.
- **Player lids:** tap the black guide on the deck's right (it has a little lid sign pressed into it) and the lids come up
  as a grid, each drawn over your own deck and tape, with the one on marked. Tap one to fit it; it drops in and swings
  shut. It answers through a shut lid too, and "No lid" takes it off. Tap a shut lid's **OPEN** to swing it away and
  **CLOSE LID** at the bottom to shut it again. The keys tray's **LID** button still steps through them one at a time.
- **Following another player:** when Namida, HiByMusic or another app starts playing, the cassette shows its track
  and the keys control it. Whatever you play in Cassette Mate itself stays on the deck, paused or not.
- **Level meter:** on a screen with plain deck to spare (19.5:9 or longer, or 4:3 and squarer), left and right lamps
  follow music Cassette Mate plays itself. The power button on the meter switches it off and on; the Settings tab can
  hide it altogether.
- **Turned end for end:** the deck turns to match.
- **Held upright:** the deck stays sideways while the screen turns with you, so Android's own swipes (home, open
  apps, screenshot) stay along the bottom.
- **Library pictures:** the app keeps small copies of spines, wall tapes and artist pictures in its own storage
  (about 70 KB an album), made in the background when new music turns up, so the rack fills at once. Change a
  cover and its copy is made again.
- **Tape motion:** the playing tape is redrawn 30 times a second, to go easy on the battery. Settings
  can set it to 60 for slightly smoother reels.

## Download and install

1. On the device, open the browser and go to this repo's **Releases** page (no sign-in needed):
   https://github.com/ItsJizzle/cassette-mate/releases
2. Download the newest `CassetteMate-x.y.z.apk`.
3. Open it from the download notification or the Files app. If Android asks, allow your browser or Files app to
   **install unknown apps**, then go back and tap **Install**.
4. Updates install over the top, and your settings stay, because every release is signed with the same key.

One APK suits every device. It isn't tied to a make or a screen.

**First start.** The welcome page offers three ways in: show another app's music (notification access), play your own
music files (music permission), or **Look around first**, which opens the deck with neither. Both can be set up later:
notification access from the cog → **Viewer**, and music from the library button.

**Android 13 and newer: "restricted settings".** For an app installed from a file, Android keeps the notification
access switch greyed out until you allow it: open **App info** for Cassette Mate (the welcome page has a button for
it), tap the **⋮** menu at the top right, choose **Allow restricted settings**, and then turn notification access on.
Without notification access the deck can still play your own music files, but it can't follow other apps.

## Permissions

- **Read music files.** Read only. The app never changes, moves or deletes music or playlists.
- **Notification access** (to follow other players). Android only lets an app see other players' tracks this way.
  Cassette Mate never reads or keeps notifications. In the app: the cog → **Viewer** → **Open notification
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
- **Notification access can't be switched on (greyed out)**: Android 13 and newer. See "restricted settings" under
  [Download and install](#download-and-install).
- **Something is cut off, squashed or the wrong way up on my screen**: Diagnostics tab → **Copy report** and paste it
  into an issue or the conversation. Its **Layout** line gives the screen's size, shape and scale, which is what's needed.
- **Anything else**: Diagnostics tab → **Copy report**, and paste it into the conversation.

## How the APK is built

Eight of the player lids are pictures in `app/src/main/assets/lids`, made on a Mac by `tools/lids/make.sh`. The build
only reads them.

GitHub Actions (`.github/workflows/build.yml`) runs the unit tests and builds a signed APK on every push to `main`
(look under the run's *Artifacts*). Pushing a tag such as `v0.7.0` also publishes a Release with the APK and the
notes from `release-notes/v0.7.0.md`. The tests run under Robolectric, whose Android jars come through Gradle and
are cached between runs (see `app/build.gradle.kts`).

The signing key is a PKCS#12 file kept **outside** the repo. GitHub only holds it as three Actions secrets:
`CM_KEYSTORE_BASE64`, `CM_KEYSTORE_PASSWORD` and `CM_KEY_ALIAS`. **Back the key file and its password up somewhere
safe** (a password manager plus a USB stick). If they're lost, future builds can't update the installed app.
