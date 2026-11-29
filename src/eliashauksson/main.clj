(ns eliashauksson.main
  (:gen-class)
  (:require [eliashauksson.config :as config]
            [eliashauksson.handler :as handler]
            [ring.adapter.jetty :as jetty]))

(defn start-server
  "Starts Jetty on localhost (Nginx proxies to it in production).
  Returns the server so it can be stopped."
  [ring-handler {:keys [port]} & {:keys [join?] :or {join? false}}]
  (jetty/run-jetty ring-handler {:port port :host "127.0.0.1" :join? join?
                                 ;; The version tells an attacker what to try.
                                 :send-server-version? false}))

(defn -main [& _args]
  (let [config (config/startup-checks (config/load-config))]
    (println (str "Listening on http://127.0.0.1:" (:port config)))
    (start-server (handler/app config) config :join? true)))
