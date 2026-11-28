(ns eliashauksson.signing-test
  (:require [clojure.test :refer [deftest is]]
            [eliashauksson.signing :as signing]))

(deftest sign-is-hmac-sha256-in-hex
  ;; RFC 4231, test case 2.
  (is (= "5bdcc146bf60754e6a042426089575c75a003f089d2739839dec58b964ec3843"
         (signing/sign "Jefe" "what do ya want for nothing?"))))

(deftest equal-compares-contents
  (is (true? (signing/equal? "abc" "abc")))
  (is (false? (signing/equal? "abc" "abd")))
  (is (false? (signing/equal? "abc" "ab"))))

(deftest random-hex-gives-two-characters-per-byte
  (is (re-matches #"[0-9a-f]{32}" (signing/random-hex 16)))
  (is (not= (signing/random-hex 16) (signing/random-hex 16))))
