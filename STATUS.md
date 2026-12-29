# Status

Read this first after a break. Rewritten at the end of every step, and kept to a page.

## Where it stands

No step is in progress. The hardening merged on 2026-12-29 is **not live yet**: it needs `make deploy` and `make server-setup` (see "Not yet checked"). Everything before it is live. The rewrite from Flask (steps 1 to 8), what search engines and link previews need (step 9) and a refactor (step 10) are finished. Commit `bce7a72`, with the new about page, was deployed on 2026-12-25. `readlink /opt/site/site.jar` on the server names the commit that runs.

## Next action

1. Choose the next milestone with the user. Then a session writes `PLAN.md` (decisions, milestones) and one writes `IMPLEMENTATION.md` (its steps). Neither exists yet, because the rewrite's plan is used up.

## Not yet checked

- After the deploy of 2026-12-25: `check-live` over IPv6 (the server reaches its own IPv6 address), and an oversized save in the editor.
- The hardening of 2026-12-29 on the server: it needs `make server-setup` as well as `make deploy`. Setup doesn't check `/health`, so then run `make check-live`, send a contact mail and upload an image, since the unit's new system call filter was never run under systemd.
- Whether `cloud-init` fails at every restart of the server. On 2026-12-25 `cloud-init-main` and `cloud-init-network` failed, as the network card was renamed while they started. The network and the site worked all the same. After the next restart, look at `systemctl --failed` and at both addresses.
- Whether `make watch` (shadow-cljs's dev server) is reachable from the network. Most of the advisories in `docs/known-limits.md` are in it.
- That the stop hook starts by itself at the end of a turn (workflow setup). It was only run by hand.
- Not every unit and file setting of the checklist in `docs/server.md` was inspected one by one in the rehearsal (8b).
- Step 10's stylesheet in Firefox and Safari. The computed styles were compared in Chromium only, and the hover and focus rules by reading.

## Elsewhere

- **Known limits:** `docs/known-limits.md`
- **Open questions:** `docs/open-questions.md`
- **Conventions:** `docs/conventions.md`
- **How the code is laid out:** `docs/architecture.md`
- **The server:** `docs/server.md`
- **The record of every step:** `HISTORY.md`
