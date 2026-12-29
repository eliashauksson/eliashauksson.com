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
- S10 (refactor): approved 2026-12-25. 395 Clojure and 56 ClojureScript tests, all passing. No change of behaviour, config, file formats or texts, except that repeated warnings about unreadable content files and invalid dates are logged less often.
  - **Asked** (user): "a full refactor of the code. Look where we can optimize, shorten, etc."
  - **Built:** the navbar and `entries/languages-with` stop reading at the first match, and `entries/listed` holds the fallback rule of lists. New `log.clj` (stderr) and `responses.clj` (HTML and plain text). `slug/pattern` is the one rule for slugs and image folders, `image-metadata/image-type` the one check of an image's type. The admin views share `csrf-field` and `flashes`, the editor's scripts `on-selection` and `insert!`. `style.css` has one rule for the animated underline and one for `[hidden]`, and no unused rules. The flood test uses a cap of 100.
  - **Decided** (user, 2026-12-25): the whole plan, not only its essential parts. Not chosen: caching parsed entries, merging what exists only twice, reformatting the admin CSS.
  - **Measured:** content files read with 60 entries per section and language (`out/refactor/reads.clj`), before and after: `/home` 120 and 2, `/de/projects` 180 and 62, `/projects/entry-7` 260 and 62, `/sitemap.xml` 720 and 248. The times vary between runs, but were 2.5 times shorter or better in every pair. With today's three files nothing changes measurably. Program code: 252 lines added, 336 removed. The flood test took 10 s and now takes 36 ms.
  - **Written:** `docs/architecture.md` (layout), `docs/conventions.md` (two rules), `STATUS.md` and this entry, all by Claude. No texts for readers changed.
  - **By eye:** nothing visible changes, so the user wasn't asked for a look.
  - **Checks:** the tests and `make build`. Status, headers, body and log of 514 requests in 113 cases (`out/s10/snapshot.clj`) against `main`: only 253 repeated warnings are missing. Computed styles of every element on the public and admin pages at 375, 900 and 1280 px under the old and new stylesheet: no difference, and planted changes were found. By hand in Chromium on the release build's scripts: picker, paste and drop, focus, shortcuts, lists, undo, preview, phone menu. 20 rules broken on purpose (`out/s10/break.clj`), all caught.
  - **Reviews:** `/code-review high`, 1 finding, held up, also found by Codex. Codex (gpt-6.3-astra, 26,788 tokens), 5 findings, all held up, 4 of those only it found. `reviewer`, 3 findings, all held up, 3 of those only it found; one was this entry, which is written after approval. Fixed: a `:focus-visible` selector that would have cost Safari before 15.4 every underline, and four gaps in tests. Left as it is: one CSS declaration without effect removed beyond the plan. `/simplify` ran (527 changed lines); three of its ideas are in `STATUS.md`. The last test case and the plan's last notes were not reviewed again.
  - **Size:** no new function over 60 lines; `init!` in `client/unsaved.cljs` has 70, as before. `style.css` has 1374 lines, as it is the site's only stylesheet.
  - Models: plan Opus 5.6/xhigh, executor Opus 5.6/medium, reviewer Opus 5.6/high
  - Time, estimated / actual: building 15 / 10 minutes, checks 25 / 23 minutes
  - Review rounds before approval: 1
  - Plan changes while building: none; the deviations are in the plan's Execute notes
  - Fixes needed after merge (filled in later):
  - Not checked: Firefox and Safari, and hover and focus rules other than by reading.
- About page (`docs/about-text`): approved 2026-12-25. New text, headline and search description in both languages, from an interview with the user: sections Engineering, Projects, Military service and Mountains with small headers. `style.css` gives its headers, links and list the look of the project pages; two tests look for new phrases. The user chose "Powerelektronik" over "Leistungselektronik"; the home page's German description follows. Written: Codex (gpt-6.2-sol, 4 runs, 49,645 tokens), then edited by Claude, who corrected one statement and the slips in wording and punctuation. No `reviewer`, as for all texts. Checks: the tests, `make build`, both languages by eye at 1280 px, German also at 375 px.
- One heavy job at a time on the whole computer (`chore/one-heavy-job`, the workflow's files only): asked for by the user 2026-12-25. The site is unchanged. The stop hook, `CLAUDE.md` and the `step` skill use the script `heavy.sh` in `~/.claude/tools/`: a heavy job waits until no other runs, in any session or project, and Claude says what it waits for and about how long. This replaces "never more than two", which each session had to remember by itself. The script is tested and reviewed in the workflow's own repository.
  - **Limits:** tests that are started without the script are not recognised, as their processes are only called `java` and `node`.
- Branch first (`chore/branch-first`, the workflow's files only): asked for by the user, approved 2026-12-27. The site is unchanged. Claude's edits and commits on `main`, on `claude/...` branches and on a detached checkout are refused by `.claude/hooks/branch-guard.sh`, and every working stage is committed on its branch; only `main` is pushed, as before. `make hooks` now switches on `.githooks/`, where `scripts/pre-commit` moved: format check and lint run before a commit only if files that they read are staged. The stop hook is the workflow's general one, with this project's four checks in its own part at the top, and tests the worktree a session works in. A step can be reviewed against the branch it is built on. Heavy jobs run side by side, and only a timing runs alone, which replaces the entry above; `make build`, also as part of `make ci` and `make deploy`, waits for the hook's tests in the same folder and they for it.
  - **Checks:** the tests of the guard, of the stop hook, of both Codex scripts and of `check_docs.py`; a real `make build` and the tests started at once in one folder. Rules broken on purpose in copies, each caught: the guard's line in the git hook, taken out and moved down; the guard on `main`; the stop hook's change of folder; the lock between two runs; a wrong expected value in a test. Commits in a copy: refused on `main`, with a badly formatted file and with a lint error; text alone runs no lint.
  - The message when Claude stops a second time no longer names the failed check, only the log.
  - **Not checked:** `shellcheck` on `.githooks/pre-commit`, which runs only in CI, and that Claude Code starts both hooks by itself in a session of this project.
- Hardening after a security check (`fix/security-hardening`): asked for by the user, plan and result approved 2026-12-29. Nginx counts an IPv6 /64 as one client, like the app; slugs over 300 characters aren't looked up (cleaning one took 130 ms); an impossible Exif offset no longer fails an upload; the systemd unit filters system calls. Written: Claude. Checks: GitHub CI on the branch; each new test seen to fail with its rule broken; `/code-review high` found that a running Nginx refuses a changed key for an existing zone on reload, so the zones got new names, and a reload from the old config was tried. Codex and the `reviewer` didn't run (cloud session). **Not checked:** the unit under systemd. The system calls of a small Java program, not of the site itself, were all within the filter.
- A smaller workflow (`chore/slim-workflow`, the workflow's files and records only): asked for by the user, after landmotun's, approved 2026-12-29. The site is unchanged. There are two sizes of work, a plan is about a page, Claude builds steps itself, and a step ends with two reviews, Codex and the `reviewer`, whose instructions are now in `.claude/agents/`. `CLAUDE.md` and the skills are rewritten. `checks.md`, the skill `buffer-step` and `development-workflow.md` are gone, with the `executor` and the fresh reader of plans. The lists of known limits and open questions moved word for word from `STATUS.md` into `docs/`. The stop hook no longer looks for a running `executor`.
  - **Chosen by Claude:** which parts count as sensitive (those that were reviewed at `high`), and that a cloud session asks before it pushes its branch.
  - **Checks:** the tests of the stop hook, of the branch guard and of `check_docs.py`, and `check_docs.py` itself.
  - **Not checked:** the site's tests and build, as the cloud container has no `clojure`; the tests of the two Codex scripts, many of which fail in that container in the same way on the `main` before; a real Codex review with the `reviewer` file in the repository. No reviewer read the new rules.
