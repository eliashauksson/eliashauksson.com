# Working on eliashauksson.com

Personal website of Elías Hauksson in Clojure with ClojureScript scripts, live at eliashauksson.com. The old Flask site: tag `flask-final`.

**The repository is public.** Never put secrets, or drafts and images from the server, in a commit or a Codex task. The server has the real content; `content/` and `static/img/` are for development.

Read `STATUS.md` first. Look up the rest when the work touches it: the groups of `docs/conventions.md` and `docs/architecture.md`, `docs/known-limits.md`, `docs/open-questions.md`, and `docs/server.md` before any change to `deploy/`. `HISTORY.md` is the archive.

## What the user decides

1. **What to build,** and choices of taste or direction. For a step: a short plan, approved before any code.
2. **How it looks,** for anything visible.
3. **The merge into `main`,** always. Approval covers the records, `git merge --no-ff`, the push of `main` and the clean-up.

Claude decides the rest and says what it chose. Ask one question at a time, with a recommendation.

## Two sizes of work

- **Direct:** fixes, documents, and behaviour changes that are clear from what was asked. No plan. If program behaviour changes: tests, then `/code-review medium`, or `high` if it touches a sensitive part.
- **A step:** a numbered step, or anything that leaves a real design choice open, or that changes how a sensitive part protects the site, a file format or a public address. Use the skill `step`, also for the review that ends a milestone. If direct work turns out to be this, stop and plan.

**Sensitive parts:** admin login, sessions and codes; files and images the admin writes; the contact form, `spam` and rate limits; `middleware`; `markdown`; `deploy/`.

## Codex

OpenAI's Codex **reviews every step at the end** and **writes the texts for readers**: README, guides, interface text, `content/` and the about page in `resources/content/` (skill `write-docs`). Claude writes plans, records, conventions, comments and the other documents in `docs/`, and corrects a word or two anywhere.

It runs only on the laptop (`codex login status`). A step's finish waits for the laptop. If Codex fails there or its limit is used up, go on without it: `/code-review high` takes the review's place, Claude writes the texts, and the summary says so. Never work around its fence.

## Always

- **Branch first,** from an up-to-date `main`: `step/`, `fix/`, `docs/`, `chore/` or `plan/`. A hook refuses edits on `main` and `claude/...`. Another session's unsaved work: use a worktree. Commit each working stage.
- **Only `main` is pushed,** to `origin`. A cloud session, whose disk doesn't last, asks before it pushes its branch.
- **Every code change has tests.** Expected values come from a rule, a standard or real data, never from the new code's own output. See each new test fail once with its rule broken.
- **Build only what is asked.** Other findings go into `docs/open-questions.md`.
- **Report the result first,** in plain sentences, then what the user has to decide and what was not checked. Give a rough time with a plan or a long run.
- **Deploys and server work** only when asked; the user runs what needs `sudo`.
- Never delete unmerged work, or data that can't be made again, without asking.

## This project

- **Build and test:** `echo '{}' | .claude/hooks/test-on-stop.sh` (`make fmt-check lint test`, side by side; log in `out/stop-hook/claude-stop-hook.log`). It runs by itself when Claude stops, and skips code that has passed. Before merging a code change also `make build`. CI runs both. More: `make help`.
- **A look:** `make run`, then http://127.0.0.1:3000. After changing DOM code, check this release build in a browser: the Node tests use a fake DOM.
- **Rules that exist twice:** change every copy. Conventions has the list ("Kept in step by hand"), also for new environment variables.
- **Interface text:** `resources/translations/en.json` and `de.json`. The admin is English only, in its views.
- **New namespaces** go into the layout in `docs/architecture.md`.
- **Laptop:** start the stop hook, `make build` and the tests of the Codex scripts with `~/.claude/tools/heavy.sh`, in the background. If it says it waits, tell the user for what.
- **Cloud:** if `clojure` or its packages can't be had there, the tests run on the laptop or in CI. Say which tests did not run.
- **`out/`** holds trials and logs and isn't in git.
