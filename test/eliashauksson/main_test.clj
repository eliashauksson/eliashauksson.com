(ns eliashauksson.main-test
  "Against a real Jetty, for what ring-mock can't show."
  (:require [clojure.test :refer [deftest is]]
            [eliashauksson.main :as main])
  (:import (java.net URI)
           (java.net.http HttpClient HttpRequest HttpResponse$BodyHandlers)
           (org.eclipse.jetty.server Server ServerConnector)))

(deftest listens-locally-without-naming-itself
  (let [^Server server (main/start-server (fn [_] {:status 200 :headers {} :body "ok"})
                                          {:port 0})]
    (try
      (let [^ServerConnector connector (first (.getConnectors server))
            uri (URI. (str "http://127.0.0.1:" (.getLocalPort connector) "/"))
            response (.send (HttpClient/newHttpClient)
                            (.build (HttpRequest/newBuilder uri))
                            (HttpResponse$BodyHandlers/ofString))]
        (is (= "127.0.0.1" (.getHost connector)))
        (is (= "ok" (.body response)))
        (is (empty? (.allValues (.headers response) "server"))))
      (finally
        (.stop server)))))
