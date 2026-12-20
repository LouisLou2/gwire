#!/bin/sh
# Install or uninstall gwire from GitHub Releases (requires JDK 21+).
# Usage:
#   curl -fsSL https://raw.githubusercontent.com/LouisLou2/gwire/main/scripts/install.sh | sh
#   curl -fsSL https://raw.githubusercontent.com/LouisLou2/gwire/main/scripts/install.sh | sh -s -- --version 0.1.0
#   curl -fsSL https://raw.githubusercontent.com/LouisLou2/gwire/main/scripts/install.sh | sh -s -- --uninstall
set -eu

REPO="${GWIRE_REPO:-LouisLou2/gwire}"
VERSION="${GWIRE_VERSION:-}"
INSTALL_DIR="${GWIRE_INSTALL_DIR:-$HOME/.local/share/gwire}"
BIN_DIR="${GWIRE_BIN_DIR:-$HOME/.local/bin}"
UNINSTALL=0

while [ "$#" -gt 0 ]; do
  case "$1" in
    --version|-v)
      VERSION="${2:-}"
      shift 2
      ;;
    --uninstall)
      UNINSTALL=1
      shift
      ;;
    *)
      echo "Unknown option: $1" >&2
      exit 1
      ;;
  esac
done

if [ "$UNINSTALL" -eq 1 ]; then
  if [ -z "$INSTALL_DIR" ] || [ "$INSTALL_DIR" = "/" ] || [ "$INSTALL_DIR" = "$HOME" ]; then
    echo "Error: refusing to remove unsafe GWIRE_INSTALL_DIR='$INSTALL_DIR'." >&2
    exit 1
  fi
  rm -rf "$INSTALL_DIR"
  rm -f "${BIN_DIR}/gwire"
  echo "Uninstalled gwire from ${INSTALL_DIR} and removed ${BIN_DIR}/gwire."
  echo "Optional cleanup: rm -rf ~/.config/gwire  (and .gradle/gwire-cache inside Gradle projects)"
  exit 0
fi

need_cmd() {
  if ! command -v "$1" >/dev/null 2>&1; then
    echo "Error: required command '$1' is not installed." >&2
    exit 1
  fi
}

need_cmd curl
need_cmd tar
need_cmd java

JAVA_MAJOR="$(java -version 2>&1 | awk -F '[".]' '/version/ {if ($2 == "1") print $3; else print $2; exit}')"
if [ -z "$JAVA_MAJOR" ] || [ "$JAVA_MAJOR" -lt 21 ] 2>/dev/null; then
  echo "Error: gwire requires JDK 21+ on PATH (detected major version: ${JAVA_MAJOR:-unknown})." >&2
  exit 1
fi

if [ -z "$VERSION" ]; then
  TAG="$(curl -fsSL "https://api.github.com/repos/${REPO}/releases/latest" \
    | sed -n 's/.*"tag_name":[[:space:]]*"\([^"]*\)".*/\1/p' | head -n 1)"
  if [ -z "$TAG" ]; then
    echo "Error: failed to resolve latest release tag from ${REPO}." >&2
    exit 1
  fi
  VERSION="${TAG#v}"
else
  VERSION="${VERSION#v}"
  TAG="v${VERSION}"
fi

ARCHIVE="gwire-${VERSION}.tar.gz"
BASE_URL="https://github.com/${REPO}/releases/download/${TAG}"
TMP_DIR="$(mktemp -d)"
trap 'rm -rf "$TMP_DIR"' EXIT INT TERM

echo "Downloading gwire ${TAG} from ${REPO}..."
curl -fsSL "${BASE_URL}/${ARCHIVE}" -o "${TMP_DIR}/${ARCHIVE}"
curl -fsSL "${BASE_URL}/checksums.txt" -o "${TMP_DIR}/checksums.txt"

EXPECTED="$(awk -v f="$ARCHIVE" '$2 == f {print $1}' "${TMP_DIR}/checksums.txt")"
if [ -z "$EXPECTED" ]; then
  echo "Error: checksum entry for ${ARCHIVE} not found in checksums.txt." >&2
  exit 1
fi

if command -v sha256sum >/dev/null 2>&1; then
  ACTUAL="$(sha256sum "${TMP_DIR}/${ARCHIVE}" | awk '{print $1}')"
elif command -v shasum >/dev/null 2>&1; then
  ACTUAL="$(shasum -a 256 "${TMP_DIR}/${ARCHIVE}" | awk '{print $1}')"
else
  echo "Error: neither sha256sum nor shasum is available to verify archive." >&2
  exit 1
fi

if [ "$EXPECTED" != "$ACTUAL" ]; then
  echo "Error: SHA-256 verification failed for ${ARCHIVE}." >&2
  echo "  expected: ${EXPECTED}" >&2
  echo "  actual:   ${ACTUAL}" >&2
  exit 1
fi

rm -rf "$INSTALL_DIR"
mkdir -p "$INSTALL_DIR" "$BIN_DIR"
tar -xzf "${TMP_DIR}/${ARCHIVE}" -C "$INSTALL_DIR" --strip-components=1
ln -sf "${INSTALL_DIR}/bin/gwire" "${BIN_DIR}/gwire"

echo "Installed gwire ${TAG} to ${INSTALL_DIR} (linked at ${BIN_DIR}/gwire)."
case ":$PATH:" in
  *":${BIN_DIR}:"*) ;;
  *) echo "Note: add ${BIN_DIR} to your PATH to invoke 'gwire' directly." ;;
esac
