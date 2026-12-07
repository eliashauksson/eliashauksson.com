(ns eliashauksson.site
  "The site's public address, for links that must work outside the page:
  canonical links, the sitemap and link previews.")

;; A constant rather than an env var: this is the site's only address. In
;; development the tags point to production, which is harmless.
(def base-url "https://eliashauksson.com")

(def site-name "Elías Hauksson")

(defn absolute-url
  "The public URL of a path that starts with \"/\"."
  [path]
  (str base-url path))
