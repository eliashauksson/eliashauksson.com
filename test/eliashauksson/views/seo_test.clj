(ns eliashauksson.views.seo-test
  (:require [clojure.data.json :as json]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [eliashauksson.views.seo :as seo]
            [hiccup2.core :as h]))

(defn- tags [opts]
  (str (h/html (seq (seo/head-tags (merge {:lang :en :path "/about" :full-title "Site - About"}
                                          opts))))))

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

(deftest previews-describe-the-page
  (let [html (tags {:lang :de :description "Desc"})]
    (is (str/includes? html "content=\"website\" property=\"og:type\""))
    (is (str/includes? html "content=\"Site - About\" property=\"og:title\""))
    (is (str/includes? html "content=\"https://eliashauksson.com/de/about\" property=\"og:url\""))
    (is (str/includes? html "content=\"Desc\" property=\"og:description\""))
    (is (str/includes? html "content=\"de_CH\" property=\"og:locale\""))
    (is (str/includes? html "content=\"en_US\" property=\"og:locale:alternate\""))
    (is (str/includes? html "content=\"summary_large_image\" name=\"twitter:card\""))))

(deftest previews-use-the-default-image-with-its-size
  (let [html (tags {})]
    (is (str/includes? html "content=\"https://eliashauksson.com/static/images/og-default.jpg\" property=\"og:image\""))
    (is (str/includes? html "content=\"1200\" property=\"og:image:width\""))))

(deftest a-page-image-becomes-absolute
  (let [html (tags {:image "/static/img/p/cover.png" :og-type "article"})]
    (is (str/includes? html "content=\"https://eliashauksson.com/static/img/p/cover.png\" property=\"og:image\""))
    (is (str/includes? html "content=\"article\" property=\"og:type\""))
    (is (not (str/includes? html "og:image:width")))))

(deftest image-urls
  (is (= "https://x.ch/a.png" (seo/image-url "https://x.ch/a.png")))
  (testing "nothing that a preview fetched from elsewhere couldn't load"
    (is (nil? (seo/image-url "cover.png")))
    (is (nil? (seo/image-url "//evil.example/a.png")))
    (is (nil? (seo/image-url "javascript:alert(1)")))
    (is (nil? (seo/image-url nil)))))

(deftest error-pages-get-no-preview
  (is (not (str/includes? (tags {:indexable? false}) "og:"))))

(defn- json-ld [html]
  (some-> (re-find #"<script type=\"application/ld\+json\">(.*?)</script>" html)
          second
          json/read-str))

(deftest structured-data-names-the-person-and-the-site
  (let [data (json-ld (tags {:structured-data? true}))
        [website person] (get data "@graph")]
    (is (= "WebSite" (get website "@type")))
    (is (= "Person" (get person "@type")))
    (is (= "Elías Hauksson" (get person "name")))
    (is (some #{"https://github.com/eliashauksson"} (get person "sameAs")))))

(deftest only-pages-that-ask-get-structured-data
  (is (nil? (json-ld (tags {})))))

(deftest a-value-cannot-close-the-script-element
  (let [html (str (h/html (seo/json-ld-script {"name" "</script><b>"})))]
    (is (not (str/includes? html "</script><b>")))
    (is (= {"name" "</script><b>"} (json-ld html)))))
