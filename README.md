# eliashauksson.com

Personal website of Elías Hauksson, written in Clojure (Ring, Reitit, Hiccup) with small ClojureScript scripts.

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

## Contact form mail

The contact form sends over SMTP, configured with environment variables (`.env.example` lists them; `.env` files are not loaded by the app). To send from your machine, export them before starting, e.g. `set -a; . ./.env; set +a; make run`. Without them the form shows a send error and the reason is logged. Production also needs `APP_ENV=production` and a `SECRET_KEY` of at least 32 characters (`openssl rand -hex 32`).

## Admin

Setting `ADMIN_PASSWORD` turns on `/admin`; without it those URLs are a 404. It has a login, a dashboard, an editor for projects and logbook entries in both languages, and a media page for their images. The editor puts the title and text first, with the other fields in a side panel, and keeps Save in a bar at the top. The Preview toggle shows a preview that updates while you type, beside the text on wide screens; without JavaScript the editor still works, with a button that renders the preview on request. Logging in takes the password and a six-digit code from an authenticator app: `make totp-secret` prints the `ADMIN_TOTP_SECRET` to set and add to the app (required in production, optional locally). A login lasts 12 hours. Changing the password, that secret or `SECRET_KEY` signs everyone out. Production refuses to start with a password shorter than 24 characters (`openssl rand -hex 24` makes a good one).

A new entry stays a draft until you press Publish; a published one has Update and Unpublish. With JavaScript, the editor has Ctrl/Cmd+B, I and K for bold, italic and links, turns selected text into a link when you paste a URL over it (hold Shift to paste plainly), continues lists on Enter and counts words. Paste or drop an image into the text to upload it to the entry's image folder. Uploads are saved without metadata such as the GPS position of a photo. They are public right away, even when the entry is still a draft. It also warns before you leave unsaved changes, saves with Ctrl/Cmd+S, and keeps a copy of unsaved text in your browser to restore after a failed save, such as one after your login expired. That copy stays in the browser after you sign out. After saving you stay in the editor, with a link to the live page if the entry is published. The editor writes straight to the files in `content/` (or `CONTENT_DIR`), so changes made on a server aren't in git until you copy them back. Saving rewrites the fields at the top of a file: fields the editor doesn't know are kept, comment lines are not. Deleting moves the file to `content/.trash/<section>/<lang>/` with a timestamp in front of its name; to restore it, move it back and remove the timestamp.

The media page uploads images (jpg, png, webp or gif, up to 5 MB) to `static/img/<section>/<folder>/` (or under `STATIC_DIR`), and can search, rename and remove them. In the editor, an image list lets you insert an image's Markdown into the text. Renaming or removing an image doesn't update the entries that use it. Removed images go to `content/.trash/media/<section>/<folder>/`. Uploaded images are only on the server until you copy them back into git.

## Writing projects and logbook entries

Add a Markdown file to `content/projects/<lang>/` or `content/logbook/<lang>/` (`en` or `de`). The running site picks it up on the next request.

```markdown
---
title: Dynamo Buffer System
date: 2026-05-25
summary: A buffer battery and charging system for bikepacking.
tags: electronics, power
links: Source code | https://github.com/example/repo
status: in-progress
cover_image: /static/img/projects/dynamo-buffer/cover.jpg
draft: false
---

Markdown body here.
```

All fields are optional. Each is a plain `key: value` line (not YAML).

| Field | Meaning |
|---|---|
| `title` | Default: derived from the slug |
| `slug` | URL name; default: the file name (the editor gives new entries one made from the title) |
| `date` | `YYYY-MM-DD`, lists are newest first |
| `summary` | Shown in lists and above the text |
| `tags` | Comma-separated |
| `status` | Projects only, e.g. `in-progress` |
| `cover_image` | Projects only, an image path or http(s) URL |
| `links` | Projects only, buttons under the title: `Label \| url, Label \| url` (no commas inside either) |
| `related_project` | Logbook only, the slug of a project |
| `draft` | `true` hides the entry |

German is optional: while a section has no German entries, German pages list the English ones. A section without any entries is left out of the navbar.

The Markdown dialect supports `#` to `###` headings, paragraphs, `-`/`*` lists, links, images, bold, italic and fenced code blocks. An image with a title on its own line, `![alt](url "Caption")`, gets that title as a visible caption. Put images under `static/img/` and reference them as `/static/img/...`.

## Testing and building

```bash
make test     # Clojure + ClojureScript tests
make ci       # format check, lint, tests, uberjar (what CI runs)
make build    # target/site.jar → java -jar target/site.jar (run next to content/ and static/)
```

`make help` lists every target.
