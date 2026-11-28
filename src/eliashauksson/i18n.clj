(ns eliashauksson.i18n
  "Languages, localized URLs and UI strings.

  English lives at the root (`/home`), other languages under a prefix
  (`/de/home`). Strings come from `resources/translations/<lang>.json`."
  (:require [clojure.data.json :as json]
            [clojure.java.io :as io]
            [clojure.set :as set]
            [clojure.string :as str]))

(def languages
  "Supported languages, in the order the language switcher shows them."
  [:en :de])

(def default-lang :en)

(defn path
  "The URL of `page-path` (e.g. \"/home\") in `lang`."
  [lang page-path]
  (if (= default-lang lang)
    page-path
    (str "/" (name lang) page-path)))

(defn lang-of-path
  "The language a URL belongs to, for requests that matched no route."
  [uri]
  (or (some (fn [lang]
              (let [prefix (path lang "")]
                (when (or (= uri prefix) (str/starts-with? uri (str prefix "/")))
                  lang)))
            (remove #{default-lang} languages))
      default-lang))

(defn check-key-parity
  "Returns `translations` (a map of lang → string map) if every language defines
  the same keys, otherwise throws naming what each one is missing."
  [translations]
  (let [all-keys (into #{} (mapcat keys) (vals translations))
        missing (into {}
                      (for [[lang text] translations
                            :let [absent (set/difference all-keys (set (keys text)))]
                            :when (seq absent)]
                        [lang absent]))]
    (when (seq missing)
      (throw (ex-info (str "Translation keys missing: " (pr-str missing))
                      {:missing missing})))
    translations))

(defn- load-language [lang]
  (let [file (str "translations/" (name lang) ".json")
        resource (or (io/resource file)
                     (throw (ex-info (str "Translation file not found: " file)
                                     {:lang lang :file file})))]
    (with-open [reader (io/reader resource :encoding "UTF-8")]
      (json/read reader :key-fn keyword))))

(defn load-translations
  "Reads and validates all translation files: {:en {:nav_home \"Home\" ...} ...}"
  []
  (check-key-parity
   (into {} (map (juxt identity load-language)) languages)))

(defn t
  "Looks up `k` in one language's strings. Throws on a missing key, because
  Hiccup would silently render nil as nothing."
  [text k]
  (or (get text k)
      (throw (ex-info (str "Missing translation key: " k) {:key k}))))
