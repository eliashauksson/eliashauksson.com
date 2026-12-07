(ns eliashauksson.handler
  "Routing: maps URLs to page handlers and serves static assets."
  (:require [clojure.java.io :as io]
            [eliashauksson.admin-editor :as admin-editor]
            [eliashauksson.admin-handler :as admin-handler]
            [eliashauksson.admin-media :as admin-media]
            [eliashauksson.contact-handler :as contact-handler]
            [eliashauksson.content :as content]
            [eliashauksson.entries :as entries]
            [eliashauksson.i18n :as i18n]
            [eliashauksson.middleware :as middleware]
            [eliashauksson.sitemap :as sitemap]
            [eliashauksson.views.about :as about]
            [eliashauksson.views.error :as error]
            [eliashauksson.views.home :as home]
            [eliashauksson.views.logbook :as logbook]
            [eliashauksson.views.projects :as projects]
            [reitit.ring :as ring]
            [ring.util.response :as response]))

(defn- html [body]
  (-> (response/response body)
      (response/content-type "text/html; charset=utf-8")))

(defn- error-response [context status]
  (-> (html (error/render context status))
      (response/status status)))

(defn- request-context
  "The view context for an error outside a language route, where the language
  has to come from the URL."
  [{:keys [content-dir]} translations {:keys [uri]}]
  (let [lang (i18n/lang-of-path uri)]
    {:lang lang
     :text (get translations lang)
     :nav-sections (entries/visible-sections content-dir lang)}))

(defn- redirect-to [url]
  {:get (fn [_] (response/redirect url))})

(def pages
  "Language-independent paths and the views that render them."
  ;; Vars rather than fn values, so a view re-evaluated in the REPL shows up
  ;; on the next request.
  [["/home" #'home/render]
   ["/about" #'about/render]])

(defn- entry-list-handler [{:keys [content-dir]} section render context]
  (fn [_request]
    (html (render (assoc context
                         :entries (entries/list-entries content-dir section (:lang context)))))))

(defn- entry-handler
  "Serves the entry named by the `:slug` path parameter, or a 404. `extras`
  returns whatever else the view needs for that entry."
  [{:keys [content-dir]} section render context extras]
  (fn [{{:keys [slug]} :path-params}]
    (if-let [entry (entries/find-entry content-dir section (:lang context) slug)]
      (html (render (merge context
                           {:entry entry
                            ;; A page that fell back to English is a copy of the
                            ;; English one: search engines get pointed there.
                            :alternate-langs (entries/languages-with
                                              content-dir section (:slug entry))}
                           (extras entry))))
      (error-response context 404))))

(defn- related-project [{:keys [content-dir]} lang {slug :related-project}]
  (when slug
    (entries/find-entry content-dir :projects lang slug)))

(defn- language-routes
  "One language's routes. `base-context` holds what never changes: the language,
  its strings and the Markdown source of the about page."
  [{:keys [content-dir] :as config} contact {:keys [lang] :as base-context}]
  (let [;; Adds what has to be looked up again on every request: the navbar only
        ;; links to sections that have entries right now.
        handler (fn [make-handler]
                  (fn [request]
                    (let [context (assoc base-context :nav-sections
                                         (entries/visible-sections content-dir lang))]
                      ((make-handler context) request))))
        ;; `submit` is the optional POST counterpart.
        route (fn route
                ([page-path make-handler]
                 [(i18n/path lang page-path) {:get (handler make-handler)}])
                ([page-path make-handler submit]
                 (assoc-in (route page-path make-handler) [1 :post] (handler submit))))]
    (concat
     (for [[page-path render] pages]
       (route page-path (fn [context] (fn [_] (html (render context))))))
     [(route "/contact"
             #(contact-handler/show contact %)
             #(contact-handler/submit contact %))
      (route "/projects"
             #(entry-list-handler config :projects projects/render-list %))
      (route "/projects/:slug"
             #(entry-handler config :projects projects/render-detail % (constantly nil)))
      (route "/logbook"
             #(entry-list-handler config :logbook logbook/render-list %))
      (route "/logbook/:slug"
             #(entry-handler config :logbook logbook/render-detail %
                             (fn [entry]
                               {:related-project (related-project config lang entry)})))])))

(defn- sitemap-pages
  "Every page there is to find, with the languages it really exists in. Section
  lists are there in the languages whose navbar links them."
  [{:keys [content-dir]}]
  (concat
   (for [page-path (conj (mapv first pages) "/contact")]
     {:path page-path :langs i18n/languages})
   (for [section entries/sections
         :let [langs (filter #(contains? (entries/visible-sections content-dir %) section)
                             i18n/languages)]
         :when (seq langs)]
     {:path (str "/" (name section)) :langs langs})
   (for [section entries/sections
         [slug langs] (entries/entry-languages content-dir section)]
     {:path (str "/" (name section) "/" slug) :langs langs})))

(defn- text-route
  "A GET route answering `(body)` with `content-type`, built on every request so
  content edits show at once."
  [content-type body]
  {:get (fn [_] (-> (response/response (body))
                    (response/content-type content-type)))})

(defn routes [config contact translations about]
  (into [["/" (redirect-to "/home")]
         ["/de" (redirect-to "/de/home")]
         ["/de/" (redirect-to "/de/home")]
         ["/health" {:get (fn [_] (-> (response/response "ok")
                                      (response/content-type "text/plain")))}]
         ;; Browsers and crawlers ask for it at the root, whatever the page says.
         ["/favicon.ico" {:get (fn [_] (-> (response/resource-response "public/favicon.ico")
                                           (response/content-type "image/x-icon")))}]
         ["/robots.txt" (text-route "text/plain; charset=utf-8" sitemap/robots-txt)]
         ["/sitemap.xml" (text-route "application/xml; charset=utf-8"
                                     #(sitemap/render (sitemap-pages config)))]]
        (mapcat (fn [lang]
                  (language-routes config contact {:lang lang
                                                   :text (get translations lang)
                                                   :about-md (get about lang)})))
        i18n/languages))

(defn- admin-routes
  "Without a password there is no admin, and its URLs are 404 like any other
  unknown path."
  [{:keys [admin-password] :as config} not-found]
  (when admin-password
    (let [admin (admin-handler/services config)]
      (concat (admin-handler/routes admin)
              (admin-editor/routes admin not-found)
              (admin-media/routes admin)))))

(defn- check-content-dir [{:keys [content-dir]}]
  ;; A wrong path would otherwise just look like a site without any entries.
  (when-not (.isDirectory (io/file content-dir))
    (throw (ex-info (str "Content directory not found: " content-dir)
                    {:content-dir content-dir}))))

(defn app
  "Builds the complete Ring handler for the given config. Loads translations
  and page text, so a broken file fails here rather than on a request."
  [{:keys [static-dir] :as config}]
  (check-content-dir config)
  (let [translations (i18n/load-translations)
        error-page (fn [request status]
                     (error-response (request-context config translations request)
                                     status))
        not-found #(error-page % 404)]
    (-> (ring/ring-handler
         (ring/router (into (routes config
                                    (contact-handler/services config)
                                    translations
                                    (content/load-localized "about.md"))
                            (admin-routes config not-found))
                      ;; Reitit would answer OPTIONS with 200 on every route.
                      {:reitit.ring/default-options-endpoint nil})
         (ring/routes
          ;; Assets are served at /static/, matching the URLs Nginx serves
          ;; directly in production: first those shipped under resources/public,
          ;; then the content images on disk. With :path set, both return nil on
          ;; a miss, so the next handler gets its turn.
          (ring/create-resource-handler {:path "/static" :root "public"})
          (ring/create-file-handler {:path "/static" :root static-dir})
          (ring/create-default-handler {:not-found not-found
                                        :method-not-allowed not-found})))
        (middleware/wrap-exceptions (fn [request _error] (error-page request 500)))
        ;; HEAD is a GET without the body: uptime monitors and link checkers use
        ;; it. Outside the exception handling, so error pages lose theirs too.
        (middleware/wrap-head)
        ;; Outermost, so error responses get the headers too.
        (middleware/wrap-security-headers config))))
