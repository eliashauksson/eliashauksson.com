(ns eliashauksson.views.admin
  "The admin pages. They are English only and have their own page shell, without
  the public navbar."
  (:require [eliashauksson.i18n :as i18n]
            [eliashauksson.site :as site]
            [hiccup2.core :as h]))

(def ^:private latest-count 6)

(def section-labels
  {:projects "Projects" :logbook "Logbook"})

(defn- document
  "Renders a full admin document as a string. `script` may be nil."
  [title script content]
  (str "<!DOCTYPE html>\n"
       (h/html
        [:html {:lang "en"}
         [:head
          [:meta {:charset "UTF-8"}]
          [:meta {:name "viewport" :content "width=device-width, initial-scale=1"}]
          [:meta {:name "robots" :content "noindex, nofollow"}]
          [:title site/site-name " - " title]
          [:link {:rel "stylesheet" :href "/static/css/style.css"}]]
         [:body
          [:main.container content]
          (when script
            [:script {:src script :defer true}])]])))

(defn page
  "An admin page without JavaScript."
  [title & content]
  (document title nil content))

(defn editor-page
  "An admin page that also loads the editor's JavaScript."
  [title & content]
  (document title "/static/js/admin/admin.js" content))

(defn csrf-field [csrf]
  [:input {:type "hidden" :name "csrf_token" :value csrf}])

(defn flashes
  "What was just done and what went wrong, or nil without either."
  [{:keys [message error]}]
  (when (or message error)
    [:div.admin-flashes
     (when message
       [:p.admin-flash.admin-flash--success {:role "status"} message])
     (when error
       [:p.admin-flash.admin-flash--error {:role "alert"} error])]))

(defn render-login
  "`:error` is a message to show; `:next` is the path to go to after logging
  in; `:two-factor?` asks for a one-time code too."
  [{:keys [error two-factor?] next-path :next}]
  (page "Admin Login"
        [:section.admin-page.admin-page--narrow
         [:header.admin-header
          [:h1 "Admin Login"]]
         (flashes {:error error})
         [:form.admin-form {:method "post" :action "/admin/login"}
          (when next-path
            [:input {:type "hidden" :name "next" :value next-path}])
          [:div.admin-field
           [:label {:for "password"} "Password"]
           [:input#password {:type "password" :name "password" :required true
                             :autocomplete "current-password"}]]
          (when two-factor?
            [:div.admin-field
             [:label {:for "code"} "Code from your authenticator app"]
             [:input#code {:type "text" :name "code" :required true
                           :inputmode "numeric" :autocomplete "one-time-code"}]])
          [:button.btn {:type "submit"} "Sign in"]]]))

(defn- latest-entry [{:keys [section slug title date]}]
  [:li
   [:span (section-labels section)]
   [:strong [:a {:href (i18n/path i18n/default-lang (str "/" (name section) "/" slug))}
             title]]
   (when date
     [:time {:datetime (str date)} (str date)])])

(defn- stat [section entries]
  [:a.admin-stat {:href (str "/admin/" (name section))}
   [:span (section-labels section)]
   [:strong (count entries)]])

(defn render-dashboard
  "`:projects` and `:logbook` are the published entries; `:latest` is all of
  them, newest first. `:csrf` goes into the sign out form."
  [{:keys [csrf projects logbook latest]}]
  (page "Admin"
        [:section.admin-page
         [:header.admin-header.admin-header--split
          [:div
           [:h1 "Admin"]
           [:p "Published content."]]
          [:form {:method "post" :action "/admin/logout"}
           (csrf-field csrf)
           [:button.admin-link-button {:type "submit"} "Sign out"]]]
         [:div.admin-actions
          [:a.btn {:href "/admin/projects/new"} "New project"]
          [:a.btn {:href "/admin/logbook/new"} "New logbook entry"]
          [:a.admin-secondary-button {:href "/admin/media"} "Media"]]
         [:div.admin-stats
          (stat :projects projects)
          (stat :logbook logbook)]
         [:section.admin-panel
          [:div.admin-panel__header
           [:h2 "Latest entries"]]
          (if (seq latest)
            [:ul.admin-latest (map latest-entry (take latest-count latest))]
            [:p "No entries yet."])]]))
