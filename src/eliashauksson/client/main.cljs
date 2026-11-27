(ns eliashauksson.client.main
  "Browser entry point. Pages are server-rendered; this only adds behaviour."
  (:require [eliashauksson.client.nav :as nav]))

(defn init []
  (nav/init!))
