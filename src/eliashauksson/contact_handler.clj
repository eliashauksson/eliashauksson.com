(ns eliashauksson.contact-handler
  "The contact page's requests: rate limits, single-use tokens, sending and
  spam logging around the pure checks in `eliashauksson.contact`."
  (:require [eliashauksson.contact :as contact]
            [eliashauksson.form-token :as form-token]
            [eliashauksson.mail :as mail]
            [eliashauksson.middleware :as middleware]
            [eliashauksson.rate-limit :as rate-limit]
            [eliashauksson.request :as request]
            [eliashauksson.views.contact :as view]
            [ring.middleware.params :as params]
            [ring.util.response :as response]))

(def ^:private minute-ms (* 60 1000))
(def ^:private hour-ms (* 60 minute-ms))
(def ^:private day-ms (* 24 hour-ms))

(def client-limits
  "Submissions per client."
  [{:max 2 :window-ms minute-ms}
   {:max 5 :window-ms hour-ms}])

(def global-limits
  "Mails sent for all clients together. The limits per client don't stop many
  addresses from filling the mailbox or getting the SMTP account blocked."
  [{:max 20 :window-ms hour-ms}
   {:max 50 :window-ms day-ms}])

(def max-body-bytes
  "Room for the longest allowed message, URL-encoded."
  (* 64 1024))

(defn services
  "The contact form's dependencies and state. State lives in memory, so it
  starts over with every call. `:clock` and `:send-mail` are there for tests."
  [{:keys [secret-key clock send-mail] mail-config :mail}]
  (when-not secret-key
    (throw (ex-info "No :secret-key in the config" {})))
  {:secret secret-key
   :clock (or clock #(System/currentTimeMillis))
   :send-mail (or send-mail #(mail/send! mail-config %))
   :client-limiter (rate-limit/limiter client-limits)
   :global-limiter (rate-limit/limiter global-limits)
   ;; Only decides whether a rejected cross-site request is worth a log line.
   :cross-site-log (rate-limit/limiter [{:max 1 :window-ms hour-ms}])
   :used-tokens (atom {})})

(defn- log-spam [req reason email]
  (binding [*out* *err*]
    (println (contact/spam-log-line (request/client-ip req) (name reason) email))
    (flush)))

(defn- page
  "The contact page with a fresh token. `outcome` has the `:status` or `:error`
  string key to show and the `:form` values to fill in."
  [{:keys [secret clock]} context status-code outcome]
  (-> (response/response
       (view/render context (assoc outcome :token (form-token/issue secret (clock)))))
      (response/content-type "text/html; charset=utf-8")
      (response/status status-code)))

(defn show [services context]
  (fn [_request]
    (page services context 200 {:form contact/empty-form})))

(defn- send-submission
  "Sends a submission that passed every check, unless its token has been used
  or the global limit is reached."
  [{:keys [clock send-mail global-limiter used-tokens] :as services}
   context req token issued-at form]
  (let [now (clock)
        fail (fn [status-code]
               (page services context status-code {:error :contact_send_error :form form}))]
    (if-not (form-token/claim! used-tokens token (+ issued-at contact/max-token-age-ms 1) now)
      (do (log-spam req :bad_token (:email form))
          (fail 200))
      (let [{:keys [allowed? report]} (global-limiter :global now)]
        (cond
          (not allowed?)
          ;; Nothing was sent, so the token doesn't have to be remembered.
          (do (form-token/release! used-tokens token)
              (when report
                (log-spam req :global_cap (:email form)))
              (fail 429))

          (send-mail form)
          (page services context 200 {:status :contact_status :form contact/empty-form})

          :else (fail 200))))))

(defn- handle-submission
  [{:keys [secret clock client-limiter cross-site-log] :as services}
   context {params :form-params :as req}]
  (let [form (contact/form-params params)
        email (:email form)
        rejected (fn [status-code error]
                   (page services context status-code {:error error :form form}))]
    ;; Before the client limit, so that another site can't use up the quota of
    ;; the visitors whose browsers it abuses.
    (if (request/cross-site? req)
      (do (when (:allowed? (cross-site-log (request/rate-key (request/client-ip req)) (clock)))
            (log-spam req :cross_site email))
          (rejected 403 :contact_send_error))
      (let [{:keys [allowed? report]}
            (client-limiter (request/rate-key (request/client-ip req)) (clock))]
        (if-not allowed?
          (do (when report
                (log-spam req report email))
              (rejected 429 :contact_send_error))
          (let [token (get params "form_token")
                issued-at (form-token/issued-at secret token)
                {:keys [error spam-reason] valid-form :send}
                (contact/check params issued-at (clock))]
            (when spam-reason
              (log-spam req spam-reason email))
            (if valid-form
              (send-submission services context req token issued-at valid-form)
              (rejected 200 error))))))))

(defn submit [services context]
  (-> (fn [req] (handle-submission services context req))
      (params/wrap-params {:encoding "UTF-8"})
      (middleware/wrap-max-body max-body-bytes)))
