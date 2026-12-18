# AGENTS.md

Guidance for agents working in this repository. This is the personal,
diverging **Unexpected Keyboard Plus** fork of
[Unexpected Keyboard](https://github.com/Julow/Unexpected-Keyboard), hosted at
`https://github.com/artiekra/Unexpected-Keyboard-Plus`. Do not assume upstream
architecture, files, or commits match this tree.

## Project overview

- Gradle root is the repository root (`build.gradle.kts`, `settings.gradle.kts`).
- Java sources live in `srcs/juloo.keyboard2/`.
- Android resources live in `res/`, layouts in `res/layout/`, preferences in
  `res/xml/`, and the manifest is `AndroidManifest.xml`.
- `vendor/cdict` is a git submodule with the native dictionary library
  (`libcdict`), and `vendor/whisper.cpp` is a git submodule pinned to
  whisper.cpp v1.9.6. Both are built with `ndk-build`; initialize them
  (`git submodule update --init --recursive`) before building.
- Checked-in generated files (`srcs/juloo.keyboard2/ComposeKeyData.java`,
  `res/values/layouts.xml`, `res/xml/method.xml`, `res/raw/emojis.txt`) are
  not regenerated for normal builds. Dictionary/bigram metadata lives in
  `res/values/dictionaries.xml` and `res/values/bigrams.xml`.
- `AI.md`, `CONTRIBUTING.md`, and `funding.json` were intentionally removed;
  there is no upstream contribution guide here.

## Fork identity and versioning

- App label is `Unexpected Keyboard Plus` (both release and debug strings).
- Application ID is `org.artiekra.unexpectedkeyboard.plus` (under the
  `artiekra.org` domain). It installs separately from upstream
  `juloo.keyboard2` and no longer updates older `juloo.keyboard2.plus` builds.
- The Java namespace/package remains `juloo.keyboard2`; do not move Java
  packages or change component class names when touching app IDs.
- Versioning restarted for the diverged fork: currently
  `versionName = "1.1.0"`, `versionCode = 2`, with no `-plus` suffix.

## Build and release

- Use the low-memory helper: `./build-plus.sh assembleRelease`. Gradle is
  capped at `-Xmx1g` with a single worker, no parallel execution, and no
  daemon; ndk-build runs with `-j1`. Avoid wasteful or unrelated tasks on
  this machine.
- Release builds have R8/minification and resource shrinking disabled, are
  non-debuggable, and use `app_name_release`.
- Release signing: `RELEASE_KEYSTORE`/`RELEASE_KEYSTORE_PASSWORD`/
  `RELEASE_KEY_ALIAS`/`RELEASE_KEY_PASSWORD` env vars take precedence. If they
  are unset and a root `release-signing.properties` file exists (ignored by
  git), release builds use its `storeFile`, `storePassword`, `keyAlias`, and
  `keyPassword`. Local releases use the persistent key outside the repo at
  `/home/artiekra/.config/unexpected-keyboard-plus/release.keystore` with
  config in `/home/artiekra/.config/unexpected-keyboard-plus/`. Only if
  neither env nor properties are configured does release fall back to the
  debug keystore.
- Release certificate SHA-256 fingerprint:
  `BD:0B:D3:99:DA:9B:54:3C:5E:7D:DC:8A:60:3C:14:D1:ED:B0:9E:03:9A:7E:18:9D:DC:89:05:F0:F6:44:A0:F5`.
  Keep this key for future releases/F-Droid continuity and never commit the
  keystore or signing properties.
- The helper copies the APK to `Unexpected-Keyboard-Plus.apk` at the repo
  root. That file is a build artifact and must never be committed.
- Initializing `vendor/cdict` and `vendor/whisper.cpp` and having OpenJDK 17
  plus an Android SDK (platform 36, build-tools, NDK) available is required
  for a build.

## Fork features (high level)

- Modern card-based launcher and icon-based keyboard settings submenus with
  manual value entry beside slider preferences.
- G/H launcher icon with an Android 13 monochrome themed layer.
- Five built-in themes (Clean Minimal Light, Warm Paper Light, True Black
  OLED, Warm Charcoal Dark, Dark), plus custom theme creation/editing with a
  color picker.
 - Always-populated suggestion strip, bigram context predictions, and
   automatic downloads of matching dictionaries and bigram models (Pegoku
   dictionary fork for ca/es/en_US/en_GB).
 - Voice typing supports the existing system voice IME or an optional
   on-device whisper.cpp engine. Whisper models are not bundled in the APK;
   language packs are downloaded on demand from Hugging Face into app-private
   storage and verified by size and SHA-256. The native whisper backend is
   CPU-only, linked statically into `libwhisper_jni.so` per ABI.

## Documentation and translations

- `README.md` is user-maintained. Do not modify it or unrelated docs unless
  explicitly requested.
- `AGENTS.md` is the only agent guidance doc; keep it in sync with major
  identity/build changes.
- Translations are inherited from upstream. App-name overrides in translations
  were deliberately removed; do not reintroduce or "fix" them unless the
  change explicitly concerns translations.

## Commit conventions

Match the existing project history:

- Make small, focused commits: one logical change per commit.
- Subject line: concise imperative sentence case, no trailing period, e.g.
  `Settings: Align margins with launcher cards` or
  `Suggestions: Use bigram context for next-word predictions`.
- Optional area prefix with a colon when it helps: `App:`, `Build:`,
  `Settings:`, `Themes:`, `Suggestions:`, `Launcher:`, `Docs:`. Do not add
  issue/PR numbers for this fork's local commits.
- Use a blank line, then a body explaining *why* (and relevant behavior
  changes) when the subject is not obvious. Wrap body text at ~72 columns.
- Do not commit build outputs or local environment files: `build/`, `.gradle/`,
  `*.apk`, `*.keystore`, `local.properties`, and `Unexpected-Keyboard-Plus.apk`.
- Do not include unrelated formatting, refactors, README edits, or
  translation churn in a commit.
- Verify the relevant build or checks before committing; do not commit a
  failing or broken state.
- Stage explicit paths rather than `git add -A` to avoid sweeping in build
  artifacts or other agents' in-progress work.
