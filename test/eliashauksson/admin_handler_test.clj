(ns eliashauksson.admin-handler-test
  "Admin requests through the whole app, with a fake clock."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is]]
            [eliashauksson.admin-session :as session]
            [eliashauksson.form-token :as form-token]
            [eliashauksson.handler :as handler]
            [eliashauksson.totp :as totp]
            [ring.mock.request :as mock]))

(def ^:private password "correct horse battery staple")

(defn- site
  "An app of its own, so that no test sees another's login limits."
  ([] (site {}))
  ([overrides]
   (let [now (atom 1000000)
         log (java.io.StringWriter.)
         app (handler/app (merge {:content-dir "test/fixtures/content"
                                  :static-dir "test/fixtures/static"
                                  :secret-key "test-secret"
                                  :admin-password password
                                  :clock #(deref now)}
                                 overrides))]
     {:now now
      :log log
      ;; Collects the login log, and the fixtures' warning about a bad date.
      :app (fn [request] (binding [*err* log] (app request)))})))

(defn- request
  ([method path] (mock/request method path))
  ([method path params] (mock/request method path params)))

(defn- set-cookie [response]
  (first (get-in response [:headers "Set-Cookie"])))

(defn- location [response]
  (get-in response [:headers "Location"]))

(defn- with-session [req value]
  (mock/header req "cookie" (str "admin_session=" value)))

(defn- log-in [{:keys [app]} params]
  (app (request :post "/admin/login" params)))

(defn- session-value
  "Logs in and returns the cookie's value."
  [admin]
  (second (re-find #"admin_session=([^;]+)" (set-cookie (log-in admin {"password" password})))))

(defn- dashboard [{:keys [app]} value]
  (app (with-session (request :get "/admin") value)))

(defn- csrf-in [response]
  (second (re-find #"name=\"csrf_token\" type=\"hidden\" value=\"([^\"]+)\"" (:body response))))

(deftest without-a-password-there-is-no-admin
  (let [{:keys [app]} (site {:admin-password nil})]
    (doseq [[method path] [[:get "/admin"] [:get "/admin/"] [:get "/admin/login"]
                           [:post "/admin/login"] [:post "/admin/logout"]]]
      (let [response (app (request method path))]
        (is (= 404 (:status response)) path)
        (is (str/includes? (slurp (java.io.StringReader. (:body response)))
                           "404 - Page not found")
            path)))))

(deftest the-dashboard-needs-a-session
  (let [{:keys [app]} (site)]
    (doseq [[path target] [["/admin" "/admin/login?next=%2Fadmin"]
                           ["/admin/" "/admin/login?next=%2Fadmin%2F"]]]
      (let [response (app (request :get path))]
        (is (= 302 (:status response)) path)
        (is (= target (location response)) path)))))

(deftest unknown-admin-paths-are-404
  (let [{:keys [app]} (site)]
    (is (= 404 (:status (app (request :get "/admin/nope")))))
    (is (= 404 (:status (app (request :post "/admin")))))
    (is (= 404 (:status (app (request :get "/admin/logout")))))
    (is (= 404 (:status (app (request :get "/de/admin")))))))

(deftest the-login-page-carries-a-safe-next-path
  (let [{:keys [app]} (site)
        body #(:body (app (request :get %)))]
    (is (str/includes? (body "/admin/login?next=%2Fadmin%2Fprojects")
                       "value=\"/admin/projects\""))
    (is (str/includes? (body "/admin/login?next=%2F%2Fevil.com") "value=\"/admin\""))
    (is (not (str/includes? (body "/admin/login") "name=\"next\"")))))

(deftest a-wrong-password-is-refused-and-logged
  (let [{:keys [log] :as admin} (site)
        response (log-in admin {"password" "wrong"})]
    (is (= 200 (:status response)))
    (is (str/includes? (:body response) "Invalid password."))
    (is (nil? (set-cookie response)))
    (is (str/includes? (str log) "admin login ip=127.0.0.1 reason=bad_password"))
    (is (not (str/includes? (str log) "wrong")))))

(deftest the-password-only-counts-in-the-body
  (let [{:keys [app]} (site)
        response (app (request :post (str "/admin/login?password="
                                          (str/replace password " " "+"))))]
    (is (nil? (set-cookie response)))))

(deftest the-right-password-opens-a-session
  (let [admin (site)
        response (log-in admin {"password" password})
        cookie (set-cookie response)]
    (is (= 302 (:status response)))
    (is (= "/admin" (location response)))
    (doseq [attribute ["Path=/admin" "HttpOnly" "SameSite=Strict" "Max-Age=43200"]]
      (is (str/includes? cookie attribute) attribute))
    (is (not (str/includes? cookie "Secure")))
    (is (= 200 (:status (dashboard admin (session-value admin)))))))

(deftest the-cookie-is-secure-in-production
  (is (str/includes? (set-cookie (log-in (site {:production? true}) {"password" password}))
                     "Secure")))

(deftest logging-in-goes-to-a-safe-next-path
  (doseq [[next-path target] [["/admin/projects" "/admin/projects"]
                              ["//evil.com" "/admin"]
                              ["https://evil.com" "/admin"]]]
    (is (= target
           (location (log-in (site) {"password" password "next" next-path})))
        next-path)))

(deftest a-logged-in-admin-skips-the-login-page
  (let [{:keys [app] :as admin} (site)
        response (app (with-session (request :get "/admin/login") (session-value admin)))]
    (is (= 302 (:status response)))
    (is (= "/admin" (location response)))))

(deftest sessions-expire
  (let [{:keys [now] :as admin} (site)
        value (session-value admin)]
    (swap! now + session/max-age-ms)
    (is (= 302 (:status (dashboard admin value))))))

(deftest other-signed-tokens-are-not-sessions
  (let [admin (site)]
    (is (= 302 (:status (dashboard admin (form-token/issue "test-secret" 99999999999999)))))))

(deftest login-attempts-are-limited-per-client
  (let [{:keys [now log] :as admin} (site)]
    (dotimes [_ 5]
      (log-in admin {"password" "wrong"}))
    ;; Even the right password has to wait.
    (dotimes [_ 3]
      (let [response (log-in admin {"password" password})]
        (is (= 429 (:status response)))
        (is (nil? (set-cookie response)))))
    (is (= 1 (count (re-seq #"reason=rate_limit" (str log)))))
    (swap! now + (* 60 1000))
    (is (= 302 (:status (log-in admin {"password" password}))))))

(deftest cross-site-logins-are-refused-without-using-up-attempts
  (let [{:keys [app] :as admin} (site)
        attack #(app (-> (request :post "/admin/login" {"password" password})
                         (mock/header "sec-fetch-site" "cross-site")))]
    (dotimes [_ 6]
      (let [response (attack)]
        (is (= 403 (:status response)))
        (is (nil? (set-cookie response)))))
    (is (= 302 (:status (log-in admin {"password" password}))))))

(deftest an-oversized-login-is-refused
  (is (= 413 (:status (log-in (site) {"password" (apply str (repeat 20000 "a"))})))))

(deftest logout-needs-the-csrf-token
  (let [{:keys [app] :as admin} (site)
        value (session-value admin)]
    (doseq [params [{} {"csrf_token" "wrong"}]]
      (let [response (app (with-session (request :post "/admin/logout" params) value))]
        (is (= 403 (:status response)) (pr-str params))
        (is (nil? (set-cookie response)) (pr-str params))))))

(deftest logout-clears-the-cookie
  (let [{:keys [app] :as admin} (site)
        value (session-value admin)
        token (csrf-in (dashboard admin value))
        response (app (with-session (request :post "/admin/logout" {"csrf_token" token}) value))
        cookie (set-cookie response)]
    (is (= 302 (:status response)))
    (is (= "/admin/login" (location response)))
    (is (str/starts-with? cookie "admin_session=;"))
    (is (str/includes? cookie "Path=/admin"))
    (is (str/includes? cookie "Max-Age=0"))))

(deftest logout-without-a-session-goes-to-the-login-page
  (let [{:keys [app]} (site)
        response (app (request :post "/admin/logout"))]
    (is (= 302 (:status response)))
    (is (= "/admin/login" (location response)))
    (is (str/includes? (set-cookie response) "Max-Age=0"))))

(deftest another-site-cannot-log-the-admin-out
  (let [{:keys [app]} (site)
        response (app (-> (request :post "/admin/logout")
                          (mock/header "origin" "https://evil.example")))]
    (is (= 403 (:status response)))
    (is (nil? (set-cookie response)))))

(deftest admin-responses-are-private
  (let [{:keys [app] :as admin} (site)]
    (doseq [response [(app (request :get "/admin"))
                      (app (request :get "/admin/login"))
                      (log-in admin {"password" "wrong"})
                      (log-in admin {"password" password})
                      (dashboard admin (session-value admin))
                      (app (request :post "/admin/logout"))]]
      (is (= "no-store" (get-in response [:headers "Cache-Control"])))
      (is (= "noindex, nofollow" (get-in response [:headers "X-Robots-Tag"])))
      (is (contains? (:headers response) "Content-Security-Policy")))))

(deftest a-browsers-own-forms-are-accepted
  (let [{:keys [app] :as admin} (site)
        from-this-site #(-> %
                            (mock/header "origin" "http://localhost")
                            (mock/header "sec-fetch-site" "same-origin"))
        login (app (from-this-site (request :post "/admin/login" {"password" password})))
        value (session-value admin)
        token (csrf-in (dashboard admin value))
        logout (app (-> (request :post "/admin/logout" {"csrf_token" token})
                        (with-session value)
                        from-this-site))]
    (is (= 302 (:status login)))
    (is (str/includes? (set-cookie login) "admin_session="))
    (is (= 302 (:status logout)))
    (is (str/includes? (set-cookie logout) "Max-Age=0"))))

(def ^:private totp-secret "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ")

(defn- code-now [{:keys [now]}]
  (totp/code (totp/decode-base32 totp-secret) (totp/step-at @now)))

(defn- two-factor-site []
  (site {:admin-totp-secret totp-secret}))

(defn- with-code [admin code]
  (log-in admin (cond-> {"password" password} code (assoc "code" code))))

(deftest the-login-page-asks-for-a-code-only-with-two-factors
  (let [asks? #(str/includes? (:body ((:app %) (request :get "/admin/login")))
                              "name=\"code\"")]
    (is (asks? (two-factor-site)))
    (is (not (asks? (site))))))

(deftest password-and-code-log-in-once
  (let [admin (two-factor-site)
        code (code-now admin)]
    (is (= 302 (:status (with-code admin code))))
    (let [again (with-code admin code)]
      (is (= 200 (:status again)))
      (is (nil? (set-cookie again))))))

(deftest a-wrong-code-looks-like-a-wrong-password
  (let [{:keys [log] :as admin} (two-factor-site)
        wrong-password (log-in admin {"password" "wrong" "code" (code-now admin)})
        responses [(with-code admin nil) (with-code admin "000000")]]
    (is (str/includes? (:body wrong-password) "Invalid password or code."))
    (doseq [response responses]
      (is (= (select-keys wrong-password [:status :body :headers])
             (select-keys response [:status :body :headers]))))
    (is (str/includes? (str log) "reason=bad_code"))
    (is (not (str/includes? (str log) "000000")))))

(deftest guessing-the-code-from-many-addresses-locks-it
  (let [{:keys [app log] :as admin} (two-factor-site)
        from (fn [i code]
               (app (-> (request :post "/admin/login" {"password" password "code" code})
                        (mock/header "x-forwarded-for" (str "203.0.113." i)))))
        right (code-now admin)
        wrong (first (remove #(totp/matching-step (totp/decode-base32 totp-secret) %
                                                  @(:now admin))
                             (map #(format "%06d" %) (range))))]
    (dotimes [i 5] (from i wrong))
    (let [response (from 100 right)]
      (is (= 200 (:status response)))
      (is (nil? (set-cookie response))))
    (is (str/includes? (str log) "reason=code_locked"))))
