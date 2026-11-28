(ns eliashauksson.client.editor-mode-test
  (:require [cljs.test :refer [deftest is]]
            [eliashauksson.client.editor-mode :as editor-mode]))

(deftest writing-is-the-default-mode
  (doseq [stored [nil "" "write" "nonsense"]]
    (is (= "write" (editor-mode/parse-mode stored)) (pr-str stored)))
  (is (= "split" (editor-mode/parse-mode "split"))))

(deftest the-toggle-switches-between-both-modes
  (is (= "split" (editor-mode/next-mode "write")))
  (is (= "write" (editor-mode/next-mode "split"))))
