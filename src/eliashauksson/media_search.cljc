(ns eliashauksson.media-search
  "Searching the images, the same on the media page (server) and in the editor's
  image picker (browser)."
  (:require [clojure.string :as str]))

(def max-query-chars 100)

(defn clean-query
  "The search text as used: one line, trimmed and not too long. \"\" for nil."
  [query]
  (let [line (str/trim (str/replace (or query "") #"\s+" " "))]
    (subs line 0 (min max-query-chars (count line)))))

(defn search-text
  "What a search looks through: an image's name, folder and public path."
  [{:keys [section folder path] file-name :name}]
  (str/join " " [file-name (str (name section) "/" folder) path]))

(defn matches?
  "True if `text` contains `query`, ignoring case. An empty query matches all."
  [text query]
  (str/includes? (str/lower-case text) (str/lower-case query)))
