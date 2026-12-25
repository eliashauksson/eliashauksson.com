# S10 plan: refactor without changing what the site does

Planned by: Opus 5.6, 2026-12-25
Estimated time: building about 15 minutes, checks about 25 minutes
Approved by user: 2026-12-25
Checked before approval: 17 points, all changed or clarified the plan

## Goal
Pages read only the content files they need, code that exists three times or more exists once, and dead CSS is gone. Every response, log line and pixel stays the same, except where "Correctness" says otherwise. There is no `IMPLEMENTATION.md`; the user asked for this step directly ("a full refactor, look where we can optimize, shorten").

## Conventions touched
- Code: "tolerate duplication until the third occurrence". It decides what is merged here and what isn't.
- Admin files and uploads: upload checks (`admin_image`, `image_metadata`). Requests and headers: `middleware`. Contact form: `contact_handler`. Their behaviour stays; these parts are reviewed at `high`.
- Rules that exist twice ("Kept in step by hand"): none changes. No config key, file format, route, limit or text changes.

## Approach
All of `src/`, `style.css` and `deploy/` was read. The code is in good shape: no unused functions, few long ones. So this is a list of targeted changes, not a rewrite. Expect about 110 fewer lines of the 6844 in `src/` and `style.css`; the bigger gain is fewer file reads.

### What was tried
**Reads per page** (`out/refactor/reads.clj`, `trial.clj`; files parsed and median time per request, handler only):

| Page | Today's content (3 files) | 60 entries per section and language, now | Same, with step 1 |
|---|---|---|---|
| `/home` | 1 file | 120 files, 11.6 ms | 2 files, 0.8 ms |
| `/de/projects` | 2 files | 180 files, 18.1 ms | 62 files, 7.2 ms |
| `/projects/entry-7` | 4 files | 260 files, 25.3 ms | 62 files, 6.8 ms |
| `/sitemap.xml` | 6 files | 720 files, 70.7 ms | 248 files, 26.8 ms |

With today's three files nothing changes measurably (1 to 2 ms per page). The cause is the navbar: to know whether a section has entries, every page parses all of them.

**Also tried:** the two copies of the image type check agree on 200 000 intact, cut and altered file starts (`sniff.clj`). `println` flushes by itself, so the `flush` after it is not needed. The flood test with a cap of 100 takes 36 ms instead of 10 s and still fails when its rule is broken (`flood.clj`).

### Alternatives dropped
- Caching parsed entries: needs invalidation, and edits must show at once. Step 1 is enough.
- Merging what exists only twice: the signed tokens of `form_token` and `admin_session`, `trash!` in `admin_files` and `admin_media_files`, the two list views, `die` in the deploy scripts (installed separately). Convention: from the third occurrence. The image type check and `insert!` are merged although they exist twice, because one copy is simply deleted and its caller already requires the other's namespace.
- A shared namespace for `localStorage`: saves no lines.
- Reformatting the admin CSS to the compact style of the rest: a large diff without effect.

## Steps
1. **`entries.clj`: stop reading at the first match.**
   - `visible-sections`: a section counts if `read-section` has at least one entry in `lang` or in `i18n/default-lang`. Don't call `list-entries`, whose sort realises everything; `read-section` is lazy.
   - `languages-with`: for each of `i18n/languages`, `some` entry of `read-section` has the cleaned slug. Returns a set. `entry-languages` stays for the sitemap.
2. **`image_metadata.clj` owns the image type.** Public `image-type [data]` returns `:jpeg`, `:png`, `:gif`, `:webp` or nil, from the checks now in `stripper`; `strip` picks the format's function by it, and `stripper` goes. In `admin_image.clj` delete `image-type`, `bytes-at?`, `ascii` and the `Arrays` import; `type-matches-name?` calls `metadata/image-type`.
3. **`log.clj` (new): stderr in one place.** `line [& parts]` prints one line. `failure [error & parts]` prints the line, then `print-cause-trace`, then flushes. Use them in `admin_editor`, `admin_media`, `admin_handler`, `admin_files`, `contact_handler`, `entries`, `config`, `mail` and `middleware`, which hold ten copies of `(binding [*out* *err*] ...)`. Texts stay exactly as they are, `WARN` and `Warning:` included.
4. **`responses.clj` (new): `html [status body]` and `plain-text [status body]`**, with the content types used now (`text/html; charset=utf-8`, `text/plain; charset=utf-8`). Replaces `handler/html`, `admin-handler/html` (also called in `admin_editor` and `admin_media`; they call `responses/html` directly, no alias stays), the end of `contact-handler/page`, three maps in `middleware` and `forbidden-response`'s map in `admin_handler`. In `handler.clj`, `/health` uses `text-route` and keeps its `text/plain` without a charset.
5. **`slug.cljc`: public `pattern`**, the string `[a-z0-9]+(-[a-z0-9]+)*`. Replaces `admin-image/folder-pattern`, the literal in `admin-entry/valid-slug?` and `slug-pattern` in `views/admin_editor.clj`; `views/admin_media.clj` uses it too. The length limits stay where they are, and so does the literal in `slug_test.cljc`, as an independent expected value.
6. **Views.** In `views/admin.clj` add `csrf-field [csrf]` and `flashes [{:keys [message error]}]` (nil without either; success has role `status`, error role `alert`) and use them in all three admin views. The editor's list of validation errors and the upload message have other markup and stay. In `views/projects.clj` check the cover image once and use the result for `:image` and the figure.
7. **Browser scripts.** Make `text-edit/on-selection` and `media-picker/insert!` public. `image-drop/add-image!` calls `media-picker/insert!`; `insert!` and `image-drop/change-text!` use `on-selection`.
8. **`style.css`.**
   - One rule for the animated underline of `.nav-right a`, `.content-back`, `.content-detail__meta a` and `.error-page a` `::after`. Each keeps exactly the states it has now: all four `:hover`, only `.nav-right a` also `.active`, only `.error-page a` also `:focus-visible`. `.error-page a::after` keeps `bottom: -6px`, in a rule after the grouped one. Delete `.u-link`.
   - Delete what nothing uses: `.admin-media-list`, `.admin-search--stacked`, `.contact__socials svg`.
   - One `[hidden] { display: none !important; }` near the top replaces the three lists of `[hidden]` selectors.
   - Delete declarations without effect: the repeated `box-sizing`, `border-radius: 0` on `.alert`, `background: none` on `.home-hero__caption`, `filter: none`, `box-shadow: none`. Keep `border-radius: 0` on inputs and buttons, which browsers round by themselves.
9. **`rate_limit_test.clj`:** the flood test uses a cap of 100 and 120 addresses.
10. **Documents** (main session, not the `executor`): the layout in `docs/architecture.md` (two new files, `image_metadata`), `STATUS.md` (the open question about the slow test is solved), `HISTORY.md`. README and pictures: nothing visible changes.

## Correctness
- **Snapshots** (the `executor` writes and runs them). Before step 1, write `out/s10/snapshot.clj`. It calls `handler/app` directly and writes status, headers, body and stderr of each request to a file.
  - Requests: every public route in both languages, 404, wrong method, HEAD, a 500; contact form valid, invalid, spam, limited, cross-site, 413, 400; admin login with and without `:admin-totp-secret`: right, wrong, limited; editor list, new, save, preview, errors, delete; media list, upload of each format, rename, paste, delete and their errors; 403s.
  - Made repeatable: `:clock` reads an atom that the script moves (a contact form needs at least 3 s between issue and submit), `signing/random-hex` returns a counter as 32 hex characters (equal tokens would count as used), and each case gets a new app, so that limits don't carry over. `:send-mail` records the form.
  - Both runs copy `test/fixtures` to the same path, `out/s10/data`, made anew each time, because log lines name it.
  - Left out: the `Last-Modified` header, `/static/css/style.css`, and every stack frame (all indented lines of a trace; only the first starts with `at`). The messages and `Caused by` lines stay.
  - Run it on a worktree of `main` (`out/s10/before`) and on the branch (`out/s10/after`).
- **The one allowed difference:** a file with an invalid date or that can't be read is logged only when it is read. Such lines (`WARN Invalid content date`, `WARN Could not read content file`) may be missing from a request, also entirely: `/home` on the fixtures logs one today and none afterwards. No line may be new or changed.
- **CSS** (main session): on the running release build, load each public and admin page at 375, 900 and 1280 px, also the contact page with an error and with a success message, the 404 page, an admin page with each kind of flash, and the editor in both modes and with a server preview; compare the computed styles of every element, `::before` and `::after` under the old and the new stylesheet. No difference allowed. Hover and focus rules are compared by reading.
- **Scripts** (main session, release build in a browser, as no test covers this wiring): Insert from the picker over a selection, paste and drop an image, focus stays in another field while an upload ends, Ctrl+B, Enter in a list, undo after each, and the phone menu.

## Tests
Existing tests keep their expected values. Only two change: the type test moves with its function, and the flood test gets smaller.

| Test | Input and expected value | Source | Broken on purpose |
|---|---|---|---|
| `visible-sections` reads little (new) | Temporary directory, both sections with three English entries: `frontmatter/parse` runs 2 times | One file per section | Back to `list-entries`: 6 |
| `visible-sections` skips drafts (new) | First file a draft, second visible: section is in the set. Only drafts: it isn't | The drafts rule | Take any file as visible |
| `languages-with` reads little (new) | Entry is the first of three files in both languages: 2 parses, `#{:en :de}` | One file per language | Back to `entry-languages`: 6 |
| `image-type` (moved to `image_metadata_test`) | As now, plus the six bytes `GIF87a` and `GIF89a`: `:gif` for both | As now; the GIF specifications' signatures | Accept only one of the two, each in turn |
| `log` (new) | `line "a" 1` gives `a 1` and a newline on `*err*`, nothing on `*out*`; `failure` with an exception that has a cause gives the text and both messages | By hand | Print to `*out*`; use `print-stack-trace`, which loses the cause |
| `responses` (new) | Status, content type and body of both | The literals in today's code | Swap the content types |
| `slug/pattern` (new, clj and cljs) | Matches `a-b2`; not `a--b`, `-a`, `A`, `a_b`, empty | The folder test's list | Allow `_` |
| Flood test (changed) | Cap 100, 120 addresses: all allowed, then `admin` too | The rule in its name | Refuse new clients at the cap |

The flood test then no longer reaches the default cap of 10 000. It never checked that number, only the rule, which is the same code for any cap.

## Done when
- `echo '{}' | .claude/hooks/test-on-stop.sh --always` passes, and `make build` afterwards.
- `diff -r out/s10/before out/s10/after` shows nothing but the allowed difference. Run the script twice on `main` first: those two must be equal.
- `clojure -M:dev out/refactor/reads.clj` shows 2 files for `/home` with 60 entries.
- `grep -rn '\*out\* \*err\*' src` finds only `log.clj`.
- The CSS comparison finds no difference, and the script checks in the browser pass.

## Risks
- A changed cascade in `style.css`, as merged rules move: above all the `bottom: -6px` of `.error-page a::after`, which must come after the grouped rule. The comparison shows it; then keep the rule apart.
- A laziness mistake in step 1 reads everything again: the parse counts catch it.
- If a snapshot differs in anything else, stop and report instead of updating the snapshot.

## Out of scope
New features, texts, dependency versions, `deploy/`, `tools/` and the workflow's files, other tests, reformatting, and everything under "Alternatives dropped".

## Execute notes
- **Built as planned** by the `executor`, which had to stop for nothing. `handler/entry-list-handler` names an intermediate value (`found`) to keep the line short.
- **The underline of `.error-page a`** now has the colour `currentColor` instead of `var(--ink)`. The link's colour is `var(--ink)`, so the computed styles are the same.
- **From `/simplify`:**
  - `entries/listed` holds the rule "own language, else the default language", which steps 1 and `list-entries` would otherwise both write out. Neither the parse counts nor the snapshots changed.
  - `position` and `text-decoration` of the underlined links moved into the grouped rule.
  - `strip` calls the format's function in the `case`, `log/failure` starts with `log/line`, and `views/projects.clj` has no `cover` function any more.
  - `padding: 0` on `.home-hero__caption` went too. Step 8 doesn't name it, but it has no effect on a `div` either.
- **From the reviews:** `.error-page a:focus-visible::after` has a rule of its own, against step 8's wording. In one list with the others, a browser that doesn't know `:focus-visible` (Safari before 15.4) would drop the underline everywhere. The tests of `log`, `image-type` and `slug/pattern` got more cases than the table lists.
- **Documents:** `docs/conventions.md` got two rules that step 10 doesn't name: log and answer through `log.clj` and `responses.clj`, and hide with the `hidden` attribute.
- **Size:** program code has 252 lines added and 336 removed, so 84 fewer. The new namespaces and docstrings take back part of what the merging saves.
