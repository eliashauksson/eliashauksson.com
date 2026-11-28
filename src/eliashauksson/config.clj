(ns eliashauksson.config
  "Turns environment variables into an application config map.

  `from-env` is pure over the env map so it can be tested without touching
  the real process environment."
  (:require [clojure.string :as str]
            [eliashauksson.form-token :as form-token]
            [eliashauksson.mail :as mail]))

(def default-port 3000)

(def min-secret-length
  "Required of SECRET_KEY in production."
  32)

(defn- parse-port [variable raw]
  (let [port (some-> raw parse-long)]
    (when-not (and port (< 0 port 65536))
      (throw (ex-info (str variable " must be an integer between 1 and 65535, got: " (pr-str raw))
                      {(keyword variable) raw})))
    port))

(defn- present
  "The value of `variable`, or nil if it is unset or blank."
  [env variable]
  (let [value (get env variable)]
    (when-not (str/blank? value)
      value)))

(defn- flag [env variable default]
  (if-let [raw (get env variable)]
    (contains? #{"1" "true" "yes" "on"} (str/lower-case (str/trim raw)))
    default))

(defn- mail-settings [env]
  {:server (present env "MAIL_SERVER")
   :port (some->> (present env "MAIL_PORT") (parse-port "MAIL_PORT"))
   :username (present env "MAIL_USERNAME")
   :password (present env "MAIL_PASSWORD")
   :use-tls? (flag env "MAIL_USE_TLS" true)
   :use-ssl? (flag env "MAIL_USE_SSL" false)
   :default-sender (present env "MAIL_DEFAULT_SENDER")
   :recipient (present env "MAIL_RECIPIENT")})

(defn- secret-key [env production?]
  (let [secret (present env "SECRET_KEY")]
    (when (and production? (< (count secret) min-secret-length))
      ;; The value stays out of the error: it would end up in the log.
      (throw (ex-info (str "SECRET_KEY of at least " min-secret-length
                           " characters is required in production")
                      {})))
    secret))

(defn from-env
  "Builds the config map from a map of environment variable names to values."
  [env]
  (let [production? (= "production" (get env "APP_ENV"))]
    {:port (if-let [raw (get env "PORT")] (parse-port "PORT" raw) default-port)
     :production? production?
     :secret-key (secret-key env production?)
     :mail (mail-settings env)
     ;; Both relative to the working directory unless absolute.
     :content-dir (get env "CONTENT_DIR" "content")
     :static-dir (get env "STATIC_DIR" "static")}))

(defn- warn [& parts]
  (binding [*out* *err*]
    (apply println "Warning:" parts)
    (flush)))

(defn startup-checks
  "Completes the config once per process: makes up a secret if there is none
  (never in production, see `from-env`) and warns about what won't work. Call
  it before the first `handler/app`, which the REPL calls on every request: a
  secret made up there would reject every token it issued."
  [config]
  (when-let [missing (seq (mail/missing-settings (:mail config)))]
    (warn "the contact form can't send mail, missing" (str/join ", " missing)))
  (if (:secret-key config)
    config
    (do (warn "SECRET_KEY is not set; using a temporary one.")
        (assoc config :secret-key (form-token/random-hex 32)))))

(defn load-config
  "Reads the config from the real process environment."
  []
  (from-env (System/getenv)))
