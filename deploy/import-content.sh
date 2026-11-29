#!/usr/bin/env bash
# Installed on the server as /usr/local/sbin/site-import-content.
#   sudo site-import-content <dir> [--replace]
# Fills the server's content and images from <dir>/content and <dir>/static/img.
# This is for the first setup: afterwards the server's copy is the real one, so
# it refuses to touch existing data without --replace, which moves that aside.

set -euo pipefail

DATA=/srv/site
CONTENT=$DATA/content
IMAGES=$DATA/static/img

die() {
  echo "Error: $*" >&2
  exit 1
}

[[ $EUID -eq 0 ]] || die "run with sudo"
source_dir=${1:-}
replace=0
case ${2:-} in
  "") ;;
  --replace) replace=1 ;;
  *) die "unknown argument: $2" ;;
esac
[[ -d $source_dir/content && -d $source_dir/static/img ]] ||
  die "usage: site-import-content <dir with content/ and static/img/> [--replace]"
# A link could make a file from elsewhere on this machine public.
[[ -z "$(find "$source_dir/content" "$source_dir/static/img" ! -type f ! -type d -print -quit)" ]] ||
  die "the source may only hold plain files and directories"

has_files() {
  [[ -n "$(find "$CONTENT" "$IMAGES" ! -type d -print -quit)" ]]
}

if has_files && [[ $replace -eq 0 ]]; then
  die "the server already has content or images, and changes made there exist nowhere else. --replace moves them aside."
fi

# Nothing may be saved while the files are being swapped.
if systemctl is-active --quiet site.service; then
  systemctl stop site.service
  trap 'systemctl start site.service' EXIT
fi

if has_files; then
  old="$DATA-old-$(date -u +%Y%m%dT%H%M%SZ)"
  # Root only: it holds drafts.
  install -d -o root -g root -m 700 "$old"
  mv -T "$CONTENT" "$old/content"
  mv -T "$IMAGES" "$old/img"
  echo "Moved the old data to $old"
fi

install -d -o site -g site -m 750 "$CONTENT"
install -d -o site -g site -m 755 "$IMAGES"
cp -R "$source_dir/content/." "$CONTENT/"
cp -R "$source_dir/static/img/." "$IMAGES/"
chown -R site:site "$CONTENT" "$IMAGES"
# The staging directory may have been private; Nginx must be able to read the
# images. content/ itself stays closed to others.
chmod -R u=rwX,go=rX "$CONTENT" "$IMAGES"
chmod 750 "$CONTENT"
echo "Imported."
