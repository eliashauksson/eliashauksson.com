(ns eliashauksson.handler-test
  (:require [clojure.java.io :as io]
            [clojure.string :as str]
            [clojure.test :refer [deftest is]]
            [eliashauksson.handler :as handler]
            [eliashauksson.views.about :as about]
            [ring.mock.request :as mock]))

(def ^:private config
  {:production? false
   :secret-key "test-secret"
   :content-dir "test/fixtures/content"
   :static-dir "test/fixtures/static"})

(def app (handler/app config))

(defn- get-path [path]
  ;; The fixtures include a bad date on purpose; keep its warning quiet.
  (binding [*err* (java.io.StringWriter.)]
    (app (mock/request :get path))))

(defn- body-str [response]
  (let [body (:body response)]
    (if (string? body) body (slurp body))))

(deftest root-redirects-to-home
  (let [response (get-path "/")]
    (is (= 302 (:status response)))
    (is (= "/home" (get-in response [:headers "Location"])))))

(deftest home-renders-html
  (let [response (get-path "/home")]
    (is (= 200 (:status response)))
    (is (str/starts-with? (get-in response [:headers "Content-Type"]) "text/html"))
    (is (str/includes? (body-str response) "an electrical engineering student"))
    (is (str/includes? (body-str response) "<h1 class=\"intro\">"))))

(deftest home-defaults-to-english
  (is (str/includes? (body-str (get-path "/home")) "<html lang=\"en\">")))

(deftest german-root-redirects-to-german-home
  (doseq [path ["/de" "/de/"]]
    (let [response (get-path path)]
      (is (= 302 (:status response)) path)
      (is (= "/de/home" (get-in response [:headers "Location"])) path))))

(deftest german-home-renders-in-german
  (let [response (get-path "/de/home")
        body (body-str response)]
    (is (= 200 (:status response)))
    (is (str/includes? body "<html lang=\"de\">"))
    (is (str/includes? body "Elektrotechnikstudent"))
    (is (str/includes? body "Fieschergletscher, vor Sonnenaufgang"))))

(deftest health-check
  (let [response (get-path "/health")]
    (is (= 200 (:status response)))
    (is (= "ok" (body-str response)))))

(deftest unknown-path-is-404
  (doseq [path ["/does-not-exist" "/de/does-not-exist" "/fr/home" "/en/home"]]
    (is (= 404 (:status (get-path path))) path)))

(deftest unsupported-method-is-404
  (doseq [path ["/home" "/de/home" "/about" "/projects" "/projects/alpha"
                "/logbook" "/logbook/linked"]]
    (is (= 404 (:status (app (mock/request :post path)))) path)))

(deftest not-found-page-is-localized
  (doseq [[method path heading home]
          [[:get "/nope" "404 - Page not found" "/home"]
           [:get "/projects/nope" "404 - Page not found" "/home"]
           [:get "/logbook/nope" "404 - Page not found" "/home"]
           [:post "/home" "404 - Page not found" "/home"]
           [:get "/de/nope" "404 – Seite nicht gefunden" "/de/home"]
           [:get "/de/projects/nope" "404 – Seite nicht gefunden" "/de/home"]
           [:get "/de/logbook/nope" "404 – Seite nicht gefunden" "/de/home"]
           [:post "/de/home" "404 – Seite nicht gefunden" "/de/home"]]]
    (let [response (app (mock/request method path))
          body (body-str response)]
      (is (= 404 (:status response)) path)
      (is (= "text/html; charset=utf-8" (get-in response [:headers "Content-Type"])) path)
      (is (str/includes? body (str "<h1>" heading "</h1>")) path)
      (is (str/includes? body (str "<p><a href=\"" home "\">")) path))))

(deftest not-found-page-links-sections-with-content
  (is (str/includes? (body-str (get-path "/nope")) "href=\"/projects\"")))

(deftest failing-page-is-a-localized-500
  (with-redefs [about/render (fn [_] (throw (ex-info "secret detail" {})))]
    (doseq [[path heading] [["/about" "500 - Something went wrong"]
                            ["/de/about" "500 – Etwas ist schiefgelaufen"]]]
      (let [log (java.io.StringWriter.)
            response (binding [*err* log]
                       (app (mock/request :get path)))
            body (body-str response)]
        (is (= 500 (:status response)) path)
        (is (str/includes? body (str "<h1>" heading "</h1>")) path)
        (is (not (str/includes? body "secret detail")) path)
        (is (contains? (:headers response) "Content-Security-Policy") path)
        (is (str/includes? (str log) "secret detail") path)))))

(deftest serves-static-assets
  (let [response (get-path "/static/css/style.css")]
    (is (= 200 (:status response)))
    (is (str/includes? (body-str response) "--ink"))))

(deftest the-hero-image-the-stylesheet-names-is-served
  (let [url (re-find #"/static/images/[^']+" (slurp (io/resource "public/css/style.css")))]
    (is (= 200 (:status (get-path url))))))

(deftest the-jar-has-nothing-under-static-img
  ;; In production Nginx serves /static/img/ from STATIC_DIR alone, so an
  ;; asset there would only work in development.
  (is (nil? (io/resource "public/img"))))

(deftest static-path-traversal-is-blocked
  (is (= 404 (:status (get-path "/static/../eliashauksson/handler.clj")))))

(deftest every-response-has-security-headers
  (doseq [path ["/home" "/de/home" "/about" "/contact" "/projects" "/de/projects/alpha" "/logbook" "/de/logbook/linked" "/static/img/test.svg" "/health" "/does-not-exist" "/static/css/style.css"]]
    (is (= "DENY" (get-in (get-path path) [:headers "X-Frame-Options"]))
        (str "missing header on " path))))

(deftest about-renders-in-each-language
  (doseq [[path lang expected] [["/about" "en" "background in embedded systems"]
                                ["/de/about" "de" "Mein Interesse an Technik"]]]
    (let [response (get-path path)
          body (body-str response)]
      (is (= 200 (:status response)) path)
      (is (str/includes? body (str "<html lang=\"" lang "\">")) path)
      (is (str/includes? body expected) path)
      (is (str/includes? body (str "<a class=\"active\" href=\"" path "\">")) path))))

(deftest projects-are-listed-newest-first
  (let [response (get-path "/projects")
        body (body-str response)]
    (is (= 200 (:status response)))
    (is (= ["alpha" "custom-slug" "undated" "bad-date"]
           (map second (re-seq #"href=\"/projects/([^\"]+)\"" body))))
    (is (str/includes? body "[ 04 ]"))
    (is (str/includes? body "[ in-progress ]"))
    (is (str/includes? body "<time datetime=\"2026-03-01\">2026-03-01</time>"))
    (is (str/includes? body "<span class=\"tag\">electronics</span>"))
    (is (not (str/includes? body "Secret Draft")))))

(deftest german-projects-list-only-german-entries
  (let [body (body-str (get-path "/de/projects"))]
    (is (str/includes? body "Alpha Projekt"))
    (is (str/includes? body "[ 01 ]"))
    (is (str/includes? body "href=\"/de/projects/alpha\""))))

(deftest empty-section-shows-the-empty-state
  (let [app (handler/app (assoc config :content-dir "test/fixtures/static"))
        response (app (mock/request :get "/projects"))]
    (is (= 200 (:status response)))
    (is (str/includes? (body-str response) "No projects yet."))))

(deftest project-detail
  (let [response (get-path "/projects/alpha")
        body (body-str response)]
    (is (= 200 (:status response)))
    (is (str/includes? body "<title>Elías Hauksson - Alpha Project</title>"))
    (is (str/includes? body "Published 2026-03-01"))
    (is (str/includes? body "[ Status · in-progress ]"))
    (is (str/includes? body "<img alt=\"\" src=\"/static/img/test.svg\" />"))
    (is (str/includes? body "<p>Alpha <strong>body</strong>.</p>"))
    (is (str/includes? body "href=\"/de/projects/alpha\" hreflang=\"de\""))))

(deftest project-detail-shows-links-as-buttons
  (let [body (body-str (get-path "/projects/alpha"))]
    (is (str/includes? body "<a class=\"btn\" href=\"https://example.com/repo\" rel=\"noopener\">Source</a>"))
    (is (str/includes? body "<a class=\"btn btn--ghost\" href=\"https://example.com/release\" rel=\"noopener\">Release</a>"))
    (is (not (str/includes? body "javascript:"))))
  (is (not (str/includes? (body-str (get-path "/projects/custom-slug")) "content-links"))))

(deftest project-detail-prefers-the-requested-language
  (is (str/includes? (body-str (get-path "/de/projects/alpha")) "Alpha Projekt"))
  (is (str/includes? (body-str (get-path "/de/projects/custom-slug")) "Renamed body.")))

(deftest unsafe-cover-image-is-dropped
  (let [body (body-str (get-path "/projects/custom-slug"))]
    (is (not (str/includes? body "javascript:")))
    (is (not (str/includes? body "content-detail__figure")))))

(deftest non-canonical-slugs-resolve
  (let [response (get-path "/projects/Custom-Slug")]
    (is (= 200 (:status response)))
    (is (str/includes? (body-str response) "href=\"/projects/custom-slug\" hreflang=\"en\""))))

(deftest drafts-and-unknown-projects-are-404
  (doseq [path ["/projects/secret" "/de/projects/secret" "/projects/nope"
                "/projects/2026-file-name" "/projects/%2e%2e" "/projects/"]]
    (is (= 404 (:status (get-path path))) path)))

(deftest content-edits-show-without-a-restart
  (let [dir (.toFile (java.nio.file.Files/createTempDirectory
                      "content" (make-array java.nio.file.attribute.FileAttribute 0)))
        app (handler/app (assoc config :content-dir (str dir)))
        file (java.io.File. dir "projects/en/new.md")]
    (is (= 404 (:status (app (mock/request :get "/projects/new")))))
    (.mkdirs (.getParentFile file))
    (spit file "Fresh")
    (is (= 200 (:status (app (mock/request :get "/projects/new")))))
    (run! (fn [^java.io.File f] (.delete f)) (reverse (file-seq dir)))))

(deftest missing-content-dir-fails-at-startup
  (is (thrown-with-msg? clojure.lang.ExceptionInfo #"Content directory not found"
                        (handler/app (assoc config :content-dir "test/fixtures/nowhere")))))

(deftest serves-content-images-from-disk
  (let [response (get-path "/static/img/test.svg")]
    (is (= 200 (:status response)))
    (is (= "image/svg+xml" (get-in response [:headers "Content-Type"])))
    (is (str/includes? (body-str response) "<svg"))))

(deftest disk-static-traversal-is-blocked
  (doseq [path ["/static/../content/projects/en/alpha.md"
                "/static/%2e%2e/content/projects/en/alpha.md"
                "/static/img/..%2f..%2fcontent/projects/en/alpha.md"
                "/static//etc/passwd"
                "/static/img/missing.svg"]]
    (is (= 404 (:status (get-path path))) path)))

(deftest german-logbook-falls-back-to-english-entries
  (doseq [[path base] [["/logbook" "/logbook/"] ["/de/logbook" "/de/logbook/"]]]
    (let [response (get-path path)
          body (body-str response)]
      (is (= 200 (:status response)) path)
      (is (str/includes? body (str "href=\"" base "linked\"")) path)
      (is (str/includes? body "[ alpha ]") path)
      (is (not (str/includes? body "Hidden Note")) path))))

(deftest logbook-detail-links-the-related-project
  (let [body (body-str (get-path "/logbook/linked"))]
    (is (str/includes? body "<a class=\"content-detail__status\" href=\"/projects/alpha\">[ Alpha Project ]</a>"))
    (is (str/includes? body "<p>Linked body.</p>"))
    (is (str/includes? body "href=\"/de/logbook/linked\" hreflang=\"de\""))
    (is (not (str/includes? body "content-detail__figure")) "only projects show a cover"))
  (is (str/includes? (body-str (get-path "/de/logbook/linked"))
                     "href=\"/de/projects/alpha\">[ Alpha Projekt ]</a>")))

(deftest logbook-detail-names-a-missing-project
  (is (str/includes? (body-str (get-path "/logbook/orphan"))
                     "<span class=\"content-detail__status\">[ missing-project ]</span>")))

(deftest drafts-and-unknown-logbook-entries-are-404
  (doseq [path ["/logbook/hidden" "/de/logbook/hidden" "/logbook/nope" "/logbook/alpha"]]
    (is (= 404 (:status (get-path path))) path)))

(deftest navbar-links-sections-with-content
  (doseq [path ["/home" "/about" "/projects/alpha"]]
    (let [body (body-str (get-path path))]
      (is (str/includes? body "href=\"/projects\">Projects</a>") path)
      (is (str/includes? body "href=\"/logbook\">Logbook</a>") path)))
  (let [app (handler/app (assoc config :content-dir "test/fixtures/static"))
        body (body-str (app (mock/request :get "/home")))]
    (is (not (str/includes? body "href=\"/projects\"")))
    (is (not (str/includes? body "href=\"/logbook\"")))))

(deftest detail-pages-mark-their-section-active
  (is (str/includes? (body-str (get-path "/projects/alpha"))
                     "<a class=\"active\" href=\"/projects\">Projects</a>"))
  (is (str/includes? (body-str (get-path "/logbook/linked"))
                     "<a class=\"active\" href=\"/logbook\">Logbook</a>")))

(deftest unusual-methods-reach-nothing
  (doseq [method [:trace :options :put :delete :patch]
          path ["/home" "/contact" "/health"]]
    (is (= 404 (:status (app (mock/request method path)))) [method path])))

(deftest head-answers-like-get-without-a-body
  (doseq [path ["/" "/home" "/de/about" "/contact" "/projects/alpha" "/health"
                "/static/css/style.css" "/nope"]]
    (let [got (binding [*err* (java.io.StringWriter.)]
                (app (mock/request :get path)))
          head (binding [*err* (java.io.StringWriter.)]
                 (app (mock/request :head path)))]
      (is (= (:status got) (:status head)) path)
      (is (nil? (:body head)) path)
      (is (= (get-in got [:headers "Content-Type"])
             (get-in head [:headers "Content-Type"])) path)
      (is (= "nosniff" (get-in head [:headers "X-Content-Type-Options"])) path))))

(deftest head-doesnt-reach-post-only-routes
  (let [admin (handler/app (assoc config :admin-password "pw"))]
    (is (= 404 (:status (admin (mock/request :head "/admin/logout")))))))

(defn- canonical [path]
  (second (re-find #"<link href=\"([^\"]+)\" rel=\"canonical\""
                   (body-str (get-path path)))))

(deftest pages-name-their-canonical-address
  (is (= "https://eliashauksson.com/home" (canonical "/home")))
  (is (= "https://eliashauksson.com/de/projects" (canonical "/de/projects")))
  (is (= "https://eliashauksson.com/de/projects/alpha" (canonical "/de/projects/Alpha")))
  (is (= "https://eliashauksson.com/contact" (canonical "/contact?x=1"))))

(deftest a-german-page-that-fell-back-points-to-english
  (let [body (body-str (get-path "/de/projects/undated"))]
    (is (= "https://eliashauksson.com/projects/undated" (canonical "/de/projects/undated")))
    (is (not (str/includes? body "hreflang=\"x-default\"")))))

(deftest error-pages-have-no-canonical
  (is (nil? (canonical "/does-not-exist"))))

(deftest pages-have-a-description
  (is (str/includes? (body-str (get-path "/de/about")) "<meta content=\"Über Elías Hauksson"))
  (is (re-find #"<meta content=\"[^\"]+\" name=\"description\""
               (body-str (get-path "/projects/alpha")))))

(deftest projects-preview-their-cover-image
  (is (str/includes? (body-str (get-path "/projects/alpha"))
                     "content=\"https://eliashauksson.com/static/img/test.svg\" property=\"og:image\""))
  (is (str/includes? (body-str (get-path "/projects/alpha"))
                     "content=\"article\" property=\"og:type\"")))

(deftest the-default-preview-image-is-served
  (let [response (get-path "/static/images/og-default.jpg")]
    (is (= 200 (:status response)))))

(deftest serves-robots-txt
  (let [response (get-path "/robots.txt")]
    (is (= 200 (:status response)))
    (is (= "text/plain; charset=utf-8" (get-in response [:headers "Content-Type"])))
    (is (str/includes? (body-str response) "Disallow: /admin"))))

(deftest serves-a-sitemap-of-published-pages
  (let [response (get-path "/sitemap.xml")
        body (body-str response)]
    (is (= 200 (:status response)))
    (is (= "application/xml; charset=utf-8" (get-in response [:headers "Content-Type"])))
    (is (str/includes? body "<loc>https://eliashauksson.com/de/contact</loc>"))
    (is (str/includes? body "<loc>https://eliashauksson.com/de/projects/alpha</loc>"))
    (is (str/includes? body "<loc>https://eliashauksson.com/projects/undated</loc>"))
    (is (str/includes? body "<loc>https://eliashauksson.com/de/logbook</loc>"))
    (is (not (str/includes? body "/de/projects/undated")) "only languages with a file of their own")
    (is (not (str/includes? body "secret")) "no drafts")))

(deftest serves-the-favicon-at-the-root
  (let [response (get-path "/favicon.ico")]
    (is (= 200 (:status response)))
    (is (= "image/x-icon" (get-in response [:headers "Content-Type"])))))

(deftest the-icons-pages-link-are-served
  (let [body (body-str (get-path "/about"))]
    (doseq [path ["/static/favicon.svg" "/static/images/favicon-96.png"
                  "/static/images/apple-touch-icon.png"]]
      (is (str/includes? body (str "href=\"" path "\"")) path)
      (is (= 200 (:status (get-path path))) path))))

(deftest only-the-home-page-has-structured-data
  (is (str/includes? (body-str (get-path "/home")) "application/ld+json"))
  (is (str/includes? (body-str (get-path "/de/home")) "application/ld+json"))
  (is (not (str/includes? (body-str (get-path "/about")) "application/ld+json"))))
