# Scrollkeeper for Android. The JDK and the Android SDK are Homebrew's (openjdk@21, android-commandlinetools).
export JAVA_HOME ?= /opt/homebrew/opt/openjdk@21
export ANDROID_HOME ?= /opt/homebrew/share/android-commandlinetools

.PHONY: test check code-lines limits hooks clean

test: ## The unit tests, on this Mac (no emulator)
	./gradlew :library:test :device:testDebugUnitTest

check: code-lines ## What CI runs: tests, coverage, code limits, Lint and a build of the Android library
	./gradlew :library:check \
		:device:codeLimits :device:createDebugUnitTestCoverageReport :device:lintDebug :device:assembleDebug \
		:device:assembleDebugAndroidTest

# A new Gradle module goes into this list too, or nothing measures it.
code-lines: ## Each module's lines of code; fails when one is over 5,000
	ruby kit/scripts/code-lines.rb --ext kt --module library=library/src/main --module device=device/src/main

limits: ## The code limits (the Swift repos' SwiftLint limits) of every module, as the pre-commit hook runs them
	./gradlew --quiet codeLimits

hooks: ## Use the repo's git hooks (.githooks): before a commit with Kotlin in it, `make limits`
	git config core.hooksPath .githooks

clean:
	./gradlew clean
