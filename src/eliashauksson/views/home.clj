(ns eliashauksson.views.home
  (:require [eliashauksson.views.layout :as layout]))

(defn hero []
  [:section.home-hero
   [:div.home-hero__overlay]
   [:div.home-hero__coords
    [:span "46.55°N / 8.07°E"]
    [:span "05:14 · ALT 3180 M"]]
   [:div.home-hero__content
    [:div.home-hero__eyebrow "— Fieschergletscher, before sunrise"]
    [:p.intro "Hi there I'm Elías, an electrical engineering student."]]
   [:div.home-hero__caption
    "On the Fieschergletscher before sunrise, captured during a ski tour - Pixel 6"]])

(defn render []
  (layout/page {:title "Home" :current-page :home} (hero)))
