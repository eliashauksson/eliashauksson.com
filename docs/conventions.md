# Conventions (later steps depend on these)

The skill `step` and its `checks.md` say how they are used: name the ones a step touches in the first message, update them in check 7, tidy them in buffer steps. Rules that a test enforces should shrink to a pointer to that test; rules that belong to one piece of code should live in its header.

## Code (`src/`, `test/`)

- Optimise for the reader. Names reveal intent; comment the *why*, not the *what*. Docstrings on public fns whose purpose isn't obvious from the name.
- **Data and pure functions first.** Push side effects (env, IO, DOM, network) to the edges; make the core testable as input → output (see `config/from-env`).
- Small namespaces with one responsibility; small functions. If it needs "and" to describe, split it.
- DRY, but tolerate duplication until the third occurrence. YAGNI — no speculative abstractions.
- Fail fast and loudly: validate at boundaries, throw `ex-info` with a clear message and data.
- Idiomatic Clojure: threading macros, destructuring, `cond->`, `some->`, sequence fns over loops. Prefer `clojure.core` / stdlib before adding deps; pin exact dep versions.
- Code shared between server and browser goes in `.cljc`.
- Log through `log.clj` (stderr), and answer with HTML or plain text through `responses.clj`.
- Hide an element with the `hidden` attribute: one rule in `style.css` makes it win over every `display`.
- Test behaviour, not implementation (`clojure.test` / `cljs.test`, plain `is`). Never mark a step done with failing or missing tests.
- clj-kondo clean, cljfmt formatted. Consistency beats personal preference — match surrounding code.
- When changing something Flask also did, check the old implementation (`flask-final`) and keep its security properties unless deliberately changed.

## Kept in step by hand

- Who counts as one client (an IPv4 address or an IPv6 /64): `request/rate-key` and the `map` in `deploy/nginx/limits.conf`.
- Nginx's body and rate limits, the app's, and the login attempts in `deploy/check-live.sh`: see [server.md](server.md#rules-for-deploying).
- The canonical address is `base-url` in `src/eliashauksson/site.clj` and the first name in `DOMAINS` at `make server-setup`.
- A new environment variable goes into `config.clj` and the table in [architecture.md](architecture.md#environment-variables), and, if it is set by hand, into `.env.example` and `deploy/site.env.example`.
- Every text exists in `resources/translations/en.json` and `de.json`; the app doesn't start if their keys differ.

## Contact form and rate limits (`contact*.clj`, `form_token.clj`, `spam.clj`, `rate_limit.clj`)

- Contact form: the visitor controls only the Reply-To (exactly one bare address) and the text of the mail; From and To come from config. Control and format characters are stripped from all fields and the name is a single line.
- Form tokens (`<ms>.<nonce>.<HMAC>`) replace Flask's session cookie: no cookies, 24 h lifetime, one successful use. Cross-site POSTs are rejected by `Sec-Fetch-Site` and `Origin`; requests with neither header pass on to the other checks.
- Rate limits count IPv4 addresses and IPv6 /64 blocks, using only the last `X-Forwarded-For` entry (trusted because Jetty listens on localhost behind Nginx). At most 10 000 clients are tracked; beyond that the longest-quiet one is forgotten, so that a flood of addresses can't shut others (or the admin) out. Used contact tokens need no cap of their own: only those within the global send limit are kept. The global cap protects the mailbox and SMTP account, at the price that a flood can block real messages for a while.
- Blocked submissions log one tab-separated `spam ip=… reason=… email=…` line to stderr (journald). Repeated rate limit, global cap and cross-site rejections are not logged every time.

## Admin login and sessions (`admin_session.clj`, `admin_handler.clj`, `totp.clj`, `second_factor.clj`)

- Admin sessions are a signed cookie (`<expires ms>.<nonce>.<HMAC>`, 12 h; `HttpOnly`, `SameSite=Strict`, `Path=/admin`, `Secure` in production), so there is no server-side state. The key is derived from `SECRET_KEY`, `ADMIN_PASSWORD` and `ADMIN_TOTP_SECRET`: contact form tokens aren't sessions, and changing any of them ends all sessions. Logout only clears the browser's cookie: a copied one stays valid until it expires. Without a set `SECRET_KEY` (development), restarts log the admin out.
- Admin POSTs with a session need its `csrf_token` (an HMAC of the cookie); protected POST routes must check the session first. Login and logout also reject cross-site requests; for logout this matters because a request without a session clears the cookie. `next` only accepts plain `/admin/...` paths of at most 300 characters (Java regexes recurse per repeated group, so cap the length of untrusted input before matching such a pattern).
- The second factor is a TOTP code. A used code is refused again (until a restart, which forgets it). Wrong password, wrong code, reused code and a locked code all get the same response, so a guesser never learns that the password was right. Wrong codes that come with the right password have a limit for everyone together (5 per 15 min, 20 per day; then `reason=code_locked`). Only someone with the password can reach it. `reason=bad_code` in the log that the admin didn't cause means the password has leaked. A lost authenticator is solved on the server with a new secret.
- There is deliberately no global limit on password guesses (it would let anyone lock the admin out); the 24-character minimum is what stops guessing spread over many addresses. Failed logins log `admin login ip=… reason=…` to stderr, never the password.

## Admin files and uploads (`admin_files.clj`, `admin_media*.clj`, `admin_image.clj`, `image_metadata.clj`)

- Uploads are images by name and content: the extension must be jpg, jpeg, png, webp or gif and the first bytes must match it. No SVG (it can run scripts). `image-metadata/strip` then checks the file's structure (not its compressed pixels, which are never decoded) and refuses what is incomplete; `nosniff` keeps browsers from reading it as anything else. Names and folders must match `admin-image`'s rules (listing, upload, rename and trash use the same ones), paths are built only from checked parts, symlinks leading out are refused, and uploads use `CREATE_NEW`, so nothing is overwritten. Trash is outside `STATIC_DIR` because everything there is public.
- Uploads are saved without metadata (GPS position, camera, times, comments, thumbnails, appended pictures or videos, anything after the image's end). `upload!` does it, so no route can skip it. Each format has an allowlist of parts to keep, so unknown metadata is dropped too; only the colour profile, animation looping and the orientation (as the sole entry of a new Exif block) survive. HDR photos lose their appended gain map. Images already in `static/img/`, or copied there by hand, are untouched; the repo is public, and its history had no GPS data on 2026-11-29. Image test data is built by hand: never commit a real phone photo.
- Uploaded images are public at once, at guessable addresses, also those of drafts.
- Editor file paths are built only from a known section, a known language and a stem matching `[a-z0-9][a-z0-9_-]*`, and the file must really be in that directory (a symlink leading out is refused). Editor form values are single lines, so they can't add frontmatter fields. The body limit is 2.5 MB for editor POSTs, 5 MB plus 64 KB for uploads and 16 KB for login, logout, rename and trash.

## Requests, headers and HTML (`middleware.clj`, `views/`)

- POST handlers read only `:form-params` (never query parameters), accept only single string values and sit behind `middleware/wrap-max-body`, which answers a malformed or cut-off body with an unlogged 400 (anyone can send one, so it must not fill the log).
- Every response gets security headers via `middleware/wrap-security-headers` (handler-set headers win): `nosniff`, `X-Frame-Options: DENY`, `Referrer-Policy`, `Permissions-Policy`, same-origin `Cross-Origin-Opener-Policy` and `Cross-Origin-Resource-Policy`, HSTS in production. CSP: `default-src 'self'`, `script-src 'self'`, `style-src 'self'` (no inline scripts or style attributes; scripts may still set styles through the DOM), `form-action 'self'`, `frame-ancestors 'none'`. Jetty sends no `Server` header.
- The CSP is data (`middleware/csp-directives`); variants override single directives instead of appending (browsers ignore repeated directives). The REPL dev server (`user/go` sets `:dev? true`) gets `'unsafe-eval'`, inline styles and a websocket to `localhost:9630` for shadow-cljs hot reload. `:dev?` never comes from env vars, so `java -jar` and tests always use the strict policy.
- Hiccup 2 escapes all strings; only use `hiccup2.core/raw` for HTML that is already sanitised. The one other use is `seo/json-ld-script`: JSON from our own constants, with every `<` escaped as `\u003c` so no value can close the script element (a data block, which the CSP doesn't block because browsers never run it). Translations and Markdown contain no HTML (line breaks in `about_intro` are `\n`).
- Static files are served from the classpath under `public/`, then from `STATIC_DIR`; everything in `STATIC_DIR` is public. Path traversal returns 404 for both (tested). Slugs only select among files already read, so they never build a file path.

## Dependencies (`deps.edn`)

- Library versions were checked against the OSV vulnerability database (osv.dev) on 2026-12-25, with no known flaws in the runtime tree (`clojure -Stree`); nothing checks this automatically, so repeat it before a deploy and now and then after. Jetty 11 gets no more public fixes: stay on a Ring release that ships a maintained Jetty.
