(ns eliashauksson.sitemap-test
  (:require [clojure.java.io :as io]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [clojure.xml :as xml]
            [eliashauksson.sitemap :as sitemap]))

(defn- parse [s]
  (xml/parse (io/input-stream (.getBytes ^String s "UTF-8"))))

(defn- locs [s]
  (for [url (:content (parse s))
        {:keys [tag content]} (:content url)
        :when (= :loc tag)]
    (first content)))

(deftest robots-txt-keeps-crawlers-out-of-the-admin-and-names-the-sitemap
  (let [robots (sitemap/robots-txt)]
    (is (str/includes? robots "User-agent: *\nDisallow: /admin\n"))
    (is (str/includes? robots "Sitemap: https://eliashauksson.com/sitemap.xml"))))

(deftest one-url-per-page-and-language
  (is (= ["https://eliashauksson.com/about"
          "https://eliashauksson.com/de/about"
          "https://eliashauksson.com/projects/x"]
         (locs (sitemap/render [{:path "/about" :langs #{:de :en}}
                                {:path "/projects/x" :langs #{:en}}])))))

(deftest alternates-link-the-languages
  (let [xml (sitemap/render [{:path "/about" :langs [:en :de]}
                             {:path "/projects/x" :langs [:en]}])]
    (is (str/includes? xml "<xhtml:link rel=\"alternate\" hreflang=\"de\" href=\"https://eliashauksson.com/de/about\"/>"))
    (is (str/includes? xml "hreflang=\"x-default\" href=\"https://eliashauksson.com/about\""))
    (testing "a page in one language has none"
      (is (str/includes? xml "<url><loc>https://eliashauksson.com/projects/x</loc></url>")))))

(deftest values-are-escaped
  (let [xml (sitemap/render [{:path "/a&b<c" :langs [:en]}])]
    (is (str/includes? xml "/a&amp;b&lt;c"))
    (is (= ["https://eliashauksson.com/a&b<c"] (locs xml)))))
