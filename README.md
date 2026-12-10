# One Home

An Android home screen launcher in the One UI style, built on the real
launcher APIs: `LauncherApps` for the app list, `AppWidgetHost` for real
widgets, `WallpaperManager` for wallpapers, and a `HOME` intent filter so
it can be the default home app. No hardcoded app lists, no mock widgets.

Full English and Arabic (Egypt) UI, right-to-left included.

## Install

Download the APK from the Releases tab and install it, then choose it as
your home app. It is a release build signed with a private key.

## Build

    ./gradlew :app:assembleRelease

Signing values are read from `local.properties`, which is gitignored; the
keystore is not part of this repository.

## Licence

Source is published for reference. Samsung's One UI assets, typeface and
icons are not included; the look is recreated with original code and
system resources.
