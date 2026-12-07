(ns eliashauksson.views.error
  "The page shown for a failed request."
  (:require [eliashauksson.i18n :as i18n]
            [eliashauksson.views.layout :as layout]))

(defn render
  "`status` is 404 or 500; it selects the `error_<status>_*` strings."
  [{:keys [lang text] :as context} status]
  (let [string (fn [part]
                 (i18n/t text (keyword (str "error_" status "_" (name part)))))]
    (layout/page (assoc context
                        :title (string :title)
                        ;; A failed URL is no page of its own.
                        :indexable? false
                        ;; The failed URL may not exist in any language, so the
                        ;; language switcher goes home.
                        :path "/home")
                 [:div.error-page
                  [:h1 (string :heading)]
                  [:p (string :body)]
                  [:p [:a {:href (i18n/path lang "/home")} (string :link)]]])))
