#!/usr/bin/env bash
# Checks a running server from outside, as in the security checklist.
#   deploy/check-live.sh <https://host> <server address> [image path]
# Requests go to the given address, so this works before DNS points there.
#
# It sends wrong admin logins, which show in the log and use up your login
# limit: wait a minute before logging in. It can run about twice an hour.

set -euo pipefail

url=${1:-}
address=${2:-}
image=${3:-/static/img/projects/garmin-claude-coach/today.png}

[[ $url =~ ^https://([a-z0-9.-]+)/?$ && -n $address ]] || {
  echo "usage: check-live.sh https://host server-address [/static/img/...]" >&2
  exit 2
}
host=${BASH_REMATCH[1]}
url=https://$host
# Brackets for IPv6.
ip_in_url=$address
[[ $address != *:* ]] || ip_in_url="[$address]"

work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT

fail() {
  echo "FAIL: $*" >&2
  exit 1
}

pass() {
  echo "ok    $*"
}

# curl against the address under test; headers and body are left in $work.
# Prints the status code.
request() {
  curl -sS --max-time 20 \
    --resolve "$host:443:$address" --resolve "$host:80:$address" \
    -o "$work/body" -D "$work/headers" -w '%{http_code}' "$@"
}

header() {
  { grep -i "^$1:" "$work/headers" || true; } | head -n 1 | cut -d: -f2- | tr -d '\r' | sed 's/^ *//'
}

# Nginx may name itself, but no version.
no_version() {
  local server
  server="$(header server)"
  [[ -z $server || $server == nginx ]] || fail "$1: the Server header says '$server'"
  ! grep -qiE '(nginx|jetty|java)[/ ]\(?[0-9]' "$work/body" || fail "$1: the page shows a version"
}

status="$(request "$url/home")"
[[ $status == 200 ]] || fail "/home answered $status"
no_version /home
[[ -n "$(header strict-transport-security)" ]] || fail "no HSTS: is APP_ENV=production set?"
pass "the site answers, with HSTS and no version"

status="$(request "$url/does-not-exist")"
[[ $status == 404 ]] || fail "a missing page answered $status"
no_version "404 page"
status="$(request "$url/static/img/does-not-exist.png")"
[[ $status == 404 ]] || fail "a missing image answered $status"
no_version "missing image"
pass "error pages show no version"

status="$(request "$url$image")"
[[ $status == 200 ]] || fail "$image answered $status; name an image that exists (IMAGE=...)"
no_version "$image"
[[ "$(header x-content-type-options)" == nosniff ]] || fail "$image lacks nosniff"
[[ "$(header content-security-policy)" == "default-src 'none'; sandbox" ]] || fail "$image lacks its CSP"
[[ -n "$(header strict-transport-security)" ]] || fail "$image lacks HSTS"
pass "images have the three headers"

status="$(request "http://$host/home")"
[[ $status == 301 && "$(header location)" == "$url/home" ]] ||
  fail "port 80 answered $status instead of redirecting to HTTPS"
pass "port 80 only redirects"

# Each page has one address: www redirects to the canonical name.
if [[ $host != www.* ]] && getent hosts "www.$host" >/dev/null; then
  status="$(curl -sS --max-time 20 --resolve "www.$host:443:$address" \
    -o /dev/null -D "$work/headers" -w '%{http_code}' "https://www.$host/home")"
  [[ $status == 301 && "$(header location)" == "$url/home" ]] ||
    fail "https://www.$host/home answered $status instead of redirecting to $url/home"
  pass "www redirects to $host"
fi

# 52 is an empty reply (return 444), 35 a refused TLS handshake. A timeout or
# a refused connection would prove nothing.
code=0
curl -s --max-time 10 -o /dev/null "http://$ip_in_url/" || code=$?
[[ $code -eq 52 ]] || fail "http://$ip_in_url/ should get an empty reply (curl exit 52), got exit $code"
code=0
curl -sk --max-time 10 -o /dev/null "https://$ip_in_url/" || code=$?
[[ $code -eq 35 ]] || fail "https://$ip_in_url/ should refuse the handshake (curl exit 35), got exit $code"
pass "the bare address gets nothing"

# 7 is refused, 28 timed out.
code=0
curl -s --max-time 10 -o /dev/null "http://$ip_in_url:3000/health" || code=$?
[[ $code -eq 7 || $code -eq 28 ]] || fail "port 3000 is reachable (curl exit $code)"
pass "the app's port is closed"

head -c 200000 /dev/zero | tr '\0' a >"$work/large"
status="$(request --data-binary "@$work/large" "$url/contact")"
[[ $status == 413 ]] || fail "a 200 KB contact form answered $status instead of 413"
no_version "Nginx's 413"
pass "Nginx refuses a large body"

# The sixth attempt gets past Nginx, so the 429 must be the app's own, which
# has Cache-Control: no-store. If the app believed the forged addresses, each
# attempt would look like a new visitor.
for attempt in 1 2 3 4 5 6 7 8; do
  status="$(request -H "X-Forwarded-For: 203.0.113.$attempt" \
    --data 'password=check-live' "$url/admin/login")"
  [[ $status != 404 ]] || fail "/admin/login is a 404: the admin is off"
  if ((attempt <= 5)); then
    [[ $status != 429 ]] || fail "login attempt $attempt was already limited; wait an hour and run again"
  else
    [[ $status == 429 ]] || fail "login attempt $attempt answered $status: forged addresses escape the limit"
  fi
  if ((attempt == 6)); then
    [[ "$(header cache-control)" == no-store ]] ||
      fail "the sixth attempt was refused by Nginx, not the app, so the app's limit wasn't tested"
  fi
done
pass "a forged X-Forwarded-For doesn't escape the login limit"

cat <<'MANUAL'

All automated checks passed. Check these by hand:
  - An editor save of about 2.8 MB of text is refused by the app (its own 413), not by Nginx.
  - A 5 MB photo uploads, pasting an image in the editor works, and so does trashing an image.
  - Admin login works with a one-time code.
  - A contact form message arrives.
MANUAL
