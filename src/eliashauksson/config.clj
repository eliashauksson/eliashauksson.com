(ns eliashauksson.config
  "Turns environment variables into an application config map.

  `from-env` is pure over the env map so it can be tested without touching
  the real process environment.")

(def default-port 3000)

(defn- parse-port [raw]
  (let [port (some-> raw parse-long)]
    (when-not (and port (< 0 port 65536))
      (throw (ex-info (str "PORT must be an integer between 1 and 65535, got: " (pr-str raw))
                      {:PORT raw})))
    port))

(defn from-env
  "Builds the config map from a map of environment variable names to values."
  [env]
  {:port (if-let [raw (get env "PORT")] (parse-port raw) default-port)
   :production? (= "production" (get env "APP_ENV"))
   ;; Both relative to the working directory unless absolute.
   :content-dir (get env "CONTENT_DIR" "content")
   :static-dir (get env "STATIC_DIR" "static")})

(defn load-config
  "Reads the config from the real process environment."
  []
  (from-env (System/getenv)))
