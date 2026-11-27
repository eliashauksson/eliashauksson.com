(ns eliashauksson.config-test
  (:require [clojure.test :refer [deftest is testing]]
            [eliashauksson.config :as config]))

(deftest from-env-defaults
  (is (= {:port 3000 :production? false} (config/from-env {}))))

(deftest from-env-reads-values
  (is (= {:port 8000 :production? true}
         (config/from-env {"PORT" "8000" "APP_ENV" "production"}))))

(deftest only-production-app-env-enables-production
  (is (false? (:production? (config/from-env {"APP_ENV" "staging"})))))

(deftest invalid-port-fails-fast
  (testing "non-numeric"
    (is (thrown-with-msg? clojure.lang.ExceptionInfo #"PORT"
                          (config/from-env {"PORT" "abc"}))))
  (testing "out of range"
    (is (thrown? clojure.lang.ExceptionInfo (config/from-env {"PORT" "0"})))
    (is (thrown? clojure.lang.ExceptionInfo (config/from-env {"PORT" "70000"})))))
