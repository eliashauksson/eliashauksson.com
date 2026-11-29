# Development workflow. `make help` lists targets.
.DEFAULT_GOAL := help
.PHONY: help deps totp-secret repl run watch test test-clj test-cljs lint fmt fmt-check cljs-release build ci hooks clean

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

test: test-clj test-cljs ## Run all tests

test-clj: ## Run Clojure tests (kaocha); pass args via ARGS="--watch"
	clojure -M:test $(ARGS)

test-cljs: node_modules ## Run ClojureScript tests on Node
	$(SHADOW) compile test
	node target/cljs-test/tests.js

lint: ## Lint with clj-kondo
	clojure -M:lint

fmt: ## Format all Clojure files in place
	clojure -M:fmt fix src test dev build.clj

fmt-check: ## Check formatting without changing files
	clojure -M:fmt check src test dev build.clj

cljs-release: node_modules ## Build the optimised CLJS bundles
	$(SHADOW) release app admin

build: cljs-release ## Build the uberjar at target/site.jar
	clojure -T:build uber

ci: fmt-check lint test build ## Everything CI runs

hooks: ## Install the git pre-commit hook
	ln -sf ../../scripts/pre-commit .git/hooks/pre-commit
	@echo "pre-commit hook installed"

clean: ## Remove build output
	rm -rf target .shadow-cljs resources/public/js
