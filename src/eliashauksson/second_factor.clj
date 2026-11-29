(ns eliashauksson.second-factor
  "The state behind the admin's one-time code: which codes are used up, and how
  many wrong ones came with the right password."
  (:require [clojure.string :as str]
            [eliashauksson.rate-limit :as rate-limit]
            [eliashauksson.totp :as totp]))

(def limits
  "Wrong codes, from everyone together. Limits per client aren't enough here:
  whoever has the password could guess the code from thousands of addresses.
  Only someone with the password can use these up, so they can't be used to
  lock the admin out otherwise."
  [{:max 5 :window-ms (* 15 60 1000)}
   {:max 20 :window-ms (* 24 60 60 1000)}])

(defn- locked? [bad-codes now]
  (not (:allowed? (rate-limit/attempt bad-codes now limits))))

(defn attempt
  "One try at the code, made only after the password was right. Returns the new
  state with `:result` :ok, :bad_code or :code_locked."
  [{:keys [bad-codes used-step] :or {bad-codes [] used-step -1} :as state} k supplied now]
  (let [digits (str/replace (str supplied) #"\s" "")
        well-formed? (boolean (re-matches #"[0-9]{6}" digits))
        step (when well-formed? (totp/matching-step k digits now))]
    (cond
      (locked? bad-codes now) (assoc state :result :code_locked)
      ;; A code works once, so one seen over a shoulder is worthless.
      (and step (> step used-step)) (assoc state :used-step step :result :ok)
      ;; Anything but six digits can't be a guess, so it costs nothing.
      (not well-formed?) (assoc state :result :bad_code)
      :else (assoc state
                   :bad-codes (:history (rate-limit/attempt bad-codes now limits))
                   :result :bad_code))))

(defn checker
  "Returns `(fn [supplied now] result)` for the base32 `secret`."
  [secret]
  (let [k (or (totp/decode-base32 secret)
              (throw (ex-info "The TOTP secret isn't base32" {})))
        state (atom {})]
    (fn [supplied now]
      (:result (swap! state attempt k supplied now)))))
