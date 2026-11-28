(ns user
  "REPL helpers. Start with `make repl`, then (go) and (halt).

  The dev server rebuilds the handler on every request, so code you
  re-evaluate in the REPL shows up on the next page reload."
  (:require [eliashauksson.config :as config]
            [eliashauksson.handler :as handler]
            [eliashauksson.main :as main]))

(defonce ^:private server (atom nil))

(defn halt []
  (when-let [running @server]
    (.stop running)
    (reset! server nil)))

(defn go []
  (halt)
  (let [config (assoc (config/startup-checks (config/load-config)) :dev? true)
        reloading-handler (fn [request] ((handler/app config) request))]
    (reset! server (main/start-server reloading-handler config))
    (println (str "Dev server on http://127.0.0.1:" (:port config)))))
