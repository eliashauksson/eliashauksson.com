(ns eliashauksson.contact-handler-test
  "Contact form requests through the whole app, with a fake mailer and clock."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is]]
            [eliashauksson.handler :as handler]
            [ring.mock.request :as mock]))

(defn- site
  "An app of its own, so that no test sees another's limits or used tokens."
  ([] (site true))
  ([send-result]
   (let [now (atom 1000000)
         sent (atom [])]
     {:now now
      :sent sent
      ;; A content dir without entries: the other fixtures log warnings.
      :app (handler/app {:content-dir "test/fixtures/static"
                         :static-dir "test/fixtures/static"
                         :secret-key "test-secret"
                         :clock #(deref now)
                         :send-mail (fn [form] (swap! sent conj form) send-result)})})))

(def ^:private fields
  {"name" "Ada" "email" "ada@example.com" "message" "Hello there, nice site!"})

(defn- token-in [response]
  (second (re-find #"name=\"form_token\" type=\"hidden\" value=\"([^\"]+)\"" (:body response))))

(defn- fresh-token
  "Loads the form, then waits long enough to have filled it in."
  [{:keys [app now]}]
  (let [token (token-in (app (mock/request :get "/contact")))]
    (swap! now + 5000)
    token))

(defn- post-request [params]
  (mock/request :post "/contact" params))

(defn- from-ip [request ip]
  (mock/header request "x-forwarded-for" ip))

(defn- run
  "The response, plus what was logged as `:log`."
  [{:keys [app]} request]
  (let [log (java.io.StringWriter.)
        response (binding [*err* log] (app request))]
    (assoc response :log (str log))))

(defn- submit
  "Fills in a fresh form with `fields` and `changes` and posts it."
  ([s] (submit s {}))
  ([s changes]
   (run s (post-request (merge fields {"form_token" (fresh-token s)} changes)))))

(defn- shows? [response text]
  (str/includes? (:body response) text))

(def ^:private sent-text "Your message has been sent. Thank you!")
(def ^:private error-text "Message could not be sent. Please try again.")

(deftest shows-the-form-in-each-language
  (let [{:keys [app]} (site)]
    (doseq [[path button] [["/contact" "Send message"] ["/de/contact" "Nachricht senden"]]]
      (let [response (app (mock/request :get path))]
        (is (= 200 (:status response)) path)
        (is (shows? response button) path)
        (is (shows? response (str "<a class=\"active\" href=\"" path "\">")) path)
        (is (token-in response) path)))
    (is (shows? (app (mock/request :get "/home")) "href=\"/contact\""))))

(deftest sends-a-valid-message-and-empties-the-form
  (let [s (site)
        response (submit s)]
    (is (= 200 (:status response)))
    (is (shows? response sent-text))
    (is (not (shows? response "ada@example.com")))
    (is (= [{:name "Ada" :email "ada@example.com" :message "Hello there, nice site!"}]
           @(:sent s)))
    (is (= "" (:log response)))
    (is (= "DENY" (get-in response [:headers "X-Frame-Options"])))))

(deftest answers-in-german
  (let [s (site)
        request (mock/request :post "/de/contact" (assoc fields "form_token" (fresh-token s)))]
    (is (shows? (run s request) "Deine Nachricht wurde erfolgreich gesendet."))))

(deftest reports-missing-and-invalid-fields-and-keeps-the-input
  (doseq [[changes message] [[{"message" "  "} "Please fill out your name"]
                             [{"email" "nope"} "Please provide a valid email address."]]]
    (let [s (site)
          response (submit s changes)]
      (is (= 200 (:status response)))
      (is (shows? response message))
      (is (shows? response "value=\"Ada\""))
      (is (empty? @(:sent s))))))

(deftest a-quick-correction-is-not-too-fast
  (let [s (site)
        rejected (submit s {"email" "ada@example"})
        corrected (run s (post-request (assoc fields "form_token" (token-in rejected))))]
    (is (shows? corrected sent-text))
    (is (= "" (:log corrected)))))

(deftest a-quick-retry-after-a-failed-send-is-not-too-fast
  (let [s (site false)
        failed (submit s)
        retry (run s (post-request (assoc fields "form_token" (token-in failed))))]
    (is (= 2 (count @(:sent s))))
    (is (= "" (:log retry)))))

(deftest resubmitting-at-once-does-not-skip-the-waiting-time
  (let [s (site)
        token (token-in ((:app s) (mock/request :get "/contact")))
        first-try (run s (post-request (assoc fields "form_token" token)))
        second-try (run s (post-request (assoc fields "form_token" (token-in first-try))))]
    (is (str/includes? (:log second-try) "reason=too_fast"))
    (is (empty? @(:sent s)))))

(deftest an-expired-form-can-be-sent-again
  (let [s (site)
        token (fresh-token s)
        _ (swap! (:now s) + (* 24 60 60 1000))
        expired (run s (post-request (assoc fields "form_token" token)))
        _ (swap! (:now s) + 5000)
        retry (run s (post-request (assoc fields "form_token" (token-in expired))))]
    (is (shows? retry sent-text))))

(deftest blocks-and-logs-spam
  (doseq [[changes reason] [[{"company" "ACME"} "honeypot"]
                            [{"contact_confirm" "1"} "honeypot"]
                            [{"form_token" "forged"} "bad_token"]
                            [{"email" "a@mailinator.com"} "disposable_email"]]]
    (let [s (site)
          response (submit s changes)]
      (is (shows? response error-text) reason)
      (is (str/includes? (:log response) (str "\treason=" reason "\t")) reason)
      (is (empty? @(:sent s)) reason))))

(deftest blocks-a-form-filled-in-too-fast
  (let [s (site)
        token (token-in ((:app s) (mock/request :get "/contact")))
        response (run s (-> (post-request (assoc fields "form_token" token))
                            (from-ip "203.0.113.7")))]
    (is (shows? response error-text))
    (is (= "spam\tip=203.0.113.7\treason=too_fast\temail=ada@example.com\n"
           (:log response)))
    (is (empty? @(:sent s)))))

(deftest ignores-fields-in-the-query-string
  (let [s (site)
        query (str "?name=Ada&email=ada%40example.com&message=Hello+there+friend&form_token="
                   (fresh-token s))
        response (run s (mock/request :post (str "/contact" query) {}))]
    (is (shows? response "Please fill out your name"))
    (is (empty? @(:sent s)))))

(deftest repeated-fields-do-not-break-anything
  (let [s (site)
        request (-> (mock/request :post "/contact")
                    (mock/content-type "application/x-www-form-urlencoded")
                    (mock/body "name=a&name=b&form_token=1&form_token=2"))
        response (run s request)]
    (is (= 200 (:status response)))
    (is (shows? response "Please fill out your name"))))

(deftest a-token-works-only-once
  (let [s (site)
        request #(post-request (assoc fields "form_token" %))
        token (fresh-token s)]
    (is (shows? (run s (request token)) sent-text))
    (let [replay (run s (from-ip (request token) "198.51.100.1"))]
      (is (shows? replay error-text))
      (is (str/includes? (:log replay) "reason=bad_token")))
    (is (= 1 (count @(:sent s))))))

(deftest a-blocked-submission-does-not-use-up-its-token
  (let [s (site)
        token (fresh-token s)]
    (run s (post-request (assoc fields "form_token" token "message" "short")))
    (is (shows? (run s (post-request (assoc fields "form_token" token))) sent-text))))

(deftest tokens-expire
  (let [s (site)
        token (fresh-token s)]
    (swap! (:now s) + (* 24 60 60 1000))
    (is (str/includes? (:log (run s (post-request (assoc fields "form_token" token))))
                       "reason=bad_token"))
    (is (empty? @(:sent s)))))

(deftest rate-limits-each-client
  (let [s (site)]
    (submit s)
    (submit s)
    (let [third (submit s)
          fourth (submit s)]
      (is (= 429 (:status third)))
      (is (shows? third error-text))
      (is (shows? third "value=\"ada@example.com\""))
      (is (str/includes? (:log third) "reason=rate_limit"))
      (is (= 429 (:status fourth)))
      (is (= "" (:log fourth)) "a flood is logged once"))
    (is (= 2 (count @(:sent s))))))

(deftest rate-limit-follows-the-address-nginx-appended
  (let [s (site)
        post (fn [forwarded]
               (:status (run s (from-ip (post-request {}) forwarded))))]
    (is (= [200 200 429] (mapv post ["1.1.1.1, 203.0.113.1" "2.2.2.2, 203.0.113.1"
                                     "3.3.3.3, 203.0.113.1"])))
    (is (= 200 (post "203.0.113.2")))
    (is (= [200 200 429] (mapv post ["2001:db8::1" "2001:db8::2" "2001:db8::3"])))))

(deftest caps-the-mail-sent-for-all-clients-together
  (let [s (site)
        send-from (fn [i]
                    (run s (from-ip (post-request (assoc fields "form_token" (fresh-token s)))
                                    (str "203.0.113." i))))
        allowed (mapv send-from (range 20))
        over (send-from 20)
        further (send-from 21)]
    (is (every? #(shows? % sent-text) allowed))
    (is (= 429 (:status over)))
    (is (shows? over error-text))
    (is (str/includes? (:log over) "reason=global_cap"))
    (is (= "" (:log further)))
    (is (= 20 (count @(:sent s))))
    (swap! (:now s) + (* 60 60 1000))
    (is (shows? (send-from 22) sent-text))))

(deftest rejects-cross-site-posts-without-using-up-the-visitors-quota
  (let [s (site)
        foreign (fn [header value]
                  (run s (-> (post-request (assoc fields "form_token" (fresh-token s)))
                             (mock/header header value))))
        first-try (foreign "origin" "https://evil.test")
        second-try (foreign "sec-fetch-site" "cross-site")
        third-try (foreign "origin" "https://evil.test")]
    (is (= [403 403 403] (map :status [first-try second-try third-try])))
    (is (str/includes? (:log first-try) "reason=cross_site"))
    (is (= "" (:log second-try)))
    (is (empty? @(:sent s)))
    (is (shows? (submit s) sent-text))))

(deftest accepts-a-same-origin-post
  (let [s (site)
        request (-> (post-request (assoc fields "form_token" (fresh-token s)))
                    (mock/header "origin" "http://localhost"))]
    (is (shows? (run s request) sent-text))))

(deftest rejects-large-bodies
  (let [s (site)
        large (post-request {"message" (apply str (repeat 70000 "a"))})
        unannounced (update large :headers dissoc "content-length")]
    (is (= 413 (:status (run s large))))
    (is (not (contains? (:headers unannounced) "content-length")))
    (is (= 413 (:status (run s unannounced))))
    (is (= "DENY" (get-in (run s large) [:headers "X-Frame-Options"])))))

(deftest accepts-the-longest-message
  (let [s (site)
        message (apply str (take 5000 (cycle "áéíóú þæö ")))]
    (is (shows? (submit s {"message" message}) sent-text))))

(deftest reports-a-failed-send-and-keeps-the-input
  (let [response (submit (site false))]
    (is (= 200 (:status response)))
    (is (shows? response error-text))
    (is (shows? response "value=\"ada@example.com\""))))

(deftest needs-a-secret
  (is (thrown-with-msg? clojure.lang.ExceptionInfo #"secret-key"
                        (handler/app {:content-dir "test/fixtures/static"
                                      :static-dir "test/fixtures/static"}))))
