# Working on eliashauksson.com

Personal website of Elías Hauksson in Clojure with ClojureScript scripts, live at eliashauksson.com. The old Flask site: tag `flask-final`.

**The repository is public.** Never put secrets, or drafts and images from the server, in a commit or Codex task. The server has the real content; `content/` and `static/img/` are for development.

Before starting, read `STATUS.md` (Current step, Not yet checked, Known limits, Open questions) and the groups of `docs/conventions.md` the work touches. `HISTORY.md` is the full record of past steps. `development-workflow.md` has the reasons; read only the section that a skill sends you to.

**"What's the next step?"** needs no skill. Read `STATUS.md` (Current step, Next action) and `git log`, list the branches not merged into `main` (a planned step has its plan file on one) and the worktrees, and say where the next step stands: to be planned, approved and ready to build, or waiting for review. If it is one of Fable's two cases (below), say so and let the user choose.

## Which way a piece of work goes

| Work | What it is | How |
|---|---|---|
| A small fix | Also a rename, a typo anywhere, or documents that you write | Directly. No plan, `executor`, `reviewer` or skill |
| Texts for readers | README, guides, research and study texts, interface text | Directly, with the skill `write-docs`. No plan, `executor` or `reviewer` |
| **A bounded change** | The behaviour changes in a known way, under about 200 lines of program code, and no frozen definition, file format, public interface, pinned result or rule that exists twice is touched | The short process below |
| A numbered step, or anything larger than a bounded change | Also when you go on with one or its plan was just approved | The skill `step` |
| A buffer step | The review that ends a milestone | The skills `buffer-step` and `step` |
| A milestone draft or a `PLAN.md` decision | No code changes | Discussed and approved like a plan, then written by you |

Load the skill before you start. If it isn't available, read `.claude/skills/step/SKILL.md`. The `executor` and `reviewer` subagents follow their own files and start none of these skills; an `executor`'s plan is already approved, so it builds it and doesn't plan again, hand it on or commit.

**Bounded change.** Show a plan of half a page, at most 250 words, in the terminal (goal, files, Conventions touched, tests with their expected values, done when, out of scope) and wait for approval. Build it yourself. If it changes what the program shows, the user looks first. Then `/code-review medium` and, once the documents are done, the `reviewer` with the plan and the full diff. Codex reviews it only if it touches a part reviewed at `high` ("This project"). Run checks 1, 2, 4, 7 and 8 of `.claude/skills/step/checks.md`, show the findings and ask for approval to merge. `HISTORY.md` gets one line; `STATUS.md` changes only if its Next action, limits or open questions do. If it grows past these limits, stop and plan it as a step.

**Work of every size**

- **Branch first.** Before the first edit, a plan's included, open a branch from an up-to-date `main` that passes its tests: `step/...`, `fix/...`, `docs/...`, `chore/...`, `plan/...`. Unrelated work gets its own, in a worktree if the folder holds another session's unsaved work. Delete merged branches. `branch-guard.sh` checks part.
- If a small fix turns out bigger, stop and plan. Otherwise run the stop hook, and checks 7 and 8 of `.claude/skills/step/checks.md` if they apply.
- **Commit each working stage:** the approved plan, the `executor`'s report, the user's look, review fixes, any pause.
- Commit messages: a subject (what changed, or "unfinished"), short bullets, attribution lines.
- Two approvals: the plan, before any code changes, and the finished work, before the merge. The second covers records, merge (`git merge --no-ff`) and pushing `main`. Don't ask again. Branch commits need none.

## Every session

- **One question at a time,** in each message or AskUserQuestion call, with your recommendation.
- **Models.** Claude runs on Opus 5.6. Suggest Fable only for vague, open-ended planning or a second opinion on a major architecture decision, say why, and let the user decide. Don't change the model in the middle of a session.
- Don't pass a model or effort when starting the `executor` or `reviewer`; their files set both.
- **Build only what is asked:** no options or extension points for later, and no abstraction without a second user now. Out-of-scope findings go into `STATUS.md` Open questions, not the code.
- **Tests come with every code change** and prove what it does: unit tests in the project's framework, or check scripts that the test run starts. Each new test is seen to fail once: break the rule it checks on purpose (a changed constant, a skipped branch, the old rule back), run it, restore the code. The report names each rule and whether it was caught; a test that misses its broken rule is strengthened.
- **You write** plans, records, conventions, model cards, commit messages, the workflow's files, prompts, model inputs, comments, docstrings and isolated version, date or count updates. Codex writes the texts for readers.
- **Reports.** Start with the result and what it means for the user, then what they need to decide. Use plain, full sentences, explain terms and step numbers the first time, and leave side details to the records. Show a chart where figures are compared or change over time, a table for exact values.
- **Time.** Give a rough time, based on similar steps, with every plan (building and checks separately), trial and long run. Say when it takes much longer, and the actual time at the end.
- **Slow commands,** for the `executor` too: drop none. Run independent ones together, except timings, and make checking or measuring scripts finish in about a minute, unless accuracy needs longer.

## Without Codex

This overrides all Codex instructions here and in the skills. Run `codex login status` once when starting each step, bounded change, small fix or document (0 logged in, 1 logged out, 127 missing).

On failure skip Codex throughout: no task files and neither script. Don't stop, ask, wait, install Codex or log in. Write all its texts yourself, in every language; the `executor` still skips documents. Keep the other reviews. Say so in one sentence of the summary. In `HISTORY.md`, "Written" credits Claude and "Reviews" says Codex didn't run.

If a script fails later (expiry, exhausted quota), do the same.

## This project

- **Read too:** the groups of `docs/architecture.md` for the code you change, and `docs/server.md` before you touch `deploy/`.
- **Build and test:** `make fmt-check lint test`, which the stop hook runs side by side. Before merging a code change, also `flock out/stop-hook/.claude-tests-lock make build`: it deletes `target/`, so it and the hook wait for each other. CI runs both (`make ci`). More: `make help`.
- **Stop hook's log:** `out/stop-hook/claude-stop-hook.log`
- **Program code:** `src resources/public/css deploy`
- **Reviewed at `high`:** admin login, sessions and codes; files and images the admin writes; the contact form, `spam` and rate limits; `middleware`; `markdown`; `deploy/`
- **Rules that exist twice:** Conventions, "Kept in step by hand"
- **Config files:** `.env.example`, `deploy/site.env.example`
- **Interface text:** `resources/translations/en.json` and `de.json`; the admin is English only, in its views. Codex also writes `content/` and `resources/content/` (about page).
- **Docs:** new namespaces go into the layout in `docs/architecture.md`.
- **README pictures:** none, so skip check 8's picture rules.
- **A look:** `make run`, then the page on http://127.0.0.1:3000. After changing DOM code, check this release build in a browser: the Node tests use a fake DOM.
- **Remote:** `origin`; only `main` is pushed, never a branch. Deploys and server work only when asked; the user runs what needs `sudo`.
- **Heavy jobs** (the stop hook, `make build`, the Codex scripts' tests): start in the background with `~/.claude/tools/heavy.sh <command>`; timings with `--timing` before it. If it says it waits, tell the user for what and how long.

## As the project grows

- Prefer a test or script to a written rule.
- Put a rule in a header comment next to its code, and point to it from Conventions.
- Keep this file under 1,400 words; step- or area-specific things go into `STATUS.md` or the code.
