# Scrollkeeper for Android. The JDK and the Android SDK are Homebrew's (openjdk@21, android-commandlinetools).
export JAVA_HOME ?= /opt/homebrew/opt/openjdk@21
export ANDROID_HOME ?= /opt/homebrew/share/android-commandlinetools

# The same for the device module and the app: tests, code limits, lint, builds, and device tests that only compile.
DEVICE_CHECKS = :device:codeLimits :device:createDebugUnitTestCoverageReport :device:lintDebug :device:assembleDebug \
	:device:assembleDebugAndroidTest
APP_CHECKS = :app:testDebugUnitTest :app:codeLimits :app:lintDebug :app:assembleDebug :app:assembleRelease \
	:app:compileDebugAndroidTestKotlin

.PHONY: test check code-lines limits hooks clean

test: ## The unit tests, on this Mac (no emulator)
	./gradlew :titles:test :library:test :device:testDebugUnitTest :screens:test :app:testDebugUnitTest

check: code-lines ## What CI runs: tests, coverage, code limits, lint and both builds
	@# The v1 compose test rules recompose on a worker thread; only the v2 ones may be used.
	@! grep -rn 'androidx.compose.ui.test.junit4.create' --include='*.kt' */src/androidTest \
		|| (echo 'Use androidx.compose.ui.test.junit4.v2 rules'; exit 1)
	./gradlew :titles:check :library:check :screens:check $(DEVICE_CHECKS) $(APP_CHECKS)

# A new Gradle module goes into this list too, or nothing measures it.
code-lines: ## Each module's lines of code; fails when one is over 5,000
	ruby kit/scripts/code-lines.rb --ext kt --module titles=titles/src/main --module library=library/src/main \
		--module device=device/src/main --module screens=screens/src/main --module app=app/src/main

limits: ## The code limits (the Swift repos' SwiftLint limits) of every module, as the pre-commit hook runs them
	./gradlew --quiet codeLimits

hooks: ## Use the repo's git hooks (.githooks): before a commit with Kotlin in it, `make limits`
	git config core.hooksPath .githooks

clean:
	./gradlew clean
