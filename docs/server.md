# The server

README "Deploying" has the commands. Read this before you change `deploy/`, the paths the app reads or writes, or the limits.

## Rules for deploying

- **The server's content and images are the real copy.** They are edited in the admin, live in `/srv/site`, and a deploy never touches them. `make push-content` is only for the first fill and refuses to overwrite (`REPLACE=1` moves the old data to `/srv/site-old-<stamp>/`). `content/` and `static/img/` in the repo are for development and that first fill. `make pull-content` is the backup; it writes outside the repo, which must never get drafts or images written on the server.
- The jar is built and tested on the developer's machine (`make deploy`, from a clean `main`; `BRANCH_OK=1` to try another branch). The server has Java, Nginx and certbot, no build tools. A release that doesn't answer `/health` is rolled back.
- Nginx serves `/static/img/` from `/srv/site/static/img/` and passes everything else to the app, so nothing in the jar may live under `public/img/` (a test checks it; the home hero is in `public/images/`).
- Server files are changed in `deploy/` and applied with `make server-setup`, not edited on the server. Nginx's body and rate limits sit a little above the app's: change them together. `deploy/check-live.sh` relies on Nginx letting 6 login attempts through at once, so that the sixth tests the app's limit.
- The app's trash for images moves files between the two writable directories. Under the sandbox they are separate mounts, so such a move must not use `ATOMIC_MOVE`.

## Server security checklist

The app relies on these. `deploy/setup.sh`, `site.service` and `nginx/` implement them (`CONTENT_DIR` is `/srv/site/content`, `STATIC_DIR` `/srv/site/static`); keep them true when changing those files. The secrets are filled in by hand. Rehearsed on 2026-11-29 on Ubuntu 26.04.1 with Nginx 1.28.3 and Java 21: `check-live` passed over IPv4 (also after a reboot) and IPv6; rollback, a ~4.5 MB upload, a pasted image and trashing an entry and images worked under the sandbox; contact mail, admin login with a code and the app refusing a ~2.8 MB save were checked by hand. The IPv6 run was under the temporary name; after the switch `check-live` passed on `eliashauksson.com` over IPv4 and IPv6. Not every unit and file setting below was inspected one by one.

**User and files**
- A system user `site` of its own: no login shell, no sudo, not the account used for SSH.
- The jar and everything else is owned by root and read-only for `site`. It writes only `CONTENT_DIR` and `STATIC_DIR/img/`. Nginx needs only read access to `STATIC_DIR/img/`.

**systemd unit**
- `User=site`, `NoNewPrivileges=yes`, `ProtectSystem=strict`, `ReadWritePaths=` those two directories, `ProtectHome=yes`, `PrivateTmp=yes`, `PrivateDevices=yes`, `ProtectKernelTunables=yes`, `ProtectKernelModules=yes`, `ProtectControlGroups=yes`, `RestrictAddressFamilies=AF_INET AF_INET6 AF_UNIX`, `CapabilityBoundingSet=` (empty), `ProtectProc=invisible`, `ProtectHostname=yes`, `RemoveIPC=yes`, `SystemCallFilter=@system-service` with `SystemCallErrorNumber=EPERM`. Not `MemoryDenyWriteExecute`: the JVM compiles code at runtime. Send a real contact mail and upload an image under the sandbox, since it can break DNS or file access.
- `MemoryMax=`, `TasksMax=` and a `java -Xmx` well below `MemoryMax`, so a flood can't take the machine down. Java 21 (Jetty 12 needs at least 17).
- Secrets in an `EnvironmentFile` owned by root with mode 600: `APP_ENV=production`, `SECRET_KEY`, `MAIL_*` and, to turn the admin on, `ADMIN_PASSWORD` (24+ characters) with `ADMIN_TOTP_SECRET`, or the app won't start. Generate all three fresh for this server (`make totp-secret` on your own machine); reuse none from Flask, development or a demo. Use an app-specific SMTP token, not the mail account's password.
- The clock must be synced (NTP), or one-time codes are refused.

**Nginx**
- TLS only: port 80 only redirects (and serves certificate renewal). `server_tokens off`.
- One address per page: the first `DOMAINS` name is canonical (`@CANONICAL_HOST@`); port 80 and every other name (`www`) answer 301 to it, so search engines don't see each page twice. `check-live` tests the `www` redirect when `www` resolves.
- A default server for unknown names and the bare IP that answers `return 444` (on 443 with `ssl_reject_handshake on`). Only the real host names are proxied.
- `proxy_pass` to `127.0.0.1` with `proxy_set_header Host $host` (cross-site check) and `proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for` (the app trusts the last entry; without it every visitor shares one rate limit). If another proxy or CDN is ever put in front, this has to be redone.
- Keep request buffering on; set `client_header_timeout`, `client_body_timeout` and `send_timeout`.
- `limit_req` site-wide (replaces Flask's global limit; allow a burst, a page loads several files), stricter ones on `/admin/login` and on POSTs to `/contact` and `/de/contact`, and `limit_conn` per client. A client is an IPv4 address or an IPv6 /64, as in the app (`tools/nginx-limits-test.sh` checks it).
- `client_max_body_size`: 100k by default, 3m under `/admin/` (editor saves reach 2.5 MB), 6m on exactly `/admin/media/upload` and `/admin/media/paste`.
- `location ^~ /static/img/` with `alias STATIC_DIR/img/` (trailing slash on both): `autoindex off`, deny dotfiles, and `add_header ... always` for `X-Content-Type-Options: nosniff`, `Content-Security-Policy: default-src 'none'; sandbox` and `Strict-Transport-Security`, since these files don't pass through the app. Elsewhere don't add headers the app already sends.

**Machine**
- Firewall: only SSH, 80 and 443. The app's port is never reachable from outside.
- SSH with keys only, no root password login. Automatic security updates (Java and Nginx included).

**Repository** (it is public): never commit secrets, or drafts and images written on the server.

**Check on the live server:** no version in any `Server` header or error page; the bare IP gets nothing; an image under `/static/img/` has the three headers; a forged `X-Forwarded-For` doesn't escape the limits; the app's port is closed from outside; a 3 MB editor save is refused by the app, not Nginx, and a 5 MB photo uploads; admin login works with a code.

**Accepted risks:** uploaded images are public at once at guessable addresses, also those of drafts, so don't upload secret pictures. Admin sessions can't be revoked one at a time (change `SECRET_KEY`, the password or the TOTP secret to end all). A flood can use up the contact form's global send limit and block real messages for a while. Used one-time codes and rate limits are forgotten on restart.
