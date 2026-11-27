(ns eliashauksson.markdown
  "The site's small Markdown dialect, rendered to Hiccup data. Shared by the
  server and the browser.

  Blocks: `#` to `###` headings, `-`/`*` lists, fenced code, captioned images (a
  line holding only `![alt](url \"Caption\")`) and paragraphs (two trailing
  spaces force a line break). Inline: images, links, bold, italic.

  The output is plain data and never raw HTML, so whatever turns it into markup
  escapes it. That leaves URLs as the one thing to check here, see `safe-url?`."
  (:require [clojure.string :as str]))

(def ^:private link-schemes #{"http" "https" "mailto"})
(def image-schemes #{"http" "https"})

(defn- url-scheme [url]
  ;; Browsers ignore tabs and newlines inside a URL, so "java\tscript:" runs.
  ;; Strip those (and other controls and spaces) before looking for a scheme.
  (some-> (re-find #"^([a-zA-Z][a-zA-Z0-9+.-]*):"
                   (str/replace url #"[\x00-\x20]" ""))
          second
          str/lower-case))

(defn safe-url?
  "True if `url` is relative or its scheme is in `allowed-schemes`."
  [url allowed-schemes]
  (let [scheme (url-scheme url)]
    (or (nil? scheme)
        (contains? allowed-schemes scheme))))

;; Inline formatting. Each rule turns a regex match into a seq of nodes, and
;; `inline` is passed in to format whatever may be nested inside.

;; Groups: alt text, URL and the optional "title", which only captions use.
(def ^:private image-pattern #"!\[([^\]]*)\]\(([^)]+?)(?:\s+\"([^\"]*)\")?\s*\)")

(defn- image
  "The image element, or just its alt text if the URL isn't allowed."
  [alt url]
  (let [url (str/trim url)]
    (if (safe-url? url image-schemes)
      [:img {:src url :alt alt :loading "lazy"}]
      alt)))

(def ^:private inline-rules
  [{:pattern image-pattern
    :nodes (fn [[_ alt url] _inline]
             [(image alt url)])}
   {:pattern #"\[([^\]]+)\]\(([^)]+)\)"
    :nodes (fn [[_ label url] inline]
             (let [url (str/trim url)]
               (if (safe-url? url link-schemes)
                 [(into [:a {:href url}] (inline label))]
                 (inline label))))}
   {:pattern #"\*\*([^*]+)\*\*"
    :nodes (fn [[_ body] inline]
             [(into [:strong] (inline body))])}
   {:pattern #"\*([^*]+)\*"
    :nodes (fn [[_ body] inline]
             [(into [:em] (inline body))])}])

(defn- first-match
  "The leftmost match of any inline rule in `s`; the earlier rule wins a tie."
  [s]
  (->> (for [{:keys [pattern] :as rule} inline-rules
             :let [match (re-find pattern s)]
             :when match]
         ;; Without anchors or lookbehind, the first occurrence of the matched
         ;; text is where the regex matched it.
         (assoc rule :match match :index (str/index-of s (first match))))
       (sort-by :index)
       first))

(defn- inline
  "Formats one line of text into a seq of strings and Hiccup elements."
  [s]
  (if-let [{:keys [match index nodes]} (first-match s)]
    (let [before (subs s 0 index)
          after (subs s (+ index (count (first match))))]
      (concat (when (seq before) [before])
              (nodes match inline)
              (inline after)))
    (if (seq s) [s] [])))

;; Blocks. The parser folds over the lines, collecting the open paragraph, list
;; or code fence until something closes it.

(defn- paragraph-line [line]
  (if (str/ends-with? line "  ")
    (concat (inline (str/trimr line)) [[:br]])
    (inline line)))

(defn- close-paragraph [{:keys [paragraph] :as state}]
  (if paragraph
    (-> state
        (update :blocks conj (into [:p]
                                   (comp (interpose [" "]) cat)
                                   (map paragraph-line paragraph)))
        (dissoc :paragraph))
    state))

(defn- close-list [{:keys [items] :as state}]
  (if items
    (-> state
        (update :blocks conj (into [:ul] items))
        (dissoc :items))
    state))

(defn- close-code [{:keys [code] :as state}]
  (if code
    (let [{:keys [language lines]} code]
      (-> state
          (update :blocks conj
                  [:pre [:code (if (seq language)
                                 {:class (str "language-" language)}
                                 {})
                         (str/join "\n" lines)]])
          (dissoc :code)))
    state))

(defn- close-text [state]
  (-> state close-paragraph close-list))

(defn- fence? [line]
  (str/starts-with? (str/trim line) "```"))

(defn- fence-language [line]
  (-> (subs (str/trim line) 3)
      str/trim
      (str/split #" " 2)
      first
      (str/replace #"[^a-zA-Z0-9_-]" "")))

(defn- heading
  "The Hiccup heading for `line`, or nil if it isn't one."
  [line]
  (when-let [[_ hashes title] (re-matches #"(#{1,3}) (.*)" line)]
    (into [(keyword (str "h" (count hashes)))] (inline title))))

(defn- figure
  "The block for a line holding only an image with a caption, or nil otherwise."
  [line]
  (when-let [[_ alt url caption] (re-matches image-pattern (str/trim line))]
    (when (seq caption)
      (let [node (image alt url)]
        (if (vector? node)
          [:figure node (into [:figcaption] (inline caption))]
          [:p node])))))

(defn- list-item
  "The Hiccup list item for `line`, or nil if it isn't one."
  [line]
  (let [text (str/triml line)]
    (when (or (str/starts-with? text "- ")
              (str/starts-with? text "* "))
      (into [:li] (inline (subs text 2))))))

(defn- parse-line [state line]
  (cond
    (:code state) (if (fence? line)
                    (close-code state)
                    (update-in state [:code :lines] conj line))
    (fence? line) (assoc (close-text state)
                         :code {:language (fence-language line) :lines []})
    (str/blank? line) (close-text state)
    :else
    (if-let [block (or (heading line) (figure line))]
      (update (close-text state) :blocks conj block)
      (if-let [item (list-item line)]
        (-> state
            close-paragraph
            (update :items (fnil conj []) item))
        (-> state
            close-list
            (update :paragraph (fnil conj []) line))))))

(defn render
  "Renders Markdown source to a seq of Hiccup block elements."
  [source]
  (->> (str/split (str/replace source #"\r\n?" "\n") #"\n")
       (reduce parse-line {:blocks []})
       close-text
       close-code
       :blocks
       ;; A vector here would read as a Hiccup element with a vector as its tag.
       seq))
