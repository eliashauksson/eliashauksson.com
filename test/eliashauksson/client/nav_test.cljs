(ns eliashauksson.client.nav-test
  (:require [cljs.test :refer [deftest is]]
            [eliashauksson.client.nav :as nav]))

(deftest closed-menu-opens
  (is (true? (nav/toggled-expanded "false"))))

(deftest open-menu-closes
  (is (false? (nav/toggled-expanded "true"))))

(deftest missing-attribute-opens
  (is (true? (nav/toggled-expanded nil))))
