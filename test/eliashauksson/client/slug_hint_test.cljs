(ns eliashauksson.client.slug-hint-test
  (:require [cljs.test :refer [deftest is]]
            [eliashauksson.client.slug-hint :as slug-hint]))

(deftest a-typed-slug-wins
  (is (= "typed" (slug-hint/shown-slug " typed " "Title" "from-file"))))

(deftest an-existing-file-keeps-its-address-when-retitled
  (is (= "from-file" (slug-hint/shown-slug "" "New title" "from-file"))))

(deftest a-new-entry-takes-its-slug-from-the-title
  (is (= "uber-uns" (slug-hint/shown-slug "" "Über uns" nil)))
  (is (= "" (slug-hint/shown-slug "" "" ""))))
