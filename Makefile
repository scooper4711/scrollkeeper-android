# Scrollkeeper for Android. The JDK and the Android SDK are Homebrew's (openjdk@21, android-commandlinetools).
export JAVA_HOME ?= /opt/homebrew/opt/openjdk@21
export ANDROID_HOME ?= /opt/homebrew/share/android-commandlinetools

# The app's unit tests, code limits, lint, both builds and its device tests, which only compile here.
APP_CHECKS = :app:testDebugUnitTest :app:codeLimits :app:lintDebug :app:assembleDebug :app:assembleRelease \
	:app:compileDebugAndroidTestKotlin

.PHONY: test check code-lines limits hooks clean

test: ## The unit tests, on this Mac (no emulator)
	./gradlew :library:test :screens:test :app:testDebugUnitTest

check: code-lines ## What CI runs: tests, coverage, code limits, lint and both builds
	@# The v1 compose test rules recompose on a worker thread; only the v2 ones may be used.
	@! grep -rn 'androidx.compose.ui.test.junit4.create' --include='*.kt' */src/androidTest \
		|| (echo 'Use androidx.compose.ui.test.junit4.v2 rules'; exit 1)
	./gradlew :library:check :screens:check $(APP_CHECKS)

# A new Gradle module goes into this list too, or nothing measures it.
code-lines: ## Each module's lines of code; fails when one is over 5,000
	ruby kit/scripts/code-lines.rb --ext kt --module library=library/src/main --module screens=screens/src/main \
		--module app=app/src/main

limits: ## The code limits (the Swift repos' SwiftLint limits) of every module, as the pre-commit hook runs them
	./gradlew --quiet codeLimits

hooks: ## Use the repo's git hooks (.githooks): before a commit with Kotlin in it, `make limits`
	git config core.hooksPath .githooks

clean:
	./gradlew clean
