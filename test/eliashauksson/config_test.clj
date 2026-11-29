(ns eliashauksson.config-test
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [eliashauksson.config :as config]))

(def ^:private secret (apply str (repeat 32 "s")))

(deftest from-env-defaults
  (is (= {:port 3000 :production? false :content-dir "content" :static-dir "static"
          :secret-key nil :admin-password nil :admin-totp-secret nil
          :mail {:server nil :port nil :username nil :password nil
                 :use-tls? true :use-ssl? false :default-sender nil :recipient nil}}
         (config/from-env {}))))

(deftest from-env-reads-values
  (is (= {:port 8000 :production? true :content-dir "/srv/content" :static-dir "/srv/static"
          :secret-key secret :admin-password nil :admin-totp-secret nil}
         (dissoc (config/from-env {"PORT" "8000" "APP_ENV" "production" "SECRET_KEY" secret
                                   "CONTENT_DIR" "/srv/content" "STATIC_DIR" "/srv/static"})
                 :mail))))

(deftest reads-mail-settings
  (is (= {:server "smtp.example.com" :port 465 :username "u" :password "p"
          :use-tls? false :use-ssl? true :default-sender "from@x.y" :recipient "to@x.y"}
         (:mail (config/from-env {"MAIL_SERVER" "smtp.example.com" "MAIL_PORT" "465"
                                  "MAIL_USERNAME" "u" "MAIL_PASSWORD" "p"
                                  "MAIL_USE_TLS" "0" "MAIL_USE_SSL" " Yes "
                                  "MAIL_DEFAULT_SENDER" "from@x.y" "MAIL_RECIPIENT" "to@x.y"}))))
  (is (nil? (get-in (config/from-env {"MAIL_PORT" ""}) [:mail :port]))))

(deftest only-production-app-env-enables-production
  (is (false? (:production? (config/from-env {"APP_ENV" "staging"})))))

(deftest production-needs-a-long-secret
  (doseq [short-secret [nil "" (subs secret 1)]]
    (is (thrown-with-msg? clojure.lang.ExceptionInfo #"SECRET_KEY"
                          (config/from-env (cond-> {"APP_ENV" "production"}
                                             short-secret (assoc "SECRET_KEY" short-secret)))))))

(def ^:private admin-password (apply str (repeat 24 "p")))

(deftest reads-the-admin-password
  (is (= "pw" (:admin-password (config/from-env {"ADMIN_PASSWORD" "pw"}))))
  (is (nil? (:admin-password (config/from-env {"ADMIN_PASSWORD" "  "})))))

(def ^:private totp-secret (apply str (repeat 32 "A")))

(deftest production-needs-a-second-factor-for-the-admin
  (let [env {"APP_ENV" "production" "SECRET_KEY" secret "ADMIN_PASSWORD" admin-password}]
    (is (thrown-with-msg? clojure.lang.ExceptionInfo #"ADMIN_TOTP_SECRET is required"
                          (config/from-env env)))
    (is (= totp-secret
           (:admin-totp-secret
            (config/from-env (assoc env "ADMIN_TOTP_SECRET" totp-secret)))))))

(deftest a-bad-totp-secret-is-refused-without-showing-it
  (doseq [bad ["not base32 !" (subs totp-secret 1)]]
    (let [error (try (config/from-env {"ADMIN_TOTP_SECRET" bad})
                     nil
                     (catch clojure.lang.ExceptionInfo e e))]
      (is (str/includes? (str (ex-message error)) "ADMIN_TOTP_SECRET") bad)
      (is (not (str/includes? (pr-str error) bad))))))

(deftest production-needs-a-long-admin-password-if-it-has-one
  (let [env {"APP_ENV" "production" "SECRET_KEY" secret
             "ADMIN_TOTP_SECRET" totp-secret}
        too-short (subs admin-password 1)
        error (try (config/from-env (assoc env "ADMIN_PASSWORD" too-short))
                   nil
                   (catch clojure.lang.ExceptionInfo e e))]
    (is (str/includes? (str (ex-message error)) "ADMIN_PASSWORD"))
    (is (not (str/includes? (pr-str error) too-short)))
    (is (= admin-password
           (:admin-password (config/from-env (assoc env "ADMIN_PASSWORD" admin-password)))))
    (is (nil? (:admin-password (config/from-env env))))))

(deftest invalid-port-fails-fast
  (testing "non-numeric"
    (is (thrown-with-msg? clojure.lang.ExceptionInfo #"PORT"
                          (config/from-env {"PORT" "abc"}))))
  (testing "out of range"
    (is (thrown? clojure.lang.ExceptionInfo (config/from-env {"PORT" "0"})))
    (is (thrown? clojure.lang.ExceptionInfo (config/from-env {"PORT" "70000"}))))
  (testing "mail port"
    (is (thrown-with-msg? clojure.lang.ExceptionInfo #"MAIL_PORT"
                          (config/from-env {"MAIL_PORT" "abc"})))))

(defn- startup [env]
  (let [log (java.io.StringWriter.)
        result (binding [*err* log]
                 (config/startup-checks (config/from-env env)))]
    [result (str log)]))

(deftest startup-checks-make-up-a-missing-secret
  (let [[{:keys [secret-key]} log] (startup {})]
    (is (= 64 (count secret-key)))
    (is (str/includes? log "SECRET_KEY"))
    (is (str/includes? log "MAIL_SERVER"))
    (is (not= secret-key (:secret-key (first (startup {})))))))

(deftest startup-checks-keep-a-set-secret-and-stay-quiet
  (let [[result log] (startup {"SECRET_KEY" "mine" "MAIL_SERVER" "s" "MAIL_PORT" "587"
                               "MAIL_USERNAME" "me@x.y"})]
    (is (= "mine" (:secret-key result)))
    (is (= "" log))))

(deftest startup-checks-warn-about-a-short-admin-password
  (let [[_ log] (startup {"SECRET_KEY" "mine" "ADMIN_PASSWORD" "hunter2"})]
    (is (str/includes? log "ADMIN_PASSWORD"))
    (is (not (str/includes? log "hunter2"))))
  (let [[_ log] (startup {"SECRET_KEY" "mine" "ADMIN_PASSWORD" admin-password})]
    (is (not (str/includes? log "ADMIN_PASSWORD")))))
