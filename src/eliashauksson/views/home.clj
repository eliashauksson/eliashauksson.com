(ns eliashauksson.views.home
  (:require [eliashauksson.i18n :as i18n]
            [eliashauksson.views.layout :as layout]))

(defn hero [text]
  [:section.home-hero
   [:div.home-hero__overlay]
   [:div.home-hero__coords
    [:span "46.55°N / 8.07°E"]
    [:span "05:14 · ALT 3180 M"]]
   [:div.home-hero__content
    [:div.home-hero__eyebrow (i18n/t text :home_eyebrow)]
    [:h1.intro (i18n/t text :home_intro)]]
   [:div.home-hero__caption (i18n/t text :home_caption)]])

(defn render [{:keys [text] :as context}]
  (layout/page (assoc context
                      :title (i18n/t text :home_title)
                      :structured-data? true
                      :description (i18n/t text :home_description)
                      :current-page :home
                      :path "/home")
               (hero text)))
