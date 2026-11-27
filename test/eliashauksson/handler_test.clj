(ns eliashauksson.handler-test
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is]]
            [eliashauksson.handler :as handler]
            [ring.mock.request :as mock]))

(def app (handler/app {:production? false}))

(defn- get-path [path]
  (app (mock/request :get path)))

(defn- body-str [response]
  (let [body (:body response)]
    (if (string? body) body (slurp body))))

(deftest root-redirects-to-home
  (let [response (get-path "/")]
    (is (= 302 (:status response)))
    (is (= "/home" (get-in response [:headers "Location"])))))

(deftest home-renders-html
  (let [response (get-path "/home")]
    (is (= 200 (:status response)))
    (is (str/starts-with? (get-in response [:headers "Content-Type"]) "text/html"))
    (is (str/includes? (body-str response) "an electrical engineering student"))))

(deftest health-check
  (let [response (get-path "/health")]
    (is (= 200 (:status response)))
    (is (= "ok" (body-str response)))))

(deftest unknown-path-is-404
  (is (= 404 (:status (get-path "/does-not-exist")))))

(deftest unsupported-method-is-404
  (is (= 404 (:status (app (mock/request :post "/home"))))))

(deftest serves-static-assets
  (let [response (get-path "/static/css/style.css")]
    (is (= 200 (:status response)))
    (is (str/includes? (body-str response) "--ink"))))

(deftest static-path-traversal-is-blocked
  (is (= 404 (:status (get-path "/static/../eliashauksson/handler.clj")))))

(deftest every-response-has-security-headers
  (doseq [path ["/home" "/health" "/does-not-exist" "/static/css/style.css"]]
    (is (= "DENY" (get-in (get-path path) [:headers "X-Frame-Options"]))
        (str "missing header on " path))))
