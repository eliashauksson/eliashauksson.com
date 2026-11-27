(ns eliashauksson.frontmatter
  "The `key: value` block between `---` lines at the top of a content file.
  This is deliberately not YAML: every value is a plain string."
  (:require [clojure.string :as str]))

(defn- delimiter? [line]
  (= "---" (str/trim line)))

(defn- unquote-value [value]
  (if-let [[_ _ inner] (re-matches #"(?s)([\"'])(.*)\1" value)]
    inner
    value))

(defn- meta-entry
  "The [key value] pair on `line`, or nil for blanks, comments and other text."
  [line]
  (when-not (str/starts-with? (str/triml line) "#")
    (let [[k v] (str/split line #":" 2)]
      (when v
        [(str/trim k) (unquote-value (str/trim v))]))))

(defn parse
  "Splits `source` into `{:meta {\"title\" \"...\"} :body \"...\"}`. Without an
  opening and a closing `---` the whole source is the body."
  [source]
  (let [source (str/replace source #"\r\n?" "\n")
        [opening & lines] (str/split source #"\n" -1)
        [block [closing & body]] (split-with (complement delimiter?) lines)]
    (if (and (delimiter? opening) closing)
      {:meta (into {} (keep meta-entry) block)
       :body (str/join "\n" body)}
      {:meta {} :body source})))
