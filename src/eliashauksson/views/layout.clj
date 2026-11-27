(ns eliashauksson.views.layout
  "The page shell shared by every public page: head, navbar, footer."
  (:require [hiccup2.core :as h]))

(def site-name "Elías Hauksson")

(def nav-items
  "Navbar entries, in display order. New pages are added here as they are ported."
  [{:page :home :label "Home" :href "/home"}])

(defn- nav-link [current-page {:keys [page label href]}]
  [:li [:a {:href href :class (when (= page current-page) "active")} label]])

(defn navbar [current-page]
  [:nav.navbar
   [:div.navbar-inner
    [:div.logo
     [:a {:href "/home"} "Hauksson"]
     [:span.logo__tag "EE · CH"]]
    [:button.nav-toggle {:type "button"
                         :aria-label "Toggle navigation"
                         :aria-expanded "false"
                         :aria-controls "site-nav-links"}
     (repeat 3 [:span {:aria-hidden "true"}])]
    [:ul#site-nav-links.nav-right
     (map #(nav-link current-page %) nav-items)]]])

(def footer
  [:footer.site-footer
   [:div.site-footer__inner
    [:span "© 2026 " site-name]
    [:span "eliashauksson.com"]]])

(defn page
  "Renders a full HTML document as a string.

  `current-page` is a keyword matching a `nav-items` :page; it drives the
  active nav link. The home page gets a transparent navbar and no footer."
  [{:keys [title current-page]} & content]
  (let [home? (= :home current-page)]
    (str "<!DOCTYPE html>\n"
         (h/html
          [:html {:lang "en"}
           [:head
            [:meta {:charset "UTF-8"}]
            [:meta {:name "viewport" :content "width=device-width, initial-scale=1"}]
            [:title site-name " - " title]
            [:link {:rel "stylesheet" :href "/static/css/style.css"}]]
           [:body {:class (when home? "home-page")}
            (navbar current-page)
            [:main.container content]
            [:script {:src "/static/js/main.js" :defer true}]
            (when-not home? footer)]]))))
