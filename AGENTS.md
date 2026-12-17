# AGENTS.md

Guidance for agents working in this repository. This is a patched personal
fork of [Unexpected Keyboard](https://github.com/Julow/Unexpected-Keyboard).

## Project overview

- Gradle root is the repository root (`build.gradle.kts`, `settings.gradle.kts`).
- Java sources live in `srcs/juloo.keyboard2/`.
- Android resources live in `res/`, layouts in `res/layout/`, preferences in
  `res/xml/`, and the manifest is `AndroidManifest.xml`.
- `vendor/cdict` is a git submodule with the native dictionary library
  (`libcdict`), built with `ndk-build`. It must be initialized
  (`git submodule update --init`) before building.
- Generated files (`srcs/juloo.keyboard2/ComposeKeyData.java`,
  `res/values/layouts.xml`, `res/xml/method.xml`, `res/raw/emojis.txt`) are
  checked in and do not need to be regenerated for normal builds.
- See `CONTRIBUTING.md` for upstream build instructions and tooling.

## Patched fork specifics

- Application ID is `juloo.keyboard2.patched`; the app installs alongside the
  original `juloo.keyboard2`.
- App label is `Unexpected Keyboard Patched`.
- `versionName` carries the `-patched` suffix.
- Release builds have R8/minification and resource shrinking disabled and are
  signed with the debug keystore unless `RELEASE_KEYSTORE` is set. The build is
  non-debuggable and uses `app_name_release`.
- Use the low-memory build helper:
  `./build-patched.sh assembleRelease`. Gradle is capped at `-Xmx1g` with a
  single worker, no parallel execution, and no daemon; ndk-build runs with
  `-j1`. Do not run wasteful or unrelated tasks on this machine.
- The helper copies the APK to `Unexpected-Keyboard-Patched.apk` at the repo
  root. That file is a build artifact and must never be committed.
- Keep `README.md`, `AI.md`, and unrelated docs untouched unless the change is
  specifically about them.
- Translations are mostly inherited from upstream. App-name overrides in
  translations were deliberately removed; do not reintroduce or "fix" them
  unless the change explicitly concerns translations.

## Commit conventions

Match the existing project history:

- Make small, focused commits: one logical change per commit.
- Subject line: concise imperative sentence case, no trailing period, e.g.
  `Fix suggestions keys showing as black squares (#1511)` or
  `Monet theme: Make the action keys more neutral (#1476)`.
- Optional area prefix with a colon when it helps: `Settings:`, `Theme:`,
  `Suggestions:`, `CI:`, `README:`. Do not add issue/PR numbers for this fork's
  local commits.
- Use a blank line, then a body explaining *why* (and relevant behavior
  changes) when the subject is not obvious. Wrap body text at ~72 columns.
- Do not commit build outputs or local environment files: `build/`, `.gradle/`,
  `*.apk`, `*.keystore`, `local.properties`, and `Unexpected-Keyboard-Patched.apk`.
- Do not include unrelated formatting, refactors, README edits, or translation
  churn in a commit.
- Describe or run relevant checks (for example a build or targeted
  verification) before committing, and mention them in the commit body only if
  useful. Do not commit failing or broken states.
- Stage explicit paths rather than `git add -A` to avoid sweeping in build
  artifacts or other agents' in-progress work.
