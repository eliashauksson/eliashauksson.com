(ns eliashauksson.admin-handler
  "The admin pages' login, logout and dashboard, plus what every admin request
  needs. The session cookie's contents are in `eliashauksson.admin-session`, the
  editor's requests in `eliashauksson.admin-editor`."
  (:require [eliashauksson.admin-session :as session]
            [eliashauksson.entries :as entries]
            [eliashauksson.i18n :as i18n]
            [eliashauksson.middleware :as middleware]
            [eliashauksson.rate-limit :as rate-limit]
            [eliashauksson.request :as request]
            [eliashauksson.views.admin :as view]
            [ring.middleware.cookies :as cookies]
            [ring.middleware.params :as params]
            [ring.util.codec :as codec]
            [ring.util.response :as response]))

(def login-limits
  "Login attempts per client, successful or not."
  [{:max 5 :window-ms (* 60 1000)}
   {:max 20 :window-ms (* 60 60 1000)}])

(def max-body-bytes (* 16 1024))

(def ^:private cookie-name "admin_session")

(defn services
  "The admin pages' dependencies and state. The login limits live in memory, so
  they start over with every call. `:clock` is there for tests."
  [{:keys [secret-key admin-password production? clock content-dir]}]
  (when-not (and secret-key admin-password)
    (throw (ex-info "The admin pages need :secret-key and :admin-password" {})))
  {:signing-key (session/signing-key secret-key admin-password)
   :password admin-password
   :content-dir content-dir
   :production? production?
   :clock (or clock #(System/currentTimeMillis))
   :login-limiter (rate-limit/limiter login-limits)})

(defn- session-cookie
  "The `Set-Cookie` attributes. Clearing has to repeat the path, or the browser
  keeps the old cookie."
  [{:keys [production?]} value max-age-seconds]
  {cookie-name (cond-> {:value value
                        :path "/admin"
                        :http-only true
                        :same-site :strict
                        :max-age max-age-seconds}
                 production? (assoc :secure true))})

(defn- current-session
  "The request's session cookie if it is a valid login, else nil."
  [{:keys [signing-key clock]} request]
  (let [value (get-in request [:cookies cookie-name :value])]
    (when (session/valid? signing-key value (clock))
      value)))

(defn html [status body]
  (-> (response/response body)
      (response/content-type "text/html; charset=utf-8")
      (response/status status)))

(defn- log-login [request & parts]
  (binding [*out* *err*]
    (apply println "admin login" (str "ip=" (request/client-ip request)) parts)
    (flush)))

(def ^:private forbidden-response
  {:status 403
   :headers {"Content-Type" "text/plain; charset=utf-8"}
   :body "403 Forbidden"})

(defn- csrf-valid? [{:keys [signing-key]} current {params :form-params}]
  (session/csrf-valid? signing-key current (get params "csrf_token")))

(defn protected
  "Calls `(f admin request csrf-token)` for a logged-in admin. Without a
  session, a GET is sent to the login page. Anything else also has to come from
  this site and carry the session's CSRF token."
  [f]
  (fn [{:keys [signing-key] :as admin} {:keys [request-method uri] :as request}]
    (let [current (current-session admin request)
          run #(f admin request (session/csrf-token signing-key current))]
      (cond
        (= :get request-method)
        (if current
          (run)
          (response/redirect (str "/admin/login?next=" (codec/url-encode uri))))

        (and current
             (not (request/cross-site? request))
             (csrf-valid? admin current request))
        (run)

        :else forbidden-response))))

(defn- dashboard [{:keys [content-dir]} _request csrf]
  (let [[projects logbook] (map #(entries/list-entries content-dir % i18n/default-lang)
                                [:projects :logbook])]
    (html 200 (view/render-dashboard
               {:csrf csrf
                :projects projects
                :logbook logbook
                :latest (entries/newest-first (concat projects logbook))}))))

(defn- show-login [admin {:keys [query-params] :as request}]
  (if (current-session admin request)
    (response/redirect "/admin")
    (let [next-path (get query-params "next")]
      (html 200 (view/render-login
                 {:next (when next-path (session/safe-next next-path))})))))

(defn- log-in
  "Checks, in this order: cross-site, the client's limit, the password."
  [{:keys [signing-key password clock login-limiter] :as admin}
   {params :form-params :as request}]
  (let [next-path (session/safe-next (get params "next"))
        failed (fn [status error]
                 (html status (view/render-login {:error error :next next-path})))]
    ;; Before the limit, so that another site can't use up the admin's attempts.
    (if (request/cross-site? request)
      (failed 403 "Sign in from this site.")
      (let [{:keys [allowed? report]}
            (login-limiter (request/rate-key (request/client-ip request)) (clock))]
        (cond
          (not allowed?)
          (do (when report
                (log-login request (str "reason=" (name report))))
              (failed 429 "Too many attempts. Try again later."))

          (session/password-matches? password (get params "password"))
          (-> (response/redirect next-path)
              (assoc :cookies (session-cookie admin
                                              (session/issue signing-key (clock))
                                              (quot session/max-age-ms 1000))))

          :else
          (do (log-login request "reason=bad_password")
              (failed 200 "Invalid password.")))))))

(defn- log-out
  "Without a valid session there is nothing to protect, so a dashboard that was
  left open too long can still sign out. Another site's request must be turned
  away first: it arrives without the SameSite cookie, so it would look like
  that, and the answer would clear the admin's cookie."
  [admin request]
  (let [current (current-session admin request)]
    (if (or (request/cross-site? request)
            (and current (not (csrf-valid? admin current request))))
      forbidden-response
      (-> (response/redirect "/admin/login")
          (assoc :cookies (session-cookie admin "" 0))))))

(def ^:private private-headers
  {"Cache-Control" "no-store"
   "X-Robots-Tag" "noindex, nofollow"})

(defn endpoint
  "The Ring handler for `(f admin request)`: parses the form and cookies,
  refuses a body over `max-bytes` and keeps the response out of caches."
  [admin f max-bytes]
  (let [wrapped (-> #(f admin %)
                    cookies/wrap-cookies
                    (params/wrap-params {:encoding "UTF-8"})
                    (middleware/wrap-max-body max-bytes))]
    (fn [request]
      (update (wrapped request) :headers merge private-headers))))

(defn routes
  "The login, logout and dashboard routes. Admin routes aren't per language."
  [admin]
  (let [handler #(endpoint admin % max-body-bytes)]
    [["/admin" {:get (handler (protected dashboard))}]
     ["/admin/" {:get (handler (protected dashboard))}]
     ["/admin/login" {:get (handler show-login)
                      :post (handler log-in)}]
     ["/admin/logout" {:post (handler log-out)}]]))
