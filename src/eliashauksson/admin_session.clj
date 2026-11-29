(ns eliashauksson.admin-session
  "The admin login, kept in a signed cookie so the server holds no sessions.

  Format: `<expires ms>.<random nonce>.<HMAC-SHA256 of the first two>`. A
  session can't be revoked before it expires, but changing the password or the
  secret ends all of them."
  (:require [eliashauksson.signing :as signing]))

(def max-age-ms (* 12 60 60 1000))

(defn signing-key
  "The key for admin sessions, derived so that nothing else signed with
  `secret` is accepted as one. The contact form hands out tokens of the same
  shape to anyone. Changing the password or the one-time code secret (nil if
  unused) changes it."
  [secret password totp-secret]
  (signing/sign secret (str "admin-session\n" password "\n" totp-secret)))

(defn issue [k now-ms]
  (let [payload (str (+ now-ms max-age-ms) "." (signing/random-hex 16))]
    (str payload "." (signing/sign k payload))))

(defn valid?
  "True if `session` was issued with the key `k` and hasn't expired."
  [k session now-ms]
  (boolean
   (when (string? session)
     (when-let [[_ payload expires mac]
                (re-matches #"((\d{1,18})\.[0-9a-f]{32})\.([0-9a-f]{64})" session)]
       (and (signing/equal? mac (signing/sign k payload))
            (< now-ms (parse-long expires)))))))

(defn csrf-token
  "The token that forms of this `session` have to send back."
  [k session]
  (signing/sign k (str "csrf\n" session)))

(defn csrf-valid? [k session supplied]
  (and (string? supplied)
       (signing/equal? supplied (csrf-token k session))))

(defn password-matches?
  "Compares digests, so that the time taken doesn't depend on the password."
  [expected supplied]
  (and (string? supplied)
       (signing/equal? (signing/sha-256 expected) (signing/sha-256 supplied))))

(def ^:private max-next-chars
  "Longer than any real admin path. Java's regex recurses once per segment, so
  an unchecked long path overflows the stack."
  300)

(defn safe-next
  "Where to go after logging in: `path` if it is a plain admin path, else the
  dashboard. Anything else could send the browser to another site."
  [path]
  (if (and (string? path)
           (<= (count path) max-next-chars)
           (re-matches #"/admin(?:/[a-z0-9_-]+)*/?" path))
    path
    "/admin"))
