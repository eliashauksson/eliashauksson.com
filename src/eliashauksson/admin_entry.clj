(ns eliashauksson.admin-entry
  "A content file as the admin editor sees it, a form of strings, and the rules
  for turning one into the other. Everything here is pure.

  A form has one key per field, `:draft` as a boolean, `:body`, and `:extra`:
  the frontmatter the editor has no field for, which is written back unchanged."
  (:require [clojure.string :as str]
            [eliashauksson.entries :as entries]
            [eliashauksson.frontmatter :as frontmatter]
            [eliashauksson.markdown :as markdown]
            [eliashauksson.slug :as slug])
  (:import (java.time LocalDate)
           (java.time.format DateTimeParseException)))

(def max-body-chars 200000)

(def fields
  "The frontmatter fields of each section's editor, in the order they are
  written. The keys are the names used in the files."
  {:projects [:title :slug :date :status :summary :tags :links :cover_image]
   :logbook [:title :slug :date :related_project :summary :tags]})

(defn empty-form [section]
  (assoc (zipmap (fields section) (repeat ""))
         :draft false
         :body ""
         :extra {}))

(defn source->form
  "The form for a content file's text."
  [section source]
  (let [{:keys [meta body]} (frontmatter/parse source)
        names (map name (fields section))]
    (assoc (into {} (map (fn [field] [field (get meta (name field) "")])) (fields section))
           ;; The public pages' rule: a narrower one would publish a draft the
           ;; next time it's saved.
           :draft (entries/draft? meta)
           :body (str/trim body)
           :extra (apply dissoc meta "draft" names))))

(defn- strip-controls
  "Removes control characters except newlines and tabs. Unlike the contact
  form's cleaning it keeps format characters, which emoji and soft hyphens
  need."
  [s]
  (str/replace s #"[\p{Cc}&&[^\n\t]]" ""))

(defn draft-after
  "Whether an entry is a draft after the button `action`. Only the publish
  button publishes: anything else keeps `stored-draft?`."
  [action stored-draft?]
  (case action
    "draft" true
    "publish" false
    stored-draft?))

(defn params->form
  "The form that was submitted. Every field becomes a single line. `:draft`
  isn't a field, see `draft-after`."
  [section params]
  (let [value (fn [field]
                (let [v (get params (name field))]
                  (if (string? v) v "")))]
    (assoc (into {} (map (fn [field]
                           [field (-> (value field)
                                      ;; First, so line breaks become spaces.
                                      (str/replace #"(?U)\s+" " ")
                                      strip-controls
                                      str/trim)]))
                 (fields section))
           :body (-> (value :body)
                     (str/replace #"\r\n?" "\n")
                     strip-controls)
           :extra {})))

(def ^:private slug-regex (re-pattern slug/pattern))

(defn- valid-slug? [s]
  ;; The length first: a very long match would overflow the stack.
  (boolean (and (<= (count s) entries/max-slug-chars)
                (re-matches slug-regex s))))

(defn- valid-date? [s]
  (and (boolean (re-matches #"\d{4}-\d{2}-\d{2}" s))
       (try
         (LocalDate/parse s)
         true
         (catch DateTimeParseException _ false))))

(defn- valid-links? [s]
  (->> (str/split s #",")
       (remove str/blank?)
       (every? entries/parse-link)))

(defn validate
  "What keeps `form` from being saved, as messages. Empty if nothing does."
  [section {:keys [title slug date related_project cover_image links body]}]
  (cond-> []
    (str/blank? title) (conj "Title is required.")
    (not (valid-date? date)) (conj "Date must use YYYY-MM-DD.")
    (and (seq slug) (not (valid-slug? slug)))
    (conj "Slug must use lowercase letters, numbers, and hyphens only.")
    (and (= :projects section) (str/blank? slug)) (conj "Project slug is required.")
    (and (seq related_project) (not (valid-slug? related_project)))
    (conj "Related project must be a valid slug.")
    (and (seq cover_image) (not (markdown/safe-url? cover_image markdown/image-schemes)))
    (conj "Cover image must be a path or an http(s) URL.")
    (and (seq links) (not (valid-links? links)))
    (conj "Links must be written as Label | url, separated by commas.")
    (> (count body) max-body-chars) (conj "Markdown body is too large.")))

(defn- written-value
  "`value` as it has to appear in a file to be read back unchanged: reading
  removes one pair of surrounding quotes."
  [value]
  (if (re-matches #"(?s)([\"'])(.*)\1" value)
    (str "\"" value "\"")
    value))

(defn- line [k value]
  (str k ": " (written-value value)))

(defn form->source
  "The content file for `form`. Empty fields are left out."
  [section {:keys [draft body extra] :as form}]
  (str/join
   "\n"
   (concat ["---"]
           (for [field (fields section)
                 :let [value (get form field)]
                 :when (seq value)]
             (line (name field) value))
           (when draft ["draft: true"])
           (for [[k value] (sort extra)]
             (line k value))
           ["---" "" (str/trim body) ""])))

(defn valid-stem?
  "True for a file name, without `.md`, that the editor is willing to open. It
  can't name a hidden file or leave the directory."
  [stem]
  (boolean (and (string? stem) (re-matches #"[a-z0-9][a-z0-9_-]*" stem))))

(defn with-default-slug
  "A new entry's form with a slug made from the title, if it has none: a number
  is added if one of `taken` is the same. Without it the entry's address would
  be its file name, date included. A title without letters or digits gives
  none."
  [{:keys [slug title] :as form} taken]
  (let [made (slug/slugify title)]
    (if (and (str/blank? slug) (seq made))
      (assoc form :slug (slug/unused made taken))
      form)))

(defn new-file-stem
  "`<date>-<slug>` for a valid form with its slug filled in, see
  `with-default-slug`."
  [{:keys [date slug]}]
  (let [slug (or (not-empty slug) "untitled")]
    (str date "-" (subs slug 0 (min (count slug) slug/max-chars)))))
