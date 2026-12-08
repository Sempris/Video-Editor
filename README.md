# Simple Video Editor

A small Android video editor for one phone, simple enough for a five-year-old to use.
It is built in Kotlin with Jetpack Compose and Media3: ExoPlayer plays the preview and
Transformer writes the result. The original videos are never changed; every save writes a new
video to the gallery (Movies/Simple Video Editor).

## What it does

| Button | Color | What happens |
|---|---|---|
| **Add** (+) | green | Pick more videos; they are joined after the current ones. Press and hold a tile in the filmstrip, then drag it, to change the order. |
| **Split** (scissors) | blue | Saves two videos at once: everything before the playhead and everything after it. |
| **Cut** (bin) | red | Removes the part between the two yellow handles on the timeline. |
| **Fast** (fast-forward) | pink | Fast motion for the part between the handles: each tap steps 1× → 1.5× → 2× → back to normal. Tap **All** first to speed up the whole video. The button shows the part's current speed. |
| **Filter** (sun, top bar) | teal | Gives the whole video a warm, golden look; tap again to take it off. The button shows which filter is on, and the preview shows it live. More filters can be added later. |
| **Sound** (speaker) | orange | Turns the sound off for the whole video, or back on. |
| **Undo** (top left) | purple | Goes back one step. Nothing is lost until you save. |
| **Save** (top right) | green | Writes the edited video, then shows Watch and Share. |

Tap the video to play or pause it. Drag on the timeline to move the playhead. The two yellow
handles mark the part that Cut removes and that Fast speeds up; **All** marks the whole video.
Sped-up parts show pink on the timeline with a "1.5×" or "2×" tag, and the preview plays them
fast. Fast motion keeps the pitch of voices, so they don't sound squeaky.

## Build and install

You need JDK 17 or newer and the Android SDK (compileSdk 37.2). Android Studio sets these up.
The app targets Android 14 and newer (minSdk 34).

```sh
./gradlew test                      # unit tests: edit operations, undo, export planning
./gradlew assembleRelease           # app/build/outputs/apk/release/app-release.apk
adb install -r app/build/outputs/apk/release/app-release.apk
```

### Signing

Without a key, the release APK is signed with the debug key. That is enough to install it on
your phone. To sign with your own key, create one once:

```sh
keytool -genkeypair -v -keystore ~/keys/video-editor.jks -keyalg RSA -keysize 4096 \
  -validity 10000 -alias video-editor
```

Then create `keystore.properties` in the project root. Git ignores this file, so it is never
committed:

```properties
storeFile=/home/you/keys/video-editor.jks
storePassword=...
keyAlias=video-editor
keyPassword=...
```

Note: Android only installs an update over an app signed with the same key. If you change from
the debug key to your own key, uninstall the app first.

## How it is built

```
app/src/main/java/com/sempris/videoeditor/
  ui/          Compose screens: home, editor, saving; shared components; theme; EditorViewModel
  editor/      pure Kotlin, no Android imports
    model/       SourceVideo, Clip, EditProject, VideoFilter
    ops/         EditOperation + Join, MoveClip, Split, CutRange, SetSpeed, SetFilter, ToggleAudio
    history/     UndoStack of EditProject snapshots
  engine/      CompositionBuilder (EditProject -> Media3 Composition, runs Transformer),
               PreviewPlayer (ExoPlayer), ExportPresets + ExportPlanner, ExportService
  media/       Photo Picker, VideoProbe, MediaStore saver, thumbnail loader, Watch/Share intents
```

Each tap runs one `EditOperation`. An operation takes the current `EditProject` and returns a new
one. The project is a list of clips, each with a source, start, end, keep-audio flag and speed,
plus settings for the whole video, such as the filter. The preview and the export both read that
same project, so what you see is what gets saved.

- To add a filter, add an entry to `VideoFilter` and map it to Media3 effects in
  `CompositionBuilder.filterEffects`. The Filter button, the preview and the export all pick it up.
- To add another feature, add an operation, plus a field on `Clip` if needed, and map that field
  to a Media3 setting in `CompositionBuilder`.

### How exports stay fast

`ExportPlanner` is pure Kotlin. It looks at the clip list and picks one of three modes:

- **Copy**: samples are copied without re-encoding, so the save takes seconds. Used to save a
  copy, to remove the sound, for the first half of a split, and to join videos that have the
  same codec, size and rotation.
- **Trim-optimized**: used when a single clip starts in the middle of the file, as in the second
  half of a split. Transformer re-encodes only the frames before the first key frame, and falls
  back to a normal export if it can't.
- **Re-encode** (shows "this one takes longer"): used in three cases.
  - Joining videos of different formats. The result is H.264 + AAC, and mixed sizes are fitted
    into the first video's frame.
  - Fast motion, because it changes the timing of every frame, and a filter, because it changes
    every pixel.
  - A cut in the middle of a video. A copy has to start at a key frame, so up to a second of the
    removed part would stay in the file. A re-encode cuts at the exact frame. MP4 edit lists are
    not used either: with them, the removed part can still be recovered from the file.

If a copy fails on an unusual file, the export is retried once with a re-encode. Before it starts,
an export checks that there is enough free space. It writes to a temp file and moves the video to
the gallery only when it is complete. Exports run in a foreground service, so the phone can sleep
or switch apps meanwhile.

## Tests

- `./gradlew test`: JVM unit tests for every edit operation, the undo stack and the export
  planner.
- `./gradlew connectedDebugAndroidTest` (with the phone connected): exports small sample clips
  (`app/src/androidTest/assets`) and checks each result's duration and sound track. It covers
  copy, remove sound, split, cut, join, mixed-format join, fast motion and the warm filter (which
  checks that the saved frames really are warmer).
- Manual checklist on the phone: portrait, landscape, HDR, 4K and a video over 30 minutes; join
  portrait with landscape; split and cut a long video; switch apps while saving.

## Notes

- To see the progress notification, allow notifications for the app in Android settings. The app
  never shows a permission pop-up. Saving works either way.
- Media3 is pinned to one version in `gradle/libs.versions.toml`, because its experimental APIs
  change between releases. All Transformer calls are in `CompositionBuilder`.
