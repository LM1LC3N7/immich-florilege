#!/usr/bin/env bash
# Next version in version.properties and CHANGELOG.md; prints it.
#
#   scripts/release/bump-version.sh patch|minor|major
set -euo pipefail

current=$(sed -n 's/^versionName=//p' version.properties)
IFS=. read -r major minor patch <<<"$current"
case "${1:-}" in
    major) major=$((major + 1)) minor=0 patch=0 ;;
    minor) minor=$((minor + 1)) patch=0 ;;
    patch) patch=$((patch + 1)) ;;
    *) echo "usage: bump-version.sh patch|minor|major" >&2; exit 1 ;;
esac
# versionCode = major*10000 + minor*100 + patch must keep growing
if [ "$minor" -gt 99 ] || [ "$patch" -gt 99 ]; then
    echo "minor and patch must stay under 100" >&2
    exit 1
fi
version="$major.$minor.$patch"
sed -i "s/^versionName=.*/versionName=$version/" version.properties
sed -i "s/^## \[Unreleased\]$/## [Unreleased]\n\n## [$version] - $(date -u +%Y-%m-%d)/" CHANGELOG.md
echo "$version"
