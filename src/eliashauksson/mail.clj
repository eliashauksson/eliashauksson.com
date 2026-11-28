(ns eliashauksson.mail
  "Sends contact form messages over SMTP."
  (:require [clojure.stacktrace :as stacktrace]
            [clojure.string :as str]
            [eliashauksson.text :as text])
  (:import (jakarta.mail Message$RecipientType Session Transport)
           (jakarta.mail.internet AddressException InternetAddress MimeMessage)
           (java.util Properties)))

(def timeout-ms 15000)

(defn single-address?
  "True if `s` is exactly one bare email address: no list, display name, group
  or smuggled header line."
  [s]
  (try
    (let [addresses (InternetAddress/parse s true)]
      (and (= 1 (alength addresses))
           (let [^InternetAddress address (aget addresses 0)]
             (and (not (.isGroup address))
                  (= s (.getAddress address))))))
    (catch AddressException _ false)))

(defn- sender [{:keys [default-sender username]}]
  (or default-sender username))

(defn- recipient [{:keys [recipient username]}]
  (or recipient username))

(defn missing-settings
  "Which settings needed for sending are absent, as environment variable names."
  [{:keys [server port] :as mail-config}]
  (cond-> []
    (not server) (conj "MAIL_SERVER")
    (not port) (conj "MAIL_PORT")
    (not (sender mail-config)) (conj "MAIL_DEFAULT_SENDER")
    (not (recipient mail-config)) (conj "MAIL_RECIPIENT")))

(defn contact-message
  "The mail for a submitted form. Only Reply-To comes from the visitor."
  [mail-config {:keys [name email message]}]
  (let [name (text/collapse-whitespace name)]
    {:from (sender mail-config)
     :to (recipient mail-config)
     :reply-to email
     :subject (str "[eliashauksson.com] Contact from " name)
     :body (str "You received a new message from the website contact form.\n\n"
                "Name: " name "\n"
                "Email: " email "\n\n"
                "Message:\n" message "\n")}))

(defn- authenticate? [{:keys [username password]}]
  (boolean (and username password)))

(defn session-properties
  [{:keys [use-tls? use-ssl?] :as mail-config}]
  (let [settings (cond-> {"mail.smtp.connectiontimeout" (str timeout-ms)
                          "mail.smtp.timeout" (str timeout-ms)
                          "mail.smtp.writetimeout" (str timeout-ms)
                          "mail.smtp.auth" (str (authenticate? mail-config))
                          ;; Off by default in Jakarta Mail 2.0.
                          "mail.smtp.ssl.checkserveridentity" "true"}
                   use-ssl? (assoc "mail.smtp.ssl.enable" "true")
                   ;; `required`, or a server not offering STARTTLS would get
                   ;; the password in plain text.
                   (and use-tls? (not use-ssl?))
                   (assoc "mail.smtp.starttls.enable" "true"
                          "mail.smtp.starttls.required" "true"))]
    (doto (Properties.)
      (.putAll settings))))

(defn- mime-message [session {:keys [from to reply-to subject body]}]
  (doto (MimeMessage. ^Session session)
    (.setFrom (InternetAddress. ^String from))
    (.setRecipients Message$RecipientType/TO (InternetAddress/parse to))
    (.setReplyTo (InternetAddress/parse reply-to true))
    (.setSubject subject "UTF-8")
    (.setText body "UTF-8")
    (.saveChanges)))

(defn- deliver! [{:keys [server port username password] :as mail-config} message]
  (let [session (Session/getInstance (session-properties mail-config))
        mime (mime-message session message)
        auth? (authenticate? mail-config)]
    (with-open [^Transport transport (.getTransport session "smtp")]
      (.connect transport server (int port) (when auth? username) (when auth? password))
      (.sendMessage transport mime (.getAllRecipients mime)))))

(defn- log-error [& parts]
  (binding [*out* *err*]
    (apply println parts)
    (flush)))

(defn send!
  "Sends the form's message. Returns true on success; logs why it didn't work
  otherwise, and never throws."
  [mail-config form]
  (if-let [missing (seq (missing-settings mail-config))]
    (do (log-error "Mail not sent, missing settings:" (str/join ", " missing))
        false)
    (try
      (deliver! mail-config (contact-message mail-config form))
      true
      ;; Throwable, so a broken package (NoClassDefFoundError) is logged too.
      (catch Throwable error
        (log-error "Mail not sent")
        (binding [*out* *err*]
          (stacktrace/print-cause-trace error)
          (flush))
        false))))
