(ns eliashauksson.admin-editor-test
  "Editor requests through the whole app, on a copy of the fixture content."
  (:require [clojure.java.io :as io]
            [clojure.string :as str]
            [clojure.test :refer [deftest is use-fixtures]]
            [eliashauksson.handler :as handler]
            [eliashauksson.temp-dir :as temp-dir]
            [ring.mock.request :as mock]))

(def ^:private password "correct horse battery staple")

(def ^:dynamic *dir* nil)
(def ^:dynamic *app* nil)
(def ^:dynamic *session* nil)
(def ^:dynamic *csrf* nil)

(defn- send-request [request]
  ;; Swallows the change log and the fixtures' warning about a bad date.
  (binding [*err* (java.io.StringWriter.)]
    (*app* request)))

(defn- get-page
  ([path] (send-request (cond-> (mock/request :get path)
                          *session* (mock/header "cookie" *session*)))))

(defn- post
  "A logged-in POST with the CSRF token."
  [path params]
  (send-request (-> (mock/request :post path (merge {"csrf_token" *csrf*} params))
                    (mock/header "cookie" *session*))))

(defn- log-in []
  (let [response (send-request (mock/request :post "/admin/login" {"password" password}))]
    (first (str/split (first (get-in response [:headers "Set-Cookie"])) #";"))))

(use-fixtures :each
  (fn [run]
    (let [dir (temp-dir/create "test/fixtures/content")]
      (try
        (binding [*dir* (str dir)
                  *app* (handler/app {:content-dir (str dir)
                                      :static-dir "test/fixtures/static"
                                      :secret-key "test-secret"
                                      :admin-password password
                                      ;; 2026-03-04T05:06:07.008Z
                                      :clock (constantly 1772600767008)})]
          (binding [*session* (log-in)]
            (binding [*csrf* (second (re-find #"name=\"csrf_token\" type=\"hidden\" value=\"([^\"]+)\""
                                              (:body (get-page "/admin"))))]
              (run))))
        (finally (temp-dir/delete! dir))))))

(defn- content [path]
  (slurp (io/file *dir* path) :encoding "UTF-8"))

(defn- files []
  (temp-dir/paths *dir*))

(defn- body-of [response]
  (let [body (:body response)]
    (if (string? body) body (slurp body))))

(defn- redirects-to? [response target]
  (and (= 302 (:status response))
       (= target (get-in response [:headers "Location"]))))

(def ^:private entry
  {"title" "New Thing" "slug" "new-thing" "date" "2026-03-04" "lang" "en"
   "body" "Hello **there**." "action" "publish"})

(def ^:private editor-paths
  ["/admin/projects" "/admin/projects/new" "/admin/projects/en/alpha"
   "/admin/projects/en/alpha/delete" "/admin/logbook" "/admin/logbook/new"])

(def ^:private writing-paths
  ["/admin/projects/new" "/admin/projects/en/alpha" "/admin/projects/en/alpha/delete"])

(deftest the-editor-needs-a-session
  (let [before (files)]
    (binding [*session* nil]
      (doseq [path editor-paths]
        (let [response (get-page path)]
          (is (= 302 (:status response)) path)
          (is (str/starts-with? (get-in response [:headers "Location"])
                                "/admin/login?next=%2Fadmin%2F") path))))
    (doseq [path writing-paths]
      (is (= 403 (:status (send-request (mock/request :post path (merge entry {"csrf_token" *csrf*})))))
          path))
    (is (= before (files)))))

(deftest writing-needs-the-csrf-token
  (let [before (files)
        original (content "projects/en/alpha.md")]
    (doseq [path writing-paths
            token [nil "wrong"]]
      (is (= 403 (:status (post path (assoc entry "csrf_token" token)))) path))
    (is (= before (files)))
    (is (= original (content "projects/en/alpha.md")))))

(deftest writing-from-another-site-is-refused
  (let [before (files)]
    (doseq [path writing-paths]
      (let [request (-> (mock/request :post path (assoc entry "csrf_token" *csrf*))
                        (mock/header "cookie" *session*)
                        (mock/header "sec-fetch-site" "cross-site"))]
        (is (= 403 (:status (send-request request))) path)))
    (is (= before (files)))))

(deftest strangers-are-refused-before-their-body-is-read
  (let [huge (assoc entry "body" (str/join (repeat (* 3 1024 1024) "a")))]
    (binding [*session* nil]
      (is (= 403 (:status (send-request (mock/request :post "/admin/projects/new" huge))))))
    ;; The same body with a session gets as far as the size limit.
    (is (= 413 (:status (post "/admin/projects/new" huge))))))

(deftest every-editor-page-loads
  (doseq [path editor-paths]
    (let [response (get-page path)]
      (is (= 200 (:status response)) path)
      (is (= "no-store" (get-in response [:headers "Cache-Control"])) path))))

(deftest the-list-shows-drafts-without-an-open-link
  (let [body (:body (get-page "/admin/projects"))]
    (is (str/includes? body "href=\"/admin/projects/en/secret\""))
    (is (str/includes? body "href=\"/admin/projects/de/alpha\""))
    (is (str/includes? body "href=\"/projects/alpha\">Open"))
    (is (str/includes? body "href=\"/de/projects/alpha\">Open"))
    (is (not (str/includes? body "href=\"/projects/secret\"")))))

(deftest the-list-only-shows-its-own-messages
  (is (str/includes? (:body (get-page "/admin/projects?done=saved")) "Content saved."))
  (is (not (str/includes? (:body (get-page "/admin/projects?done=%3Cb%3Ex")) "role=\"status\""))))

(deftest after-saving-the-editor-says-so-and-links-the-live-page
  (let [page (:body (get-page "/admin/projects/en/alpha?done=saved"))]
    (is (str/includes? page "Content saved."))
    (is (str/includes? page "href=\"/projects/alpha\">View live"))
    (is (str/includes? page "value=\"Alpha Project\"")))
  (is (str/includes? (:body (get-page "/admin/projects/de/alpha"))
                     "href=\"/de/projects/alpha\">View live"))
  (is (not (str/includes? (:body (get-page "/admin/projects/en/alpha")) "Content saved.")))
  (is (not (str/includes? (:body (get-page "/admin/projects/en/secret")) "View live"))))

(deftest a-new-entry-starts-with-today
  (is (str/includes? (:body (get-page "/admin/logbook/new")) "value=\"2026-03-04\"")))

(deftest creating-publishes-an-entry
  (is (redirects-to? (post "/admin/projects/new" entry)
                     "/admin/projects/en/2026-03-04-new-thing?done=saved"))
  (is (= (str "---\ntitle: New Thing\nslug: new-thing\ndate: 2026-03-04\n---\n\n"
              "Hello **there**.\n")
         (content "projects/en/2026-03-04-new-thing.md")))
  (is (str/includes? (:body (get-page "/admin/projects")) "New Thing"))
  (is (str/includes? (body-of (get-page "/projects/new-thing")) "<strong>there</strong>")))

(deftest creating-in-german-makes-the-directory
  (is (redirects-to? (post "/admin/logbook/new" (assoc entry "lang" "de"))
                     "/admin/logbook/de/2026-03-04-new-thing?done=saved"))
  (is (contains? (files) "logbook/de/2026-03-04-new-thing.md")))

(deftest creating-never-overwrites
  (post "/admin/projects/new" entry)
  (let [response (post "/admin/projects/new" (assoc entry "title" "Other"))]
    (is (= 200 (:status response)))
    (is (str/includes? (:body response) "A file with that name already exists."))
    (is (str/includes? (content "projects/en/2026-03-04-new-thing.md") "New Thing"))))

(deftest a-new-entry-without-a-slug-gets-a-clean-address
  (let [untitled (assoc entry "slug" "" "title" "Über die Straße")]
    (post "/admin/logbook/new" untitled)
    (is (str/includes? (content "logbook/en/2026-03-04-uber-die-strasse.md")
                       "slug: uber-die-strasse\n"))
    (is (= 200 (:status (get-page "/logbook/uber-die-strasse"))))
    ;; The same title on another day must not take over the first's address.
    (post "/admin/logbook/new" (assoc untitled "date" "2026-03-05"))
    (is (str/includes? (content "logbook/en/2026-03-05-uber-die-strasse-2.md")
                       "slug: uber-die-strasse-2\n"))
    (post "/admin/projects/new" (assoc entry "slug" "" "title" "A - B"))
    (is (contains? (files) "projects/en/2026-03-04-a-b.md"))))

(deftest a-rejected-new-entry-keeps-the-slug-empty
  (let [page (:body (post "/admin/logbook/new" (assoc entry "slug" "" "date" "")))]
    (is (re-find #"<input[^>]*name=\"slug\"[^>]*value=\"\"" page))))

(deftest an-existing-file-keeps-its-address
  (spit (io/file *dir* "logbook/en/2026-01-01-old.md")
        "---\ntitle: Old\ndate: 2026-01-01\n---\nText")
  (is (str/includes? (:body (get-page "/admin/logbook/en/2026-01-01-old"))
                     "/logbook/2026-01-01-old</code>"))
  (post "/admin/logbook/en/2026-01-01-old"
        {"title" "Renamed" "date" "2026-01-01" "body" "Text" "action" "publish"})
  (is (not (str/includes? (content "logbook/en/2026-01-01-old.md") "slug:"))))

(deftest text-that-comes-back-unsaved-is-marked
  (doseq [path ["/admin/projects/new" "/admin/projects/en/alpha"]]
    (is (not (str/includes? (:body (get-page path)) "data-unsaved")) path)
    (doseq [changes [{"action" "preview"} {"title" ""}]]
      (is (str/includes? (:body (post path (merge entry changes))) "data-unsaved")
          (pr-str path changes)))))

(deftest invalid-input-writes-nothing
  (let [before (files)]
    (doseq [[changes message] [[{"title" ""} "Title is required."]
                               [{"slug" "../x"} "Slug must use"]
                               [{"date" "today"} "Date must use"]
                               [{"lang" "../.."} "Choose a language."]]]
      (let [response (post "/admin/projects/new" (merge entry changes))]
        (is (= 200 (:status response)) message)
        (is (str/includes? (:body response) message))
        (is (str/includes? (:body response) "Hello **there**."))))
    (is (= before (files)))))

(deftest preview-renders-without-saving
  (let [before (files)
        response (post "/admin/projects/new"
                       (assoc entry "action" "preview" "title" ""
                              "body" "# Head\n\n<script>x</script>"))]
    (is (= 200 (:status response)))
    (is (str/includes? (:body response) "<h1>Head</h1>"))
    (is (not (str/includes? (:body response) "<script>")))
    (is (not (str/includes? (:body response) "Title is required.")))
    (is (= before (files)))))

(deftest preview-leaves-an-existing-file-alone
  (let [original (content "projects/en/alpha.md")
        response (post "/admin/projects/en/alpha" (assoc entry "action" "preview"))]
    (is (= 200 (:status response)))
    (is (str/includes? (:body response) "<strong>there</strong>"))
    (is (= original (content "projects/en/alpha.md")))))

(deftest editing-saves-to-the-same-file-and-keeps-other-fields
  (spit (io/file *dir* "projects/en/kept.md")
        "---\ntitle: Kept\nslug: kept\ndate: 2026-01-01\nmood: good\n---\nOld")
  (let [page (:body (get-page "/admin/projects/en/kept"))]
    (is (str/includes? page "value=\"Kept\""))
    (is (str/includes? page "action=\"/admin/projects/en/kept\""))
    (is (not (str/includes? page "name=\"lang\""))))
  (let [before (files)]
    (is (redirects-to? (post "/admin/projects/en/kept"
                             {"title" "Changed" "slug" "kept" "date" "2026-05-05"
                              "links" "Code | https://example.com" "body" "New"
                              "mood" "bad" "action" "publish"})
                       "/admin/projects/en/kept?done=saved"))
    (is (= before (files))))
  (is (= (str "---\ntitle: Changed\nslug: kept\ndate: 2026-05-05\n"
              "links: Code | https://example.com\nmood: good\n---\n\nNew\n")
         (content "projects/en/kept.md"))))

(defn- buttons
  "The editor's save buttons, in page order: the first is the one Enter uses."
  [page]
  (map second (re-seq #"<button[^>]*name=\"action\"[^>]*>([^<]+)</button>" page)))

(deftest a-draft-is-published-only-by-the-publish-button
  (spit (io/file *dir* "projects/de/wip.md")
        "---\ntitle: Wip\nslug: wip\ndate: 2026-01-01\ndraft: Yes\n---\nText")
  (let [page (:body (get-page "/admin/projects/de/wip"))]
    (is (str/includes? page ">Draft</span>"))
    (is (= ["Save draft" "Publish" "Preview"] (buttons page))))
  (let [values {"title" "Wip" "slug" "wip" "date" "2026-01-01" "body" "Text"}
        submit #(post "/admin/projects/de/wip" (merge values %))]
    (doseq [changes [{} {"action" "draft"}]]
      (submit changes)
      (is (str/includes? (content "projects/de/wip.md") "draft: true") (pr-str changes))
      (is (= 404 (:status (get-page "/de/projects/wip")))))
    (submit {"action" "publish"})
    (is (= 200 (:status (get-page "/de/projects/wip"))))
    (let [page (:body (get-page "/admin/projects/de/wip"))]
      (is (str/includes? page ">Published</span>"))
      (is (= ["Update" "Unpublish" "Preview"] (buttons page))))
    (submit {})
    (is (= 200 (:status (get-page "/de/projects/wip"))))
    (submit {"action" "draft"})
    (is (= 404 (:status (get-page "/de/projects/wip"))))))

(deftest a-new-entry-is-a-draft-unless-published
  (is (= ["Save draft" "Publish" "Preview"]
         (buttons (:body (get-page "/admin/logbook/new")))))
  (post "/admin/logbook/new" (dissoc entry "action"))
  (is (str/includes? (content "logbook/en/2026-03-04-new-thing.md") "draft: true")))

(deftest the-status-shows-what-is-stored-not-what-was-tried
  (spit (io/file *dir* "projects/de/wip.md")
        "---\ntitle: Wip\nslug: wip\ndate: 2026-01-01\ndraft: true\n---\nText")
  (doseq [changes [{"title" ""} {"action" "preview"}]]
    (let [page (:body (post "/admin/projects/de/wip"
                            (merge {"title" "Wip" "slug" "wip" "date" "2026-01-01"
                                    "action" "publish"}
                                   changes)))]
      (is (str/includes? page ">Draft</span>") (pr-str changes))
      (is (= ["Save draft" "Publish" "Preview"] (buttons page))))))

(deftest saving-a-file-with-a-bad-link-reports-it
  (let [original (content "projects/en/alpha.md")
        response (post "/admin/projects/en/alpha"
                       {"title" "Alpha Project" "slug" "alpha" "date" "2026-03-01"
                        "links" "Evil | javascript:alert(1)"})]
    (is (str/includes? (:body response) "Links must be written"))
    (is (= original (content "projects/en/alpha.md")))))

(deftest deleting-asks-first-and-moves-to-trash
  (let [original (content "projects/en/alpha.md")
        confirm (get-page "/admin/projects/en/alpha/delete")]
    (is (str/includes? (:body confirm) "Alpha Project"))
    (is (str/includes? (:body confirm) "Move to trash"))
    (is (contains? (files) "projects/en/alpha.md"))
    (is (redirects-to? (post "/admin/projects/en/alpha/delete" {})
                       "/admin/projects?done=deleted"))
    (is (not (contains? (files) "projects/en/alpha.md")))
    (is (= original (content ".trash/projects/en/20260304050607008-alpha.md")))))

(deftest a-deleted-entry-is-gone-from-the-site
  (is (= 200 (:status (get-page "/projects/undated"))))
  (post "/admin/projects/en/undated/delete" {})
  (is (= 404 (:status (get-page "/projects/undated")))))

(deftest other-paths-are-404
  (let [before (files)]
    (doseq [path ["/admin/projects/en/missing" "/admin/projects/fr/alpha"
                  "/admin/projects/en/..%2Fsecret" "/admin/projects/en/..%2F..%2Fx"
                  "/admin/projects/..%2Fprojects/alpha" "/admin/projects/en/Alpha"
                  "/admin/logbook/en/alpha"]
            suffix ["" "/delete"]]
      (is (= 404 (:status (get-page (str path suffix)))) (str path suffix))
      (is (= 404 (:status (post (str path suffix) entry))) (str path suffix)))
    (is (= before (files)))))

(deftest accepts-the-longest-body-and-refuses-larger-requests
  (let [longest (str/join (repeat 100000 "😀"))
        response (post "/admin/projects/new" (assoc entry "body" longest))]
    (is (= 302 (:status response))))
  (is (= 413 (:status (post "/admin/projects/new"
                            (assoc entry "body" (str/join (repeat (* 2600 1024) "a"))))))))
