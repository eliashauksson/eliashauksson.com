(ns eliashauksson.sitemap
  "robots.txt and sitemap.xml: what search engines may crawl, and the pages
  there are to find, each with its versions in other languages."
  (:require [clojure.string :as str]
            [eliashauksson.i18n :as i18n]
            [eliashauksson.site :as site]))

(defn robots-txt
  "Everything but the admin may be crawled. The admin's pages say noindex too,
  but crawlers that obey this never ask for them."
  []
  (str "User-agent: *\n"
       "Disallow: /admin\n"
       "\n"
       "Sitemap: " (site/absolute-url "/sitemap.xml") "\n"))

(defn- xml-escape [s]
  (str/escape s {\& "&amp;" \< "&lt;" \> "&gt;" \" "&quot;" \' "&apos;"}))

(defn- page-url [lang path]
  (xml-escape (site/absolute-url (i18n/path lang path))))

(defn- alternates
  "Like the pages' own `hreflang` links (`views.seo`): only between languages
  the page really exists in, with x-default the English version."
  [path langs]
  (when (next langs)
    (concat
     (for [lang langs]
       (str "<xhtml:link rel=\"alternate\" hreflang=\"" (name lang)
            "\" href=\"" (page-url lang path) "\"/>"))
     (when (some #{i18n/default-lang} langs)
       [(str "<xhtml:link rel=\"alternate\" hreflang=\"x-default\" href=\""
             (page-url i18n/default-lang path) "\"/>")]))))

(defn render
  "The sitemap of `pages`, each `{:path \"/about\" :langs [:en :de]}`: one URL
  per page and language. There is no lastmod: an entry's date is when it was
  published, not when it last changed, and search engines stop trusting a
  wrong one."
  [pages]
  (str "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
       "<urlset xmlns=\"http://www.sitemaps.org/schemas/sitemap/0.9\""
       " xmlns:xhtml=\"http://www.w3.org/1999/xhtml\">\n"
       (str/join
        (for [{:keys [path langs]} pages
              :let [langs (filter (set langs) i18n/languages)
                    links (str/join (alternates path langs))]
              lang langs]
          (str "<url><loc>" (page-url lang path) "</loc>" links "</url>\n")))
       "</urlset>\n"))
