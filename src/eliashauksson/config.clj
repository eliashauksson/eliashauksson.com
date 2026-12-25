(ns eliashauksson.config
  "Turns environment variables into an application config map.

  `from-env` is pure over the env map so it can be tested without touching
  the real process environment."
  (:require [clojure.string :as str]
            [eliashauksson.log :as log]
            [eliashauksson.mail :as mail]
            [eliashauksson.signing :as signing]
            [eliashauksson.totp :as totp]))

(def default-port 3000)

(def min-secret-length
  "Required of SECRET_KEY in production."
  32)

(def min-admin-password-length
  "Required of ADMIN_PASSWORD in production. Limits per client don't stop
  guessing from many addresses; a long password does, and unlike a limit for
  all clients together it can't be used to lock the admin out."
  24)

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

(defn- short-admin-password? [password]
  (and (some? password) (< (count password) min-admin-password-length)))

(defn- admin-password [env production?]
  (let [password (present env "ADMIN_PASSWORD")]
    (when (and production? (short-admin-password? password))
      (throw (ex-info (str "ADMIN_PASSWORD of at least " min-admin-password-length
                           " characters is required in production")
                      {})))
    password))

(defn- admin-totp-secret
  "The one-time code secret. Production requires it to turn the admin on."
  [env production? password]
  (let [secret (present env "ADMIN_TOTP_SECRET")]
    (when (and secret (< (count (totp/decode-base32 secret)) totp/min-key-bytes))
      (throw (ex-info (str "ADMIN_TOTP_SECRET must be base32 of at least "
                           totp/min-key-bytes " bytes; make one with `make totp-secret`")
                      {})))
    (when (and production? password (not secret))
      (throw (ex-info (str "ADMIN_TOTP_SECRET is required in production to turn the "
                           "admin on; make one with `make totp-secret`")
                      {})))
    secret))

(defn from-env
  "Builds the config map from a map of environment variable names to values."
  [env]
  (let [production? (= "production" (get env "APP_ENV"))]
    {:port (if-let [raw (get env "PORT")] (parse-port "PORT" raw) default-port)
     :production? production?
     :secret-key (secret-key env production?)
     ;; Unset turns the admin pages off.
     :admin-password (admin-password env production?)
     :admin-totp-secret (admin-totp-secret env production? (present env "ADMIN_PASSWORD"))
     :mail (mail-settings env)
     ;; Both relative to the working directory unless absolute.
     :content-dir (get env "CONTENT_DIR" "content")
     :static-dir (get env "STATIC_DIR" "static")}))

(defn- warn [& parts]
  (apply log/line "Warning:" parts))

(defn startup-checks
  "Completes the config once per process: makes up a secret if there is none
  (never in production, see `from-env`) and warns about what won't work. Call
  it before the first `handler/app`, which the REPL calls on every request: a
  secret made up there would reject every token it issued."
  [config]
  (when-let [missing (seq (mail/missing-settings (:mail config)))]
    (warn "the contact form can't send mail, missing" (str/join ", " missing)))
  (when (short-admin-password? (:admin-password config))
    (warn "ADMIN_PASSWORD is shorter than" min-admin-password-length
          "characters; production would refuse it."))
  (when (and (:admin-password config) (not (:admin-totp-secret config)))
    (warn "ADMIN_TOTP_SECRET is not set, so the admin password is the only check;"
          "production would refuse that."))
  (if (:secret-key config)
    config
    (do (warn "SECRET_KEY is not set; using a temporary one.")
        (assoc config :secret-key (signing/random-hex 32)))))

(defn load-config
  "Reads the config from the real process environment."
  []
  (from-env (System/getenv)))
