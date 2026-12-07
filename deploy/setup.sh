#!/usr/bin/env bash
# Sets up an Ubuntu server for the site. Safe to run again: it updates what the
# repo owns and never touches content, images or an existing env file.
#
# Run from your machine with `make server-setup`, or on the server:
#   sudo bash setup.sh --domains "example.com www.example.com" [--cert-name example.com]
# The first domain is the canonical one: the others redirect to it. The
# certificate name defaults to it too.

set -euo pipefail

SOURCE_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
JAVA_PACKAGE=openjdk-21-jre-headless
ENV_FILE=/etc/site/site.env
ACME_ROOT=/var/www/letsencrypt

die() {
  echo "Error: $*" >&2
  exit 1
}

section() {
  printf '\n== %s ==\n' "$1"
}

domains=""
cert_name=""
while [[ $# -gt 0 ]]; do
  case $1 in
    --domains) domains="${2:-}"; shift 2 ;;
    --cert-name) cert_name="${2:-}"; shift 2 ;;
    *) die "unknown argument: $1" ;;
  esac
done

# --- Checks, all before anything is changed ---------------------------------

[[ $EUID -eq 0 ]] || die "run with sudo"

read -r -a domain_list <<<"$domains"
[[ ${#domain_list[@]} -gt 0 ]] || die 'name the host names: --domains "example.com www.example.com"'
cert_name="${cert_name:-${domain_list[0]}}"
# They end up in the Nginx config.
for name in "${domain_list[@]}" "$cert_name"; do
  [[ $name =~ ^[a-z0-9]([a-z0-9.-]*[a-z0-9])?$ ]] || die "not a host name: $name"
done

# This script turns off root and password logins over SSH. Make sure that
# can't lock you out.
admin_user="${SUDO_USER:-}"
[[ -n $admin_user && $admin_user != root ]] ||
  die "run with sudo from your own user, not as root: root SSH logins get turned off"
admin_home="$(getent passwd "$admin_user" | cut -d: -f6)"
[[ -s $admin_home/.ssh/authorized_keys ]] ||
  die "$admin_user has no SSH key in $admin_home/.ssh/authorized_keys; add one first, password logins get turned off"

# --- Packages ----------------------------------------------------------------

section "Packages"
apt-get update
apt-cache show "$JAVA_PACKAGE" >/dev/null 2>&1 ||
  die "$JAVA_PACKAGE isn't available here; set JAVA_PACKAGE in setup.sh to a newer one, such as openjdk-25-jre-headless"
DEBIAN_FRONTEND=noninteractive apt-get install -y \
  "$JAVA_PACKAGE" nginx certbot ufw unattended-upgrades needrestart curl openssl openssh-server rsync

# --- User and directories ----------------------------------------------------

section "User and directories"
if ! id site >/dev/null 2>&1; then
  useradd --system --user-group --no-create-home --home-dir /nonexistent \
    --shell /usr/sbin/nologin site
fi
# Read access to the content, for `make pull-content`. Takes effect at the next
# login.
usermod --append --groups site "$admin_user"

install -d -o root -g root -m 755 /opt/site /opt/site/releases /srv/site /srv/site/static "$ACME_ROOT"
# The only two directories the app writes. Drafts live in content/, so other
# users can't read it; Nginx reads static/img/.
install -d -o site -g site -m 750 /srv/site/content
install -d -o site -g site -m 755 /srv/site/static/img

# --- Secrets -----------------------------------------------------------------

section "Environment file"
install -d -o root -g root -m 755 /etc/site
if [[ -e $ENV_FILE ]]; then
  echo "Keeping $ENV_FILE"
else
  secret="$(openssl rand -hex 32)"
  (
    umask 077
    # Through stdin, so the secret never shows in the process list.
    while IFS= read -r line; do
      [[ $line == SECRET_KEY= ]] && line="SECRET_KEY=$secret"
      printf '%s\n' "$line"
    done <"$SOURCE_DIR/site.env.example" >"$ENV_FILE"
  )
  echo "Created $ENV_FILE. Fill in the admin and mail settings."
fi
chown root:root "$ENV_FILE"
chmod 600 "$ENV_FILE"

# --- Service -----------------------------------------------------------------

section "Service"
install -o root -g root -m 644 "$SOURCE_DIR/site.service" /etc/systemd/system/site.service
install -o root -g root -m 755 "$SOURCE_DIR/install-release.sh" /usr/local/sbin/site-install-release
install -o root -g root -m 755 "$SOURCE_DIR/import-content.sh" /usr/local/sbin/site-import-content
systemctl daemon-reload
systemctl enable site.service
if [[ -e /opt/site/site.jar ]]; then
  systemctl restart site.service
else
  echo "No release yet; \`make deploy\` starts the service."
fi

# --- Nginx -------------------------------------------------------------------

section "Nginx"

# Fills in the host names and installs a site config.
render() {
  sed -e "s/@SERVER_NAMES@/${domain_list[*]}/g" -e "s/@CERT_NAME@/$cert_name/g" \
    -e "s/@CANONICAL_HOST@/${domain_list[0]}/g" \
    "$SOURCE_DIR/nginx/$1" >"/etc/nginx/conf.d/$2"
  chmod 644 "/etc/nginx/conf.d/$2"
}

install -o root -g root -m 644 "$SOURCE_DIR/nginx/limits.conf" /etc/nginx/conf.d/site-limits.conf
install -o root -g root -m 644 "$SOURCE_DIR/nginx/default.conf" /etc/nginx/conf.d/site-default.conf
install -d -o root -g root -m 755 /etc/nginx/snippets
install -o root -g root -m 644 "$SOURCE_DIR/nginx/proxy.conf" /etc/nginx/snippets/site-proxy.conf
rm -f /etc/nginx/sites-enabled/default
render http-site.conf site-http.conf

have_cert=0
if [[ -e /etc/letsencrypt/live/$cert_name/fullchain.pem ]]; then
  have_cert=1
  render https-site.conf site-https.conf
else
  rm -f /etc/nginx/conf.d/site-https.conf
fi

install -d -o root -g root -m 755 /etc/letsencrypt/renewal-hooks/deploy
printf '#!/bin/sh\nsystemctl reload nginx\n' >/etc/letsencrypt/renewal-hooks/deploy/reload-nginx
chmod 755 /etc/letsencrypt/renewal-hooks/deploy/reload-nginx

nginx -t
systemctl enable nginx
systemctl reload-or-restart nginx

# --- Firewall and SSH --------------------------------------------------------

section "Firewall"
# Where sshd really listens, so another port isn't shut out.
mkdir -p /run/sshd
ssh_ports="$(sshd -T | awk '$1 == "port" {print $2}')"
[[ -n $ssh_ports ]] || die "can't tell which port SSH listens on"
ufw default deny incoming
ufw default allow outgoing
for port in $ssh_ports; do
  ufw allow "$port/tcp"
done
ufw allow 80/tcp
ufw allow 443/tcp
ufw --force enable
ufw status verbose

section "SSH"
# sshd uses the first value it reads, so this must sort before other drop-ins
# such as cloud-init's.
cat >/etc/ssh/sshd_config.d/10-site.conf <<'SSHD'
PasswordAuthentication no
KbdInteractiveAuthentication no
PermitRootLogin no
SSHD
sshd -t
# Read once: `grep -q` stopping early in a pipe from sshd would fail under pipefail.
effective="$(sshd -T)"
for setting in "passwordauthentication no" "kbdinteractiveauthentication no" "permitrootlogin no"; do
  grep -qx "$setting" <<<"$effective" || die "SSH still doesn't have '$setting'; check /etc/ssh"
done
systemctl try-reload-or-restart ssh
echo "Keys only, no root login. Check that you can log in from a second terminal before closing this one."

# --- Updates and clock -------------------------------------------------------

section "Automatic updates"
cat >/etc/apt/apt.conf.d/20auto-upgrades <<'APT'
APT::Periodic::Update-Package-Lists "1";
APT::Periodic::Unattended-Upgrade "1";
APT
# Restart services after library updates, or the running Java and Nginx would
# keep the old, flawed code.
install -d -o root -g root -m 755 /etc/needrestart/conf.d
# shellcheck disable=SC2016 # Perl, not shell.
echo '$nrconf{restart} = "a";' >/etc/needrestart/conf.d/50-site.conf
systemctl enable --now unattended-upgrades

section "Clock"
timedatectl set-ntp true || true
if [[ "$(timedatectl show -p NTPSynchronized --value)" == yes ]]; then
  echo "The clock is synced."
else
  echo "WARNING: the clock isn't synced (yet). One-time codes are refused if it is off: check \`timedatectl\`."
fi

# --- What's left -------------------------------------------------------------

section "Done"
if [[ $have_cert -eq 0 ]]; then
  printf 'No certificate named %s yet, so the site is not served over HTTPS.\n' "$cert_name"
  printf 'With DNS pointing here, get one and then run this setup again:\n\n'
  printf '  sudo certbot certonly --webroot -w %s --cert-name %s' "$ACME_ROOT" "$cert_name"
  printf ' -d %s' "${domain_list[@]}"
  printf '\n\n'
fi
echo "Secrets: sudo nano $ENV_FILE (then: sudo systemctl restart site)"
echo "Logs:    sudo journalctl -u site -f"
