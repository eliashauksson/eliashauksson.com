(ns eliashauksson.totp
  "Time-based one-time codes (RFC 6238) as authenticator apps make them:
  HMAC-SHA1, six digits, a new one every 30 seconds."
  (:require [clojure.string :as str]
            [eliashauksson.signing :as signing])
  (:import (java.security SecureRandom)
           (javax.crypto Mac)
           (javax.crypto.spec SecretKeySpec)))

(def step-ms 30000)

(def min-key-bytes
  "RFC 4226 asks for 160 bits."
  20)

(def ^:private alphabet "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567")

(defn encode-base32 [^bytes data]
  (let [bits (str/join (for [b data]
                         (let [s (Integer/toBinaryString (bit-and b 0xff))]
                           (str (subs "00000000" (count s)) s))))]
    (str/join (for [group (partition-all 5 bits)]
                (nth alphabet (Integer/parseInt
                               (apply str (take 5 (concat group (repeat \0))))
                               2))))))

(defn decode-base32
  "The bytes of a base32 secret, or nil if it isn't one. Case, spaces and
  padding don't matter, since people copy these by hand."
  ^bytes [s]
  (let [clean (-> (str s) (str/replace #"[\s=]" "") str/upper-case)]
    (when (re-matches #"[A-Z2-7]+" clean)
      (let [bits (str/join (for [c clean]
                             (let [s (Integer/toBinaryString (str/index-of alphabet (str c)))]
                               (str (subs "00000" (count s)) s))))]
        (byte-array (for [group (partition 8 bits)]
                      (unchecked-byte (Integer/parseInt (apply str group) 2))))))))

(defn code
  "The code for one 30 second step."
  [^bytes k step]
  (let [mac (doto (Mac/getInstance "HmacSHA1")
              (.init (SecretKeySpec. k "HmacSHA1")))
        digest (.doFinal mac (.array (.putLong (java.nio.ByteBuffer/allocate 8) step)))
        offset (bit-and (aget digest 19) 0x0f)
        number (bit-and (.getInt (java.nio.ByteBuffer/wrap digest offset 4)) 0x7fffffff)]
    (format "%06d" (mod number 1000000))))

(defn step-at [now-ms]
  (quot now-ms step-ms))

(defn matching-step
  "The step whose code is `supplied`, or nil. The steps before and after the
  current one count too, because phone clocks drift and typing takes time."
  [k supplied now-ms]
  (let [current (step-at now-ms)]
    (first (filter #(signing/equal? (code k %) supplied)
                   [current (dec current) (inc current)]))))

(defn new-secret
  "A random secret in base32."
  []
  (let [data (byte-array min-key-bytes)]
    (.nextBytes (SecureRandom.) data)
    (encode-base32 data)))

(defn setup-uri
  "What an authenticator app needs, as the address its QR codes hold."
  [secret]
  (str "otpauth://totp/eliashauksson.com:admin?secret=" secret
       "&issuer=eliashauksson.com"))

(defn -main
  "Prints a new secret for ADMIN_TOTP_SECRET."
  [& _]
  (let [secret (new-secret)]
    (println (str "ADMIN_TOTP_SECRET=" secret))
    (println)
    (println "Add it to your authenticator app, by typing the secret or pasting:")
    (println (setup-uri secret))))
