(ns eliashauksson.views.contact-test
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is]]
            [eliashauksson.contact :as contact]
            [eliashauksson.i18n :as i18n]
            [eliashauksson.spam :as spam]
            [eliashauksson.views.contact :as view]))

(defn- render [lang outcome]
  (view/render {:lang lang :text (get (i18n/load-translations) lang)}
               (merge {:form contact/empty-form :token "the-token"} outcome)))

(deftest has-the-form-with-its-hidden-fields
  (let [html (render :en {})]
    (is (str/includes? html "action=\"/contact\""))
    (is (str/includes? html "method=\"post\""))
    (doseq [field (concat spam/trap-fields ["name" "email" "message" "form_token"])]
      (is (str/includes? html (str "name=\"" field "\"")) field))
    (is (str/includes? html "value=\"the-token\""))
    (is (not (str/includes? html "alert")))))

(deftest is-localized
  (let [html (render :de {})]
    (is (str/includes? html "action=\"/de/contact\""))
    (is (str/includes? html "Nachricht senden"))
    (is (str/includes? html "aria-label=\"Soziale Netzwerke\""))
    (is (str/includes? html ">Anderswo</div>"))
    (is (str/includes? html "href=\"/contact\" hreflang=\"en\""))))

(deftest shows-status-and-errors
  (is (str/includes? (render :en {:status :contact_status}) "role=\"status\""))
  (is (str/includes? (render :en {:error :contact_required}) "role=\"alert\"")))

(deftest echoed-values-are-escaped
  (let [html (render :en {:form {:name "\"><script>x</script>"
                                 :email "a'@b.c"
                                 :message "</textarea><script>y</script>"}})]
    (is (not (str/includes? html "<script>x")))
    (is (not (str/includes? html "<script>y")))
    (is (str/includes? html "value=\"&quot;&gt;&lt;script&gt;x"))
    (is (str/includes? html "&lt;/textarea&gt;"))))
