(ns eliashauksson.views.layout-test
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [eliashauksson.views.layout :as layout]))

(def ^:private text
  {:nav_home "Home label" :nav_about "About label" :nav_contact "Contact label"
   :nav_toggle "Toggle label" :nav_language "Language label"})

(defn- render [opts & content]
  (apply layout/page (merge {:lang :en :text text :path "/home"} opts) content))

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
                     "<a class=\"active\" href=\"/home\">Home label</a>"))
  (is (str/includes? (render {:title "X" :current-page :other})
                     "<a href=\"/home\">Home label</a>")))

(deftest section-links-need-content
  (let [text (assoc text :nav_projects "Projects label" :nav_logbook "Logbook label")
        html (render {:title "X" :current-page :logbook :text text
                      :nav-sections #{:logbook}})]
    (is (str/includes? html "<a class=\"active\" href=\"/logbook\">Logbook label</a>"))
    (is (not (str/includes? html "Projects label")))))

(deftest localizes-the-shell
  (let [html (render {:title "X" :current-page :home :lang :de
                      :text {:nav_home "Start" :nav_about "Über mich" :nav_contact "Kontakt"
                             :nav_toggle "Navigation umschalten" :nav_language "Sprache"}})]
    (is (str/includes? html "<html lang=\"de\">"))
    (is (str/includes? html "aria-label=\"Navigation umschalten\""))
    (is (str/includes? html "aria-label=\"Sprache\""))
    (is (str/includes? html "<a class=\"active\" href=\"/de/home\">Start</a>"))
    (is (str/includes? html "<a href=\"/de/home\">Hauksson</a>"))))

(deftest language-switcher-links-the-same-page
  (testing "from English"
    (let [html (render {:title "X" :current-page :other :path "/x"})]
      (is (str/includes? html "<a class=\"active\" href=\"/x\" hreflang=\"en\">EN</a>"))
      (is (str/includes? html "<a href=\"/de/x\" hreflang=\"de\">DE</a>"))))
  (testing "from German"
    (let [html (render {:title "X" :current-page :other :path "/x" :lang :de})]
      (is (str/includes? html "<a href=\"/x\" hreflang=\"en\">EN</a>"))
      (is (str/includes? html "<a class=\"active\" href=\"/de/x\" hreflang=\"de\">DE</a>")))))

(deftest escapes-content
  (let [html (render {:title "<script>" :current-page :other} [:p "<b>x</b>"])]
    (is (not (str/includes? html "<script>alert")))
    (is (str/includes? html "&lt;script&gt;"))
    (is (str/includes? html "&lt;b&gt;x&lt;/b&gt;"))))
