(ns eliashauksson.totp-test
  (:require [clojure.test :refer [deftest is]]
            [eliashauksson.totp :as totp]))

(def rfc-key (.getBytes "12345678901234567890" "US-ASCII"))

(deftest matches-the-rfc-6238-vectors
  ;; The RFC lists eight digits; these are their last six.
  (doseq [[seconds expected] [[59 "287082"]
                              [1111111109 "081804"]
                              [1111111111 "050471"]
                              [1234567890 "005924"]
                              [2000000000 "279037"]
                              [20000000000 "353130"]]]
    (is (= expected (totp/code rfc-key (totp/step-at (* 1000 seconds)))) seconds)))

(deftest base32-both-ways
  (is (= "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ" (totp/encode-base32 rfc-key)))
  (is (= (seq rfc-key)
         (seq (totp/decode-base32 "gezd gnbv gy3t qojq GEZDGNBVGY3TQOJQ====")))))

(deftest rejects-what-isnt-base32
  (doseq [s [nil "" "0189" "abc!"]]
    (is (nil? (totp/decode-base32 s)) (pr-str s))))

(deftest accepts-one-step-either-way
  (let [now (* 1000 1111111111)
        current (totp/step-at now)]
    (doseq [offset [-1 0 1]]
      (is (= (+ current offset)
             (totp/matching-step rfc-key (totp/code rfc-key (+ current offset)) now))))
    (doseq [offset [-2 2]]
      (is (nil? (totp/matching-step rfc-key (totp/code rfc-key (+ current offset)) now))))))

(deftest new-secrets-are-long-and-different
  (let [secret (totp/new-secret)]
    (is (= totp/min-key-bytes (count (totp/decode-base32 secret))))
    (is (not= secret (totp/new-secret)))
    (is (= (str "otpauth://totp/eliashauksson.com:admin?secret=" secret
                "&issuer=eliashauksson.com")
           (totp/setup-uri secret)))))
