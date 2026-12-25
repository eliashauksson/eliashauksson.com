# History

The full record of every step, oldest first. `STATUS.md` says where the project stands now. Entries are added at the end of a step and not changed later, except for "Fixes needed after merge", which the next buffer step fills in. Their format is in `development-workflow.md`, section 10.

## Before the workflow: the rewrite from Flask (2026-11-27 to 2026-12-07)

The rewrite is finished and merged into `master` (now `main`). Production (eliashauksson.com) has run it since 2026-11-29; the old Flask server no longer exists. The Flask code is tagged `flask-final` and readable with `git show flask-final:<path>` (e.g. `flask-final:app/routes.py`, `flask-final:static/html/contact.html`).

These steps came before plans, reviews and records were kept, so there is only what each did and its commits.

| # | Step | Commits |
|---|---|---|
| 1 | Minimal base: server, home page, tests, lint/format, CI | 7cd2213, 933e6a4 |
| 2 | i18n: EN/DE routes (`/de/...`), `resources/translations/*.json`, language switch | 7339a90, 3c134c1 |
| 3 | About page + Markdown renderer as shared `.cljc` (tested on clj and cljs) | 822a47e |
| 4 | Projects + logbook from `content/` (frontmatter, drafts, sort, language fallback) | d81f738, b515bd7, 0de7002, 8c29e0e, 8ed74ac |
| 5 | Error pages (404/500), localized, with exception logging | dfc6df9, 5edf117 |
| 6 | Contact form (validation, honeypot, timing, entropy, disposable domains, rate limits, abuse hardening, SMTP) | 2f89a4f, 881aa9b |
| 7 | Admin, in four parts: |  |
| 7a | Admin auth: login, signed session cookie, CSRF, login limit, dashboard | cbabe04 |
| 7b | Admin editor without JavaScript (list, create, edit, preview, delete) | e435fe7 |
| 7c | Live Markdown preview in cljs | b0b9848 |
| 7d | Media manager (upload, search, rename, trash, editor image picker) | cbd19eb |
| 8 | Deploy: uberjar + systemd + Nginx on a new Ubuntu 26.04 server, in four parts: |  |
| 8a | Deploy files in `deploy/`, `make` targets, live checks | 446f482, 55a8f75, e1629de |
| 8b | Rehearsal on the new server under a temporary name | 4a6c027 |
| 8c | Before the switch: dependency check, certificate (Flask's content and URL comparison dropped) | cccdc37 |
| 8d | Switch DNS, check live, merge to the main branch | cccdc37, ea6f761, f71346c |
| 9 | Search engines, in six parts: |  |
| 9a | `www` redirects to the canonical name (Nginx) | 06a9d52 |
| 9b | Canonical link, `hreflang` alternates, meta descriptions | 5906f27 |
| 9c | Open Graph tags | 46fbba7 |
| 9d | `robots.txt` and `sitemap.xml` | 3f78d40 |
| 9e | Favicon | aff3b71 |
| 9f | Structured data (JSON-LD) on the home page | 18179e8 |

Work between the steps: the editor's comfort features and safeguards (ffb8c0b to 92b6b71), a security round with one-time codes, image metadata removal, stricter headers and library upgrades (e3eace9 to 7f0572a), and phone layout and untranslated text from a UI review (79171c5).

**How the switch went:** the old server was gone before it, so none of Flask's live content was taken over and there was nothing to compare URLs with or keep as a way back. The server was filled from this branch's `content/` and `static/img/`. The Dynamo Buffer project and logbook entry, which are only in `flask-final`, were deliberately not restored.

## Between milestones

- Workflow setup (`chore/workflow`): approved 2026-12-25. The development workflow, its skills, stop hook and Codex scripts; `CLAUDE.md` split into `docs/`; `master` renamed to `main`; no site code changed. The user decided that Codex also writes `content/` and the about page. Rules broken on purpose and caught: a Clojure test, a ClojureScript test and the formatting for the hook, the old refusal of `content/` for `codex-write.sh`. Reviews: `/code-review medium`, 2 findings, both held up and are fixed. `reviewer`, 5 findings and 3 more on the fixes, 7 held up; left open: interrupting the hook was tested by hand only. Codex didn't run. Not reviewed again: the last hook fix and the rule on Codex's texts.
