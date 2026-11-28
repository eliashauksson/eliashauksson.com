(ns eliashauksson.form-token-test
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is]]
            [eliashauksson.form-token :as form-token]))

(deftest round-trip
  (is (= 1234 (form-token/issued-at "secret" (form-token/issue "secret" 1234)))))

(deftest tokens-are-distinct-even-in-the-same-millisecond
  (is (not= (form-token/issue "secret" 1) (form-token/issue "secret" 1))))

(deftest tampered-tokens-are-rejected
  (let [token (form-token/issue "secret" 1000)
        [ms nonce mac] (str/split token #"\.")
        other (fn [hex] (str (if (str/starts-with? hex "0") "1" "0") (subs hex 1)))]
    (doseq [bad [(str "1." nonce "." mac)
                 (str ms "." (other nonce) "." mac)
                 (str ms "." nonce "." (other mac))
                 (str token ".1")]]
      (is (nil? (form-token/issued-at "secret" bad)) bad))
    (is (nil? (form-token/issued-at "another secret" token)))))

(deftest malformed-tokens-are-rejected
  (doseq [bad [nil "" "." "abc" "1.2" "99999999999999999999.0.0" ["1" "2"]
               (apply str (repeat 100000 "1"))]]
    (is (nil? (form-token/issued-at "secret" bad)))))

(deftest a-token-can-be-claimed-once
  (let [used (atom {})]
    (is (true? (form-token/claim! used "a" 100 0)))
    (is (false? (form-token/claim! used "a" 100 1)))
    (is (true? (form-token/claim! used "b" 100 1)))
    (form-token/release! used "a")
    (is (true? (form-token/claim! used "a" 100 2)))))

(deftest expired-claims-are-dropped
  (let [used (atom {})]
    (form-token/claim! used "a" 100 0)
    (form-token/claim! used "b" 300 200)
    (is (= {"b" 300} @used))))
