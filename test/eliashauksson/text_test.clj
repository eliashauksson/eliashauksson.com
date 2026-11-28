(ns eliashauksson.text-test
  (:require [clojure.test :refer [deftest is]]
            [eliashauksson.text :as text]))

(deftest trims-unicode-whitespace
  (is (= "a b" (text/trim " 　 a b\r\n\t")))
  (is (= "" (text/trim "   ")))
  (is (= "" (text/trim ""))))

(deftest trims-a-long-inner-whitespace-run-quickly
  (let [s (str "a" (apply str (repeat 200000 " ")) "b")]
    (is (= s (text/trim s)))))

(deftest collapses-whitespace
  (is (= "Ada Lovelace Email: x"
         (text/collapse-whitespace " Ada\r\n Lovelace Email:\tx "))))

(deftest strips-control-and-format-characters
  (is (= "abcd\n\te" (text/strip-invisible "a‮b​c\u0000d\r\n\te\u001b"))))
