# Known limits

What is accepted as it is, with the reason. Moved out of `STATUS.md` on 2026-12-29.

- **The about page has dates:** it says that the user serves until the end of April 2027 and then goes on a bikepacking trip before the Master's. Update both languages in May 2027. The home page and its structured data still say "electrical engineering student", which is right again once the Master's starts.
- **Dev tool advisories (OSV, 2026-11-29, not fixed):** none in the runtime tree, but some in test, lint, build, npm and shadow-cljs dependencies, most of them in shadow-cljs's Undertow (its dev server).
- What is accepted on the server is under "Accepted risks" in `docs/server.md`.
- `shellcheck` isn't installed on the developer's machine, so shell scripts in `deploy/` are linted only in CI. The hook and `tools/` are not linted at all.
