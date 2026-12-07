(ns eliashauksson.views.seo
  "Head tags that tell search engines what a page is and where its versions in
  other languages are, and give shared links a preview card (Open Graph)."
  (:require [clojure.data.json :as json]
            [clojure.string :as str]
            [eliashauksson.i18n :as i18n]
            [eliashauksson.site :as site]
            [hiccup2.core :as h]))

(defn- page-url [lang path]
  (site/absolute-url (i18n/path lang path)))

(defn page-langs
  "`alternate-langs` in the language switcher's order; all languages if nil."
  [alternate-langs]
  (if alternate-langs
    (filter (set alternate-langs) i18n/languages)
    i18n/languages))

(defn canonical-url
  "The page's own URL in `lang`, or in the default language if it doesn't
  really exist in `lang` (a detail page that fell back to English). Never has a
  query string."
  [{:keys [lang path alternate-langs]}]
  (let [langs (page-langs alternate-langs)]
    (page-url (if (some #{lang} langs) lang i18n/default-lang) path)))

(defn- alternates
  "One link per language the page exists in, plus x-default, the version for
  everyone else. A page in a single language has nothing to point to."
  [path langs]
  (when (next langs)
    (concat
     (for [lang langs]
       [:link {:rel "alternate" :hreflang (name lang) :href (page-url lang path)}])
     (when (some #{i18n/default-lang} langs)
       [[:link {:rel "alternate" :hreflang "x-default"
                :href (page-url i18n/default-lang path)}]]))))

(def default-image
  "The preview for pages without an image of their own, cropped to the size
  link previews use."
  {:path "/static/images/og-default.jpg" :width 1200 :height 630})

(def ^:private og-locales {:en "en_US" :de "de_CH"})

(defn image-url
  "The absolute URL of a page image, or nil if it can't be one: previews are
  fetched from elsewhere, so a relative path or another scheme won't do."
  [url]
  (cond
    (nil? url) nil
    ;; "//host/..." is protocol-relative, not a path on this site.
    (re-find #"^/(?!/)" url) (site/absolute-url url)
    (re-find #"^(?i)https?://" url) url))

(defn- preview-image [image]
  (if-let [url (image-url image)]
    [[:meta {:property "og:image" :content url}]]
    [[:meta {:property "og:image" :content (site/absolute-url (:path default-image))}]
     [:meta {:property "og:image:width" :content (str (:width default-image))}]
     [:meta {:property "og:image:height" :content (str (:height default-image))}]]))

(defn- open-graph
  [{:keys [lang full-title description alternate-langs og-type image] :as opts}]
  (concat
   [[:meta {:property "og:type" :content (or og-type "website")}]
    [:meta {:property "og:site_name" :content site/site-name}]
    [:meta {:property "og:title" :content full-title}]
    [:meta {:property "og:url" :content (canonical-url opts)}]
    [:meta {:property "og:locale" :content (og-locales lang)}]]
   (for [other (page-langs alternate-langs)
         :when (not= other lang)]
     [:meta {:property "og:locale:alternate" :content (og-locales other)}])
   (when description
     [[:meta {:property "og:description" :content description}]])
   (preview-image image)
   [[:meta {:name "twitter:card" :content "summary_large_image"}]]))

(def structured-data
  "Who the site belongs to, for search engines (schema.org JSON-LD)."
  (let [home (site/absolute-url "/")]
    {"@context" "https://schema.org"
     "@graph" [{"@type" "WebSite"
                "@id" (str home "#website")
                "name" site/site-name
                "url" home
                "inLanguage" (mapv name i18n/languages)
                "publisher" {"@id" (str home "#person")}}
               {"@type" "Person"
                "@id" (str home "#person")
                "name" site/site-name
                "url" home
                "jobTitle" "Electrical engineering student"
                "affiliation" {"@type" "CollegeOrUniversity"
                               "name" "EPFL"
                               "url" "https://www.epfl.ch"}
                "sameAs" (mapv second site/profiles)}]}))

(defn json-ld-script
  "`data` as a JSON-LD script element. Browsers never run this type, so the
  CSP's script-src doesn't apply. It is raw HTML because Hiccup's escaping
  would break the JSON; escaping every `<` keeps a value from closing the
  element."
  [data]
  [:script {:type "application/ld+json"}
   (h/raw (str/replace (json/write-str data) "<" "\\u003c"))])

(defn head-tags
  "The meta description and, unless `:indexable?` is false (error pages), the
  canonical link, the language alternates and the Open Graph tags.

  Options, as given to `layout/page`:
  - `:lang`, `:path`     the page's language and language-independent path
  - `:full-title`        the `<title>` text, for previews
  - `:description`       left out when nil
  - `:alternate-langs`   the languages the page really exists in; all if nil
  - `:indexable?`        defaults to true
  - `:og-type`           \"article\" for entries; \"website\" if nil
  - `:image`             the page's own preview image (a site path or an
                         http(s) URL); the default image if nil or unusable
  - `:structured-data?`  adds `structured-data` (the home page)"
  [{:keys [path description alternate-langs indexable? structured-data?]
    :or {indexable? true}
    :as opts}]
  (concat
   (when description
     [[:meta {:name "description" :content description}]])
   (when indexable?
     (concat
      [[:link {:rel "canonical" :href (canonical-url opts)}]]
      (alternates path (page-langs alternate-langs))
      (open-graph opts)
      (when structured-data?
        [(json-ld-script structured-data)])))))
