(ns eliashauksson.views.seo
  "Head tags that tell search engines what a page is and where its versions in
  other languages are."
  (:require [eliashauksson.i18n :as i18n]
            [eliashauksson.site :as site]))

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

(defn head-tags
  "The meta description and, unless `:indexable?` is false (error pages), the
  canonical link and the language alternates.

  Options, as given to `layout/page`:
  - `:lang`, `:path`     the page's language and language-independent path
  - `:description`       left out when nil
  - `:alternate-langs`   the languages the page really exists in; all if nil
  - `:indexable?`        defaults to true"
  [{:keys [path description alternate-langs indexable?]
    :or {indexable? true}
    :as opts}]
  (concat
   (when description
     [[:meta {:name "description" :content description}]])
   (when indexable?
     (cons [:link {:rel "canonical" :href (canonical-url opts)}]
           (alternates path (page-langs alternate-langs))))))
