(ns eliashauksson.views.seo-test
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [eliashauksson.views.seo :as seo]
            [hiccup2.core :as h]))

(defn- tags [opts]
  (str (h/html (seq (seo/head-tags (merge {:lang :en :path "/about"} opts))))))

(deftest canonical-is-the-page-in-its-own-language
  (is (str/includes? (tags {}) "<link href=\"https://eliashauksson.com/about\" rel=\"canonical\""))
  (is (str/includes? (tags {:lang :de}) "<link href=\"https://eliashauksson.com/de/about\" rel=\"canonical\"")))

(deftest a-fallback-page-points-to-the-english-one
  (let [html (tags {:lang :de :path "/projects/x" :alternate-langs #{:en}})]
    (is (str/includes? html "href=\"https://eliashauksson.com/projects/x\" rel=\"canonical\""))
    (testing "a page in one language has no alternates"
      (is (not (str/includes? html "hreflang"))))))

(deftest alternates-name-every-language-and-a-default
  (let [html (tags {:lang :de})]
    (is (str/includes? html "href=\"https://eliashauksson.com/about\" hreflang=\"en\" rel=\"alternate\""))
    (is (str/includes? html "href=\"https://eliashauksson.com/de/about\" hreflang=\"de\" rel=\"alternate\""))
    (is (str/includes? html "href=\"https://eliashauksson.com/about\" hreflang=\"x-default\" rel=\"alternate\""))))

(deftest a-german-only-page-is-its-own-canonical
  (let [html (tags {:lang :de :path "/projects/y" :alternate-langs #{:de}})]
    (is (str/includes? html "href=\"https://eliashauksson.com/de/projects/y\" rel=\"canonical\""))
    (is (not (str/includes? html "x-default")))))

(deftest description-is-escaped-and-optional
  (is (str/includes? (tags {:description "Fish & <chips>"})
                     "<meta content=\"Fish &amp; &lt;chips&gt;\" name=\"description\""))
  (is (not (str/includes? (tags {}) "name=\"description\""))))

(deftest error-pages-are-not-indexable
  (let [html (tags {:indexable? false :description nil})]
    (is (not (str/includes? html "canonical")))
    (is (not (str/includes? html "alternate")))))
