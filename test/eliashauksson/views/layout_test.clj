(ns eliashauksson.views.layout-test
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [eliashauksson.views.layout :as layout]))

(defn- render [opts & content]
  (apply layout/page opts content))

(deftest renders-a-complete-document
  (let [html (render {:title "Test" :current-page :other} [:p "hello"])]
    (is (str/starts-with? html "<!DOCTYPE html>"))
    (is (str/includes? html "<title>Elías Hauksson - Test</title>"))
    (is (str/includes? html "<p>hello</p>"))
    (is (str/includes? html "/static/js/main.js"))))

(deftest home-page-styling
  (testing "home gets the transparent navbar and no footer"
    (let [html (render {:title "Home" :current-page :home})]
      (is (str/includes? html "class=\"home-page\""))
      (is (not (str/includes? html "site-footer")))))
  (testing "other pages get a footer"
    (let [html (render {:title "X" :current-page :other})]
      (is (not (str/includes? html "home-page")))
      (is (str/includes? html "site-footer")))))

(deftest marks-current-nav-link-active
  (is (str/includes? (render {:title "Home" :current-page :home})
                     "<a class=\"active\" href=\"/home\">"))
  (is (not (str/includes? (render {:title "X" :current-page :other})
                          "class=\"active\""))))

(deftest escapes-content
  (let [html (render {:title "<script>" :current-page :other} [:p "<b>x</b>"])]
    (is (not (str/includes? html "<script>alert")))
    (is (str/includes? html "&lt;script&gt;"))
    (is (str/includes? html "&lt;b&gt;x&lt;/b&gt;"))))
