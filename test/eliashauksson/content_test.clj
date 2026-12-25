(ns eliashauksson.content-test
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is]]
            [eliashauksson.content :as content]))

(deftest loads-each-language
  (let [about (content/load-localized "about.md")]
    (is (str/includes? (:en about) "Hyperloop team"))
    (is (str/includes? (:de about) "Hyperloop-Team"))))

(deftest missing-language-falls-back-to-english
  (is (= {:en "hello" :de "hello"}
         (content/localize {:en "hello"}))))

(deftest missing-default-language-throws
  (is (thrown? clojure.lang.ExceptionInfo
               (content/localize {:de "hallo"})))
  (is (thrown-with-msg? clojure.lang.ExceptionInfo #"nope\.md"
                        (content/load-localized "nope.md"))))
