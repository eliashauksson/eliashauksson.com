#!/usr/bin/env bash
# Stop hook: when no run has passed on this code yet, check the formatting, lint
# and run both test suites, all four side by side (about 2 minutes).
#
# - The executor subagent is still building: exit 0, the code is half-written.
# - This code has passed, in this checkout or another worktree: exit 0 at once.
# - Tests fail: exit 2 with the reason as JSON on stdout, so Claude is shown the
#   failure and keeps working. Not on stderr alone: Claude Code takes "No such
#   file" there (a missing file) for a missing hook, and lets Claude stop.
# - Claude already continued once because of this hook (stop_hook_active):
#   let it stop, and warn the user if the tests still fail.
#
# By hand, for every full test run: echo '{}' | .claude/hooks/test-on-stop.sh
# With --always it runs although this code has passed. The clean checkout needs
# that: it looks for files that git ignores, which the fingerprint can't see.
#
# It tests the checkout it lies in. Passes are recorded in the git folder, which
# all worktrees share, in a file named by a fingerprint of this script and of
# every file the checks read.
#
# The four checks together are one heavy job: they wait for any other on this computer
# (~/.claude/tools/heavy.sh), also for a run of this script. The automatic run
# doesn't wait in silence: it exits 2, so that Claude tells the user what the tests
# wait for and starts them by hand. A run by hand waits as long as it takes, so
# start it in the background.
#
# The release scripts and the jar are not built here: "This project" in
# CLAUDE.md has `make build` for that.
set -uo pipefail

always=false
[ "${1:-}" = "--always" ] && always=true

input=$(cat)
cd "$(dirname "$(readlink -f "$0")")/../.." || exit 0

active=$(jq -r '.stop_hook_active // false' <<<"$input" 2>/dev/null)

# background_tasks lists what is still running when Claude stops.
if jq -e 'any(.background_tasks[]?; .agent_type == "executor")' <<<"$input" >/dev/null 2>&1; then
    exit 0
fi

heavy=$HOME/.claude/tools/heavy.sh
self=.claude/hooks/test-on-stop.sh
log_dir=out/stop-hook # not in target/, which `make build` deletes
log="$log_dir/claude-stop-hook.log"
fail_stamp="$log_dir/.claude-tests-failed"
passes="$(git rev-parse --path-format=absolute --git-common-dir)/claude-tests-passed"

# Hash of every tracked or untracked (not ignored) file the checks read. A
# deleted file drops out of the list, which changes the hash too.
# Sorted, as git lists a file elsewhere once it is added.
paths=(Makefile deps.edn tests.edn shadow-cljs.edn package.json package-lock.json build.clj
    .clj-kondo src test dev resources deploy scripts)
fingerprint() {
    git ls-files -co --exclude-standard -z -- "${paths[@]}" "$self" \
        | LC_ALL=C sort -zu | xargs -0 -r sha256sum 2>/dev/null | sha256sum | cut -d' ' -f1
}

# The make targets to run. None reads what another one writes.
checks=(fmt-check lint test-clj test-cljs)
failed=()
pids=() # the checks that are running
# When this script is interrupted or times out, the checks end with it. The next
# heavy job would otherwise start beside them.
# (Not after a SIGKILL, which no script can catch.)
end_checks() {
    [ ${#pids[@]} -eq 0 ] && return
    kill "${pids[@]}" 2>/dev/null # timeout passes it on to all that make has started
    wait "${pids[@]}" 2>/dev/null
}
# Runs them side by side, each with a log of its own, and joins the logs in $log.
run_checks() {
    local check i
    for check in "${checks[@]}"; do
        timeout -k 10 900 make --no-print-directory "$check" >"$log_dir/$check.log" 2>&1 &
        pids+=($!)
    done
    for i in "${!checks[@]}"; do
        wait "${pids[$i]}" || failed+=("${checks[$i]}")
    done
    pids=()
    for check in "${checks[@]}"; do
        echo "=== make $check"
        cat "$log_dir/$check.log"
    done >"$log"
    [ ${#failed[@]} -eq 0 ]
}

mkdir -p "$log_dir"
code=$(fingerprint)

if ! $always && passed=$(cat "$passes/$code" 2>/dev/null); then
    echo "The tests have passed on this code: $passed"
    exit 0
fi

by_hand=true
[ "$(jq -r '.hook_event_name // ""' <<<"$input" 2>/dev/null)" = "Stop" ] && by_hand=false

# A run by hand already waits or tests here, and Claude is told when it ends. Not
# for an automatic run of another session (--now): that one tells only its own Claude.
if ! $by_hand && [ "${CLAUDE_HEAVY_JOB:-}" != 1 ]; then
    for run in $(pgrep -f '^bash .*/heavy\.sh ([^-].*\| *)?[^ |]*\.claude/hooks/test-on-stop\.sh'); do
        [ "$(readlink "/proc/$run/cwd")" = "$PWD" ] && exit 0
    done
fi

if ! $always && [ "$(head -n 1 "$fail_stamp" 2>/dev/null)" = "$code" ]; then
    unchanged=" (code unchanged since that run)"
    read -ra failed < <(tail -n +2 "$fail_stamp")
elif [ "${CLAUDE_HEAVY_JOB:-}" != 1 ]; then
    # Start over in the place of a heavy job: by then the code may have changed, or
    # passed in another worktree.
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
    jq -n --arg r "Stop hook: the tests have not run, as only one heavy job may run at a time. They wait for: $out
Now start them in the background, where they wait their turn: echo '{}' | $(printf %q "$PWD/$self")
Then tell the user in one or two plain sentences that the tests wait, for which job in which folder, since when and about how much longer, if that is known. Then stop. You are told when they end." \
        '{decision: "block", reason: $r}'
    exit 2
else
    unchanged=""
    rm -f "$fail_stamp"   # the log it belongs to is overwritten now
    # Only now: while this script waits for heavy.sh, bash would hold a signal back.
    trap end_checks EXIT
    trap 'exit 1' INT TERM HUP
    run_checks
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
        printf '%s\n' "$code" "${failed[*]}" >"$fail_stamp"
        rm -f "$passes/$code"   # an older pass on this code no longer counts
    fi
fi

if [ "$active" = "true" ]; then
    jq -n --arg m "Stop hook: ${failed[*]} failed$unchanged. Full log: $log" \
        '{systemMessage: $m}'
    exit 0
fi

{
    echo "Stop hook: ${failed[*]} failed$unchanged. Fix this before stopping."
    echo "If you must stop anyway (for example, to ask the user something), say that the tests fail and why."
    echo "If the failure was not caused by the code (a killed run, a flaky test), run this script again: echo '{}' | .claude/hooks/test-on-stop.sh --always"
    echo "Full log: $log. Last lines of each failed check, without colours and passing tests:"
    for check in "${failed[@]}"; do
        echo "=== make $check"
        sed 's/\x1b\[[0-9;]*m//g' "$log_dir/$check.log" | grep -vE '^(Testing .*|\[\(.*|)$' | tail -n 30
    done
} | jq -Rs '{decision: "block", reason: .}'
exit 2
