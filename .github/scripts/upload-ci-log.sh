#!/usr/bin/env bash
# Menyimpan file log CI sebagai lampiran Release DRAFT "ci-log-N" (hanya terlihat oleh pemilik repo).
# GitHub membatasi 1.000 lampiran per rilis, jadi draft berikutnya dibuat sendiri bila yang terakhir hampir penuh.
# Draft yang lama boleh dihapus.
# Pemakaian: upload-ci-log.sh <awalan-nama> <file>...
set -uo pipefail
PREFIX="$1"
shift
REPO="$GITHUB_REPOSITORY"
PENUH=700 # tiga perangkat mengunggah bersamaan, masing-masing sampai puluhan gambar
read -r ID NOMOR JUMLAH <<< "$(gh api "repos/$REPO/releases?per_page=100" --jq '
  [.[] | select(.draft and (.name | test("^ci-log(-[0-9]+)?$")))
       | {id, n: (.name | ltrimstr("ci-log") | ltrimstr("-") | if . == "" then 1 else tonumber end), isi: (.assets | length)}]
  | sort_by(.n, .id) | last // empty | "\(.id) \(.n) \(.isi)"' 2>/dev/null)"
if [ -z "${ID:-}" ] || [ "${JUMLAH:-0}" -ge "$PENUH" ]; then
  NAMA="ci-log-$(( ${NOMOR:-0} + 1 ))"
  ID="$(gh api -X POST "repos/$REPO/releases" -f tag_name="$NAMA" -f name="$NAMA" -F draft=true \
    -f body='Log CI otomatis untuk membaca kesalahan build/tes. Aman dihapus.' --jq .id)"
fi
[ -n "$ID" ] || { echo "::warning::Draft release ci-log tidak dapat dibuat"; exit 0; }
for f in "$@"; do
  [ -s "$f" ] || continue
  NAME="$PREFIX-$(basename "$f")"
  OLD="$(gh api --paginate "repos/$REPO/releases/$ID/assets?per_page=100" --jq ".[] | select(.name == \"$NAME\") | .id" 2>/dev/null)"
  for lama in $OLD; do gh api -X DELETE "repos/$REPO/releases/assets/$lama" > /dev/null 2>&1 || true; done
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
