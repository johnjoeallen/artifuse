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

while [ $# -gt 0 ]; do
  case "$1" in
    --clean)
      echo "Cleaning ArtiFuse cache and database..."
      rm -rf "${ARTIFUSE_HOME}/cache"
      rm -f "${ARTIFUSE_HOME}"/db.mv.db "${ARTIFUSE_HOME}"/db.trace.db
      echo "Done."
      ;;
    --port)
      shift
      PASS_ARGS+=("--server.port=$1")
      ;;
    *)
      PASS_ARGS+=("$1")
      ;;
  esac
  shift
done

exec java -jar "$DIR/artifuse.jar" "${PASS_ARGS[@]}"
