(ns eliashauksson.site
  "The site's public address, for links that must work outside the page:
  canonical links, the sitemap and link previews.")

;; A constant rather than an env var: this is the site's only address. In
;; development the tags point to production, which is harmless.
(def base-url "https://eliashauksson.com")

(def site-name "Elías Hauksson")

(def profiles
  "Profiles elsewhere: linked on the contact page and named in the home page's
  structured data."
  [["LinkedIn" "https://www.linkedin.com/in/el%C3%ADas-hauksson-1939b31b8/"]
   ["GitHub" "https://github.com/eliashauksson"]
   ["Strava" "https://www.strava.com/athletes/39041574"]])

(defn absolute-url
  "The public URL of a path that starts with \"/\"."
  [path]
  (str base-url path))
