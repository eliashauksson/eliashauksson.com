(ns eliashauksson.views.layout
  "The page shell shared by every public page: head, navbar, footer."
  (:require [clojure.string :as str]
            [eliashauksson.i18n :as i18n]
            [eliashauksson.site :as site]
            [eliashauksson.views.seo :as seo]
            [hiccup2.core :as h]))

(def nav-items
  "Navbar entries, in display order. New pages are added here as they are ported.
  An entry with a `:section` only shows while that section has content."
  [{:page :home :label-key :nav_home :path "/home"}
   {:page :about :label-key :nav_about :path "/about"}
   {:page :projects :label-key :nav_projects :path "/projects" :section :projects}
   {:page :logbook :label-key :nav_logbook :path "/logbook" :section :logbook}
   {:page :contact :label-key :nav_contact :path "/contact"}])

(defn- visible-nav-items [nav-sections]
  (filter (fn [{:keys [section]}]
            (or (nil? section) (contains? nav-sections section)))
          nav-items))

(defn- nav-link [{:keys [current-page lang text]} {:keys [page label-key path]}]
  [:li [:a {:href (i18n/path lang path)
            :class (when (= page current-page) "active")}
        (i18n/t text label-key)]])

(defn- language-link
  "Links to the page at `path` in `target` language."
  [current-lang path target]
  [:a {:href (i18n/path target path)
       :hreflang (name target)
       :class (when (= target current-lang) "active")}
   (str/upper-case (name target))])

(defn- language-switcher [{:keys [lang path text]}]
  [:li.language-switcher {:aria-label (i18n/t text :nav_language)}
   (interpose [:span {:aria-hidden "true"} "/"]
              (map #(language-link lang path %) i18n/languages))])

(defn navbar [{:keys [lang text nav-sections] :as opts}]
  [:nav.navbar
   [:div.navbar-inner
    [:div.logo
     [:a {:href (i18n/path lang "/home")} "Hauksson"]
     [:span.logo__tag "EE · CH"]]
    [:button.nav-toggle {:type "button"
                         :aria-label (i18n/t text :nav_toggle)
                         :aria-expanded "false"
                         :aria-controls "site-nav-links"}
     (repeat 3 [:span {:aria-hidden "true"}])]
    [:ul#site-nav-links.nav-right
     (map #(nav-link opts %) (visible-nav-items nav-sections))
     (language-switcher opts)]]])

(def footer
  [:footer.site-footer
   [:div.site-footer__inner
    [:span "© 2026 " site/site-name]
    [:span "eliashauksson.com"]]])

(defn page
  "Renders a full HTML document as a string.

  Options:
  - `:title`        shown after the site name
  - `:current-page` keyword matching a `nav-items` :page; drives the active nav
                    link. The home page gets a transparent navbar and no footer.
  - `:nav-sections` set of content sections to link in the navbar.
  - `:path`         language-independent path of this page, e.g. \"/home\"; the
                    language switcher links to it in each language.
  - `:lang`, `:text` the page's language and its strings.
  - `:description`, `:alternate-langs`, `:indexable?`, `:og-type`, `:image`,
    `:structured-data?` for search engines and link previews; see
                    `seo/head-tags`."
  [{:keys [title current-page lang] :as opts} & content]
  (let [home? (= :home current-page)
        full-title (str site/site-name " - " title)]
    (str "<!DOCTYPE html>\n"
         (h/html
          [:html {:lang (name lang)}
           [:head
            [:meta {:charset "UTF-8"}]
            [:meta {:name "viewport" :content "width=device-width, initial-scale=1"}]
            [:title full-title]
            (seo/head-tags (assoc opts :full-title full-title))
            ;; SVG for browsers that take it, a PNG in a multiple of 48 px for
            ;; search results, and the root /favicon.ico for everything else.
            [:link {:rel "icon" :href "/static/favicon.svg" :type "image/svg+xml"}]
            [:link {:rel "icon" :href "/static/images/favicon-96.png" :sizes "96x96"}]
            [:link {:rel "apple-touch-icon" :href "/static/images/apple-touch-icon.png"}]
            [:link {:rel "stylesheet" :href "/static/css/style.css"}]]
           [:body {:class (when home? "home-page")}
            (navbar opts)
            [:main.container content]
            [:script {:src "/static/js/main.js" :defer true}]
            (when-not home? footer)]]))))
