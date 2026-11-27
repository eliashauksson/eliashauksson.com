# eliashauksson.com

Personal website of Elías Hauksson, written in Clojure (Ring, Reitit, Hiccup) with a small ClojureScript bundle.

> The rewrite is in progress on branch `clojure-rewrite`; production still runs the old Flask app from `master`. See the migration table in `CLAUDE.md`.

## Requirements

Clojure CLI 1.12+, Java 21, Node 18+.

## Getting started

```bash
make deps     # download dependencies
make hooks    # install the pre-commit hook (format + lint)
make run      # http://127.0.0.1:3000
```

For interactive development run `make repl` and evaluate `(go)`, with `make watch` in a second terminal for ClojureScript.

## Testing and building

```bash
make test     # Clojure + ClojureScript tests
make ci       # format check, lint, tests, uberjar (what CI runs)
make build    # target/site.jar → java -jar target/site.jar
```

`make help` lists every target.
