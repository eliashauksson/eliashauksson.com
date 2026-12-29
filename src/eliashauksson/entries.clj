(ns eliashauksson.entries
  "Projects and logbook entries: Markdown files with frontmatter, read from
  `<content-dir>/<section>/<lang>/*.md`.

  The files are read on every call, so edits show up without a restart."
  (:require [clojure.java.io :as io]
            [clojure.string :as str]
            [eliashauksson.frontmatter :as frontmatter]
            [eliashauksson.i18n :as i18n]
            [eliashauksson.log :as log]
            [eliashauksson.markdown :as markdown])
  (:import (java.io File IOException)
           (java.time LocalDate)
           (java.time.format DateTimeParseException)))

(def sections [:projects :logbook])

(def ^:private draft-values #{"1" "true" "yes" "on"})

(defn- warn [& message]
  (apply log/line "WARN" message))

(def max-slug-chars
  "The longest slug that is looked up, the same as the editor accepts.
  `clean-slug` takes quadratic time on a long run of hyphens, and anyone can put
  one in a URL."
  300)

(defn clean-slug
  "Reduces `s` to the lower-case URL form of a slug. May return \"\"."
  [s]
  (-> s
      (str/replace #"[^a-zA-Z0-9_-]+" "-")
      (str/replace #"^-+|-+$" "")
      str/lower-case))

(defn title-from-slug [slug]
  (->> (str/split slug #"[-_]")
       (map str/capitalize)
       (str/join " ")))

(defn- parse-date [raw]
  (when raw
    (try
      (LocalDate/parse raw)
      (catch DateTimeParseException _
        (warn "Invalid content date:" raw)
        nil))))

(defn- parse-tags [raw]
  (->> (str/split (or raw "") #",")
       (map str/trim)
       (remove str/blank?)
       vec))

(defn parse-link
  "`label | url` → {:label :url}, or nil if a part is missing or the URL isn't
  allowed."
  [raw]
  (let [[label url] (map str/trim (str/split raw #"\|" 2))]
    (when (and (seq label) (seq url) (markdown/safe-url? url markdown/link-schemes))
      {:label label :url url})))

(defn- parse-links [raw]
  (vec (keep parse-link (str/split (or raw "") #","))))

(defn draft?
  "True if the frontmatter marks its entry as a draft."
  [metadata]
  (contains? draft-values (str/lower-case (str/trim (get metadata "draft" "")))))

(defn ->entry
  "The entry described by a content file's text, or nil if it is a draft or has
  no usable slug. `:body` stays Markdown; only detail pages render it."
  [section lang file-stem source]
  (let [{:keys [meta body]} (frontmatter/parse source)
        ;; An empty field counts as a missing one.
        field #(not-empty (get meta %))
        slug (clean-slug (or (field "slug") file-stem))]
    (when-not (or (draft? meta) (empty? slug))
      {:section section
       :lang lang
       :slug slug
       :title (or (field "title") (title-from-slug slug))
       :date (parse-date (field "date"))
       :status (field "status")
       :summary (field "summary")
       :tags (parse-tags (field "tags"))
       :links (parse-links (field "links"))
       :cover-image (field "cover_image")
       :related-project (field "related_project")
       :body (str/trim body)})))

(defn newest-first
  "Sorts by date, newest first, undated entries last. Ties go by slug, Z to A."
  [entries]
  (sort-by (fn [{:keys [date slug]}] [(or date LocalDate/MIN) slug])
           #(compare %2 %1)
           entries))

(defn markdown-files
  "The `.md` files in `dir` in name order. A missing directory has none."
  [^File dir]
  (->> (.listFiles dir)
       (filter (fn [^File file]
                 (and (.isFile file) (str/ends-with? (.getName file) ".md"))))
       (sort-by (fn [^File file] (.getName file)))))

(defn- read-entry [section lang ^File file]
  (try
    (->entry section lang
             (str/replace (.getName file) #"\.md$" "")
             (slurp file :encoding "UTF-8"))
    (catch IOException e
      ;; One bad file must not take down every page that shows the navbar.
      (warn "Could not read content file" (str file) (ex-message e))
      nil)))

(defn- check-known [section lang]
  (when-not (some #{section} sections)
    (throw (ex-info (str "Unknown content section: " section) {:section section})))
  (when-not (some #{lang} i18n/languages)
    (throw (ex-info (str "Unsupported language: " lang) {:lang lang}))))

(defn- read-section
  "The visible entries of one language, in file name order. A missing directory
  has none. Lazy: a file is read when its entry is needed."
  [content-dir section lang]
  (check-known section lang)
  (->> (markdown-files (io/file content-dir (name section) (name lang)))
       (keep #(read-entry section lang %))))

(defn- listed
  "The entries to list for `lang`, in file name order, or nil without any. A
  language without entries in the section gets the whole default-language list
  instead. Lazy."
  [content-dir section lang]
  (some #(seq (read-section content-dir section %))
        (distinct [lang i18n/default-lang])))

(defn list-entries
  "The entries to list for `lang`, newest first, by the rule of `listed`."
  [content-dir section lang]
  (newest-first (listed content-dir section lang)))

(defn find-entry
  "The entry with `slug` in `lang`, else in the default language, else nil."
  [content-dir section lang slug]
  (when (<= (count slug) max-slug-chars)
    (let [slug (clean-slug slug)]
      (->> (distinct [lang i18n/default-lang])
           (mapcat #(read-section content-dir section %))
           (filter #(= slug (:slug %)))
           first))))

(defn entry-languages
  "Every visible entry's slug in `section`, mapped to the set of languages that
  have it in their own files (not through the fallback to the default
  language)."
  [content-dir section]
  (reduce (fn [found lang]
            (reduce #(update %1 (:slug %2) (fnil conj #{}) lang)
                    found
                    (read-section content-dir section lang)))
          (sorted-map)
          i18n/languages))

(defn languages-with
  "The languages that have the entry with `slug` in their own files."
  [content-dir section slug]
  (let [slug (clean-slug slug)]
    (into #{}
          (filter (fn [lang]
                    (some #(= slug (:slug %)) (read-section content-dir section lang))))
          i18n/languages)))

(defn visible-sections
  "The sections that have something to list in `lang`. Every page asks this for
  its navbar, so it reads no further than the first visible entry."
  [content-dir lang]
  (into #{}
        (filter #(listed content-dir % lang))
        sections))
