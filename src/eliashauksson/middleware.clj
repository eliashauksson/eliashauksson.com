(ns eliashauksson.middleware
  "Ring middleware shared by every route."
  (:require [clojure.stacktrace :as stacktrace]
            [clojure.string :as str]
            [ring.middleware.head :as head]))

(def csp-directives
  "Content-Security-Policy as data, so variants can override single directives
  (a repeated directive in the header string would be ignored by browsers)."
  (array-map
   "default-src" "'self'"
   "img-src" "'self' data:"
   "style-src" "'self'"
   "script-src" "'self'"
   "object-src" "'none'"
   "base-uri" "'self'"
   ;; Not covered by default-src: where forms may send what is typed in them.
   "form-action" "'self'"
   "frame-ancestors" "'none'"))

(def dev-csp-directives
  "REPL dev server only: shadow-cljs dev builds load code with eval,
  hot-reload over a websocket to their own port and style their overlay inline."
  (assoc csp-directives
         "style-src" "'self' 'unsafe-inline'"
         "script-src" "'self' 'unsafe-eval'"
         "connect-src" "'self' ws://localhost:9630"))

(defn csp-header [directives]
  (str/join " " (map (fn [[directive sources]] (str directive " " sources ";")) directives)))

(def content-security-policy (csp-header csp-directives))
(def dev-content-security-policy (csp-header dev-csp-directives))

(def base-security-headers
  {"X-Content-Type-Options" "nosniff"
   "X-Frame-Options" "DENY"
   "Referrer-Policy" "strict-origin-when-cross-origin"
   "Content-Security-Policy" content-security-policy
   ;; Other sites can't keep a handle on our window, or load our files.
   "Cross-Origin-Opener-Policy" "same-origin"
   "Cross-Origin-Resource-Policy" "same-origin"
   "Permissions-Policy" "camera=(), microphone=(), geolocation=(), payment=()"})

(defn security-headers
  "Headers to add to every response. HSTS only in production, because it
  would pin localhost to HTTPS in a developer's browser. `:dev?` is set only
  by the REPL dev server (dev/user.clj), never from the environment."
  [{:keys [production? dev?]}]
  (cond-> base-security-headers
    dev? (assoc "Content-Security-Policy" dev-content-security-policy)
    production? (assoc "Strict-Transport-Security" "max-age=31536000; includeSubDomains")))

(defn wrap-security-headers
  "Adds security headers, never overriding a header a handler already set."
  [handler config]
  (let [headers (security-headers config)]
    (fn [request]
      (when-let [response (handler request)]
        (update response :headers #(merge headers %))))))

(defn- with-length
  "Sets Content-Length for a text body. Without the body, Jetty would announce 0."
  [{:keys [body] :as response}]
  (cond-> response
    (string? body) (assoc-in [:headers "Content-Length"]
                             (str (alength (.getBytes ^String body "UTF-8"))))))

(defn wrap-head
  "Answers HEAD like GET, without the body but with its length. `handler` sees
  a GET, so GET must stay free of side effects."
  [handler]
  (fn [request]
    (let [response (handler (head/head-request request))]
      (if (= :head (:request-method request))
        (some-> response with-length (head/head-response request))
        response))))

(def ^:private too-large-response
  {:status 413
   :headers {"Content-Type" "text/plain; charset=utf-8"}
   :body "413 Content Too Large"})

(def ^:private broken-body-response
  {:status 400
   :headers {"Content-Type" "text/plain; charset=utf-8"}
   :body "400 Bad Request"})

(defn- read-up-to
  "At most `n` bytes of `body`, or `::broken` if it is malformed or cut off.
  That is the client's doing, which anyone can repeat, so it isn't logged."
  [^java.io.InputStream body n]
  (try
    (.readNBytes body n)
    (catch java.io.IOException _ ::broken)))

(defn wrap-max-body
  "Answers 413 to a request body over `limit` bytes, and 400 to one that can't
  be read. It reads the body itself, because a chunked request doesn't announce
  its length."
  [handler limit]
  (fn [{:keys [headers body] :as request}]
    (if (some-> (get headers "content-length") parse-long (> limit))
      too-large-response
      (let [content (some-> body (read-up-to (inc limit)))]
        (cond
          (= ::broken content) broken-body-response
          (and content (> (alength ^bytes content) limit)) too-large-response
          :else (handler (cond-> request
                           content (assoc :body (java.io.ByteArrayInputStream. content)))))))))

(defn- log-failure [{:keys [request-method uri]} error]
  (binding [*out* *err*]
    (println "Request failed:" (str/upper-case (name request-method)) uri)
    (stacktrace/print-cause-trace error)
    (flush)))

(def ^:private last-resort-response
  {:status 500
   :headers {"Content-Type" "text/plain; charset=utf-8"}
   :body "500 Internal Server Error"})

(defn wrap-exceptions
  "Logs anything `handler` throws and answers with `(on-error request error)`.
  If that throws too, answers in plain text, so Jetty's error page never shows."
  [handler on-error]
  (fn [request]
    (try
      (handler request)
      ;; Throwable, because a failed `assert` is an Error, not an Exception.
      (catch Throwable error
        (log-failure request error)
        (try
          (on-error request error)
          (catch Throwable second-error
            (log-failure request second-error)
            last-resort-response))))))
