(ns eliashauksson.i18n-test
  (:require [clojure.test :refer [deftest is]]
            [eliashauksson.i18n :as i18n]))

(deftest english-paths-have-no-prefix
  (is (= "/home" (i18n/path :en "/home"))))

(deftest other-languages-are-prefixed
  (is (= "/de/home" (i18n/path :de "/home"))))

(deftest translation-files-load-with-identical-keys
  (let [translations (i18n/load-translations)]
    (is (= (set i18n/languages) (set (keys translations))))
    (is (= (set (keys (:en translations)))
           (set (keys (:de translations)))))
    (is (= "Über mich" (get-in translations [:de :nav_about])))))

(deftest key-parity-passes-matching-maps-through
  (let [translations {:en {:a "a"} :de {:a "ä"}}]
    (is (= translations (i18n/check-key-parity translations)))))

(deftest key-parity-names-what-is-missing
  (let [error (is (thrown? clojure.lang.ExceptionInfo
                           (i18n/check-key-parity {:en {:a "a" :b "b"}
                                                   :de {:a "ä" :c "c"}})))]
    (is (= {:missing {:en #{:c} :de #{:b}}} (ex-data error)))))

(deftest t-looks-up-strings
  (is (= "Home" (i18n/t {:nav_home "Home"} :nav_home))))

(deftest t-throws-on-missing-key
  (is (thrown-with-msg? clojure.lang.ExceptionInfo #":nope"
                        (i18n/t {:nav_home "Home"} :nope))))

(deftest lang-of-path-reads-the-prefix
  (doseq [[uri lang] {"/" :en "/home" :en "/deutsch" :en "/en/home" :en
                      "/de" :de "/de/" :de "/de/projects/x" :de}]
    (is (= lang (i18n/lang-of-path uri)) uri)))
