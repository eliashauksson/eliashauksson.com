# Status

Read this first after a break. Claude updates it at the end of every step. Step numbers refer to the entries in `HISTORY.md`, the full record of each step.

## Current step

None is in progress. Step 10, a refactor, is merged but not deployed: the site answers as before, reads fewer content files per page and has 84 fewer lines of program code. Logging is in `log.clj`, HTML and text responses in `responses.clj`, the slug rule in `slug/pattern` and the image type in `image_metadata.clj` (plan: `docs/plans/s10-plan.md`; its scripts and last results are in `out/s10` and `out/refactor`).

The rewrite from Flask is finished and live (steps 1 to 8). Step 9, what search engines and link previews need, is merged but not deployed either. The development workflow was set up on 2026-12-25: `CLAUDE.md` is now short, and what it held is in `docs/architecture.md`, `docs/conventions.md` and `docs/server.md`.

## Done

- Steps 1 to 9f: the site in Clojure, from the first page to structured data. 388 Clojure and 55 ClojureScript tests. The table is in `HISTORY.md`.
- S10: a refactor without a change of behaviour. 395 Clojure and 56 ClojureScript tests. Approved 2026-12-25.

## Not yet checked

- Step 9 on the live site, as it isn't deployed. `make check-live` tests the `www` redirect.
- Whether `make watch` (shadow-cljs's dev server) is reachable from the network. Most of the advisories below are in it.
- That the stop hook starts by itself at the end of a turn (workflow setup). It was only run by hand.
- Not every unit and file setting of the checklist in `docs/server.md` was inspected one by one in the rehearsal (8b).
- Step 10's stylesheet in Firefox and Safari. The computed styles were compared in Chromium only, and the hover and focus rules by reading.

## Known limits

- **Dev tool advisories (OSV, 2026-11-29, not fixed):** none in the runtime tree, but some in test, lint, build, npm and shadow-cljs dependencies, most of them in shadow-cljs's Undertow (its dev server).
- What is accepted on the server is under "Accepted risks" in `docs/server.md`.
- `shellcheck` isn't installed on the developer's machine, so shell scripts in `deploy/` are linted only in CI. The hook and `tools/` are not linted at all.

## Conventions

The rules later steps depend on are in `docs/conventions.md`, grouped by area.

## Next action

1. Deploy steps 9 and 10, when the user asks for it: `make server-setup` first, as 9a changed Nginx's configuration, then `make deploy` and `make check-live`. Check the runtime libraries against OSV before it (`docs/conventions.md`, "Dependencies").
2. Choose the next milestone with the user. Then a session writes `PLAN.md` (decisions, milestones) and one writes `IMPLEMENTATION.md` (its steps). Neither exists yet, because the rewrite's plan is used up.

## Open questions

From step 10, none of them urgent:

- A project page reads its entry's files twice (`entries/find-entry`, then `entries/languages-with`). With 60 entries, passing on the language already found would save a third of the reads.
- An accepted upload has its metadata removed twice: in `admin_image/upload-error`, to see whether the image is complete, and in `admin_media_files/upload!`.
- `entries/->entry` checks an entry's links with `markdown/safe-url?` but not its `cover_image`, which `views/projects.clj` checks. In one place it couldn't be forgotten by the next code that uses it.
