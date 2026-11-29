#!/usr/bin/env bash
# Installed on the server as /usr/local/sbin/site-install-release.
#   sudo site-install-release <jar> <commit>   install a jar and switch to it
#   sudo site-install-release --rollback       switch back to the one before
# If the new release doesn't answer /health, the one before is restored.

set -euo pipefail

ROOT=/opt/site
RELEASES=$ROOT/releases
CURRENT=$ROOT/site.jar
# Holds the path of the release that ran before the current one.
PREVIOUS=$ROOT/previous
HEALTH_URL=http://127.0.0.1:3000/health
HEALTH_SECONDS=60
KEEP=5

die() {
  echo "Error: $*" >&2
  exit 1
}

# Points the service at a jar in one step and restarts it.
switch_to() {
  ln -sfn "$1" "$CURRENT.new"
  mv -T "$CURRENT.new" "$CURRENT"
  systemctl restart site.service
}

healthy() {
  local deadline=$((SECONDS + HEALTH_SECONDS))
  while ((SECONDS < deadline)); do
    if systemctl is-active --quiet site.service &&
      [[ "$(curl -fsS --max-time 3 "$HEALTH_URL" 2>/dev/null)" == ok ]]; then
      return 0
    fi
    sleep 1
  done
  return 1
}

# Switches to a release, going back to the old one if it doesn't come up.
activate() {
  local release=$1 old=""
  if [[ -L $CURRENT ]]; then
    old="$(readlink "$CURRENT")"
  fi

  if switch_to "$release" && healthy; then
    [[ -z $old || $old == "$release" ]] || echo "$old" >"$PREVIOUS"
    echo "Running $(basename "$release")"
    return 0
  fi

  echo "Error: $(basename "$release") didn't come up. Last log lines:" >&2
  journalctl -u site.service -n 50 --no-pager >&2
  if [[ -n $old && -e $old ]]; then
    echo "Restoring $(basename "$old")" >&2
    if switch_to "$old" && healthy; then
      echo "Restored." >&2
    else
      echo "Error: the old release didn't come up either." >&2
    fi
  fi
  return 1
}

# Keeps the newest releases, and always the current and previous ones. The
# names start with a timestamp, so they sort by age.
prune() {
  local current previous release
  current="$(readlink "$CURRENT")"
  previous="$(cat "$PREVIOUS" 2>/dev/null || true)"
  find "$RELEASES" -name 'site-*.jar' | sort -r | tail -n +$((KEEP + 1)) |
    while IFS= read -r release; do
      [[ $release == "$current" || $release == "$previous" ]] || rm -- "$release"
    done
}

[[ $EUID -eq 0 ]] || die "run with sudo"

if [[ ${1:-} == --rollback ]]; then
  [[ -s $PREVIOUS ]] || die "there is no earlier release"
  previous="$(cat "$PREVIOUS")"
  [[ -e $previous ]] || die "the earlier release is gone: $previous"
  activate "$previous"
  exit
fi

[[ $# -eq 2 ]] || die "usage: site-install-release <jar> <commit> | --rollback"
jar=$1
commit=$2
[[ -f $jar ]] || die "no such file: $jar"
[[ $commit =~ ^[0-9a-f]{7,40}$ ]] || die "not a commit id: $commit"

release="$RELEASES/site-$(date -u +%Y%m%dT%H%M%SZ)-$commit.jar"
install -o root -g root -m 644 "$jar" "$release"
activate "$release"
prune
