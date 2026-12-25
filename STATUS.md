# Status

Read this first after a break. Claude updates it at the end of every step. Step numbers refer to the entries in `HISTORY.md`, the full record of each step.

## Current step

None is in progress. The rewrite from Flask is finished and live (steps 1 to 8). Step 9, what search engines and link previews need, is merged but not deployed. The development workflow was set up on 2026-12-25: `CLAUDE.md` is now short, and what it held is in `docs/architecture.md`, `docs/conventions.md` and `docs/server.md`.

## Done

- Steps 1 to 9f: the site in Clojure, from the first page to structured data. 388 Clojure and 55 ClojureScript tests. The table is in `HISTORY.md`.

## Not yet checked

- Step 9 on the live site, as it isn't deployed. `make check-live` tests the `www` redirect.
- Whether `make watch` (shadow-cljs's dev server) is reachable from the network. Most of the advisories below are in it.
- That the stop hook starts by itself at the end of a turn (workflow setup). It was only run by hand.
- Not every unit and file setting of the checklist in `docs/server.md` was inspected one by one in the rehearsal (8b).

## Known limits

- **Dev tool advisories (OSV, 2026-11-29, not fixed):** none in the runtime tree, but some in test, lint, build, npm and shadow-cljs dependencies, most of them in shadow-cljs's Undertow (its dev server).
- What is accepted on the server is under "Accepted risks" in `docs/server.md`.
- `shellcheck` isn't installed on the developer's machine, so shell scripts in `deploy/` are linted only in CI. The hook and `tools/` are not linted at all.

## Conventions

The rules later steps depend on are in `docs/conventions.md`, grouped by area.

## Next action

1. Deploy step 9, when the user asks for it: `make server-setup` first, as 9a changed Nginx's configuration, then `make deploy` and `make check-live`. Check the runtime libraries against OSV before it (`docs/conventions.md`, "Dependencies").
2. Choose the next milestone with the user. Then a session writes `PLAN.md` (decisions, milestones) and one writes `IMPLEMENTATION.md` (its steps). Neither exists yet, because the rewrite's plan is used up.

## Open questions

- One test, `a-flood-of-addresses-shuts-nobody-out` in `test/eliashauksson/rate_limit_test.clj`, takes 10 of the Clojure tests' 19 seconds. Can it prove the same faster?
