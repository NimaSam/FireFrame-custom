# Custom FireFrame workflow

This repository is the maintained FireFrame project for this TV setup. Its folder was renamed from `FireFrame-weather` to `FireFrame-custom`; the application ID remains `com.fireframe.weather`. The rename does not change the installed app, preferences or signing key.

## Git organization

- `custom/fire-tv`: tested custom development branch, published in your fork.
- `upstream`: https://github.com/dyascj/FireFrame.git, the original project.
- `origin`: https://github.com/NimaSam/FireFrame-custom.git, your GitHub fork.
- `integration/upstream`: branch for porting upstream improvements before they reach the custom branch.

The GitHub fork's default branch is `custom/fire-tv`. Its original `main` branch retains upstream history. No force-push is needed. The custom branch includes upstream 1.5.0 through commit `163d7c5`, with the existing custom features ported to its service/navigation and wallpaper/dock implementation. See [UPSTREAM-INTEGRATION.md](UPSTREAM-INTEGRATION.md) for validation and integration choices.

After committing feature work and confirming the working tree is clean:

```sh
git fetch --prune upstream
git switch integration/upstream
git merge custom/fire-tv
git merge upstream/main
# Resolve conflicts and run builds, regression tests and device checks.
# Merge into the custom branch only after those checks pass.
git switch custom/fire-tv
git merge integration/upstream
```

The parent fire-tv-setup repository pins an exact custom commit as a submodule. Commit and push a child app first, then update and commit the parent's submodule pointer. A routine clone uses `git clone --recurse-submodules`.

`remote.pushDefault=origin` selects your fork for publishing. `push.default=nothing` requires an explicit refspec. Upstream migrations remain separate from this repository-organization change.

## Local paths and build

Regression tests: `./test-device.sh [adb-serial]`. This builds the app and runs all three test classes with Android framework classes via ADB, without installing the APK. The minimal schedule fixture is checked in under `tests/fixtures/`; no private backup is needed.

From `/home/sam/fire-tv-setup`:

```sh
JAVA_HOME=/opt/android-studio/jbr ./FireFrame-custom/build.sh
```

The APK is `FireFrame-custom/out/fireframe.apk`. The existing local signing key remains `FireFrame-custom/key.jks`, ignored by Git. Keep this key for compatible updates. IMD TV Connect must use the same signing key for its protected integration.

`playlists/organize.py` now writes curated assets to `FireFrame-custom/app/assets/iptv`. This rename does not regenerate or change those playlists.

Before removing the duplicate `FireFrame` reference checkout, its clean status, lack of unique local commits/stashes and presence of its revision in this repository were verified. Its entire checkout, including ignored preview/device files, is archived in `../backups/repository-consolidation/FireFrame-reference.tar.gz`. Historical reports retain their original paths.
