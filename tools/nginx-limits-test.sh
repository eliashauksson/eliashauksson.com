#!/usr/bin/env bash
# Tests who deploy/nginx/limits.conf counts as one client. A local Nginx uses the
# real file, and takes each visitor's address from a header, so that one machine
# can play many. It listens on a socket file, not a port, so that several runs
# don't clash. Takes a few seconds.
set -euo pipefail

limits=$(cd "$(dirname "$0")/.." && pwd)/deploy/nginx/limits.conf
PATH=$PATH:/usr/sbin
work=$(mktemp -d)
trap '[[ ! -s $work/pid ]] || kill "$(cat "$work/pid")"; rm -rf "$work"' EXIT
failed=0

mkdir "$work/root"
echo ok >"$work/root/index.html"
chmod -R a+rX "$work"
cat >"$work/nginx.conf" <<CONF
pid $work/pid;
error_log $work/error.log;
events {}
http {
    access_log off;
    client_body_temp_path $work/body;
    proxy_temp_path $work/proxy;
    fastcgi_temp_path $work/fastcgi;
    uwsgi_temp_path $work/uwsgi;
    scgi_temp_path $work/scgi;
    set_real_ip_from unix:;
    real_ip_header X-Test-Address;
    include $limits;
    server {
        listen unix:$work/socket;
        root $work/root;
        location / { limit_req zone=client_requests burst=40 nodelay; }
        location = /login { limit_req zone=login burst=5 nodelay; }
        location = /contact { limit_req zone=contact burst=3 nodelay; }
    }
}
CONF
nginx -c "$work/nginx.conf" -e "$work/error.log" || { cat "$work/error.log"; exit 1; }

# How many of the requests, one from each address on stdin, are let through:
#   passed <path> [curl option...]
passed() {
  local path=$1 address
  shift
  while read -r address; do
    echo "$address"
  done | xargs -I{} -P 8 curl -s --unix-socket "$work/socket" --noproxy localhost -o /dev/null -w '%{http_code}\n' \
    --max-time 10 -H "X-Test-Address: {}" "$@" "http://localhost$path" |
    awk '$1 == 000 { exit 1 } $1 != 429 { n++ } END { print n + 0 }'
}

# addresses <count> <printf format>
addresses() {
  local i
  for ((i = 1; i <= $1; i++)); do
    # shellcheck disable=SC2059 # The format is the point.
    printf "$2\n" "$i"
  done
}

check() { # check <name> <low> <high> <actual>
  if (($2 <= $4 && $4 <= $3)); then
    echo "ok      $1"
  else
    echo "FAILED  $1: $4 got through, expected $2 to $3"
    failed=1
  fi
}

# The login and contact zones refill so slowly (every 12 and 10 seconds) that at
# most one more gets through than the burst and the first: 6 and 4.
check "logins from one IPv6 /64 are one client" 6 7 \
  "$(addresses 20 '2001:db8:1:1::%x' | passed /login -d a=1)"
check "contact mails from one IPv6 /64 are one client" 4 5 \
  "$(addresses 20 '2001:db8:1:2::%x' | passed /contact -d a=1)"
check "each IPv6 /64 is a client of its own" 20 20 \
  "$(addresses 20 '2001:db8:2:%x::1' | passed /login -d a=1)"
check "each IPv4 address is a client of its own" 20 20 \
  "$(addresses 20 '198.51.100.%d' | passed /login -d a=1)"
check "one IPv4 address is one client" 6 7 \
  "$(addresses 20 '203.0.113.7' | passed /login -d a=1)"
check "reading the login page isn't counted" 20 20 \
  "$(addresses 20 '2001:db8:1:3::%x' | passed /login)"
# 41 at once, then 10 a second: the time the requests take isn't fixed.
check "all requests from one IPv6 /64 are one client" 41 180 \
  "$(addresses 200 '2001:db8:1:4::%x' | passed /)"

exit $failed
