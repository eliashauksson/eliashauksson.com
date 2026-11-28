(ns eliashauksson.views.admin-test
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is]]
            [eliashauksson.views.admin :as admin])
  (:import (java.time LocalDate)))

(deftest the-login-page-escapes-what-it-shows
  (let [html (admin/render-login {:next "\"><script>x</script>"})]
    (is (not (str/includes? html "<script>")))
    (is (str/includes? html "&lt;script&gt;"))
    (is (not (str/includes? html "role=\"alert\"")))))

(deftest the-dashboard-counts-and-links-entries
  (let [project {:section :projects :slug "alpha" :title "Alpha"
                 :date (LocalDate/parse "2026-01-02")}
        entry {:section :logbook :slug "ride" :title "A <Ride>" :date nil}
        html (admin/render-dashboard {:csrf "token123"
                                      :projects [project]
                                      :logbook [entry]
                                      :latest [project entry]})]
    (is (str/includes? html "href=\"/projects/alpha\""))
    (is (str/includes? html "href=\"/logbook/ride\""))
    (is (str/includes? html "A &lt;Ride&gt;"))
    (is (str/includes? html "<time datetime=\"2026-01-02\">"))
    (is (str/includes? html "value=\"token123\""))))

(deftest the-dashboard-shows-only-the-latest-six
  (let [entries (for [n (range 8)]
                  {:section :projects :slug (str "p" n) :title (str "P" n)})
        html (admin/render-dashboard {:csrf "t" :projects entries :logbook []
                                      :latest entries})]
    (is (str/includes? html "href=\"/projects/p5\""))
    (is (not (str/includes? html "href=\"/projects/p6\"")))))

(deftest an-empty-dashboard-says-so
  (is (str/includes? (admin/render-dashboard {:csrf "t" :projects [] :logbook [] :latest []})
                     "No entries yet.")))
