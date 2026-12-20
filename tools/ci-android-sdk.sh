#!/bin/sh
# CI: an empty Android SDK folder with the licenses accepted; the Android Gradle plugin downloads the
# platform and build tools it needs into it. Usage: . tools/ci-android-sdk.sh <folder>
set -e
mkdir -p "$1/licenses"
printf '\n24333f8a63b6825ea9c5514f83c2829b004d1fee' > "$1/licenses/android-sdk-license"
printf '\n84831b9409646a918e30573bab4c9c91346d8abd' > "$1/licenses/android-sdk-preview-license"
echo "ANDROID_HOME=$1" >> "$GITHUB_ENV"
echo "ANDROID_SDK_ROOT=$1" >> "$GITHUB_ENV"
# Gradle's own downloads and caches stay in the job's temp folder too (the runner is shared)
echo "GRADLE_USER_HOME=$(dirname "$1")/gradle" >> "$GITHUB_ENV"
