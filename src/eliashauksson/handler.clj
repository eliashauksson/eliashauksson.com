(ns eliashauksson.handler
  "Routing: maps URLs to page handlers and serves static assets."
  (:require [eliashauksson.middleware :as middleware]
            [eliashauksson.views.home :as home]
            [reitit.ring :as ring]
            [ring.util.response :as response]))

(defn- html [body]
  (-> (response/response body)
      (response/content-type "text/html; charset=utf-8")))

(defn- not-found [_request]
  (-> (html "<!DOCTYPE html>\n<title>Not found</title><h1>404 - Page not found</h1>")
      (response/status 404)))

(def routes
  [["/" {:get (fn [_] (response/redirect "/home"))}]
   ["/home" {:get (fn [_] (html (home/render)))}]
   ["/health" {:get (fn [_] (-> (response/response "ok")
                                (response/content-type "text/plain")))}]])

(defn app
  "Builds the complete Ring handler for the given config."
  [config]
  (-> (ring/ring-handler
       (ring/router routes)
       (ring/routes
        ;; Assets live under resources/public and are served at /static/,
        ;; matching the URLs Nginx serves directly in production.
        (ring/create-resource-handler {:path "/static" :root "public"})
        (ring/create-default-handler {:not-found not-found
                                      :method-not-allowed not-found})))
      (middleware/wrap-security-headers config)))
