#!/bin/bash
# Prints the release notes of a version, taken from CHANGELOG.md.
# Usage: scripts/release-notes.sh 0.1    (no argument: prints the latest version number)
set -euo pipefail
cd "$(dirname "$0")/.."

if [ $# -eq 0 ]; then
  sed -n 's/^## \[\([0-9][0-9.]*\)\].*/\1/p' CHANGELOG.md | sed -n 1p
  exit
fi

NOTES="$(awk -v v="$1" '
  index($0, "## [" v "]") == 1 { found=1; next }
  found && /^## \[/ { exit }
  found { print }
' CHANGELOG.md)"
if [ -z "$NOTES" ]; then
  echo "No section for $1 in CHANGELOG.md" >&2
  exit 1
fi
cat <<EOF
$NOTES

### Installer
Android 8 ou plus récent. Téléchargez **GPL-Route.apk** sur le téléphone, ouvrez-le et autorisez l'installation depuis cette source. Si une mise à jour est refusée, désinstallez d'abord l'ancienne version.

Prix, horaires et ruptures sont déclarés par les stations et peuvent être faux : appelez avant un arrêt indispensable.
EOF
