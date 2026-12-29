# Open questions

Findings outside a step's scope and ideas for later. Moved out of `STATUS.md` on 2026-12-29.

From step 10 and the security check of 2026-12-29, none of them urgent:

- A project page reads its entry's files twice (`entries/find-entry`, then `entries/languages-with`). With 60 entries, passing on the language already found would save a third of the reads.
- Nothing checks the libraries for new advisories automatically (`docs/conventions.md`, Dependencies). A weekly CI job could.
- An accepted upload has its metadata removed twice: in `admin_image/upload-error`, to see whether the image is complete, and in `admin_media_files/upload!`.
- `entries/->entry` checks an entry's links with `markdown/safe-url?` but not its `cover_image`, which `views/projects.clj` checks. In one place it couldn't be forgotten by the next code that uses it.
