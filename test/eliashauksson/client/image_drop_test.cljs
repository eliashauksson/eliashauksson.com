(ns eliashauksson.client.image-drop-test
  (:require [cljs.test :refer [deftest is]]
            [clojure.string :as str]
            [eliashauksson.client.image-drop :as image-drop]))

(deftest the-note-cannot-break-its-own-markdown
  (is (= "![Uploading a b1.png (2)…]()" (image-drop/placeholder "a [b](1).png" 2))))

(deftest the-snippet-takes-the-notes-place
  (let [value "a\nNOTE\nb"]
    ;; Writing after the note, before it, and inside it.
    (is (= {:value "a\nSNIPPET\nb" :start 11 :end 11}
           (image-drop/replace-placeholder value 8 8 "NOTE" "SNIPPET")))
    (is (= {:value "a\nSNIPPET\nb" :start 0 :end 1}
           (image-drop/replace-placeholder value 0 1 "NOTE" "SNIPPET")))
    (is (= {:value "a\nSNIPPET\nb" :start 9 :end 9}
           (image-drop/replace-placeholder value 4 4 "NOTE" "SNIPPET")))))

(deftest a-removed-note-is-left-alone
  (is (nil? (image-drop/replace-placeholder "text" 0 0 "NOTE" "SNIPPET"))))

(deftest failures-are-explained
  (is (= "Bad image." (image-drop/failure-message 400 "Bad image.")))
  (is (str/includes? (image-drop/failure-message 403 nil) "login has expired"))
  (is (= "The image is too large." (image-drop/failure-message 413 nil)))
  (is (= "The upload failed." (image-drop/failure-message 500 nil))))
