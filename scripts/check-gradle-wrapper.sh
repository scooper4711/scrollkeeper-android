#!/usr/bin/env bash
# Checks that gradle/wrapper/gradle-wrapper.jar is the jar Gradle published for the wrapper's version.
set -euo pipefail

cd "$(dirname "$0")/.."
properties=gradle/wrapper/gradle-wrapper.properties
version=$(sed -n 's|^distributionUrl=.*/gradle-\(.*\)-bin\.zip$|\1|p' "$properties")
[[ -n "$version" ]] || { echo "No Gradle version in $properties" >&2; exit 1; }

expected=$(curl --fail --silent --show-error --location \
    "https://services.gradle.org/distributions/gradle-$version-wrapper.jar.sha256")
if command -v sha256sum >/dev/null; then
    actual=$(sha256sum gradle/wrapper/gradle-wrapper.jar | cut -d' ' -f1)
else
    actual=$(shasum -a 256 gradle/wrapper/gradle-wrapper.jar | cut -d' ' -f1)
fi

if [[ "$actual" != "$expected" ]]; then
    echo "gradle-wrapper.jar isn't Gradle $version's: $actual, expected $expected" >&2
    exit 1
fi
echo "gradle-wrapper.jar is Gradle $version's"
