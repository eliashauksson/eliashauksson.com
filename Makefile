# Development workflow. `make help` lists targets.
.DEFAULT_GOAL := help
.PHONY: help deps totp-secret repl run watch test test-clj test-cljs test-nginx lint lint-sh fmt fmt-check cljs-release build ci hooks clean \
	require-host server-setup deploy rollback push-content pull-content check-live

SHADOW := npx shadow-cljs

help: ## List available targets
	@grep -E '^[a-z-]+:.*## ' $(MAKEFILE_LIST) | awk -F':.*## ' '{printf "  %-12s %s\n", $$1, $$2}'

node_modules: package.json
	npm install --no-audit --no-fund
	@touch node_modules

deps: node_modules ## Download Clojure and npm dependencies
	clojure -P -M:dev:test
	clojure -P -M:lint
	clojure -P -M:fmt
	clojure -P -T:build

totp-secret: ## Print a new ADMIN_TOTP_SECRET for the admin's one-time codes
	@clojure -M -m eliashauksson.totp

repl: ## Start a Clojure REPL with dev helpers; run (go) to serve on :3000
	clojure -M:dev

watch: node_modules ## Rebuild the CLJS bundles on change (run alongside `make repl`)
	$(SHADOW) watch app admin

run: cljs-release ## Run the site locally on :3000
	clojure -M:run

test: test-clj test-cljs test-nginx ## Run all tests

test-clj: ## Run Clojure tests (kaocha); pass args via ARGS="--watch"
	clojure -M:test $(ARGS)

test-cljs: node_modules ## Run ClojureScript tests on Node
	$(SHADOW) compile test
	node target/cljs-test/tests.js

# CI must have Nginx; elsewhere it is skipped when not installed.
test-nginx: ## Test Nginx's rate limits
	@if PATH="$$PATH:/usr/sbin" command -v nginx >/dev/null; then tools/nginx-limits-test.sh; \
	elif [ -n "$$CI" ]; then echo "nginx is missing"; exit 1; \
	else echo "nginx not installed, skipping"; fi

lint: lint-sh ## Lint with clj-kondo and shellcheck
	clojure -M:lint

# CI must have shellcheck; elsewhere it is skipped when not installed.
lint-sh:
	@if command -v shellcheck >/dev/null; then shellcheck deploy/*.sh .githooks/pre-commit; \
	elif [ -n "$$CI" ]; then echo "shellcheck is missing"; exit 1; \
	else echo "shellcheck not installed, skipping"; fi

fmt: ## Format all Clojure files in place
	clojure -M:fmt fix src test dev build.clj

fmt-check: ## Check formatting without changing files
	clojure -M:fmt check src test dev build.clj

cljs-release: node_modules ## Build the optimised CLJS bundles
	$(SHADOW) release app admin

# It deletes target/, where the stop hook's tests lie: the two wait for each other.
TESTS_LOCK := out/stop-hook/.claude-tests-lock
build: cljs-release ## Build the uberjar at target/site.jar
	@mkdir -p $(dir $(TESTS_LOCK))
	$(if $(shell command -v flock),flock $(TESTS_LOCK)) clojure -T:build uber

ci: fmt-check lint test build ## Everything CI runs

hooks: ## Switch on the git hooks, once per clone
	git config core.hooksPath .githooks
	@echo "git hooks switched on"

# --- Server (see "Deploying" in README.md). HOST is an SSH address. ----------

SRC ?= .
BACKUP_DIR ?= $(HOME)/site-backups/$(shell date -u +%Y%m%dT%H%M%SZ)
IMAGE ?= /static/img/projects/garmin-claude-coach/today.png

require-host:
	@test -n "$(HOST)" || { echo "Name the server: make <target> HOST=user@host"; exit 1; }

server-setup: require-host ## Set up or update the server: HOST=… DOMAINS="a.com www.a.com"
	@test -n "$(DOMAINS)" || { echo 'Name the host names: DOMAINS="example.com www.example.com"'; exit 1; }
	ssh $(HOST) 'rm -rf site-deploy'
	scp -qr deploy $(HOST):site-deploy
	ssh -t $(HOST) "sudo bash site-deploy/setup.sh --domains '$(DOMAINS)'"

# BRANCH_OK=1 allows another branch than main, for rehearsals.
deploy: require-host ## Test, build and install the current commit: HOST=…
	@test -z "$$(git status --porcelain)" || { echo "Commit or remove local changes first."; exit 1; }
	@test "$(BRANCH_OK)" = 1 || test "$$(git branch --show-current)" = main || \
		{ echo "Not on main (BRANCH_OK=1 to deploy this branch anyway)."; exit 1; }
	$(MAKE) ci
	commit=$$(git rev-parse --short=12 HEAD) && \
		scp -q target/site.jar $(HOST):site-$$commit.jar && \
		ssh -t $(HOST) "sudo site-install-release site-$$commit.jar $$commit && rm site-$$commit.jar"

rollback: require-host ## Switch the server back to the release before: HOST=…
	ssh -t $(HOST) 'sudo site-install-release --rollback'

push-content: require-host ## First fill of the server's content: HOST=… [SRC=dir] [REPLACE=1]
	@# scp follows links, which could make some other file of yours public.
	@links=$$(find $(SRC)/content $(SRC)/static/img ! -type f ! -type d) && test -z "$$links" || \
		{ echo "$(SRC) may only hold plain files and directories."; exit 1; }
	ssh $(HOST) 'rm -rf site-content && mkdir -m 700 site-content && mkdir site-content/static'
	scp -qr $(SRC)/content $(HOST):site-content/content
	scp -qr $(SRC)/static/img $(HOST):site-content/static/img
	ssh $(HOST) "rm -rf site-content/content/.trash && find site-content -name '.*.tmp' -delete"
	ssh -t $(HOST) "sudo site-import-content site-content $(if $(filter 1,$(REPLACE)),--replace) && rm -rf site-content"

# Never into the repo: it is public, and this includes drafts.
pull-content: require-host ## Back up the server's content and images: HOST=… [BACKUP_DIR=dir]
	@dir="$(BACKUP_DIR)" && \
	case "$$(realpath -m "$$dir")/" in "$(CURDIR)"/*) echo "BACKUP_DIR must be outside the repo."; exit 1;; esac && \
	mkdir -p -m 700 "$$dir" && mkdir -p "$$dir/static" && \
	rsync -a --exclude '.*.tmp' $(HOST):/srv/site/content "$$dir/" && \
	rsync -a --exclude '.*.tmp' $(HOST):/srv/site/static/img "$$dir/static/" && \
	echo "Backed up to $$dir"

check-live: ## Check a live server from outside: URL=https://… IP=… [IMAGE=/static/img/…]
	deploy/check-live.sh "$(URL)" "$(IP)" "$(IMAGE)"

clean: ## Remove build output
	rm -rf target .shadow-cljs resources/public/js
