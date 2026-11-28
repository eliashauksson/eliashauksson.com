(ns eliashauksson.views.error-test
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is]]
            [eliashauksson.i18n :as i18n]
            [eliashauksson.views.error :as error]))

(def ^:private translations (i18n/load-translations))

(defn- render [lang status]
  (error/render {:lang lang :text (get translations lang) :nav-sections #{}} status))

(deftest renders-each-status-in-each-language
  (doseq [[lang status title heading home]
          [[:en 404 "Page not found" "404 - Page not found" "/home"]
           [:en 500 "Server error" "500 - Something went wrong" "/home"]
           [:de 404 "Seite nicht gefunden" "404 – Seite nicht gefunden" "/de/home"]
           [:de 500 "Serverfehler" "500 – Etwas ist schiefgelaufen" "/de/home"]]]
    (let [html (render lang status)]
      (is (str/includes? html (str "<title>Elías Hauksson - " title "</title>")))
      (is (str/includes? html (str "<h1>" heading "</h1>")))
      (is (str/includes? html (str "<p><a href=\"" home "\">"))))))

(deftest no-nav-link-is-active-and-the-switcher-goes-home
  (let [html (render :en 404)]
    (is (str/includes? html "<a href=\"/about\">About</a>"))
    (is (str/includes? html "href=\"/de/home\" hreflang=\"de\""))))
