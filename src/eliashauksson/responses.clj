(ns eliashauksson.responses
  "The kinds of response that several handlers give."
  (:require [ring.util.response :as response]))

(defn- text [content-type status body]
  (-> (response/response body)
      (response/content-type content-type)
      (response/status status)))

(defn html [status body]
  (text "text/html; charset=utf-8" status body))

(defn plain-text [status body]
  (text "text/plain; charset=utf-8" status body))
