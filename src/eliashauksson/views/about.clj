(ns eliashauksson.views.about
  (:require [clojure.string :as str]
            [eliashauksson.i18n :as i18n]
            [eliashauksson.markdown :as markdown]
            [eliashauksson.views.layout :as layout]))

(defn profile
  "The page body: the intro headline above the Markdown profile text."
  [text about-md]
  [:section.about-page
   [:header.about-page__header
    [:h1.about-page__title
     (interpose [:br] (str/split-lines (i18n/t text :about_intro)))]]
   [:div.about-page__content
    [:div.about-page__label (i18n/t text :about_label)]
    [:div.about-page__body (markdown/render about-md)]]])

(defn render [{:keys [text about-md] :as context}]
  (layout/page (assoc context
                      :title (i18n/t text :about_title)
                      :description (i18n/t text :about_description)
                      :current-page :about
                      :path "/about")
               (profile text about-md)))
