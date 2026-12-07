# eliashauksson.com — project guide for Claude Code

Personal website of Elías Hauksson, electrical engineering student. Written in **Clojure (server) + ClojureScript (browser)**, rewritten from Flask/Python one feature at a time.

## Migration status

The rewrite is finished and merged into `master`. Production (eliashauksson.com) has run it since 2026-11-29; the old Flask server no longer exists. The Flask code is tagged `flask-final` and readable with `git show flask-final:<path>` (e.g. `flask-final:app/routes.py`, `flask-final:static/html/contact.html`).

| # | Step | Status |
|---|---|---|
| 1 | Minimal base: server, home page, tests, lint/format, CI | ✅ done |
| 2 | i18n: EN/DE routes (`/de/...`), `resources/translations/*.json`, language switch | ✅ done |
| 3 | About page + Markdown renderer as shared `.cljc` (tested on clj and cljs) | ✅ done |
| 4 | Projects + logbook from `content/` (frontmatter, drafts, sort, language fallback) | ✅ done |
| 5 | Error pages (404/500), localized, with exception logging | ✅ done |
| 6 | Contact form (validation, honeypot, timing, entropy, disposable domains, rate limits, abuse hardening, SMTP) | ✅ done |
| 7 | Admin, in four parts: | ✅ done |
| 7a | Admin auth: login, signed session cookie, CSRF, login limit, dashboard | ✅ done |
| 7b | Admin editor without JavaScript (list, create, edit, preview, delete) | ✅ done |
| 7c | Live Markdown preview in cljs | ✅ done |
| 7d | Media manager (upload, search, rename, trash, editor image picker) | ✅ done |
| 8 | Deploy: uberjar + systemd + Nginx on a new Ubuntu 26.04 server, in four parts: | ✅ done |
| 8a | Deploy files in `deploy/`, `make` targets, live checks | ✅ done |
| 8b | Rehearsal on the new server under a temporary name | ✅ done |
| 8c | Before the switch: dependency check, certificate (Flask's content and URL comparison dropped) | ✅ done |
| 8d | Switch DNS, check live, merge to `master` | ✅ done |
| 9 | Search engines, in six parts: | ✅ done (not yet deployed) |
| 9a | `www` redirects to the canonical name (Nginx) | ✅ done |
| 9b | Canonical link, `hreflang` alternates, meta descriptions | ✅ done |
| 9c | Open Graph tags | ✅ done |
| 9d | `robots.txt` and `sitemap.xml` | ✅ done |
| 9e | Favicon | ✅ done |
| 9f | Structured data (JSON-LD) on the home page | ✅ done |

### Deploying (step 8)

README "Deploying" has the commands. Rules to keep:
- **The server's content and images are the real copy.** They are edited in the admin, live in `/srv/site`, and a deploy never touches them. `make push-content` is only for the first fill and refuses to overwrite (`REPLACE=1` moves the old data to `/srv/site-old-<stamp>/`). `content/` and `static/img/` in the repo are for development and that first fill. `make pull-content` is the backup; it writes outside the repo, which must never get drafts or images written on the server.
- The jar is built and tested on the developer's machine (`make deploy`, from a clean `master`; `BRANCH_OK=1` to try another branch). The server has Java, Nginx and certbot, no build tools. A release that doesn't answer `/health` is rolled back.
- Nginx serves `/static/img/` from `/srv/site/static/img/` and passes everything else to the app, so nothing in the jar may live under `resources/public/img/` (a test checks it; the home hero is in `public/images/`).
- Server files are changed in `deploy/` and applied with `make server-setup`, not edited on the server. Nginx's body and rate limits sit a little above the app's: change them together. `deploy/check-live.sh` relies on Nginx letting 6 login attempts through at once, so that the sixth tests the app's limit.
- The app's trash for images moves files between the two writable directories. Under the sandbox they are separate mounts, so such a move must not use `ATOMIC_MOVE`.

**How the switch went:** the old server was gone before it, so none of Flask's live content was taken over and there was nothing to compare URLs with or keep as a way back. The server was filled from this branch's `content/` and `static/img/`. The Dynamo Buffer project and logbook entry, which are only in `flask-final`, were deliberately not restored.

**Dev tool advisories (OSV, 2026-11-29, not fixed):** none in the runtime tree, but some in test, lint, build, npm and shadow-cljs dependencies, most of them in shadow-cljs's Undertow (its dev server). Whether `make watch` is reachable from the network hasn't been checked.

### Server security checklist

The app relies on these. `deploy/setup.sh`, `site.service` and `nginx/` implement them (`CONTENT_DIR` is `/srv/site/content`, `STATIC_DIR` `/srv/site/static`); keep them true when changing those files. The secrets are filled in by hand. Rehearsed on 2026-11-29 on Ubuntu 26.04.1 with Nginx 1.28.3 and Java 21: `check-live` passed over IPv4 (also after a reboot) and IPv6; rollback, a ~4.5 MB upload, a pasted image and trashing an entry and images worked under the sandbox; contact mail, admin login with a code and the app refusing a ~2.8 MB save were checked by hand. The IPv6 run was under the temporary name; after the switch `check-live` passed on `eliashauksson.com` over IPv4 and IPv6. Not every unit and file setting below was inspected one by one.

**User and files**
- A system user `site` of its own: no login shell, no sudo, not the account used for SSH.
- The jar and everything else is owned by root and read-only for `site`. It writes only `CONTENT_DIR` and `STATIC_DIR/img/`. Nginx needs only read access to `STATIC_DIR/img/`.

**systemd unit**
- `User=site`, `NoNewPrivileges=yes`, `ProtectSystem=strict`, `ReadWritePaths=` those two directories, `ProtectHome=yes`, `PrivateTmp=yes`, `PrivateDevices=yes`, `ProtectKernelTunables=yes`, `ProtectKernelModules=yes`, `ProtectControlGroups=yes`, `RestrictAddressFamilies=AF_INET AF_INET6 AF_UNIX`, `CapabilityBoundingSet=` (empty). Not `MemoryDenyWriteExecute`: the JVM compiles code at runtime. Send a real contact mail and upload an image under the sandbox, since it can break DNS or file access.
- `MemoryMax=`, `TasksMax=` and a `java -Xmx` well below `MemoryMax`, so a flood can't take the machine down. Java 21 (Jetty 12 needs at least 17).
- Secrets in an `EnvironmentFile` owned by root with mode 600: `APP_ENV=production`, `SECRET_KEY`, `MAIL_*` and, to turn the admin on, `ADMIN_PASSWORD` (24+ characters) with `ADMIN_TOTP_SECRET`, or the app won't start. Generate all three fresh for this server (`make totp-secret` on your own machine); reuse none from Flask, development or a demo. Use an app-specific SMTP token, not the mail account's password.
- The clock must be synced (NTP), or one-time codes are refused.

**Nginx**
- TLS only: port 80 only redirects (and serves certificate renewal). `server_tokens off`.
- One address per page: the first `DOMAINS` name is canonical (`@CANONICAL_HOST@`); port 80 and every other name (`www`) answer 301 to it, so search engines don't see each page twice. `check-live` tests the `www` redirect when `www` resolves.
- A default server for unknown names and the bare IP that answers `return 444` (on 443 with `ssl_reject_handshake on`). Only the real host names are proxied.
- `proxy_pass` to `127.0.0.1` with `proxy_set_header Host $host` (cross-site check) and `proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for` (the app trusts the last entry; without it every visitor shares one rate limit). If another proxy or CDN is ever put in front, this has to be redone.
- Keep request buffering on; set `client_header_timeout`, `client_body_timeout` and `send_timeout`.
- `limit_req` site-wide (replaces Flask's global limit; allow a burst, a page loads several files), stricter ones on `/admin/login` and on POSTs to `/contact` and `/de/contact`, and `limit_conn` per address.
- `client_max_body_size`: 100k by default, 3m under `/admin/` (editor saves reach 2.5 MB), 6m on exactly `/admin/media/upload` and `/admin/media/paste`.
- `location ^~ /static/img/` with `alias STATIC_DIR/img/` (trailing slash on both): `autoindex off`, deny dotfiles, and `add_header ... always` for `X-Content-Type-Options: nosniff`, `Content-Security-Policy: default-src 'none'; sandbox` and `Strict-Transport-Security`, since these files don't pass through the app. Elsewhere don't add headers the app already sends.

**Machine**
- Firewall: only SSH, 80 and 443. The app's port is never reachable from outside.
- SSH with keys only, no root password login. Automatic security updates (Java and Nginx included).

**Repository** (it is public): never commit secrets, or drafts and images written on the server.

**Check on the live server:** no version in any `Server` header or error page; the bare IP gets nothing; an image under `/static/img/` has the three headers; a forged `X-Forwarded-For` doesn't escape the limits; the app's port is closed from outside; a 3 MB editor save is refused by the app, not Nginx, and a 5 MB photo uploads; admin login works with a code.

**Accepted risks:** uploaded images are public at once at guessable addresses, also those of drafts, so don't upload secret pictures. Admin sessions can't be revoked one at a time (change `SECRET_KEY`, the password or the TOTP secret to end all). A flood can use up the contact form's global send limit and block real messages for a while. Used one-time codes and rate limits are forgotten on restart.

## Stack

| Layer | Detail |
|---|---|
| Server | Ring + Jetty 12 (`ring/ring-jetty-adapter`), routing with Reitit |
| HTML | Hiccup 2 (`hiccup2.core/html`), server-rendered; auto-escapes strings |
| i18n | JSON string files read with `org.clojure/data.json` |
| Mail | SMTP through Jakarta Mail (`org.eclipse.angus/angus-mail`) |
| Browser | ClojureScript via shadow-cljs, small progressive-enhancement bundles (no SPA) |
| Styles | Single file `resources/public/css/style.css` ("Swiss Technical" design), no preprocessor |
| Tests | kaocha + ring-mock (clj), shadow-cljs `:node-test` (cljs) |
| Quality | clj-kondo (lint), cljfmt (format) |
| Build | tools.build uberjar → `target/site.jar` |
| Tasks | `Makefile` |

Toolchain: Clojure CLI 1.12, Java 21, Node ≥18.

## Layout

```
deps.edn            Clojure deps + aliases (:dev :run :test :lint :fmt :build)
shadow-cljs.edn     CLJS builds: :app (public script), :admin (editor script), :test (node tests)
build.clj           uberjar build
deploy/             server setup and releases (run on the server, except check-live.sh)
  setup.sh          user, directories, env file, service, Nginx, firewall, SSH, updates; safe to rerun
  site.service      sandboxed systemd unit
  site.env.example  production variables, for /etc/site/site.env
  nginx/            limits (http level), default server, port 80, HTTPS site, proxy snippet
  install-release.sh  installs a jar, rolls back if /health fails (`site-install-release`)
  import-content.sh   first fill of content and images (`site-import-content`)
  check-live.sh     checks a running server from outside
tests.edn           kaocha config
Makefile            all workflow commands
src/eliashauksson/
  main.clj          -main, start-server
  config.clj        env vars → config map (`from-env` is pure), startup checks
  sitemap.clj       robots.txt and sitemap.xml (pure; `handler/sitemap-pages` gathers the pages)
  site.clj          the public address (`base-url`) for canonical links, sitemap and previews; `site-name`, `profiles`
  handler.clj       Reitit routes, static resources, 404 and 500 responses
  i18n.clj          languages, localized paths, translation loading and lookup
  content.clj       Markdown page text per language (English fallback)
  entries.clj       projects + logbook entries: read, filter drafts, sort, fall back
  frontmatter.clj   splits a content file into metadata and Markdown body
  markdown.cljc     Markdown → Hiccup data, shared by server and browser
  slug.cljc         title → slug for new entries, shared by server and browser
  middleware.clj    security headers (CSP, nosniff, X-Frame-Options, HSTS in prod), exception catching, HEAD, body size limit and broken bodies
  contact.clj       contact form validation (pure) and the spam log line
  contact_handler.clj  contact requests: rate limits, used tokens, sending, logging
  spam.clj          honeypot, length, repetition, entropy, disposable domain checks
  form_token.clj    HMAC-signed, single-use form tokens
  signing.clj       HMAC, SHA-256, random hex, constant-time compare
  admin_session.clj signed admin session cookie, CSRF token, password and `next` checks (pure)
  totp.clj          one-time codes (RFC 6238), base32; `-main` prints a new secret
  second_factor.clj used codes and the global limit on wrong ones
  admin_handler.clj admin login, logout, dashboard; `protected` and the endpoint wrappers for all admin routes
  admin_editor.clj  editor requests: list, create, edit, preview, delete
  admin_entry.clj   content file ⇄ editor form, validation, file names (pure)
  admin_files.clj   lists, reads, writes and trashes content files; the only code that writes them
  admin_media.clj   media manager requests: list, search, upload, rename, trash
  admin_image.clj   image names, folders, content types, upload and rename rules (pure)
  admin_media_files.clj  lists, saves, renames and trashes images; the only code that writes to `STATIC_DIR`
  image_metadata.clj     removes metadata from uploaded images (JPEG, PNG, WebP, GIF), pure
  media_search.cljc image search, shared by the media page and the editor's picker
  rate_limit.clj    in-memory moving-window limiter
  request.clj       client IP, rate limit key, cross-site check
  mail.clj          builds and sends the contact mail over SMTP
  text.clj          cleaning untrusted strings (trim, whitespace, invisible characters)
  views/layout.clj  page shell: head, navbar (`nav-items`), footer
  views/seo.clj     head tags for search engines and link previews: description, canonical, `hreflang` alternates, Open Graph, JSON-LD
  views/home.clj    home hero
  views/about.clj   about page: intro headline + profile text
  views/contact.clj contact form and profile links
  views/error.clj   404 and 500 page
  views/admin.clj   admin login and dashboard, plus the admin page shell
  views/admin_editor.clj  editor list, form with preview and image picker, delete confirmation
  views/admin_media.clj   media page
  views/entries.clj list and detail page parts shared by the next two
  views/projects.clj  project list + detail
  views/logbook.clj   logbook list + detail (links the related project)
  client/main.cljs  entry point of `main.js`, the script on public pages (`init`)
  client/admin.cljs entry point of `admin/admin.js`, loaded only by the admin editor
  client/nav.cljs   mobile nav toggle
  client/preview.cljs  admin editor's live preview (Hiccup → DOM)
  client/editor_mode.cljs  admin editor's Preview toggle (write or split mode)
  client/slug_hint.cljs    admin editor's address hint under the title
  client/unsaved.cljs      admin editor: unsaved-changes warning, Ctrl/Cmd+S, browser backup
  client/text_edit.cljs    admin editor: shortcuts, link on paste, list continuation, word count
  client/image_drop.cljs   admin editor: upload pasted or dropped images
  client/media_picker.cljs  admin editor's image picker: filter, insert, copy
test/eliashauksson/ mirrors src/; *_test.clj, *_test.cljs and *_test.cljc (runs on both); temp_dir.clj is a helper for tests that write files, test_images.clj has sample image bytes
test/fixtures/      content and static dirs for tests (tests don't depend on content/)
content/<section>/<lang>/  projects and logbook entries (read at runtime), see README
static/img/         content images, read from disk, served at /static/img/
dev/user.clj        REPL helpers: (go), (halt)
resources/translations/  UI strings (en.json, de.json); on the classpath, not served
resources/content/<lang>/  page text in Markdown (about.md); on the classpath, not served
resources/public/   static assets, served at /static/* (css/, images/, favicon.svg and .ico; js/ is build output, gitignored)
scripts/pre-commit  git hook (fmt-check + lint), installed by `make hooks`
.github/workflows/ci.yml  runs `make ci` on every push/PR
```

## Commands

```bash
make deps        # download all deps (first time)
make totp-secret # new ADMIN_TOTP_SECRET for the admin's one-time codes
make hooks       # install the pre-commit hook
make repl        # REPL; then (go) → http://127.0.0.1:3000, code reloads on re-eval
make watch       # rebuild CLJS on change (second terminal)
make run         # release CLJS + run server
make test        # all tests (test-clj + test-cljs); `make test-clj ARGS=--watch`
make lint        # clj-kondo, and shellcheck if installed (CI requires it)
make fmt         # cljfmt fix   |  make fmt-check
make build       # target/site.jar  →  java -jar target/site.jar
make ci          # fmt-check lint test build — must pass before every commit
make server-setup deploy rollback push-content pull-content check-live  # the server; see README
```

## How the app is wired

- `handler/app` takes the config map and returns the full Ring handler; tests call it directly with ring-mock — no server needed.
- Routes: `/` → 302 `/home`, `/de` and `/de/` → 302 `/de/home`, `/home`, `/about`, `/projects`, `/projects/:slug`, `/logbook`, `/logbook/:slug`, `/contact` (GET and POST) and their `/de/...` versions, `/health` (plain `ok`), `/robots.txt` and `/sitemap.xml` (built on every request), `/favicon.ico` (from `resources/public`), `/static/*` from `resources/public` and then from `STATIC_DIR` on disk, everything else the 404 page (including wrong methods, `OPTIONS` too). `HEAD` is answered like `GET` without the body but with its `Content-Length` (`middleware/wrap-head`, so handlers and the exception log see a `GET`); it must stay free of side effects, like `GET`.
- Admin routes `/admin`, `/admin/`, `/admin/login` (GET and POST) and `/admin/logout` (POST) exist only when `ADMIN_PASSWORD` is set; otherwise those URLs are the 404 page. They are English only, so they aren't in `handler/pages` or `i18n/path`. `admin_handler/log-in` runs: body over 16 KB (413), cross-site (403), 5/min and 20/hour per client (429), password, then the one-time code (only with `ADMIN_TOTP_SECRET`). Every response of a matched admin route has `Cache-Control: no-store` and `X-Robots-Tag: noindex, nofollow`. The dashboard lists published English entries only.
- Editor routes, per section (`projects`, `logbook`): `/admin/<section>` (list with drafts, all languages), `/admin/<section>/new`, `/admin/<section>/:lang/:stem` and `.../delete`, each page GET and POST. A bad language or file name, or a missing file, is the 404 page. Every one goes through `admin-handler/protected`: without a session a GET redirects to the login; a POST needs a same-site request, a session and `csrf_token` (else 403). Any new admin route must use it, through `protected-endpoint` or `upload-endpoint`, which also turn away a POST without a session or from another site before reading its body. A save redirects to the file's own editor with `?done=saved` (which shows "View live" for published entries, using `admin-files/public-slug`); a delete redirects to the list with `?done=deleted`. The Preview button is a POST that renders the body without saving. There is no draft checkbox: the buttons send `action=draft` or `action=publish`, and only those change the state (`admin-entry/draft-after`); any other save keeps the stored one, and a new entry counts as a draft. The first button keeps the state, so Enter never publishes or unpublishes. The status pill and buttons show what is stored, not what was tried.
- The editor writes to `CONTENT_DIR`. New files are `<date>-<slug>.md` and never overwrite. A new entry left without a slug gets one written into it, made from the title by `slug/slugify`, with `-2`, `-3`, … if a file of that section and language (drafts included) has it; unlike Flask, its address therefore has no date. Existing files without a slug keep the file name as their address. `slugify` is deliberately separate from `entries/clean-slug`, which reads existing names and URLs: changing that would move live pages. `client/slug_hint` keeps the address under the title current (it can't know about a number the server will add); edits keep the file name and language. Saves go through a `.<name>.md.tmp` file and an atomic move that keeps the permissions; saving never recreates a deleted file. Delete moves the file to `CONTENT_DIR/.trash/<section>/<lang>/<UTC stamp>-<file>` (gitignored, restored by hand). Saving rewrites the frontmatter in a fixed order: unknown fields are kept (`:extra`), but comments, lines without a `:` and empty known fields are dropped. Editor text loses control characters but keeps format characters (emoji joiners, soft hyphens).
- Media routes: `/admin/media` (list; `?q=` searches, `?path=` shows one existing image on top, `?done=uploaded|renamed|deleted`) and POST `/admin/media/upload`, `.../rename`, `.../delete`. Images live in `STATIC_DIR/img/<section>/<folder>/`. Errors re-render the page; success redirects. A taken upload name gets `-2`, `-3`, …; a rename keeps the extension; trash has no confirmation page and moves to `CONTENT_DIR/.trash/media/<section>/<folder>/<UTC stamp>-<file>` (restored by hand). Uploads are limited to 5 MB (`admin-image/max-upload-bytes`); a larger one gets Ring's plain-text 413.
- `upload-endpoint` parses multipart forms into memory and copies the text fields into `:form-params`, so `protected` and the "only `:form-params`" rule work unchanged; the file stays in `:multipart-params`. Ring's `:max-file-count` counts every part, text fields included.
- The editor is writing-first: a sticky bar (buttons tied to the form with `form="entry-form"`, Save first so Enter saves), title and body, then the rest in `<details>`. The form is `display: contents` and a CSS grid places its parts: details and images in a sidebar from 1100px, one column below. The image picker is outside the form (inside it, Enter in the filter would save). Without the script it lists read-only Markdown snippets; `client/media_picker` adds the filter (`media_search.cljc`), Insert and Copy. Insert dispatches `input`, which the live preview listens for. The media page works entirely without JavaScript.
- Error pages (`views/error.clj`) use the normal layout and `error_<status>_*` strings. Outside a language route the language comes from the URL prefix (`i18n/lang-of-path`). `middleware/wrap-exceptions` logs anything thrown to stderr, answers with the 500 page (no details in the body) and falls back to plain text if that page fails too. It sits inside the security headers wrapper.
- Public pages tell search engines one address per page (`views/seo`, through `layout/page`): a canonical link on `site/base-url` (a constant; never with a query string) and `hreflang` alternates with `x-default` (English). Detail pages pass `:alternate-langs` from `entries/languages-with` (the languages with a file of their own), so a German page that fell back to English names the English one as canonical and lists no alternates; lists and fixed pages exist in every language. Error pages pass `:indexable? false`. The meta description comes from the `<page>_description` strings, or an entry's `summary` (none without one). The sitemap lists every fixed page in every language, a section's list in the languages whose navbar links it, and each entry only in the languages with a file of its own (`entries/entry-languages`), with the same alternates and no `lastmod` (an entry's `date` is its publication date). `robots.txt` disallows `/admin`. The favicon is "EH" drawn from rectangles in `public/favicon.svg` (no font, so it looks the same everywhere); `favicon.ico` (16/32/48), `images/favicon-96.png` and `images/apple-touch-icon.png` are rendered from it with ImageMagick. The home page (`:structured-data? true`) also carries `seo/structured-data`, schema.org JSON-LD naming the `WebSite` and the `Person` (with `site/profiles` as `sameAs`, the list the contact page links). Indexable pages also get Open Graph tags for link previews: `og:url` is the canonical, entries are `article`, and the image is a project's `cover_image` (only a site path or http(s) URL, made absolute) or else `public/images/og-default.jpg` (1200×630, cropped from the hero without metadata).
- Every route is added once per language (`i18n/path`: English unprefixed, German under `/de`); fixed pages are listed in `handler/pages`. Views receive `{:lang :text :about-md :nav-sections}`, plus `:entries` (lists) or `:entry` (details, logbook also `:related-project`). The handler does the file reading; views stay pure. look strings up with `i18n/t`, which throws on a missing key.
- `handler/app` loads translations and page text (`resources/content/`) once, and fails if the languages' key sets differ, English page text is missing or the content directory doesn't exist. The REPL dev server rebuilds the handler per request, so page text edits show on reload; the jar needs a rebuild.
- The contact form works without JavaScript. `contact_handler/submit` runs, in this order, and the first failure decides: body over 64 KB (413), cross-site (403), per-client limit of 2/min and 5/hour (429), then `contact/check` (honeypot, required fields, email, token valid and younger than 24 h, at least 3 s old, `spam/structural-reason`), token unused, global cap of 20/hour and 50/day (429), send. Spam is answered with the same `contact_send_error` as a failed send. A re-rendered form gets a new token that keeps the original load time (as in Flask), except after an expired or replayed one. `handler/app` needs `:secret-key`; `:clock` and `:send-mail` replace the real ones in tests.
- Limits and used tokens live in memory: they reset on restart, and in the REPL dev server on every request (it rebuilds the handler). That is why `config/startup-checks` (secret, warnings) runs once in `main` and `user/go`, not in `handler/app`.
- Projects and logbook entries are read from `CONTENT_DIR` on every request, so edits show without a restart. Rules (see `entries.clj`): drafts are hidden everywhere; lists are newest first, undated last; a list falls back to English only when the language has no entries in that section, a detail page falls back per slug; requested slugs are normalised (`/projects/Dynamo-Buffer` works); an invalid date or unreadable file logs a warning to stderr instead of failing. Bodies are rendered only on detail pages; only projects show `cover_image` and `links` (header buttons); both are checked with `markdown/safe-url?`.
- `markdown/render` returns Hiccup data (headings to `###`, lists, fenced code, paragraphs, images, captioned images as `figure` for a line holding only `![alt](url "Caption")`, links, bold, italic), never raw HTML. Link and image URLs go through a scheme allowlist (`safe-url?`). Unlike the Flask renderer, linked images (`[![alt](img)](url)`) are not supported.
- Page views return Hiccup; `layout/page` wraps them into a full document string. `:current-page` keyword drives the active nav link, `:path` (language-independent) the language switcher targets, `:nav-sections` which section links the navbar shows (only sections with entries); `:home` adds `body.home-page` (transparent navbar over hero) and hides the footer.
- Add a page: view ns in `views/`, entry in `handler/pages`, entry in `layout/nav-items`, strings in both translation files (`<page>_title` and `<page>_description`), tests in `test/`.
- The editor is the only admin page with a script (`views.admin/editor-page`): `/static/js/admin/admin.js`, a separate shadow-cljs build (`:admin`) with its own runtime. It is deliberately not a module of `:app`, which left much of the Markdown renderer's cljs.core code in the public script. Only `client/admin` may require editor-only code: anything `client/main` requires lands in the public bundle. `client/preview` renders the textarea with the shared `markdown/render` and builds the result with DOM calls (`createElement`, text nodes), never `innerHTML`. It renders once before it unhides the panel and hides the Preview button, so without a working bundle the server-side Preview button remains. Only then `client/editor_mode` shows the Preview toggle: it sets `editor-mode--write` (preview hidden) or `editor-mode--split` (preview beside the text from 1100px, below it on narrower screens; details folded), remembers the choice in `localStorage`, and reopens the details when a field in them is invalid. Preview links open in a new tab, to keep unsaved text.
- The Node tests use a fake DOM and an unoptimised build, so after changing DOM interop also check the release build in a browser.
- `client/unsaved` compares the form with the fields' default values (what the server sent); the server marks a form it sent back unsaved (a preview or a rejected save) with `data-unsaved`. It keeps a copy in `localStorage` under `admin-backup:<path>`, written at once on submit, and offers it when a page shows something else; while the offer is open nothing overwrites it. A save removes its backup only through the pending key written on submit, only if the contents match, and then drops `?done=saved` from the address so a later visit can't remove a newer one. Backups stay in that browser after signing out.
- `client/text_edit` edits are pure `(value, start, end)` functions; `apply!` writes the smallest change with `execCommand("insertText")` so undo keeps working (the media picker's Insert uses it too). There is no Tab indent or numbered-list continuation, because `markdown/render` has neither nested nor ordered lists. The textarea grows by CSS `field-sizing`, with a script fallback.
- POST `/admin/media/paste` is the editor's upload for pasted or dropped images, through `upload-endpoint` and the same checks as the media page. It answers JSON (`{path, snippet}`, or 400 `{error}`); refusals before the handler (403, 413) are plain text, which `client/image_drop` explains itself. The server chooses the folder (`admin-image/paste-folder`: slug, else title, else `uploads`) and renames `image.<ext>` to `<date>-pasted.<ext>`. The script blocks saving while an upload runs. The new image appears in the picker after a reload.
- The public pages' visible and screen reader text comes from the translation files, never from CSS `content` or a literal in a view (brand names and the like aside).
- On phones the navbar links collapse behind the toggle. `style.css` undoes that under `@media (scripting: none)`, so they work with JavaScript turned off; a script that is enabled but fails to load still leaves them hidden.
- Browser behaviour hangs off `client/main.cljs` `init`. Keep logic in pure functions (like `nav/toggled-expanded`) so it is testable on Node; DOM wiring stays thin.

## Environment variables

| Var | Default | Purpose |
|---|---|---|
| `PORT` | `3000` | HTTP port (Jetty binds 127.0.0.1); invalid values fail at startup |
| `APP_ENV` | — | `production` enables HSTS |
| `CONTENT_DIR` | `content` | Projects and logbook Markdown; startup fails if missing |
| `STATIC_DIR` | `static` | Content images, served under `/static/` |
| `SECRET_KEY` | random per start | Signs contact form tokens; at least 32 characters are required in production |
| `ADMIN_PASSWORD` | — | Turns on `/admin`; production requires at least 24 characters, elsewhere a shorter one only warns |
| `ADMIN_TOTP_SECRET` | — | Base32 secret for the admin's one-time codes (`make totp-secret`), at least 160 bits; production requires it with `ADMIN_PASSWORD`, elsewhere its absence only warns |
| `MAIL_SERVER`, `MAIL_PORT` | — | SMTP server; an invalid port fails at startup |
| `MAIL_USERNAME`, `MAIL_PASSWORD` | — | SMTP login, used when both are set |
| `MAIL_USE_TLS` | `1` | STARTTLS, required when on (no plain-text fallback); true is `1`/`true`/`yes`/`on` |
| `MAIL_USE_SSL` | `0` | TLS from the start instead of STARTTLS |
| `MAIL_DEFAULT_SENDER`, `MAIL_RECIPIENT` | `MAIL_USERNAME` | From and To of contact mails |

Env vars are read from the process environment only (no `.env` loading yet). Without mail settings the app starts with a warning, and sending fails with a logged reason. `.env.example` lists the variables.

## Claude Code settings

`.claude/settings.json` (committed) sets the project defaults:
- `"model": "opusplan"` — plan mode runs on Opus (5.5), execution on Sonnet (5.5).
- `"advisorModel": "claude-opus-5-5"` — the advisor tool is backed by Opus 5.5.

Personal overrides go in `.claude/settings.local.json` (gitignored).

## Working rules

- **Incremental:** one roadmap step (or smaller) per change. Every change keeps the site working and lands with tests.
- **`make ci` must pass** before committing. Install the hook with `make hooks`.
- **After every codebase change, update all project documentation files** (`CLAUDE.md`, `README.md`, other root `*.md`) — keep the migration table and layout accurate; only touch affected sections.
- When changing something Flask also did, check the old implementation (`flask-final`) and keep its security properties unless deliberately changed.

## Coding principles

- Optimise for the reader. Names reveal intent; comment the *why*, not the *what*. Docstrings on public fns whose purpose isn't obvious from the name.
- **Data and pure functions first.** Push side effects (env, IO, DOM, network) to the edges; make the core testable as input → output (see `config/from-env`).
- Small namespaces with one responsibility; small functions. If it needs "and" to describe, split it.
- DRY, but tolerate duplication until the third occurrence. YAGNI — no speculative abstractions.
- Fail fast and loudly: validate at boundaries, throw `ex-info` with a clear message and data.
- Idiomatic Clojure: threading macros, destructuring, `cond->`, `some->`, sequence fns over loops. Prefer `clojure.core` / stdlib before adding deps; pin exact dep versions.
- Code shared between server and browser goes in `.cljc`.
- Test behaviour, not implementation (`clojure.test` / `cljs.test`, plain `is`). Never mark a step done with failing or missing tests.
- clj-kondo clean, cljfmt formatted. Consistency beats personal preference — match surrounding code.

## Security notes

- Contact form: the visitor controls only the Reply-To (exactly one bare address) and the text of the mail; From and To come from config. Control and format characters are stripped from all fields and the name is a single line.
- Form tokens (`<ms>.<nonce>.<HMAC>`) replace Flask's session cookie: no cookies, 24 h lifetime, one successful use. Cross-site POSTs are rejected by `Sec-Fetch-Site` and `Origin`; requests with neither header pass on to the other checks.
- Admin sessions are a signed cookie (`<expires ms>.<nonce>.<HMAC>`, 12 h; `HttpOnly`, `SameSite=Strict`, `Path=/admin`, `Secure` in production), so there is no server-side state. The key is derived from `SECRET_KEY`, `ADMIN_PASSWORD` and `ADMIN_TOTP_SECRET`: contact form tokens aren't sessions, and changing any of them ends all sessions. Logout only clears the browser's cookie: a copied one stays valid until it expires. Without a set `SECRET_KEY` (development), restarts log the admin out.
- Admin POSTs with a session need its `csrf_token` (an HMAC of the cookie); protected POST routes must check the session first. Login and logout also reject cross-site requests; for logout this matters because a request without a session clears the cookie. `next` only accepts plain `/admin/...` paths of at most 300 characters (Java regexes recurse per repeated group, so cap the length of untrusted input before matching such a pattern).
- Uploads are images by name and content: the extension must be jpg, jpeg, png, webp or gif and the first bytes must match it. No SVG (it can run scripts). `image-metadata/strip` then checks the file's structure (not its compressed pixels, which are never decoded) and refuses what is incomplete; `nosniff` keeps browsers from reading it as anything else. Names and folders must match `admin-image`'s rules (listing, upload, rename and trash use the same ones), paths are built only from checked parts, symlinks leading out are refused, and uploads use `CREATE_NEW`, so nothing is overwritten. Trash is outside `STATIC_DIR` because everything there is public.
- Uploads are saved without metadata (GPS position, camera, times, comments, thumbnails, appended pictures or videos, anything after the image's end). `upload!` does it, so no route can skip it. Each format has an allowlist of parts to keep, so unknown metadata is dropped too; only the colour profile, animation looping and the orientation (as the sole entry of a new Exif block) survive. HDR photos lose their appended gain map. Images already in `static/img/`, or copied there by hand, are untouched; the repo is public, and its history had no GPS data on 2026-11-29. Image test data is built by hand: never commit a real phone photo.
- Uploaded images are public at once, at guessable addresses, also those of drafts.
- Editor file paths are built only from a known section, a known language and a stem matching `[a-z0-9][a-z0-9_-]*`, and the file must really be in that directory (a symlink leading out is refused). Editor form values are single lines, so they can't add frontmatter fields. The body limit is 2.5 MB for editor POSTs, 5 MB plus 64 KB for uploads and 16 KB for login, logout, rename and trash.
- The second factor is a TOTP code. A used code is refused again (until a restart, which forgets it). Wrong password, wrong code, reused code and a locked code all get the same response, so a guesser never learns that the password was right. Wrong codes that come with the right password have a limit for everyone together (5 per 15 min, 20 per day; then `reason=code_locked`). Only someone with the password can reach it. `reason=bad_code` in the log that the admin didn't cause means the password has leaked. A lost authenticator is solved on the server with a new secret.
- There is deliberately no global limit on password guesses (it would let anyone lock the admin out); the 24-character minimum is what stops guessing spread over many addresses. Failed logins log `admin login ip=… reason=…` to stderr, never the password.
- Rate limits count IPv4 addresses and IPv6 /64 blocks, using only the last `X-Forwarded-For` entry (trusted because Jetty listens on localhost behind Nginx). At most 10 000 clients are tracked; beyond that the longest-quiet one is forgotten, so that a flood of addresses can't shut others (or the admin) out. Used contact tokens need no cap of their own: only those within the global send limit are kept. The global cap protects the mailbox and SMTP account, at the price that a flood can block real messages for a while.
- Blocked submissions log one tab-separated `spam ip=… reason=… email=…` line to stderr (journald). Repeated rate limit, global cap and cross-site rejections are not logged every time.
- POST handlers read only `:form-params` (never query parameters), accept only single string values and sit behind `middleware/wrap-max-body`, which answers a malformed or cut-off body with an unlogged 400 (anyone can send one, so it must not fill the log).
- Every response gets security headers via `middleware/wrap-security-headers` (handler-set headers win): `nosniff`, `X-Frame-Options: DENY`, `Referrer-Policy`, `Permissions-Policy`, same-origin `Cross-Origin-Opener-Policy` and `Cross-Origin-Resource-Policy`, HSTS in production. CSP: `default-src 'self'`, `script-src 'self'`, `style-src 'self'` (no inline scripts or style attributes; scripts may still set styles through the DOM), `form-action 'self'`, `frame-ancestors 'none'`. Jetty sends no `Server` header.
- The CSP is data (`middleware/csp-directives`); variants override single directives instead of appending (browsers ignore repeated directives). The REPL dev server (`user/go` sets `:dev? true`) gets `'unsafe-eval'`, inline styles and a websocket to `localhost:9630` for shadow-cljs hot reload. `:dev?` never comes from env vars, so `java -jar` and tests always use the strict policy.
- Hiccup 2 escapes all strings; only use `hiccup2.core/raw` for HTML that is already sanitised. The one other use is `seo/json-ld-script`: JSON from our own constants, with every `<` escaped as `\u003c` so no value can close the script element (a data block, which the CSP doesn't block because browsers never run it). Translations and Markdown contain no HTML (line breaks in `about_intro` are `\n`).
- Library versions were checked against the OSV vulnerability database (osv.dev) on 2026-11-29, with no known flaws in the runtime tree (`clojure -Stree`); nothing checks this automatically, so repeat it before a deploy and now and then after. Jetty 11 gets no more public fixes: stay on a Ring release that ships a maintained Jetty.
- Static files are served from the classpath under `public/`, then from `STATIC_DIR`; everything in `STATIC_DIR` is public. Path traversal returns 404 for both (tested). Slugs only select among files already read, so they never build a file path.
