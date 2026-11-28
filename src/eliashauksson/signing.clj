(ns eliashauksson.signing
  "The cryptographic primitives behind signed tokens."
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

(defn sign
  "HMAC-SHA256 of `payload` as hex."
  [secret payload]
  (let [mac (doto (Mac/getInstance "HmacSHA256")
              (.init (SecretKeySpec. (utf-8 secret) "HmacSHA256")))]
    (hex (.doFinal mac (utf-8 payload)))))

(defn equal?
  "Compares two strings, taking the same time wherever the first difference is.
  Their lengths are not hidden, so use it on values of a fixed length."
  [a b]
  (MessageDigest/isEqual (utf-8 a) (utf-8 b)))

(defn sha-256
  "SHA-256 of `s` as hex."
  [s]
  (hex (.digest (MessageDigest/getInstance "SHA-256") (utf-8 s))))
