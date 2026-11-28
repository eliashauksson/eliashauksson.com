(ns eliashauksson.client.media-picker-test
  (:require [cljs.test :refer-macros [deftest is]]
            [eliashauksson.client.media-picker :as picker]))

(defn- insert [value start end]
  (picker/insert-snippet value start end "![x](y)"))

(deftest the-snippet-gets-its-own-line
  (is (= {:value "![x](y)" :cursor 7} (insert "" 0 0)))
  (is (= {:value "![x](y)\nafter" :cursor 8} (insert "after" 0 0)))
  (is (= {:value "before\n![x](y)" :cursor 14} (insert "before" 6 6)))
  (is (= {:value "ab\n![x](y)\ncd" :cursor 11} (insert "abcd" 2 2))))

(deftest existing-newlines-are-not-doubled
  (is (= {:value "ab\n![x](y)\ncd" :cursor 10} (insert "ab\n\ncd" 3 3))))

(deftest a-selection-is-replaced
  (is (= {:value "a\n![x](y)\nd" :cursor 10} (insert "abcd" 1 3))))

(deftest the-filter-ignores-case-and-spaces-around
  (is (picker/visible? "board.png projects/x" "  BOARD "))
  (is (picker/visible? "board.png projects/x" ""))
  (is (not (picker/visible? "board.png projects/x" "trip"))))
