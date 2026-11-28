(ns eliashauksson.slug-test
  (:require [clojure.test :refer [deftest is]]
            [eliashauksson.slug :as slug]))

(deftest titles-become-slugs
  (doseq [[title expected]
          [["Demo ride" "demo-ride"]
           ["A - B" "a-b"]
           ["My_Ride #2!" "my-ride-2"]
           ["Über Straßen" "uber-strassen"]
           ["Þórsmörk ferð" "thorsmork-ferd"]
           ["  --x--  " "x"]
           ["???" ""]
           ["" ""]]]
    (is (= expected (slug/slugify title)) title)))

(deftest every-slug-passes-the-editors-rule
  (doseq [title ["A - B" "a__b" "-a" "Ünïcode 🚲 ride" (apply str (repeat 79 "a b "))]]
    (let [made (slug/slugify title)]
      (is (re-matches #"[a-z0-9]+(-[a-z0-9]+)*" made) title)
      (is (<= (count made) slug/max-chars)))))

(deftest a-taken-slug-gets-a-number
  (is (= "a" (slug/unused "a" #{})))
  (is (= "a-2" (slug/unused "a" #{"a"})))
  (is (= "a-4" (slug/unused "a" #{"a" "a-2" "a-3"}))))
