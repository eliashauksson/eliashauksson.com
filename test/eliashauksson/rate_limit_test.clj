(ns eliashauksson.rate-limit-test
  (:require [clojure.test :refer [deftest is]]
            [eliashauksson.rate-limit :as rate-limit]))

(def ^:private limits
  [{:max 2 :window-ms 60000} {:max 5 :window-ms 3600000}])

(defn- run
  "Whether each attempt of one client, at the given times, is allowed."
  [times]
  (let [limiter (rate-limit/limiter limits)]
    (mapv #(:allowed? (limiter "k" %)) times)))

(deftest per-minute-limit
  (is (= [true true false] (run [0 1 2])))
  (is (= [true true false true] (run [0 1 59999 60000]))))

(deftest per-hour-limit
  (is (= [true true true true true false true]
         (run [0 1 60001 60002 120003 180004 3600000]))))

(deftest denied-attempts-do-not-count
  (is (= {:allowed? false :history [0 1]}
         (rate-limit/attempt [0 1] 2 limits)))
  (is (= [true true false false false true] (run [0 1 2 3 4 60000]))))

(deftest keys-are-independent
  (let [limiter (rate-limit/limiter [{:max 1 :window-ms 10}])]
    (is (:allowed? (limiter "a" 0)))
    (is (:allowed? (limiter "b" 0)))
    (is (not (:allowed? (limiter "a" 1))))))

(deftest only-the-first-denial-in-a-row-is-reported
  (let [limiter (rate-limit/limiter [{:max 1 :window-ms 10}])]
    (is (= [nil :rate_limit nil nil nil :rate_limit]
           (mapv #(:report (limiter "a" %)) [0 1 2 3 10 11])))))

(deftest a-full-limiter-still-lets-new-clients-in
  (let [limiter (rate-limit/limiter [{:max 1 :window-ms 100}] 2)]
    (is (:allowed? (limiter "a" 0)))
    (is (:allowed? (limiter "b" 1)))
    (is (:allowed? (limiter "c" 2)) "a, the longest quiet, makes room")
    (is (not (:allowed? (limiter "b" 3))) "b is still counted")
    (is (not (:allowed? (limiter "c" 4))))
    (is (:allowed? (limiter "a" 5)) "a was forgotten")))

(deftest a-flood-of-addresses-shuts-nobody-out
  (let [limiter (rate-limit/limiter [{:max 2 :window-ms 3600000}])]
    (is (every? :allowed? (map #(limiter (str "flood-" %) %) (range 12000))))
    (is (:allowed? (limiter "admin" 12000)))))
