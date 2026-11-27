(ns eliashauksson.handler
  "Routing: maps URLs to page handlers and serves static assets."
  (:require [clojure.java.io :as io]
            [eliashauksson.content :as content]
            [eliashauksson.entries :as entries]
            [eliashauksson.i18n :as i18n]
            [eliashauksson.middleware :as middleware]
            [eliashauksson.views.about :as about]
            [eliashauksson.views.home :as home]
            [eliashauksson.views.projects :as projects]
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
  [["/home" #'home/render]
   ["/about" #'about/render]])

(defn- entry-list-handler [{:keys [content-dir]} section render context]
  (fn [_request]
    (html (render (assoc context
                         :entries (entries/list-entries content-dir section (:lang context)))))))

(defn- project-handler [{:keys [content-dir]} {:keys [lang] :as context}]
  (fn [{{:keys [slug]} :path-params :as request}]
    (if-let [entry (entries/find-entry content-dir :projects lang slug)]
      (html (projects/render-detail (assoc context :entry entry)))
      (not-found request))))

(defn- language-routes
  "One language's routes. Each view gets a context of the language, its strings
  and the Markdown source of the about page."
  [config {:keys [lang] :as context}]
  (concat
   (for [[page-path render] pages]
     [(i18n/path lang page-path) {:get (fn [_] (html (render context)))}])
   [[(i18n/path lang "/projects")
     {:get (entry-list-handler config :projects #'projects/render-list context)}]
    [(i18n/path lang "/projects/:slug")
     {:get (project-handler config context)}]]))

(defn routes [config translations about]
  (into [["/" (redirect-to "/home")]
         ["/de" (redirect-to "/de/home")]
         ["/de/" (redirect-to "/de/home")]
         ["/health" {:get (fn [_] (-> (response/response "ok")
                                      (response/content-type "text/plain")))}]]
        (mapcat (fn [lang]
                  (language-routes config {:lang lang
                                           :text (get translations lang)
                                           :about-md (get about lang)})))
        i18n/languages))

(defn- check-content-dir [{:keys [content-dir]}]
  ;; A wrong path would otherwise just look like a site without any entries.
  (when-not (.isDirectory (io/file content-dir))
    (throw (ex-info (str "Content directory not found: " content-dir)
                    {:content-dir content-dir}))))

(defn app
  "Builds the complete Ring handler for the given config. Loads translations
  and page text, so a broken file fails here rather than on a request."
  [{:keys [static-dir] :as config}]
  (check-content-dir config)
  (-> (ring/ring-handler
       (ring/router (routes config
                            (i18n/load-translations)
                            (content/load-localized "about.md")))
       (ring/routes
        ;; Assets are served at /static/, matching the URLs Nginx serves
        ;; directly in production: first those shipped under resources/public,
        ;; then the content images on disk. With :path set, both return nil on
        ;; a miss, so the next handler gets its turn.
        (ring/create-resource-handler {:path "/static" :root "public"})
        (ring/create-file-handler {:path "/static" :root static-dir})
        (ring/create-default-handler {:not-found not-found
                                      :method-not-allowed not-found})))
      (middleware/wrap-security-headers config)))
