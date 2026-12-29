# Status

Read this first after a break. Claude updates it at the end of every step. Step numbers refer to the entries in `HISTORY.md`, the full record of each step.

## Current step

None is in progress. The hardening merged on 2026-12-29 is **not live yet**: it needs `make deploy` and `make server-setup` (see "Not yet checked"). Everything before it is live: commit `bce7a72` with the new about page was deployed on 2026-12-25, and `make check-live` passed over IPv4. The deploy before it on the same day, `c55b275`, was also checked after a restart of the server, and the user confirmed admin login, image upload and contact mail. Step 10, a refactor, came with that one: the site answers as before, reads fewer content files per page and has 84 fewer lines of program code. Logging is in `log.clj`, HTML and text responses in `responses.clj`, the slug rule in `slug/pattern` and the image type in `image_metadata.clj` (plan: `docs/plans/s10-plan.md`; its scripts and last results are in `out/s10` and `out/refactor`).

The rewrite from Flask is finished (steps 1 to 8), and so is step 9, what search engines and link previews need. Step 9 has been live since 2026-12-07; this file said otherwise until the server was looked at. `readlink /opt/site/site.jar` on the server names the commit that runs. The development workflow was set up on 2026-12-25: `CLAUDE.md` is now short, and what it held is in `docs/architecture.md`, `docs/conventions.md` and `docs/server.md`.

## Done

- Steps 1 to 9f: the site in Clojure, from the first page to structured data. 388 Clojure and 55 ClojureScript tests. The table is in `HISTORY.md`.
- S10: a refactor without a change of behaviour. 395 Clojure and 56 ClojureScript tests. Approved 2026-12-25.

## Not yet checked

- After the deploy of 2026-12-25: `check-live` over IPv6 (the server reaches its own IPv6 address), and an oversized save in the editor.
- The hardening of 2026-12-29 on the server: it needs `make server-setup` as well as `make deploy`. Setup doesn't check `/health`, so then run `make check-live`, send a contact mail and upload an image, since the unit's new system call filter was never run under systemd.
- Whether `cloud-init` fails at every restart of the server. On 2026-12-25 `cloud-init-main` and `cloud-init-network` failed, as the network card was renamed while they started. The network and the site worked all the same. After the next restart, look at `systemctl --failed` and at both addresses.
- Whether `make watch` (shadow-cljs's dev server) is reachable from the network. Most of the advisories below are in it.
- That the stop hook starts by itself at the end of a turn (workflow setup). It was only run by hand.
- Not every unit and file setting of the checklist in `docs/server.md` was inspected one by one in the rehearsal (8b).
- Step 10's stylesheet in Firefox and Safari. The computed styles were compared in Chromium only, and the hover and focus rules by reading.

## Known limits

- **The about page has dates:** it says that the user serves until the end of April 2027 and then goes on a bikepacking trip before the Master's. Update both languages in May 2027. The home page and its structured data still say "electrical engineering student", which is right again once the Master's starts.
- **Dev tool advisories (OSV, 2026-11-29, not fixed):** none in the runtime tree, but some in test, lint, build, npm and shadow-cljs dependencies, most of them in shadow-cljs's Undertow (its dev server).
- What is accepted on the server is under "Accepted risks" in `docs/server.md`.
- `shellcheck` isn't installed on the developer's machine, so shell scripts in `deploy/` are linted only in CI. The hook and `tools/` are not linted at all.

## Conventions

The rules later steps depend on are in `docs/conventions.md`, grouped by area.

## Next action

1. Choose the next milestone with the user. Then a session writes `PLAN.md` (decisions, milestones) and one writes `IMPLEMENTATION.md` (its steps). Neither exists yet, because the rewrite's plan is used up.

## Open questions

From step 10 and the security check of 2026-12-29, none of them urgent:

- A project page reads its entry's files twice (`entries/find-entry`, then `entries/languages-with`). With 60 entries, passing on the language already found would save a third of the reads.
- Nothing checks the libraries for new advisories automatically (`docs/conventions.md`, Dependencies). A weekly CI job could.
- An accepted upload has its metadata removed twice: in `admin_image/upload-error`, to see whether the image is complete, and in `admin_media_files/upload!`.
- `entries/->entry` checks an entry's links with `markdown/safe-url?` but not its `cover_image`, which `views/projects.clj` checks. In one place it couldn't be forgotten by the next code that uses it.
