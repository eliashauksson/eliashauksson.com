(ns eliashauksson.entries-test
  (:require [clojure.java.io :as io]
            [clojure.test :refer [deftest is]]
            [eliashauksson.entries :as entries]
            [eliashauksson.frontmatter :as frontmatter]
            [eliashauksson.temp-dir :as temp-dir])
  (:import (java.time LocalDate)))

(def ^:private fixtures "test/fixtures/content")

(defn- entry [source]
  (entries/->entry :projects :en "my-file" source))

(defn- slugs [found]
  (map :slug found))

(deftest cleans-slugs
  (is (= "dynamo-buffer" (entries/clean-slug " Dynamo Buffer! ")))
  (is (= "a_b-c" (entries/clean-slug "--A_b..c--")))
  (is (= "etc-passwd" (entries/clean-slug "../etc/passwd")))
  (is (= "" (entries/clean-slug "!!!"))))

(deftest reads-all-fields
  (is (= {:section :projects :lang :en :slug "my-file" :title "T"
          :date (LocalDate/of 2026 5 25) :status "done" :summary "S"
          :tags ["a" "b"] :links [{:label "Code" :url "https://x.ch"}] :cover-image "/c.jpg" :related-project "p" :body "Body"}
         (entry (str "---\ntitle: T\ndate: 2026-05-25\nstatus: done\nsummary: S\n"
                     "tags: a, , b,\nlinks: Code | https://x.ch\ncover_image: /c.jpg\nrelated_project: p\n---\n\nBody\n")))))

(deftest missing-and-empty-fields-get-defaults
  (let [found (entry "---\ntitle:\nslug:\nstatus:\ndate:\n---\nBody")]
    (is (= "my-file" (:slug found)))
    (is (= "My File" (:title found)))
    (is (nil? (:status found)))
    (is (nil? (:date found)))
    (is (= [] (:tags found)))
    (is (= [] (:links found)))))

(deftest links-need-a-label-and-an-allowed-url
  (is (= [{:label "Code" :url "https://github.com/x?a=1|2"}
          {:label "Mail me" :url "mailto:a@b.ch"}
          {:label "Local" :url "/projects"}]
         (:links (entry (str "---\nlinks: Code | https://github.com/x?a=1|2, no url, | https://a.ch,"
                             " Empty |, Bad | javascript:alert(1), Mail me|mailto:a@b.ch, Local | /projects\n---"))))))

(deftest invalid-dates-are-dropped
  (binding [*err* (java.io.StringWriter.)]
    (is (nil? (:date (entry "---\ndate: 2026-02-30\n---"))))
    (is (re-find #"2026-02-30" (str *err*)))))

(deftest drafts-and-empty-slugs-are-hidden
  (doseq [value ["true" "TRUE" "1" "yes" " On "]]
    (is (nil? (entry (str "---\ndraft: " value "\n---"))) value))
  (is (some? (entry "---\ndraft: false\n---")))
  (is (nil? (entry "---\nslug: '!!!'\n---"))))

(deftest sorts-newest-first-with-undated-last
  (let [day #(LocalDate/of 2026 1 %)]
    (is (= ["new" "b" "a" "z-undated" "c-undated"]
           (slugs (entries/newest-first
                   [{:slug "c-undated"} {:slug "a" :date (day 1)}
                    {:slug "new" :date (day 2)} {:slug "z-undated"}
                    {:slug "b" :date (day 1)}]))))))

(deftest lists-visible-entries
  (binding [*err* (java.io.StringWriter.)]
    (is (= ["alpha" "custom-slug" "undated" "bad-date"]
           (slugs (entries/list-entries fixtures :projects :en))))))

(deftest list-fallback-covers-a-whole-section
  (is (= ["Alpha Projekt"]
         (map :title (entries/list-entries fixtures :projects :de))))
  (is (= ["linked" "orphan"]
         (slugs (entries/list-entries fixtures :logbook :de)))))

(deftest finds-entries-with-per-slug-fallback
  (binding [*err* (java.io.StringWriter.)]
    (is (= :de (:lang (entries/find-entry fixtures :projects :de "alpha"))))
    (is (= :en (:lang (entries/find-entry fixtures :projects :de "undated"))))
    (is (= "alpha" (:slug (entries/find-entry fixtures :projects :en "ALPHA"))))
    (is (nil? (entries/find-entry fixtures :projects :en "secret")))
    (is (nil? (entries/find-entry fixtures :projects :en "2026-file-name")))
    (is (nil? (entries/find-entry fixtures :projects :en "nope")))))

(deftest missing-directories-are-empty
  (is (empty? (entries/list-entries "test/fixtures/nowhere" :projects :de)))
  (is (= #{} (entries/visible-sections "test/fixtures/nowhere" :en))))

(deftest reports-visible-sections
  (binding [*err* (java.io.StringWriter.)]
    (is (= #{:projects :logbook} (entries/visible-sections fixtures :de)))))

(defn- with-files
  "Calls `(f dir)` with a content directory that holds `files`, pairs of path
  and text."
  [files f]
  (let [dir (temp-dir/create)]
    (try
      (doseq [[path text] files]
        (let [file (io/file dir path)]
          (io/make-parents file)
          (spit file text)))
      (f dir)
      (finally (temp-dir/delete! dir)))))

(defn- counting-parses
  "What `f` returns, and how many files it parsed."
  [f]
  (let [parses (atom 0)
        parse frontmatter/parse]
    (with-redefs [frontmatter/parse (fn [source]
                                      (swap! parses inc)
                                      (parse source))]
      (let [result (f)]
        [result @parses]))))

(deftest the-navbar-reads-one-file-per-section
  (with-files (for [section ["projects" "logbook"], n ["a" "b" "c"]]
                [(str section "/en/" n ".md") "Text"])
    (fn [dir]
      (is (= [#{:projects :logbook} 2]
             (counting-parses #(entries/visible-sections dir :en)))))))

(deftest a-section-with-only-drafts-is-not-visible
  (with-files {"projects/en/a.md" "---\ndraft: true\n---"
               "projects/en/b.md" "Visible"
               "logbook/en/a.md" "---\ndraft: true\n---"}
    (fn [dir]
      (is (= #{:projects} (entries/visible-sections dir :en)))
      (is (= #{:projects} (entries/visible-sections dir :de))))))

(deftest looking-for-languages-stops-at-the-entry
  (with-files (for [lang ["en" "de"], n ["a" "b" "c"]]
                [(str "projects/" lang "/" n ".md") "Text"])
    (fn [dir]
      (is (= [#{:en :de} 2]
             (counting-parses #(entries/languages-with dir :projects "a")))))))

(deftest overlong-slugs-are-not-looked-up
  (let [longest (apply str (repeat 300 "a"))]
    (with-files {"projects/en/a.md" (str "---\nslug: " longest "\n---")}
      (fn [dir]
        (is (= longest (:slug (entries/find-entry dir :projects :en longest))))
        ;; Cleaning would drop the hyphen and find the entry.
        (is (nil? (entries/find-entry dir :projects :en (str longest "-"))))))))

(deftest unreadable-files-are-skipped
  (let [dir (.toFile (java.nio.file.Files/createTempDirectory
                      "entries" (make-array java.nio.file.attribute.FileAttribute 0)))
        section (doto (io/file dir "projects" "en") .mkdirs)
        locked (io/file section "locked.md")]
    (spit (io/file section "open.md") "Hi")
    (spit locked "Hi")
    (.setReadable locked false)
    ;; Root can read anything, so there is nothing to test then.
    (when-not (.canRead locked)
      (binding [*err* (java.io.StringWriter.)]
        (is (= ["open"] (slugs (entries/list-entries dir :projects :en))))))
    (run! io/delete-file (reverse (file-seq dir)))))

(deftest unknown-section-or-language-throws
  (is (thrown? clojure.lang.ExceptionInfo (entries/list-entries fixtures :blog :en)))
  (is (thrown? clojure.lang.ExceptionInfo (entries/list-entries fixtures :projects :fr))))

(deftest languages-with-counts-only-own-files
  (is (= #{:en :de} (entries/languages-with fixtures :projects "alpha")))
  (is (= #{:en} (entries/languages-with fixtures :projects "Undated")))
  (is (= #{} (entries/languages-with fixtures :projects "secret")))
  (is (= #{} (entries/languages-with fixtures :projects "nothing"))))

(deftest entry-languages-maps-slugs-to-their-own-languages
  (let [found (entries/entry-languages fixtures :projects)]
    (is (= #{:en :de} (get found "alpha")))
    (is (= #{:en} (get found "undated")))
    (is (not (contains? found "secret")))))
