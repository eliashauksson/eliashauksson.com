(ns eliashauksson.client.slug-hint
  "Keeps the address shown under the title up to date while typing."
  (:require [clojure.string :as str]
            [eliashauksson.slug :as slug]))

(defn shown-slug
  "The slug to show: the typed one, else that of an existing file (`fixed`),
  else the one a new entry would get from `title`."
  [typed title fixed]
  (cond
    (not (str/blank? typed)) (str/trim typed)
    (not (str/blank? fixed)) fixed
    :else (slug/slugify title)))

(defn init!
  "Wires up the hint. Does nothing on pages without one."
  []
  (let [hint (js/document.querySelector "[data-url-hint]")
        title (js/document.getElementById "title")
        slug-input (js/document.getElementById "slug")
        language (js/document.getElementById "lang")]
    (when (and hint title slug-input)
      (let [target (.querySelector hint "[data-url]")
            update! (fn []
                      (let [fixed (.getAttribute hint "data-fixed-slug")
                            ;; A new entry's address depends on its language.
                            prefix (.getAttribute (if language
                                                    (aget (.-selectedOptions language) 0)
                                                    hint)
                                                  "data-url-prefix")
                            shown (shown-slug (.-value slug-input) (.-value title) fixed)]
                        (set! (.-textContent target)
                              (str prefix (if (= "" shown) "…" shown)))))]
        (run! #(.addEventListener % "input" update!)
              (remove nil? [title slug-input language]))
        (update!)))))
