# MIDI/ROOM Android app

Native Kotlin + Jetpack Compose client for the public MIDI library (https://midi.senryuu.my.id).

## Features

- Library list with search, genre filter, sort (newest, popular, title, BPM) and endless scroll.
- In-app MIDI preview with a built-in synthesizer (parsed notes rendered through AudioTrack, no download counted).
- Detail screen with metadata, tags, description, related MIDI and Download `.mid` (saved to `Downloads/MIDI ROOM` through Android DownloadManager, so the site counts the download).
- Mini player bar that stays visible while browsing.

## API used

All calls go to the public API at `https://midi.senryuu.my.id/functions/v1/app`:

- `GET /api/library?page=&pageSize=&q=&genre=&sort=`
- `GET /api/library/{id}/related`
- `GET /api/download/{id}/file?preview=1` (in-app preview)
- `GET /api/download/{id}/file` (download; counted by the site)

Set in `app/src/main/java/id/senryuu/midiroom/data/MidiApi.kt` (`MidiApi.SITE`).

## Build

Requirements: JDK 17 and an Android SDK with platform 35 + build-tools 35.0.0.

```
gradle assembleDebug
```

Output APK: `app/build/outputs/apk/debug/app-debug.apk`. Install with `adb install -r app/build/outputs/apk/debug/app-debug.apk` or copy the APK to the phone and open it.

## Layout

- `data/MidiApi.kt` — HTTP client and JSON parsing (OkHttp + org.json).
- `data/Downloader.kt` — DownloadManager wrapper (`Downloads/MIDI ROOM`).
- `player/MidiParser.kt` — Standard MIDI File parser (format 0/1, tempo map, running status, note on/off).
- `player/SynthPlayer.kt` — AudioTrack streaming synth with play/pause/stop and progress state.
- `MidiRoomController.kt` — library state, debounced search, pagination, playback coordination.
- `ui/App.kt` — Compose screens (library, detail, mini player).
- `ui/Theme.kt` — MIDI/ROOM cream/ink color scheme.
