#!/usr/bin/env bash
# Menyimpan file log CI sebagai lampiran Release DRAFT "ci-log-2" (hanya terlihat oleh pemilik repo).
# GitHub membatasi 1.000 lampiran per rilis; bila penuh, naikkan angkanya (yang lama boleh dihapus).
# Pemakaian: upload-ci-log.sh <awalan-nama> <file>...
set -uo pipefail
PREFIX="$1"
shift
REPO="$GITHUB_REPOSITORY"
ID="$(gh api "repos/$REPO/releases?per_page=100" --jq '[.[] | select(.draft and .name == "ci-log-2") | .id][0] // empty' 2>/dev/null)"
if [ -z "$ID" ]; then
  ID="$(gh api -X POST "repos/$REPO/releases" -f tag_name=ci-log-2 -f name=ci-log-2 -F draft=true \
    -f body='Log CI otomatis untuk membaca kesalahan build/tes. Aman dihapus.' --jq .id)"
fi
[ -n "$ID" ] || { echo "::warning::Draft release ci-log tidak dapat dibuat"; exit 0; }
for f in "$@"; do
  [ -s "$f" ] || continue
  NAME="$PREFIX-$(basename "$f")"
  OLD="$(gh api "repos/$REPO/releases/$ID/assets?per_page=100" --jq ".[] | select(.name == \"$NAME\") | .id" 2>/dev/null)"
  if [ -n "$OLD" ]; then gh api -X DELETE "repos/$REPO/releases/assets/$OLD" > /dev/null 2>&1 || true; fi
  TYPE="text/plain"
  case "$f" in *.png) TYPE="image/png" ;; esac
  if gh api -X POST "https://uploads.github.com/repos/$REPO/releases/$ID/assets?name=$NAME" \
    -H "Content-Type: $TYPE" --input "$f" > /dev/null; then
    echo "Diunggah: $NAME"
  else
    echo "::warning::Gagal mengunggah $NAME"
  fi
done
exit 0
