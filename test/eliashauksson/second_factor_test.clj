(ns eliashauksson.second-factor-test
  (:require [clojure.test :refer [deftest is]]
            [eliashauksson.second-factor :as second-factor]
            [eliashauksson.totp :as totp]))

(def secret "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ")
(def k (totp/decode-base32 secret))
(def minute (* 60 1000))
(def start (* 1000 1111111111))

(defn- code-at [now]
  (totp/code k (totp/step-at now)))

(defn- wrong-at
  "Six digits that no accepted step has."
  [now]
  (first (remove #(totp/matching-step k % now)
                 (map #(format "%06d" %) (range)))))

(deftest a-code-works-once
  (let [check (second-factor/checker secret)]
    (is (= :ok (check (code-at start) start)))
    (is (= :bad_code (check (code-at start) start)))
    ;; An older one that would still be in time doesn't either.
    (is (= :bad_code (check (code-at (- start 30000)) start)))
    (is (= :ok (check (code-at (+ start 30000)) (+ start 30000))))))

(deftest spaces-are-ignored
  (let [check (second-factor/checker secret)
        code (code-at start)]
    (is (= :ok (check (str " " (subs code 0 3) " " (subs code 3)) start)))))

(deftest too-many-wrong-codes-lock-even-the-right-one
  (let [check (second-factor/checker secret)]
    (dotimes [_ 5]
      (is (= :bad_code (check (wrong-at start) start))))
    (is (= :code_locked (check (code-at start) start)))
    (let [later (+ start (* 15 minute))]
      (is (= :ok (check (code-at later) later))))))

(deftest wrong-codes-are-limited-per-day-too
  (let [check (second-factor/checker secret)]
    (doseq [round (range 4)
            :let [now (+ start (* round 16 minute))]
            _ (range 5)]
      (is (= :bad_code (check (wrong-at now) now))))
    (let [later (+ start (* 120 minute))]
      (is (= :code_locked (check (code-at later) later))))
    (let [next-day (+ start (* 25 60 minute))]
      (is (= :ok (check (code-at next-day) next-day))))))

(deftest what-cannot-be-a-guess-costs-nothing
  (let [check (second-factor/checker secret)]
    (doseq [junk (take 20 (cycle [nil "" "12345" "1234567" "abcdef" "１２３４５６"]))]
      (is (= :bad_code (check junk start))))
    (is (= :ok (check (code-at start) start)))))
