(ns eliashauksson.mail-test
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is]]
            [eliashauksson.mail :as mail]))

(def ^:private settings
  {:server "smtp.example.com" :port 587 :username "me@example.com" :password "pw"
   :use-tls? true :use-ssl? false})

(def ^:private form
  {:name "Ada\nLovelace" :email "ada@example.com" :message "Line one\nLine two"})

(deftest message-contents
  (is (= {:from "me@example.com"
          :to "me@example.com"
          :reply-to "ada@example.com"
          :subject "[eliashauksson.com] Contact from Ada Lovelace"
          :body (str "You received a new message from the website contact form.\n\n"
                     "Name: Ada Lovelace\nEmail: ada@example.com\n\n"
                     "Message:\nLine one\nLine two\n")}
         (mail/contact-message settings form))))

(deftest sender-and-recipient-can-be-set
  (let [message (mail/contact-message (assoc settings :default-sender "from@example.com"
                                             :recipient "to@example.com")
                                      form)]
    (is (= ["from@example.com" "to@example.com"] ((juxt :from :to) message)))))

(deftest missing-settings
  (is (empty? (mail/missing-settings settings)))
  (is (= ["MAIL_SERVER" "MAIL_PORT" "MAIL_DEFAULT_SENDER" "MAIL_RECIPIENT"]
         (mail/missing-settings {}))))

(deftest starttls-cannot-fall-back-to-plain-text
  (let [props (mail/session-properties settings)]
    (is (= "true" (get props "mail.smtp.starttls.enable")))
    (is (= "true" (get props "mail.smtp.starttls.required")))
    (is (= "true" (get props "mail.smtp.ssl.checkserveridentity")))
    (is (= "true" (get props "mail.smtp.auth")))
    (is (nil? (get props "mail.smtp.ssl.enable")))))

(deftest implicit-tls
  (let [props (mail/session-properties (assoc settings :use-ssl? true))]
    (is (= "true" (get props "mail.smtp.ssl.enable")))
    (is (= "true" (get props "mail.smtp.ssl.checkserveridentity")))
    (is (nil? (get props "mail.smtp.starttls.enable")))))

(deftest every-mode-has-timeouts
  (doseq [mode [settings (assoc settings :use-ssl? true)]
          k ["connectiontimeout" "timeout" "writetimeout"]]
    (is (= "15000" (get (mail/session-properties mode) (str "mail.smtp." k))) k)))

(defn- send-logging [mail-config]
  (let [log (java.io.StringWriter.)
        sent? (binding [*err* log]
                (mail/send! mail-config form))]
    [sent? (str log)]))

(deftest send-without-settings-fails-and-says-why
  (let [[sent? log] (send-logging {})]
    (is (false? sent?))
    (is (str/includes? log "MAIL_SERVER"))))

(deftest send-failure-is-logged-without-the-password
  ;; Nothing listens on port 1.
  (let [[sent? log] (send-logging (assoc settings :server "127.0.0.1" :port 1
                                         :password "hunter2"))]
    (is (false? sent?))
    (is (str/includes? log "Connection refused"))
    (is (not (str/includes? log "hunter2")))))
