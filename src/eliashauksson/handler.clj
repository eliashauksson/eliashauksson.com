(ns eliashauksson.handler
  "Routing: maps URLs to page handlers and serves static assets."
  (:require [eliashauksson.i18n :as i18n]
            [eliashauksson.middleware :as middleware]
            [eliashauksson.views.home :as home]
            [reitit.ring :as ring]
            [ring.util.response :as response]))

(defn- html [body]
  (-> (response/response body)
      (response/content-type "text/html; charset=utf-8")))

(defn- not-found [_request]
  (-> (html "<!DOCTYPE html>\n<title>Not found</title><h1>404 - Page not found</h1>")
      (response/status 404)))

(defn- redirect-to [url]
  {:get (fn [_] (response/redirect url))})

(def pages
  "Language-independent paths and the views that render them."
  ;; Vars rather than fn values, so a view re-evaluated in the REPL shows up
  ;; on the next request.
  [["/home" #'home/render]])

(defn- localized-routes
  "One route per page and language. Each view gets a context of its language
  and that language's strings."
  [translations]
  (for [lang i18n/languages
        [page-path render] pages
        :let [context {:lang lang :text (get translations lang)}]]
    [(i18n/path lang page-path) {:get (fn [_] (html (render context)))}]))

(defn routes [translations]
  (into [["/" (redirect-to "/home")]
         ["/de" (redirect-to "/de/home")]
         ["/de/" (redirect-to "/de/home")]
         ["/health" {:get (fn [_] (-> (response/response "ok")
                                      (response/content-type "text/plain")))}]]
        (localized-routes translations)))

(defn app
  "Builds the complete Ring handler for the given config. Loads the
  translations, so a broken file fails here rather than on a request."
  [config]
  (-> (ring/ring-handler
       (ring/router (routes (i18n/load-translations)))
       (ring/routes
        ;; Assets live under resources/public and are served at /static/,
        ;; matching the URLs Nginx serves directly in production.
        (ring/create-resource-handler {:path "/static" :root "public"})
        (ring/create-default-handler {:not-found not-found
                                      :method-not-allowed not-found})))
      (middleware/wrap-security-headers config)))
