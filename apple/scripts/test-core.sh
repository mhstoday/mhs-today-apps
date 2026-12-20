#!/bin/sh
# Runs MhsCore's tests (Swift, works on Linux and macOS) against the site's own answers.
set -e
cd "$(dirname "$0")/../MhsCore"
mkdir -p Tests/MhsCoreTests/Resources
gzip -dc ../../shared/src/test/resources/fixture.json.gz > Tests/MhsCoreTests/Resources/fixture.json
exec swift test "$@"
