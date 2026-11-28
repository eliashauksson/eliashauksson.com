(ns eliashauksson.media-search-test
  (:require #?(:clj [clojure.test :refer [deftest is]]
               :cljs [cljs.test :refer-macros [deftest is]])
            [eliashauksson.media-search :as media-search]))

(def ^:private text
  (media-search/search-text {:section :projects
                             :folder "dynamo"
                             :name "board.png"
                             :path "/static/img/projects/dynamo/board.png"}))

(deftest finds-name-folder-and-path-ignoring-case
  (doseq [query ["" "board" "BOARD.png" "projects/dynamo" "/static/img/"]]
    (is (media-search/matches? text query) query))
  (is (not (media-search/matches? text "logbook"))))

(deftest queries-are-one-short-line
  (is (= "" (media-search/clean-query nil)))
  (is (= "a b" (media-search/clean-query "  a \n\t b ")))
  (is (= media-search/max-query-chars
         (count (media-search/clean-query (apply str (repeat 500 "x")))))))
