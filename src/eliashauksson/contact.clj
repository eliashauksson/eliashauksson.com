(ns eliashauksson.contact
  "Validation of a contact form submission. Pure: parameters and times in, a
  verdict out."
  (:require [clojure.string :as str]
            [eliashauksson.mail :as mail]
            [eliashauksson.spam :as spam]
            [eliashauksson.text :as text]))

(def min-fill-ms
  "Nobody fills in the form faster than this."
  3000)

(def max-token-age-ms (* 24 60 60 1000))

(def empty-form {:name "" :email "" :message ""})

(defn form-params
  "The visitor's fields, cleaned and trimmed. Anything but a single string (a
  missing or repeated field) counts as empty."
  [params]
  (let [field (fn [k]
                (let [value (get params k)]
                  (if (string? value) value "")))
        clean (comp text/trim text/strip-invisible)]
    {:name (-> (field "name") text/collapse-whitespace clean)
     :email (clean (field "email"))
     :message (clean (field "message"))}))

(defn valid-email? [email]
  (boolean
   (when-let [at (str/last-index-of email "@")]
     (and (str/includes? (subs email (inc at)) ".")
          (mail/single-address? email)))))

(defn expired?
  "True if a form handed out at `issued-at` is too old to submit."
  [issued-at now]
  (> (- now issued-at) max-token-age-ms))

(defn- blocked [reason]
  {:error :contact_send_error :spam-reason reason})

(defn check
  "Judges a submission; the first failing check decides. Returns `{:send form}`,
  or `{:error string-key}` with a `:spam-reason` if it should be logged.
  `issued-at` is when the form was handed out, nil without a valid token."
  [params issued-at now]
  (let [{:keys [name email message] :as form} (form-params params)]
    (cond
      (spam/trap-triggered? params) (blocked :honeypot)
      (some str/blank? [name email message]) {:error :contact_required}
      (not (valid-email? email)) {:error :contact_invalid_email}
      (or (nil? issued-at) (expired? issued-at now)) (blocked :bad_token)
      (< (- now issued-at) min-fill-ms) (blocked :too_fast)
      :else (if-let [reason (spam/structural-reason form)]
              (blocked reason)
              {:send form}))))

(defn spam-log-line
  "One tab-separated line. The values are cleaned, so a visitor can't add lines
  or columns of their own."
  [ip reason email]
  (let [clean (fn [value]
                (let [s (-> (str value) text/collapse-whitespace text/strip-invisible)]
                  (subs s 0 (min (count s) spam/max-email-length))))]
    (str "spam\tip=" (clean (or ip "-"))
         "\treason=" (clean reason)
         "\temail=" (clean email))))
