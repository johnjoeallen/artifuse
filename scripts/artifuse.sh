#!/usr/bin/env bash
set -e
DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"

if ! command -v java &>/dev/null; then
  echo "Error: Java 17 or later is required."
  echo "Download from https://adoptium.net"
  exit 1
fi

JAVA_VER=$(java -version 2>&1 | awk -F[\".] '/version/ {print $2}')
if [ "$JAVA_VER" -lt 17 ] 2>/dev/null; then
  echo "Error: Java 17 or later is required (found Java $JAVA_VER)."
  echo "Download from https://adoptium.net"
  exit 1
fi

ARTIFUSE_HOME="${HOME}/.artifuse"
PASS_ARGS=()

for arg in "$@"; do
  if [ "$arg" = "--clean" ]; then
    echo "Cleaning ArtiFuse cache and database..."
    rm -rf "${ARTIFUSE_HOME}/cache"
    rm -f "${ARTIFUSE_HOME}"/db.mv.db "${ARTIFUSE_HOME}"/db.trace.db
    echo "Done."
  else
    PASS_ARGS+=("$arg")
  fi
done

exec java -jar "$DIR/artifuse.jar" "${PASS_ARGS[@]}"
