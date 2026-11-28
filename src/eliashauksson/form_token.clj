(ns eliashauksson.form-token
  "The signed token in a form's hidden field. It says when the form was issued,
  so the server needs no session to know how long filling it in took.

  Format: `<issued ms>.<random nonce>.<HMAC-SHA256 of the first two>`. The
  nonce keeps tokens distinct, so each one can be used only once."
  (:import (java.security MessageDigest SecureRandom)
           (java.util HexFormat)
           (javax.crypto Mac)
           (javax.crypto.spec SecretKeySpec)))

(defn- hex [^bytes data]
  (.formatHex (HexFormat/of) data))

(defn- utf-8 ^bytes [^String s]
  (.getBytes s "UTF-8"))

(defn random-hex
  "`n` random bytes as hex."
  [n]
  (let [data (byte-array n)]
    (.nextBytes (SecureRandom.) data)
    (hex data)))

(defn- sign [secret payload]
  (let [mac (doto (Mac/getInstance "HmacSHA256")
              (.init (SecretKeySpec. (utf-8 secret) "HmacSHA256")))]
    (hex (.doFinal mac (utf-8 payload)))))

(defn issue [secret now-ms]
  (let [payload (str now-ms "." (random-hex 16))]
    (str payload "." (sign secret payload))))

(defn issued-at
  "When `token` was issued, in ms, or nil if it is malformed or not signed with
  `secret`."
  [secret token]
  (when (string? token)
    (when-let [[_ payload ms mac] (re-matches #"((\d{1,18})\.[0-9a-f]{32})\.([0-9a-f]{64})" token)]
      ;; isEqual takes the same time wherever the first difference is.
      (when (MessageDigest/isEqual (utf-8 mac) (utf-8 (sign secret payload)))
        (parse-long ms)))))

(defn claim!
  "Marks `token` as used until `expires-at`. False if it already was. `used` is
  an atom of token → expiry; expired entries are dropped along the way."
  [used token expires-at now]
  (let [[before _] (swap-vals! used
                               (fn [tokens]
                                 (let [live (into {} (filter #(< now (val %))) tokens)]
                                   (cond-> live
                                     (not (live token)) (assoc token expires-at)))))]
    (not (some-> (get before token) (> now)))))

(defn release!
  "Makes a claimed token usable again."
  [used token]
  (swap! used dissoc token))
