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
  (is (= (str "default-src 'self'; img-src 'self' data:; style-src 'self'; "
              "script-src 'self'; object-src 'none'; base-uri 'self'; form-action 'self'; "
              "frame-ancestors 'none';")
         middleware/content-security-policy)))

(deftest isolates-the-site-from-other-origins
  (let [headers (:headers ((middleware/wrap-security-headers (respond-with {}) {}) {}))]
    (is (= "same-origin" (get headers "Cross-Origin-Opener-Policy")))
    (is (= "same-origin" (get headers "Cross-Origin-Resource-Policy")))
    (is (str/includes? (get headers "Permissions-Policy") "geolocation=()"))))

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

(defn- call-logged
  "Calls `handler`, returning its response and what it wrote to stderr."
  [handler]
  (let [log (java.io.StringWriter.)
        response (binding [*err* log]
                   (handler {:request-method :get :uri "/broken"}))]
    [response (str log)]))

(defn- fail [_request]
  (throw (ex-info "boom" {})))

(deftest exceptions-are-logged-and-answered-by-on-error
  (let [on-error (fn [request error]
                   {:status 500 :body [(:uri request) (ex-message error)]})
        [response log] (call-logged (middleware/wrap-exceptions fail on-error))]
    (is (= {:status 500 :body ["/broken" "boom"]} response))
    (is (str/includes? log "Request failed: GET /broken"))
    (is (str/includes? log "boom"))))

(deftest errors-are-caught-too
  (let [handler (middleware/wrap-exceptions
                 (fn [_] (throw (AssertionError. "nope")))
                 (constantly {:status 500}))]
    (is (= {:status 500} (first (call-logged handler))))))

(deftest failing-error-page-falls-back-to-plain-text
  (let [handler (middleware/wrap-exceptions
                 fail
                 (fn [_ _] (throw (ex-info "broken error page" {}))))
        [response log] (call-logged handler)]
    (is (= 500 (:status response)))
    (is (= "500 Internal Server Error" (:body response)))
    (is (str/includes? log "boom"))
    (is (str/includes? log "broken error page"))))

(deftest successful-responses-pass-through
  (let [handler (middleware/wrap-exceptions (respond-with {}) fail)]
    (is (= [{:status 200 :headers {} :body ""} ""] (call-logged handler)))))

(deftest passes-through-nil-responses
  (let [handler (middleware/wrap-security-headers (constantly nil) {})]
    (is (nil? (handler {})))))

(deftest a-body-that-cant-be-read-is-a-quiet-400
  (let [log (java.io.StringWriter.)
        cut-off (proxy [java.io.InputStream] []
                  (read
                    ([] (throw (java.io.EOFException. "Early EOF")))
                    ([_ _ _] (throw (java.io.EOFException. "Early EOF")))))
        handler (middleware/wrap-max-body (fn [_] (throw (AssertionError. "reached"))) 100)]
    (binding [*err* log]
      (is (= 400 (:status (handler {:headers {} :body cut-off})))))
    (is (= "" (str log)))))

(deftest head-gets-the-length-of-the-body-it-leaves-out
  (let [handler (middleware/wrap-head
                 (fn [{:keys [request-method]}]
                   {:status 200 :headers {} :body (str "Elías " (name request-method))}))
        response (handler {:request-method :head :headers {}})]
    (is (nil? (:body response)))
    ;; Bytes, not characters, and of the page a GET would send.
    (is (= "10" (get-in response [:headers "Content-Length"])))
    (is (nil? (get-in (handler {:request-method :get :headers {}})
                      [:headers "Content-Length"])))))
