# Scrollkeeper for Android

[![CI](https://github.com/scooper4711/scrollkeeper-android/actions/workflows/ci.yml/badge.svg)](https://github.com/scooper4711/scrollkeeper-android/actions/workflows/ci.yml)
[![License: MIT](https://img.shields.io/badge/License-MIT-blue.svg)](./LICENSE)

[Scrollkeeper](https://github.com/scooper4711/scrollkeeper) lists everything you own in Paizo's digital library, with
covers and summaries, and keeps the books you download within reach, on the Mac, the iPad and the iPhone. This
repository is the same app for Android phones and tablets.

**There is nothing to install yet.** The first version is being written.

The app is unofficial, free and open source, and reads only your own account.

## Building

```sh
git submodule update --init   # tabletop-kit-android, in kit/
brew install openjdk@21

make test   # the unit tests, on this Mac
make check  # what CI runs: tests, coverage, code limits, lint and both builds of the app
make limits # the code limits alone: the Swift apps' SwiftLint limits, through detekt
./gradlew :app:installDebug # a debug build, which shows made-up titles until the app can read a library
make hooks  # run make limits before each commit that has Kotlin in it
```

`PORTED_FROM` names the commit of the Apple app this port follows.

## Licenses

Scrollkeeper for Android is under the [MIT License](LICENSE).

## Community Use Policy

> Scrollkeeper uses trademarks and/or copyrights owned by Paizo Inc.,
> used under Paizo's Community Use Policy
> ([paizo.com/licenses/communityuse](https://paizo.com/licenses/communityuse)).
> We are expressly prohibited from charging you to use or access this content.
> Scrollkeeper is not published, endorsed, or specifically approved by
> Paizo. For more information about Paizo Inc. and Paizo products, visit
> [paizo.com](https://paizo.com).
