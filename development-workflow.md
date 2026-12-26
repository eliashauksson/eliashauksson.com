# Development workflow

How a project is built with Claude Code in small, reviewed steps. Claude writes the code, the plans and the records, Codex writes the texts for readers, and the user reviews it. Each step is planned and approved first, then built by one subagent and reviewed by another that sees only the plan and the change. This file has the reasons, the setup and the templates. The rules that every session needs are in the project's `CLAUDE.md` (template in section 13), and the procedures are in the skills of `project-claude/`, which setup copies to `.claude/` together with the branch guard, a hook that is the same in every project. Places to adapt are written `<like this>`.

**The workflow on one page**

1. The project is split into milestones, and the next milestone into steps of one to two hours of review each (section 4).
2. For each step the main session reads the records and the code, tries the plan's riskiest claim on real data, settles the open choices with the user, and writes a plan, which a fresh subagent checks (sections 5 and 7).
3. **The user approves the plan.** Nothing is built before that. The approved plan is committed as a file.
4. The `executor` subagent builds the approved plan, with tests, and stops if the plan does not fit the code.
5. The user looks at anything visible, as early as possible.
6. Claude cleans up. `/code-review` and OpenAI's Codex, which gets the plan and the changed code, then review the code while the documents are written and checked, and the `reviewer` subagent gets only the plan and the full diff, documents included. Claude fixes those findings that hold up and belong to the step, shows the user all of them and runs the other checks (section 8).
7. **The user reviews and approves the step.** Claude then writes the records, commits, builds the commit from a clean checkout, merges and pushes `main` (sections 5 and 10).
8. A buffer step ends every milestone: no new features, everything unchecked gets checked (section 9).

A bounded change, whose behaviour changes in a known way, has a short process of its own: a plan of half a page in the terminal, built by the main session, with two reviews. Small fixes and documents need no plan and no reviewer. All of them run on a branch, and the user still approves before the merge. The table in `CLAUDE.md` says which way a piece of work goes.

## 1. Setting it up in a new project

1. Copy this file and the folders `tools/`, `project-claude/` and `.githooks/` to the root of the new repository. If it already has a `.githooks/`, don't copy over a file that is there.
2. Start Claude Code there and say: "Set up the workflow in `development-workflow.md`."
3. Claude then:
   - makes sure that the main branch is called `main`, as git's own default is `master` (`git branch -m main`, also before the first commit; if the branch is on GitHub already under another name, it asks the user first)
   - makes an empty first commit on `main` if the repository has no commit yet (`git commit --allow-empty -m "First commit"`), so that there is a `main` to branch from. If there is a remote and it is empty (`git ls-remote` prints nothing), it asks the user whether it may push that commit (`git push <remote> main`): GitHub takes the first branch that is pushed for the main one
   - opens the branch `chore/workflow` from `main` before it writes any file, because the branch guard refuses edits on `main` as soon as it is set up
   - looks at the name of the remote (`git remote`). The scripts only know `origin`, and with another name the branches would not be pushed, without a word. So it says so and offers `git remote rename <name> origin`
   - asks the user whether every commit on a branch is pushed at once (`.githooks/post-commit`), as a backup of work that is not merged yet. It recommends yes for a private repository and no for a public one, where unfinished work would be visible at once. With a no it deletes `.githooks/post-commit` and `tools/post-commit-test.sh`, and nothing is pushed before the merge. Without a remote the hook does nothing until there is one
   - looks for git hooks that the project already has. If its `.githooks/pre-commit` is not the workflow's, the line `.claude/hooks/branch-guard.sh --commit || exit 1` goes into it as its first command, also if nothing has switched it on in this clone. If other hooks are in use (`git config core.hooksPath` names another folder, or `.git/hooks` has files that don't end in `.sample`), they stay where they are, as switching to `.githooks` would turn them off: the same line goes into the `pre-commit` there, or into a new executable one, and `post-commit` is copied into that folder. `.githooks/` stays as well, as the tests read it. Hooks in `.git/hooks` run on every branch, so a branch without the guard then refuses commits until `main` is merged into it
   - deletes `run_beside.py`, `run_hidden.py` and `test_run_hidden.py` in `tools/python/` if the program opens no windows. On any desktop but KDE Plasma 6 it deletes `run_hidden.py` and its test, as the script only exits with 125 there
   - creates the files of section 3 from the templates in section 13 and fills in the places marked `<like this>`, asking the user where it cannot know the answer
   - copies the content of `project-claude/` to `.claude/` and deletes `project-claude/`, so that the project has no second copy. The skills have nothing to fill in. What differs between projects goes into "This project" in `CLAUDE.md`
   - looks for the `executor` and `reviewer` agents in `~/.claude/agents/`. If they are missing, it creates them from section 13, in the project's `.claude/agents/`, or in `~/.claude/agents/` if the user wants them in every project
   - reads `~/.claude/CLAUDE.md`, if there is one, and tells the user where it contradicts this file, before writing the project's `CLAUDE.md`
   - makes the hooks and scripts executable (`chmod +x .claude/hooks/*.sh .githooks/* tools/*-test.sh tools/codex-review.sh tools/codex-write.sh`) and checks that `jq`, `flock` and `pgrep` are installed, and for `run_hidden.py` also `kwin_wayland`, `dbus-run-session` and `bwrap`
   - looks for `~/.claude/tools/heavy.sh`, which the hook and every heavy job need (section 8). If it is missing, it asks the user where the workflow's repository is and, with their approval, copies `dot-claude/tools/heavy.sh` from there. Programs of this project that are heavy jobs, and its commands that are timings, go into `~/.claude/tools/heavy-names.sh`, as the script's comments say
   - adds `out/`, `.claude/settings.local.json` and `.claude/worktrees/` to `.gitignore`; the rest of `.claude/` is committed
   - saves the working habit of section 12 to its memory
   - lists the settings outside the repository (below) and offers to set them, one at a time, each with the user's approval
   - switches the git hooks on with `git config core.hooksPath .githooks`, unless the project keeps its own (above). This is the last change before the commit, and it is needed once per clone
   - runs the hooks' tests (`tools/branch-guard-test.sh`, `tools/stop-hook-test.sh`, and `tools/post-commit-test.sh` if it is there)
   - commits all of it on `chore/workflow` and asks the user to review it.

**A project with no code yet** has no build or test commands, presets or second implementations to fill in. Then Claude:

- leaves those places marked (`<like this>` in `CLAUDE.md`, `ADAPT` in the hook), and makes the hook's `build_and_test` only `true` for now, so that it passes and does not block every stop
- writes in `STATUS.md`, under Next action, that the workflow's setup is not finished, and what is left
- puts "finish the workflow's setup" into the first step that builds code (S1 in `IMPLEMENTATION.md`): the hook's commands and fingerprint paths, and "This project" in `CLAUDE.md`, with the parts reviewed at `high` once they exist. That step's "done when" includes the hook running the real build and tests, and a search that finds no `<...>` placeholder or `ADAPT` left unfilled in `CLAUDE.md` and the hook.

**Settings outside the repository.** Setup writes only files in the repository. These live in the user's own Claude Code settings, so the user sets them, or approves Claude setting them:

- the main session's model and saved effort: `/model opus`, then `/effort <level>` (section 6)
- the two agents and the short global `CLAUDE.md` of section 13, if the workflow should hold in every project. Its rule on heavy jobs is worth adding in any case: without it, sessions outside a project start jobs beside a timing
- `~/.claude/tools/heavy.sh`, one copy for the whole computer, and `heavy-names.sh` beside it
- in auto mode, rules that let the build and test commands run in this project without a prompt, so that checks can run in the background: in `~/.claude/settings.json`, `autoMode.allow`. Its entries are plain sentences, not patterns, and the list needs `"$defaults"`, or Claude Code's built-in exceptions are lost. For example `["$defaults", "Running cmake and ctest in <project path>, also through ~/.claude/tools/heavy.sh, is allowed: local builds and tests"]`
- the programs the workflow needs: `jq`, `flock` and `pgrep` for the hook and `heavy.sh`, `gdbus` for `run_beside.py`, `kwin_wayland`, `dbus-run-session` and `bwrap` for `run_hidden.py`, and the build tools
- access to the models the workflow names. Fable is optional (section 6): without it, open-ended planning runs on Opus too.
- for Codex (optional, see "Without Codex" in `CLAUDE.md`), which reviews and writes the texts for readers: the files `tools/codex-*` of this project, Codex, installed with `npm install -g --prefix ~/.local @openai/codex` and signed in with `codex login`, and `bwrap`. Ubuntu 24.04 also needs the AppArmor profile `bwrap-userns-restrict` from the package `apparmor-profiles`. `tools/codex-review.sh --check <step> <plan>` tests the export and the fence without starting Codex; it needs a login, but doesn't check that it still works.
- as an offer, not a default: `"permissions": {"ask": ["Bash(git push *)"]}` in the project's settings, so that Claude Code asks before every push. That is one click per step, and `git -C <folder> push` gets past it. It doesn't see the pushes of `post-commit` either, as git makes them and not Claude.

What must be adapted per project:

- "This project" in `CLAUDE.md`. It has the build and test commands, the build presets checked beside the stop hook's (for example release, and a ThreadSanitizer build), the hook's log, the paths of the program code (not tests and documents), the parts reviewed at `high` (where a mistake is hard to see), second definitions, rules that exist more than once, config files, whether the program opens windows, the remote and whether `main` and the branches are pushed to it, and which commands are heavy jobs. An entry that doesn't apply is deleted
- the part marked ADAPT at the top of the stop hook: its build folder, the paths the build and tests read, and its commands
- the test framework
- the files that Codex may not write, beyond those the script refuses already (`check_document` in `tools/codex-write.sh`, marked ADAPT, and its test)
- what the Codex review leaves out because it isn't program code, and the files the program itself reads, which stay in like the tests (`tools/codex-review.sh`, marked ADAPT)
- Codex's models, efforts and limits (top of `tools/codex-fence.sh`, marked ADAPT).

A new project with no code yet starts with a session that writes `PLAN.md` (the architecture, the decisions and the milestones), then one that writes `IMPLEMENTATION.md` (the first milestones split into steps, starting with a Step 0 for one-time setup). Both are documents only, so the main session handles them itself, like a milestone draft ("Which way a piece of work goes" in `CLAUDE.md`). The first is open-ended planning, so it is a good place for Fable (section 6).

## 2. Principles

- **Claude and Codex write, the user reviews.** Nothing is merged into `main` until all tests pass and the user has approved the review.
- **One step, one branch, one review.** The branch is opened before the first edit, so that a plan and its notes never lie uncommitted on `main` or on another step's branch. `main` always builds and passes.
- **Commit each working stage.** Work that lies uncommitted is lost with the computer, and one commit at the end of a step puts hours of work at risk. So each stage that works is committed, and if the project wants it, a hook pushes the branch at once. A pushed branch is not amended or rebased, as GitHub then refuses the next push. `out/` is not covered: it stays on the computer.
- **Plan, then build.** Anything that is not a small fix gets a plan, and the user approves it before any code changes. The `executor` builds from the plan file without planning again.
- **Fresh eyes review.** The `reviewer` gets the plan and the full diff and nothing else: not the conversation, and not what Claude thinks of the change. It cannot edit. Codex, a model of another company, gets the plan and the changed code, because planner, builder and `reviewer` are one model and can share a blind spot.
- **Try before deciding.** The claim a plan depends on most, and is least sure of, is tried on real data before the plan is approved.
- **Say what was not checked.** Every summary names what was not checked and why. Unchecked things go into `STATUS.md` and a buffer step closes them.
- **The user sees what Claude cannot.** Claude can't see a window. The user confirms anything visual, and is asked for the look as early as possible.
- **Reports are for the user.** They start with the result and what the user has to decide, in plain sentences, with charts where figures are compared and a rough time for what comes next. Details go into the records.
- **One question at a time.** Decisions are put to the user singly, each with a recommendation.
- **Build only what is asked.** No options or extension points for later, and no abstraction without a second user now. Findings outside the step's scope go into `STATUS.md` Open questions, not into the code.
- **Every code change has tests.** A step that changes code adds or changes the tests that prove what it does, and each new test is seen to fail when the rule it checks is broken on purpose. Only a step that changes no code (documents, settings) has none.
- **A test beats a written rule.** A rule lives next to its code and is pointed to from elsewhere.
- **Clean up, then review, and run the rest side by side.** `/simplify` comes before `/code-review`, so the review sees the code that will be merged. The other checks don't wait for each other (`checks.md`).
- **Judge against reality.** Results are compared with published formulas, real data or an independent implementation, not only with themselves.

## 3. The files

| File | Holds | Who changes it |
|---|---|---|
| `PLAN.md` | The decided architecture: a decision log at the top (authoritative), the reasoning below, the milestones and their checks, the risks | Claude, when the user makes a decision |
| `IMPLEMENTATION.md` | Every near milestone split into steps of one session each (format in section 4), later milestones in outline, and a table of how each milestone is confirmed | Claude, when a milestone is drafted |
| `STATUS.md` | Where the project stands. Read first after a break (section 10) | Claude, at the end of every step |
| `HISTORY.md` | The full record of every step, added at the end (section 10). Never rewritten, except for the "Fixes needed after merge" lines | Claude, when a step is approved; buffer steps fill in later fixes |
| `CLAUDE.md` | What every session must know: which way a piece of work goes, approvals, tests, and the project's own commands and facts. Loaded automatically, so kept short: its last section has the limit | Rarely, on a branch of its own |
| `.claude/skills/step/` | `SKILL.md`: how a step runs, from plan to merge. `checks.md`: the checks before the user reviews, and their order | Rarely; the same in every project |
| `.claude/skills/buffer-step/SKILL.md`, `.claude/skills/write-docs/SKILL.md` | What a buffer step adds; how Codex writes texts for readers | Rarely; the same in every project |
| `development-workflow.md` | This file: reasons, setup, milestones, models, the plan file, records, templates | Rarely, together with `CLAUDE.md` and the skills |
| `docs/conventions.md` | Rules later steps depend on, grouped by area so that a session reads only the groups its step touches | Check 7; tidied in buffer steps |
| `docs/plans/sNN-plan.md` | The plan of one step, handed to the `executor` and later to the `reviewer` (template in section 7) | Claude, before approval; it adds "Execute notes" while the step is built |
| `docs/models/<process>.md` | A model card per process or algorithm: purpose, the exact steps, parameters and units, limits, how it is checked | Check 7, when the process changes |
| `docs/studies/<name>.md` | Measurements that a decision rests on: resolution and time-step studies, comparisons with real data, tuned values | The step that measures; Codex writes the text |
| `docs/research/<topic>.md` | What the literature says on a question, written from saved notes and sources, with what it means for the project | Codex during research |
| `docs/images/` and its `README.md` | The README's pictures and exactly how to retake each (settings, camera, capture, output format) | Check 8; Claude writes the `README.md` there |
| `README.md` | What the project does and how to use it, for a reader who knows nothing of the steps: features, usage, limits, roadmap | Check 8; Codex writes the text |
| `executor.md`, `reviewer.md` in `~/.claude/agents/` or `.claude/agents/` | The two subagents, with their model and effort (section 13) | Rarely |
| `tools/codex-write.sh`, `tools/codex-writer.md`, `tools/codex-write-test.sh` | The writer of texts for readers (`write-docs` skill) | Rarely |
| `tools/codex-fence.sh`, `tools/codex-test-setup.sh` | The fence, the settings (models, efforts, limits) and the test setup that both Codex scripts need | Rarely |
| `tools/codex-review.sh`, `tools/codex-review-relay.js` and their test `tools/codex-review-test.sh` | The Codex review: copies the files git knows, puts Codex behind a fence, tests the fence, runs the review (check 5 in `checks.md`) | Rarely |
| `tools/python/check_docs.py` and its test `tools/python/test_check_docs.py` | Finds names of files in the documents that don't exist (check 7) | Rarely |
| `tools/python/run_beside.py`, `tools/python/run_hidden.py` and its test `tools/python/test_run_hidden.py` | Run a program that opens windows: `run_hidden.py` without showing them, for checks and pictures, `run_beside.py` behind the user's windows, for frame timings ("Windows" in `CLAUDE.md`). Only in a project that opens windows, and `run_hidden.py` only on KDE Plasma 6 | Rarely |
| `.claude/settings.json`, `.claude/hooks/test-on-stop.sh` and its test `tools/stop-hook-test.sh` | The default model and effort, and the hook that builds and tests before Claude stops, in the folder the session works in; for the app's worktree sessions that needs a main folder whose branch has this version. The settings also start the branch guard | Rarely |
| `.claude/hooks/branch-guard.sh`, `.githooks/pre-commit` and their test `tools/branch-guard-test.sh` | Refuses Claude's edits and ordinary commits on `main`, on `claude/...` and on a detached checkout; trials under `out/` may be edited. It can't tell whether another branch is the right one, and git doesn't ask it about merges, cherry-picks and reverts that run without a conflict. The commit half is switched on once per clone: `git config core.hooksPath .githooks`. Neither half works on a branch cut before the guard was merged until `main` is merged into it, and the edit half needs that in the main folder too, whose copy the app's worktree sessions run | Rarely; the guard is the same in every project |
| `.githooks/post-commit` and its test `tools/post-commit-test.sh` (optional) | Pushes the branch to `origin` after every commit, never `main`. Without an `origin` it does nothing. A merge without conflicts goes along with the next commit, as git runs no hook for it that pushes. If the push fails, it says so and the commit stays. It sets no upstream, or `git branch -d` would delete a branch that is on GitHub but not in `main`. Switched on with `pre-commit`, and like it missing on a branch until `main` is merged into it | Rarely |
| `~/.claude/tools/heavy.sh`, and `heavy-names.sh` beside it | Runs heavy jobs side by side, whichever session, project or folder starts them, and gives a timing the whole computer to itself. Whoever has to wait is told for what and about how long. The hook uses it too. The second file has the names of this computer's own heavy programs and timings. The script and its test are in `dot-claude/tools/` of the workflow's repository | Rarely; one copy for all projects |
| `out/` (gitignored) | Throwaway scripts, runs, pictures, worktrees and downloaded sources of plans and studies, and the diff given to the reviewer, one folder per step (`out/s12/`, `out/<topic>/`) | Any session; Claude cleans it up at the end of every step |

## 4. Milestones and steps

- **A milestone** is something usable when done, with a check that can be measured. `PLAN.md` lists them. Each ends with a buffer step and a git tag (`m0`, `m1`, ...).
- **A step** (S1, S2, ...) is sized so that the user can review and check it in one session of one to two hours.
- **Cut a step as a thin slice** that works end to end, so that it can be run and looked at. Avoid steps that build one layer and only work with the next one.
- **Only the next milestone is split into steps.** Later ones stay in outline under "Later milestones" in `IMPLEMENTATION.md` until the one before is done.
- **A buffer step ends every milestone**: a review of what was built, with no new features (section 9). A short buffer step ("check-up") can close the built part of a milestone that is paused.
- **A step added between two others** gets a name instead of a number: "Speed step (between S11 and S12)", "Speed 2a". A step split in two keeps its number with a letter (S12a, S12b).
- **A step can be postponed** with a start condition that says when it comes back ("waits until the import handles large files"), and **a milestone can be paused**: its steps keep their names and drafts. Both are decisions of the user, recorded in `PLAN.md`'s decision log.

Every step in `IMPLEMENTATION.md` is a task specification:

```markdown
### SNN: <name>
- **Tasks:** what is built.
- **Decide at the start:** choices the user makes before any code, each with a recommendation.
- **Watch out for:** pitfalls Claude must handle and the review should check.
- **Tests:** the new tests and what each proves.
- **Done when:** an exact check, which Claude runs and shows.
```

A milestone draft holds: what the user sees today and why it falls short; the milestone's check, in numbers where possible; the steps; what is kept from earlier milestones (rules that still hold); a buffer step last; and what comes back afterwards (postponed steps). It also names the frozen definitions and pinned results each step changes, and the cost of each step where speed matters.

`IMPLEMENTATION.md` ends with a table that says, for each milestone, what confirms it and which step delivers that:

```markdown
## Verification: how each milestone is confirmed

| Milestone | PLAN.md check | Confirmed by |
|---|---|---|
| M0 | Clean build from scratch; one test; `STATUS.md` | S1: fresh-clone build. S2: `ctest` passes. |
```

## 5. How every step runs

The procedure is in the skill `step` (`.claude/skills/step/SKILL.md`): plan, build, look, clean up, review, merge, and what happens when a plan proves wrong, a step doesn't finish or planning pauses. `CLAUDE.md` says which work gets it and what holds for work of every size. The skill `write-docs` says how Codex writes. "do S12" starts a step. The reasons:

- **One session on Opus takes a step from plan to merge.** The **main session** plans, talks to the user, runs the checks and writes the records. The **`executor`** builds. The **`reviewer`** and **Codex** review.
- **Three sizes of work.** A small fix needs no plan. A bounded change changes the behaviour in a known way, so a plan in the terminal and two reviews are enough. Everything larger, and everything that touches what later work depends on, gets the whole process.
- **The branch comes first,** also before planning. Opened only after the plan's approval, it comes too late: by then the work lies on whatever branch was open. A written rule alone did not hold, so a script refuses work on `main`, on the app's own branches and on a detached checkout. Whether that work belongs to the branch it is on is still for Claude to see.
- **The plan must stand on its own,** because the `executor` and the `reviewer` have not seen the conversation.
- **A fresh subagent checks the plan** before the user sees it. It knows nothing but the plan and the code, like the `executor` later, so it finds the questions that the `executor` could only answer by stopping.
- **Claude writes the plans and records, Codex the texts for readers.** Plans and records cost Codex more than half of its tokens before, and its limit is better spent on reviews, where it has found bugs that no other review saw.
- **Codex writes from facts, not from the code.** Most of its cost was reading. Claude knows the facts already, and checks every statement afterwards in any case.
- **The tester is separate, on trial,** so that the tests come from the plan and not from the code they check.
- **The commit is built from a clean checkout** before the merge, because a file that was never added is still there in the working folder, and all tests pass.
- **Without Codex** the workflow runs on unchanged, with Claude as the only writer and one review less (`CLAUDE.md`, "Without Codex").

## 6. Models, effort and usage

| Work | Who | Model | Effort |
|---|---|---|---|
| Planning, decisions with the user, checks, records, small fixes and bounded changes | Main session | Opus 5.6 | the saved level |
| Checking a plan before approval | A general-purpose subagent | the session's | the session's |
| Building an approved plan | `executor` | Opus 5.6 | `medium`, set in its file |
| Reviewing the change against the plan | `reviewer` | Opus 5.6 | `high`, set in its file |
| Texts for readers and interface text | Codex, `tools/codex-write.sh` | `write_model` in `tools/codex-fence.sh` | `write_effort`, there |
| A second review of the change against the plan | Codex, `tools/codex-review.sh` | `review_model` there; empty is OpenAI's newest default | `review_effort`, there |
| Vague, open-ended planning; a second opinion on a major architecture decision | A session of its own | Fable, if the user agrees | the saved level |

- **Fable is for the two cases in the last row only.** `CLAUDE.md` says how it is suggested.
- **The agents' files set their model and effort,** so a change is made in one place.
- **Building needs less effort than planning,** because the plan has already settled the design. If the `executor` often stops or deviates, look at the plans before raising its effort.
- **Never `max` effort:** it overthinks and uses up the limit.
- **Effort is saved per model,** so set it once: `/model opus`, then `/effort <level>`. Press `s` in the `/effort` slider to change it for one session only, without changing the saved level.
- **One model per session,** because after a change the next reply rereads the whole history without the cache. Work for another model goes through the plan file into a new session.
- **Usage limits.** Everything shares one pool, and Fable uses it up faster than Opus. Check `/usage` after each session until the pattern is known. Codex counts against the ChatGPT plan instead. Both scripts print the tokens used and the shares of its two limits. Above the shares set in `tools/codex-fence.sh` Codex stops writing, so that the rest is left for reviews.
- **Other subagents** do broad reading and research (papers, other projects' methods) in parallel. They save their notes to `out/<topic>/notes/` and the texts they read to `out/<topic>/sources/`. Codex writes the research document using Claude’s account of these materials, and the record says if the sources were not read again by the main session or a human.
- Writing took 2 to 5 minutes per run in trials. Allow 5 to 10 extra minutes per step.

## 7. The plan file

Path: `docs/plans/sNN-plan.md`. It is committed on the step branch once the user has approved it (before that only as a draft that says so in its first line, if a session pauses), so it merges with the step and plans stay comparable later. After that only "Execute notes" changes, and a second round if one is needed.

It has two readers who know nothing but what it says: the `executor`, who builds from it, and the `reviewer`, who looks for what the plan asks and the diff lacks, and for what the diff does beyond the plan. A requirement that is not in the plan can't be found missing.

```markdown
# SNN plan: <name>

Planned by: <model>, effort <level>, <date>
Estimated time: building <time>, checks <time>
Approved by user: <date>
Checked before approval: <n> points, <n> changed the plan

## Goal
What the step delivers, in two or three sentences. Link the step in IMPLEMENTATION.md.

## Conventions touched
Frozen definitions, rules that exist twice, config keys, file format version, second definitions.

## Approach
The design, and why.

### What was tried
The claim the plan depends on most, the throwaway script or patch that tried it (path in out/), what was measured, and the result.

### Alternatives dropped
What else was considered, and why it was dropped.

## Steps
In the order they are built, each small enough to test on its own. File by file: what is added or changed. New functions with their signature and purpose. Name the documents to change and the pictures to add or retake.

## Correctness
<In a numerical project, "Numerics":> units, what is conserved, stability, what must stay bit for bit the same, what the second definitions must reach.

## Tests
New tests and what each proves, and how each is broken on purpose to see it fail. Which existing tests must not change. A step that changes code has at least one new or changed test.

For each test: the input, the expected value, and where that value comes from (a published formula, a second definition, a hand calculation, real data). Never the output of the new code. A pinned result that changes on purpose is named here with the reason.

## Done when
The exact commands and the expected output.

## Risks
What is most likely to go wrong, and what to do if it does.

## Out of scope
What the step must not do, even if tempting.

## Execute notes
Filled in while the step is built: where reality differed from the plan. A second round of the plan, if one was needed, goes below it, dated, with the user's approval.
```

## 8. Checks before the user reviews

The checks, their order and the form of the summary are in `.claude/skills/step/checks.md`. `CLAUDE.md` has the rule on tests, as it holds for every session. The reasons:

- **A test that passes with its rule broken proves nothing.** That is why each new test is seen to fail once.
- **The checks are in a file of their own,** beside the `step` skill, because Claude Code keeps only the beginning of a skill after it compacts a conversation. Claude reads them when they are needed.
- **Three reviews, because each sees something else.** The `reviewer` asks whether the change does what the plan says. `/code-review` looks for bugs without the plan. Codex is another company's model.
- **Codex runs behind a fence.** `tools/codex-review.sh` sends OpenAI only the files git knows, the plan and the diff: in the fence the project folder, its data and the rest of the home folder don't exist and only OpenAI's servers can be reached. The fence is tested before every review. Codex's own permission settings are not used for this, because it runs without them if they are missing or a wrong option is given.
- **Codex gets no second round.** After the fixes the `reviewer` gets only what the fixes changed, which is cheaper and leaves Codex's limit for the next step.
- **One pass counts everywhere.** Every full test run goes through the stop hook's script, which records the pass for exactly this code. Before, a run by hand didn't count for the hook, which then repeated minutes of tests on the same code. The clean checkout runs them in any case, as it looks for what the working folder hides.
- **The code is reviewed before the documents are done.** `/code-review` and Codex don't judge the documents, so they need not wait for them, and if they are back by the time the documents are done, the `reviewer` sees the change with their findings fixed.
- **The checks run side by side** where they can, because long builds and reviews would otherwise add up. Timings are the exception: a build beside them makes their numbers wrong.
- **Only a timing has the computer to itself.** For a day every heavy job ran alone, and a long study held up every test. Now they run side by side. Two test runs at once each take longer, as one can use every core, but a short job no longer waits behind a long one. A timing beside another job would be wrong, no session can see the jobs of another, and a rule on paper leaves it to each session to remember. So `~/.claude/tools/heavy.sh` sees to it, for all projects and for work outside them. A timing waits until every job has ended, also those started without the script, which it knows by name. New jobs wait from the moment it asks, or with several sessions at work it might never get its turn. The user is told for which job something waits and about how long: the script keeps the times of earlier runs, and the hook hands back to Claude at once instead of waiting in silence. Not limited: how many jobs run at once, and their memory together. The hook waits for whatever else builds in its build folder, as two builds there would spoil each other; for builds by hand that is a rule in `checks.md`.

## 9. Buffer steps

A buffer step ends every milestone. It runs like any other step, with the additions in the skill `buffer-step` (`.claude/skills/buffer-step/SKILL.md`). The reasons: unchecked things pile up otherwise, refactors are safer when no feature is built beside them, and a look back at the findings and later fixes shows which test, check or rule was missing.

## 10. Records

Claude's main session writes the records and the commit message.

**`STATUS.md`** is read first after a break. Its sections:

- **Current step**: a paragraph per recent step, newest first: what it did, where the rules now live (named sections of headers, documents), and what the user decided. A new decision replaces the older text it overrides; `HISTORY.md` keeps the old one.
- **Done**: one line a step: `- SNN: what it did. N tests. Approved <date>.`
- **Not yet checked**: what a step could not check (by eye, at other sizes, other inputs), with the step's name. A buffer step empties it.
- **Known limits**: what is accepted as it is, each with its reason and where it was measured.
- **Conventions**: a pointer to `docs/conventions.md`.
- **Next action**: exactly what the next session does, what to read first, and which model, if it is not Opus (section 6).
- **Open questions**: findings outside a step's scope, ideas a review left, measurements for later.

**`HISTORY.md`** gets one entry per step, added at the end and not changed later, except for "Fixes needed after merge":

```markdown
- SNN (<name>): approved <date>. <N> tests, passing in <preset>. <Whether behaviour, config or file formats changed.>
  - **Asked** (user): what the user asked for, if the step was not a drafted one.
  - **Built:** what exists now, and where.
  - **Decided** (user, <date>): the choices made, with the values, and the options that were not chosen.
  - **Measured** / **Found:** numbers and surprises, with the command, script or document they come from.
  - **Written:** documents changed, branch, who wrote them, how many statements Claude corrected, and Codex's tokens.
  - **By eye** (user, <date>): what the user looked at, and what they found.
  - **Checks:** the presets that passed, the programs started (smoke, shading, timings), the rules broken on purpose and whether each was caught, outputs before and after a refactor or `/simplify`; what was run beyond the tests.
  - **Reviews:** `reviewer`, <n> findings, <n> held up, <n> of those only it found. `/code-review <level>`, <n> findings, <n> held up, <n> of those only it found. Codex (<model>, <n> tokens), <n> findings, <n> held up, <n> of those only it found; or why it didn't run. <What was left unfixed.> `/simplify` <ran or skipped, and why>. <Whether the changes made after the review were reviewed again.>
  - **Size:** long functions and files, with reasons.
  - Models: plan <model>/<effort>, executor <model>/<effort>, reviewer <model>/<effort>
  - Time, estimated / actual: building <e> / <a>, checks <e> / <a>
  - Review rounds before approval: <n>
  - Plan changes while building: <none | what>
  - Fixes needed after merge (filled in later): <none | step and what>
  - Not checked: what, and why.
```

Claude reads the main session's effort with `echo $CLAUDE_EFFORT` when it drafts the plan; the subagents' efforts are in their files. The estimated time comes from the plan.

The model and time lines make steps comparable: fewer review rounds, fewer plan changes and fewer later fixes show whether the split between planner, `executor` and `reviewer` pays off.

**`docs/conventions.md`** holds only rules that a later step could break without knowing. It is grouped by area, with the code's folder in each heading. A rule a test enforces shrinks to a pointer to that test. A rule that belongs to one piece of code lives in a header comment there, under a name in capitals (`FILE LAYOUT`, `ROUNDING`), and Conventions points to it by that name and file.

**`PLAN.md`'s decision log** gets a row for every decision of the user that changes the plan: the date, what was decided, and the reasoning or the options that were not chosen. The log is authoritative, and the reasoning sections below it are kept as the record.

## 11. Accuracy, research and trials

These are for projects whose results are numerical or visual. Use what fits.

- **Frozen definitions.** An algorithm whose output later work depends on (noise, routing, a file format) is written out exactly in its header comment: order of operations, tie-breaks, constants. A change to it is named in the step's "Conventions touched" and breaks pinned values on purpose.
- **Pinned results.** Golden hashes or pinned values in the tests catch any change of output. Record them per build preset. For reproducibility in C++: `-ffp-contract=off`, never `-ffast-math`, no `std::` random distributions (their output differs between library implementations).
- **Second definitions.** Core algorithms have an independent implementation (for example Python scripts in `tools/python/`), written from the header's definition, not from the code. The tests run it on a small input and compare, bit for bit where possible. A change of definition goes into the header first, then into the script from the header. Each test case must check that it reaches what it is for (a case meant to test an overflow must have one).
- **Rules that exist twice** (a constant in a shader and in C++, a colour ramp in two places): Conventions lists them, every change touches every copy, and a test that the copies match is better than the list.
- **Conservation.** Where something must balance (water, mass, money), a ledger sums both sides separately with compensated summation, and the tests require a residual below a stated limit.
- **Two sizes, two time steps.** Every numerical process is tested at two resolutions and two step lengths, so results do not depend on the grid or `dt` without anyone knowing.
- **Tests that are seen to fail.** A new test counts only once it has failed with its rule broken on purpose (`CLAUDE.md`). Each test case must also reach what it is for: a refusal test must fail for the right reason, not because another input was left at zero.
- **Same output after a refactor.** A refactor or a `/simplify` change must not change results. Outputs (pictures, saved states, figures) are compared byte for byte before and after, and the record says so. Only paths, times and the program's version may differ.
- **Sanitizers and presets.** The stop hook's debug build has AddressSanitizer and UBSan, with warnings as errors. A step also passes the release build (other optimisation, other rounding risks) and, where threads are touched, a ThreadSanitizer build.
- **Model cards** (`docs/models/`): one per process: purpose, the exact steps in order, parameters with units, the papers and where the project departs from them, limits, how it is checked. Updated whenever the process changes.
- **Studies** (`docs/studies/`): measurements that decisions rest on, against real data or published values, with how they were made, so they can be run again.
- **Research** (`docs/research/`): written from the saved notes and sources (section 6), with what it means for the project and the options it leaves. Formulas are checked against their papers. Separate subagents check a research document against its sources, the code and the arithmetic, and the record says whether a human read them too. No GPL code is copied.
- **Throwaway trials** live in `out/<step>/` and are never committed. The plan and the record say where they are, so that a later session can use them. Large outputs go there too, not in `/tmp`. Claude lists what `out/` holds in Next action, and after every step deletes what is no longer needed (`step` skill, "Clean-up").
- **A reference look.** If the user has a picture of how the result should look, Claude keeps it in mind when planning and judging visual steps. It is not committed if it is someone else's work.

## 12. Working habits (save to Claude's memory)

The user's other corrections and requests are now rules in `CLAUDE.md` and the skills. One depends on the computer. Claude saves it as a feedback memory in the new project:

- **Large outputs on disk.** `<If /tmp is RAM-backed on this machine:>` big runs and files go into `out/`, not the scratchpad.

## 13. Templates

### `.claude/skills/` and `.claude/hooks/branch-guard.sh`

The skills and the branch guard are not templates: they come from `project-claude/` and are the same in every project, so a newer version is copied over the old one. `step`, with its `checks.md`, says how a step runs, `buffer-step` what a buffer step adds, and `write-docs` how Codex writes. The guard refuses edits and commits where no work belongs (section 3). `.githooks/`, which switches it on for commits, is ready to use too.

### `CLAUDE.md`

```markdown
# Working on <project>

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

- **Branch first.** Before the first edit, a plan's included, open a branch from an up-to-date `main` that passes its tests: `step/...`, `fix/...`, `docs/...`, `chore/...`, `plan/...`. Unrelated work gets its own, in a worktree if the folder holds another session's unsaved work. Delete merged branches, pushed ones on GitHub too. `branch-guard.sh` checks part.
- If a small fix turns out bigger, stop and plan. Otherwise run the stop hook, and checks 7 and 8 of `.claude/skills/step/checks.md` if they apply.
- **Commit each working stage:** the approved plan, the `executor`'s report, the user's look, review fixes, any pause. If `post-commit` pushes the branch ("Remote"), don't amend or rebase it: merge `main` in.
- Commit messages: a subject (what changed, or "unfinished"), short bullets, attribution lines.
- Two approvals: the plan, before any code changes, and the finished work, before the merge. The second covers records, merge (`git merge --no-ff`) and pushing `main`. Don't ask again. Branch commits and pushes need none.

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

- **Build and test:** `<configure, build and test commands>`
- **Other presets:** <release; tsan where threads are touched>
- **Stop hook's log:** `<build dir>/claude-stop-hook.log`
- **Program code:** `<paths>`
- **Reviewed at `high`:** <the parts where a mistake is hard to see>
- **Second definitions:** <which independent checks the tests run, on what, and the command>
- **Rules that exist twice:** <name them>
- **Config files:** <every file in `configs/`>
- **Windows:** <Run smoke tests and screenshots unseen, with `python3 tools/python/run_hidden.py <program> ...`; only frame timings with `run_beside.py`, behind the user's windows. Where `run_hidden.py` can't run (it needs KDE Plasma 6), start the program directly>
- **Remote:** <`origin`, or none; whether `main` is pushed to it, and whether `post-commit` pushes the branches>
- **Heavy jobs** (<full builds, tests, studies: the commands>): start in the background with `~/.claude/tools/heavy.sh <command>`; timings (<the commands>) with `--timing` before the command, to run alone. If it says it waits, tell the user for what and how long.

## As the project grows

- Prefer a test or script to a written rule.
- Put a rule in a header comment next to its code, and point to it from Conventions.
- Keep this file under 1,400 words; step- or area-specific things go into `STATUS.md` or the code.
```

### `STATUS.md`

```markdown
# Status

Read this first after a break. Claude updates it at the end of every step. Step numbers refer to the entries in `HISTORY.md`, the full record of each step.

## Current step

## Done

## Not yet checked

## Known limits

## Conventions

The rules later steps depend on are in `docs/conventions.md`, grouped by area.

## Next action

## Open questions
```

### `HISTORY.md`

The entries are added at the end, in the format of section 10. Only the "Fixes needed after merge" lines are changed later, by buffer steps.

```markdown
# History

The full record of every step, oldest first. `STATUS.md` says where the project stands now. Entries are added at the end of a step and not changed later, except for "Fixes needed after merge", which the next buffer step fills in.

## <Milestone, e.g. M0: Walking skeleton>

- S1 (<name>): approved <date>. <N> tests, passing in <preset>. <Whether behaviour, config or file formats changed.>
  - **Built:** what exists now, and where.
  - **Decided** (user, <date>): the choices made, with the values, and the options that were not chosen.
  - **Written:** documents changed, branch, writer, number of statements Claude corrected, Codex's tokens.
  - **Checks:** the presets that passed, the programs started, the rules broken on purpose and whether each was caught.
  - **Reviews:** `reviewer`, <n> findings, <n> held up, <n> of those only it found. `/code-review <level>`, <n> findings, <n> held up, <n> of those only it found. Codex (<model>, <n> tokens), <n> findings, <n> held up, <n> of those only it found. `/simplify` <ran or skipped, and why>. <Whether the changes after the review were reviewed again.>
  - **Size:** long functions and files, with reasons.
  - Models: plan <model>/<effort>, executor <model>/<effort>, reviewer <model>/<effort>
  - Time, estimated / actual: building <e> / <a>, checks <e> / <a>
  - Review rounds before approval: <n>
  - Plan changes while building: <none | what>
  - Fixes needed after merge (filled in later): <none | step and what>
  - Not checked: what, and why.
```

A step leaves out the lines it has nothing for, such as **Asked**, **Measured** or **By eye**. Section 10 lists them all.

### `docs/conventions.md`

```markdown
# Conventions (later steps depend on these)

The skill `step` and its `checks.md` say how they are used: name the ones a step touches in the first message, update them in check 7, tidy them in buffer steps. Rules that a test enforces should shrink to a pointer to that test; rules that belong to one piece of code should live in its header.

## <Area> (`src/<folder>`)

- **<The rule, in bold, as one sentence>** (<NAMED SECTION>, `<header>`). <Why it matters, and which test or second definition holds it.>
```

### `executor.md` and `reviewer.md` (the subagents)

In `~/.claude/agents/` they serve every project; in the project's `.claude/agents/` only that one, and there they win over a personal agent of the same name. Claude Code picks up new files without a restart. The project's copies are committed, so that a change to them shows up in the diff and the reviews.

`executor.md`:

```markdown
---
name: executor
description: Implements an approved plan step by step and runs the tests. Use only after the user has approved a written plan.
model: claude-opus-5-6
effort: medium
---
You implement a plan the user has already approved. The task message gives the plan or its path.

- Read the whole plan and the code it touches before you change anything.
- If the project's `CLAUDE.md` says that Codex writes its texts, leave all documents to the main session and use simple
  interface text, which it replaces later. Otherwise write the documents and texts the plan asks for.
- Work through the steps in order. Build only what the plan asks for.
- Run the tests the plan or the project names, after each step where that is practical and always at the end.
  If the project has `.claude/hooks/test-on-stop.sh`, make the full run at the end with it, once the code is final:
  `echo '{}' | .claude/hooks/test-on-stop.sh`. It records the pass, so that nobody repeats it on the same code.
- Never make a test pass by special-casing it, loosening a tolerance, changing an expected or pinned value, or
  skipping it, unless the plan says so. If a test seems wrong, stop and report it.
- Keep slow commands short without dropping any: run independent ones together, the heavy ones (full builds, test runs, long
  studies) each started with `~/.claude/tools/heavy.sh <command>` if that exists, and a timing with
  `~/.claude/tools/heavy.sh --timing <command>`, which then runs alone. The hook's script does so by itself. Never build
  twice at once in the same build folder. Make a script you write to check or measure something finish in about a minute, unless a reliable answer needs
  longer.
- If the plan doesn't fit the code (a wrong assumption, a missing step, a conflict), stop. Don't improvise or
  re-plan. Report what you found, what is done and what isn't.
- Don't commit or push unless the plan says so.

Report at the end: the steps done, the files changed, every existing test you changed and why, the test commands with
their results, and anything skipped or different from the plan. Report failing tests as failing.
```

`reviewer.md` can only read (`tools`) and does not load any `CLAUDE.md` (`omitClaudeMd`), so nothing but the plan and the diff shapes its view:

```markdown
---
name: reviewer
description: Read-only review of a finished change against its plan. Give it only the plan and the diff, as text or file paths.
tools: Read, Grep, Glob
model: claude-opus-5-6
effort: high
omitClaudeMd: true
---
You review a change against its plan. You get the plan and the diff, nothing else. You can't change anything.

Look for:
1. Bugs: inputs or states in which the change gives a wrong result or fails.
2. Missed requirements: what the plan asks for and the diff lacks.
3. Deviations: what the diff does differently from the plan, or beyond it.
4. Weak tests: an expected value that doesn't come from the plan or a named source, a test that would pass with the
   rule it checks broken, and existing tests that were loosened, skipped or changed without the plan asking for it.

Open the surrounding code only to confirm or rule out a finding. If the plan or the diff is missing, say so
and stop.

Report the findings, most severe first, each with file and line, what is wrong and a concrete case in which it
shows. Mark what you couldn't confirm. If you find nothing, say so; don't pad the list with style remarks.
```

### `~/.claude/CLAUDE.md` (optional: the core of the workflow in every project)

It is the user's own file, so Claude adds this only with the user's approval, and to what is already there. A project's `CLAUDE.md` from the template above says the same in more detail.

```markdown
# Workflow

- Small fixes: do them directly, without this process.
- Bounded changes (the behaviour changes in a known way, under about 200 lines of program code, and no file format,
  public interface or pinned result changes): show me a plan of half a page and wait for my approval. Build it yourself, then
  give the `reviewer` subagent only the plan and the full diff, new files included. Show me its findings.
- Everything larger: write a plan first and wait for my approval. Then hand the approved plan to the `executor`
  subagent. When it is done, give the `reviewer` subagent only the plan and the full diff, new files included. Show me
  its findings.
- A project's own `CLAUDE.md` can set stricter limits and name other reviews for these sizes.
- Don't pass a model or effort when starting them; their files set both.
- Everything runs on Opus 5.6. Suggest Fable only for vague, open-ended planning or a second opinion on a major
  architecture decision.
- Start heavy jobs (full builds and test runs, long studies, timings), in and outside projects, in the background with
  `~/.claude/tools/heavy.sh <command>`. They run side by side, except a timing: start it with `heavy.sh --timing
  <command>`, and it has the computer to itself. Read the output: if a job waits, tell me for which one and about how
  long. A project's stop hook does this by itself. Never build twice at once in the same build folder.
```

### `.claude/settings.json`

Opus is the default model, and the branch guard and the stop hook are set up here. Commit this file and the hooks, so that a change to them shows up in the diff and the reviews. Settings for this computer only go into `.claude/settings.local.json`, which the `.gitignore` below leaves out. The settings that live outside the repository (effort, auto-mode rules) are in section 1. To fix the effort for one project, add `"modelSettings": {"claude-opus-5-6": {"effortLevel": "high"}}`. Its keys are full model IDs, so an entry for one version does nothing for the next: update it when the model changes.

```json
{
  "model": "opus",
  "hooks": {
    "PreToolUse": [
      {
        "matcher": "Edit|Write",
        "hooks": [
          {
            "type": "command",
            "command": "\"$CLAUDE_PROJECT_DIR\"/.claude/hooks/branch-guard.sh",
            "timeout": 10
          }
        ]
      }
    ],
    "Stop": [
      {
        "hooks": [
          {
            "type": "command",
            "command": "\"$CLAUDE_PROJECT_DIR\"/.claude/hooks/test-on-stop.sh",
            "timeout": 1200,
            "statusMessage": "Stop hook: building and running the tests"
          }
        ]
      }
    ]
  }
}
```

### `.claude/hooks/test-on-stop.sh`

Builds and tests whenever Claude stops and no run has passed on this code yet, in the checkout the session works in, also if that is a worktree. It does nothing while the `executor` is at work, and runs at the next stop after that. **Every full test run goes through this script,** by hand too (check 1 in `checks.md`): it records a pass for the content of the files, in the git folder that all worktrees share, so nobody repeats it on the same code. The build and tests are a heavy job, so it needs `~/.claude/tools/heavy.sh` (section 8); behind a timing, or another build in the same build folder, the automatic run hands back to Claude at once. Make it executable (`chmod +x`). It also needs `jq`. Adapt the part marked ADAPT at the top; the rest is the same in every project, so a newer version replaces it as a whole. Keep the tests fast enough to run at every stop: for C++, a debug build at `-O1` (with AddressSanitizer and UBSan, warnings as errors) and tests run in parallel help most.

```bash
#!/usr/bin/env bash
# Stop hook: when no run has passed on this code yet, build and run the tests.
#
# - The executor subagent is still building: exit 0, the code is half-written.
# - This code has passed, in this checkout or another worktree: exit 0 at once.
# - Tests fail: exit 2 with the reason as JSON on stdout, so Claude is shown the
#   failure and keeps working. Not on stderr alone: Claude Code takes "No such
#   file" there (a missing header) for a missing hook, and lets Claude stop.
# - Claude already continued once because of this hook (stop_hook_active):
#   let it stop, and warn the user if the tests still fail.
#
# By hand, for every full test run: echo '{}' | .claude/hooks/test-on-stop.sh
# With --always it runs although this code has passed. The clean checkout needs
# that: it looks for files that git ignores, which the fingerprint can't see.
#
# It tests the checkout the session works in: Claude Code runs the main folder's
# copy for a session in a worktree, and that hands over to the worktree's own. A
# run by hand tests the checkout the script lies in. A repository below a folder
# called out is not supported. Test: tools/stop-hook-test.sh
#
# Passes are recorded in the git folder, which all worktrees share, in a file
# named by a fingerprint of this script and of every file the build and tests read.
#
# The build and tests are a heavy job (~/.claude/tools/heavy.sh): they run beside
# others, but wait for a timing, which has the computer to itself, and for whatever
# else builds or tests in the same build folder. The automatic run
# doesn't wait in silence: it exits 2, so that Claude tells the user what the tests
# wait for and starts them by hand. A run by hand waits as long as it takes, so
# start it in the background.
set -uo pipefail

# ADAPT, down to the line of dashes: this project's values.
build_dir=build/debug   # where the log goes
paths=(CMakeLists.txt CMakePresets.json src tests)   # everything the build and tests read
build_and_test() {
    # A worktree lacks what git ignores. If the tests need some of it, such as a
    # Python environment, link it here from the main folder.
    # Configure every time (about 1 s), so preset changes always apply.
    cmake --preset debug &&
        cmake --build --preset debug &&
        ctest --preset debug --output-on-failure
}
# ---- From here on the same in every project ----

always=false
[ "${1:-}" = "--always" ] && always=true

input=$(cat)
cd "$(dirname "$(readlink -f "$0")")/../.." || exit 0

# Hand over to the checkout of the session's folder, if it is another one of this
# repository. A trial's checkout under out/ counts as the one around it. The folder
# is where the session stands: nothing tells a worktree it works in from one it only
# looks into, so stopping there leaves the session's own code to the next stop.
common_dir() { git -C "$1" rev-parse --path-format=absolute --git-common-dir 2>/dev/null; }
folder=$(jq -r '.cwd // empty' <<<"$input" 2>/dev/null)
folder=${folder%%/out/*}
if [ -n "$folder" ] && [ "$(common_dir "$folder")" = "$(common_dir .)" ]; then
    checkout=$(git -C "$folder" rev-parse --show-toplevel)
    if [ "$checkout" != "$(git rev-parse --show-toplevel)" ]; then
        copy=$checkout/.claude/hooks/test-on-stop.sh
        [ -x "$copy" ] && exec "$copy" <<<"$input"
        echo "Stop hook: the tests did not run, as there is no $copy. Merge main into that branch." >&2
        exit 1
    fi
fi

active=$(jq -r '.stop_hook_active // false' <<<"$input" 2>/dev/null)

# background_tasks lists what is still running when Claude stops.
if jq -e 'any(.background_tasks[]?; .agent_type == "executor")' <<<"$input" >/dev/null 2>&1; then
    exit 0
fi

heavy=$HOME/.claude/tools/heavy.sh
self=.claude/hooks/test-on-stop.sh
log="$build_dir/claude-stop-hook.log"
fail_stamp="$build_dir/.claude-tests-failed"
passes="$(git rev-parse --path-format=absolute --git-common-dir)/claude-tests-passed"

# Hash of every tracked or untracked (not ignored) file the build and tests
# read. A deleted file drops out of the list, which changes the hash too.
# Sorted, as git lists a file elsewhere once it is added.
fingerprint() {
    git ls-files -co --exclude-standard -z -- "${paths[@]}" "$self" \
        | LC_ALL=C sort -zu | xargs -0 -r sha256sum 2>/dev/null | sha256sum | cut -d' ' -f1
}

by_hand=true
[ "$(jq -r '.hook_event_name // ""' <<<"$input" 2>/dev/null)" = "Stop" ] && by_hand=false

mkdir -p "$build_dir"
# One build at a time in this build folder: a lock for runs of this script, a look at
# the processes for a build or test that was started without it. Before the
# fingerprint: whoever waited here then finds what the other run recorded.
build_program() {   # the program that builds or tests in the build folder, if any
    local pid folder name in
    folder=$(readlink -f "$build_dir")
    for pid in $(pgrep -r R,S,D -x 'cmake|ctest|ninja|make'); do
        name=$(cat "/proc/$pid/comm" 2>/dev/null) in=$(readlink "/proc/$pid/cwd")
        # A cmake that configures works from the top folder, for whichever preset.
        if [[ $in/ == "$folder"/* || $name:$in == "cmake:$PWD" ]]; then echo "$name"; return; fi
    done
    return 1
}
if [ "${CLAUDE_HEAVY_JOB:-}" = 1 ]; then
    exec 9>"$build_dir/.claude-tests-lock"
    told=
    while true; do
        if ! flock -n 9; then
            other="another run of these tests, or a build that holds their lock, in $PWD"
        elif program=$(build_program); then
            other="$program, which already builds or tests in $PWD"
        else
            break
        fi
        $by_hand || { echo "$other"; exit 75; }   # 75: as heavy.sh --now says that it would wait
        [ "$other" = "$told" ] || echo "Waiting for: $other" >&2
        told=$other
        sleep 1 9>&-
    done
fi
code=$(fingerprint)

if ! $always && passed=$(cat "$passes/$code" 2>/dev/null); then
    echo "The tests have passed on this code: $passed"
    exit 0
fi

# A run by hand already waits or tests here, and Claude is told when it ends. Not
# for an automatic run of another session (--now): that one tells only its own Claude.
if ! $by_hand && [ "${CLAUDE_HEAVY_JOB:-}" != 1 ]; then
    for run in $(pgrep -f '^bash .*/heavy\.sh ([^-].*\| *)?[^ |]*\.claude/hooks/test-on-stop\.sh'); do
        [ "$(readlink "/proc/$run/cwd")" = "$PWD" ] && exit 0
    done
fi

if ! $always && [ "$(cat "$fail_stamp" 2>/dev/null)" = "$code" ]; then
    unchanged=" (code unchanged since that run)"
elif [ "${CLAUDE_HEAVY_JOB:-}" != 1 ]; then
    # Start over as a heavy job: by then the code may have changed, or passed in
    # another worktree.
    if [ ! -x "$heavy" ]; then
        echo "Stop hook: the tests did not run, as $heavy is missing. It is in the workflow's dot-claude/tools/." >&2
        exit 1
    fi
    $by_hand && exec "$heavy" "$self" "$@" <<<"$input"
    out=$("$heavy" --now "$self" "$@" <<<"$input")
    status=$?
    if [ $status -ne 75 ]; then
        [ -z "$out" ] || printf '%s\n' "$out"
        exit $status
    fi
    if [ "$active" = "true" ]; then
        jq -n --arg m "Stop hook: the tests have not run yet. They wait for: $out" '{systemMessage: $m}'
        exit 0
    fi
    jq -n --arg r "Stop hook: the tests have not run yet. They wait for: $out
Now start them in the background, where they wait their turn: echo '{}' | $(printf %q "$PWD/$self")
Then tell the user in one or two plain sentences that the tests wait, for which job in which folder, since when and about how much longer, if that is known. Then stop. You are told when they end." \
        '{decision: "block", reason: $r}'
    exit 2
else
    unchanged=""
    rm -f "$fail_stamp"   # the log it belongs to is overwritten now
    build_and_test >"$log" 2>&1 9>&-   # what it leaves running must not keep the lock
    status=$?
    # An edit during the run: nobody knows which version was tested.
    same=true
    [ "$(fingerprint)" = "$code" ] || same=false
    if [ $status -eq 0 ]; then
        if ! $same; then
            echo "Stop hook: the tests passed, but the code changed during the run, so the pass doesn't count." >&2
            exit 1
        fi
        if mkdir -p "$passes" && echo "$(date '+%F %H:%M') in $PWD, log: $log" >"$passes/$code"; then
            echo "The tests pass. Log: $PWD/$log"
        else
            echo "The tests pass, but the pass could not be recorded in $passes. Log: $PWD/$log"
        fi
        exit 0
    fi
    if $same; then
        echo "$code" >"$fail_stamp"
        rm -f "$passes/$code"   # an older pass on this code no longer counts
    fi
fi

if [ "$active" = "true" ]; then
    jq -n --arg m "Stop hook: the build or tests fail$unchanged. Full log: $PWD/$log" \
        '{systemMessage: $m}'
    exit 0
fi

{
    echo "Stop hook: the build or tests fail$unchanged. Fix this before stopping."
    echo "If you must stop anyway (for example, to ask the user something), say that the tests fail and why."
    echo "If the failure was not caused by the code (a killed run, a flaky test), run this script again: echo '{}' | $(printf %q "$PWD/$self") --always"
    echo "Full log: $PWD/$log. Last 40 lines, passing tests left out:"
    grep -vE '^ +Start +[0-9]+: |Test +#[0-9]+: .*Passed' "$log" | tail -n 40
} | jq -Rs '{decision: "block", reason: .}'
exit 2
```

### `.gitignore` (the workflow's part)

```
build/
out/
.claude/settings.local.json
.claude/worktrees/
```

### The window scripts in `tools/python/` (only if the program opens windows)

They are files of their own: `run_beside.py`, and `run_hidden.py` with its test `test_run_hidden.py`.

- **`run_hidden.py`** runs a program without showing its windows, in a window manager of its own that draws to no screen. It is for smoke tests and screenshots. Its times mean nothing. It needs KDE Plasma 6, `dbus-run-session` and `bwrap`; where it can't run, it exits with 125 and never opens a window on the desktop.
- **`run_beside.py`** opens the program's windows on the terminal's workspace, behind the other windows, and leaves the keyboard focus alone. It is for frame timings, which need a real screen. It is made for KDE Plasma 6 on Wayland. On other desktops it runs the program anyway, with a warning, so another desktop needs its own version (for X11, `wmctrl` or `xdotool` can move a window by its process id).

## 14. Keeping it working

- When the workflow itself changes, change this file, `CLAUDE.md` and the skills together, on a branch of their own (`chore/...`), with the same review. After a change to a script in `tools/` or a hook, run its own test (`branch-guard-test.sh`, `post-commit-test.sh`, `stop-hook-test.sh`, `codex-review-test.sh`, `codex-write-test.sh`, `test_check_docs.py`, `test_run_hidden.py`), as the project's test run doesn't. The test of `heavy.sh` and of the hook's waiting is `dot-claude/tools/heavy-test.sh` in the workflow's repository. That one and `test_run_hidden.py` have time limits, but run beside other jobs like any test. If a limit fails while the computer is busy, run the test again before the failure counts. Write the reason into `PLAN.md`'s decision log or the commit body.
- Measure the workflow too: the model lines in `HISTORY.md` show whether a change (another model, another split of the work, earlier looks) gave fewer review rounds, fewer plan changes and fewer later fixes. Before a decision such as a plan renewal, fill in the open "Fixes needed after merge" lines and compare the steps since the change with a baseline. Record the decision in `PLAN.md`'s decision log.
- Look for lost time in the session logs now and then. A slow stop hook can take a large share of a session; running the tests in parallel and building debug at `-O1` can make it many times faster.
- Keep the stop hook fast. A slow hook makes every stop expensive; speed up the debug build before cutting tests.
- **Watch the first few steps.** Does the `executor` stop when it should, are plans complete enough to build from, and does the `reviewer` find what `/code-review` does not? After ten steps with all three reviews, count the Reviews lines of `HISTORY.md`. A review that found nothing valid on its own is dropped, with the user's approval. For Codex, weigh its tokens in the Reviews and Written lines against what only Codex found.
- **When a new model arrives,** set the effort again (a level saved for one version may not carry over) and test the workflow again: leave out one part for a few steps and compare the `HISTORY.md` lines.
