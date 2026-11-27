(ns eliashauksson.content
  "Markdown content shipped on the classpath, under `resources/content/<lang>/`."
  (:require [clojure.java.io :as io]
            [eliashauksson.i18n :as i18n]))

(defn localize
  "A map of language → document. `read-doc` returns a language's document or
  nil; missing ones fall back to the default language, which must exist."
  [read-doc]
  (let [fallback (or (read-doc i18n/default-lang)
                     (throw (ex-info "Content missing in the default language"
                                     {:lang i18n/default-lang})))]
    (into {}
          (for [lang i18n/languages]
            [lang (or (read-doc lang) fallback)]))))

(defn- read-resource [lang file-name]
  (some-> (io/resource (str "content/" (name lang) "/" file-name))
          (slurp :encoding "UTF-8")))

(defn load-localized
  "The text of `file-name` (e.g. \"about.md\") in every language."
  [file-name]
  (try
    (localize #(read-resource % file-name))
    (catch clojure.lang.ExceptionInfo e
      (throw (ex-info (str (ex-message e) ": " file-name)
                      (assoc (ex-data e) :file file-name)
                      e)))))
