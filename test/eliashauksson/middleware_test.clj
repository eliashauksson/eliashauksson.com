(ns eliashauksson.middleware-test
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [eliashauksson.middleware :as middleware]))

(defn- respond-with [headers]
  (fn [_request] {:status 200 :headers headers :body ""}))

(deftest adds-security-headers
  (let [handler (middleware/wrap-security-headers (respond-with {}) {:production? false})
        headers (:headers (handler {}))]
    (is (= "nosniff" (get headers "X-Content-Type-Options")))
    (is (= "DENY" (get headers "X-Frame-Options")))
    (is (= middleware/content-security-policy (get headers "Content-Security-Policy")))
    (is (not (contains? headers "Strict-Transport-Security")))))

(deftest hsts-only-in-production
  (let [handler (middleware/wrap-security-headers (respond-with {}) {:production? true})]
    (is (contains? (:headers (handler {})) "Strict-Transport-Security"))))

(deftest production-csp-is-strict
  (is (= (str "default-src 'self'; img-src 'self' data:; style-src 'self' 'unsafe-inline'; "
              "script-src 'self'; object-src 'none'; base-uri 'self'; frame-ancestors 'none';")
         middleware/content-security-policy)))

(defn- csp-for [config]
  (get-in ((middleware/wrap-security-headers (respond-with {}) config) {})
          [:headers "Content-Security-Policy"]))

(deftest dev-csp-allows-shadow-cljs-devtools
  (let [csp (csp-for {:dev? true})]
    (is (str/includes? csp "script-src 'self' 'unsafe-eval';"))
    (is (str/includes? csp "connect-src 'self' ws://localhost:9630;"))
    (testing "each directive appears once (browsers ignore repeats)"
      (is (= 1 (count (re-seq #"script-src" csp)))))))

(deftest non-dev-csp-has-no-eval
  (doseq [config [{} {:production? true}]]
    (is (not (str/includes? (csp-for config) "unsafe-eval")))))

(deftest keeps-headers-set-by-the-handler
  (let [handler (middleware/wrap-security-headers
                 (respond-with {"X-Frame-Options" "SAMEORIGIN" "Content-Type" "text/plain"})
                 {})
        headers (:headers (handler {}))]
    (is (= "SAMEORIGIN" (get headers "X-Frame-Options")))
    (is (= "text/plain" (get headers "Content-Type")))))

(deftest passes-through-nil-responses
  (let [handler (middleware/wrap-security-headers (constantly nil) {})]
    (is (nil? (handler {})))))
