(ns eliashauksson.responses-test
  (:require [clojure.test :refer [deftest is]]
            [eliashauksson.responses :as responses]))

(deftest responses-have-a-status-a-type-and-a-body
  (is (= {:status 404
          :headers {"Content-Type" "text/html; charset=utf-8"}
          :body "<p>Hi</p>"}
         (responses/html 404 "<p>Hi</p>")))
  (is (= {:status 403
          :headers {"Content-Type" "text/plain; charset=utf-8"}
          :body "403 Forbidden"}
         (responses/plain-text 403 "403 Forbidden"))))
