#!/usr/bin/env bash
# Share a monotonically increasing clock between PR and main builds.
set -euo pipefail
echo "CIVIC_BUILD_NUMBER=$(($(date -u +%s) - 1577836800))" >> "${GITHUB_ENV:?}"
