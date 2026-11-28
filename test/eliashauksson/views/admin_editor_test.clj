(ns eliashauksson.views.admin-editor-test
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is]]
            [eliashauksson.admin-entry :as admin-entry]
            [eliashauksson.views.admin-editor :as view]))

(def ^:private options
  {:section :projects
   :lang :en
   :csrf "token"
   :action "/admin/projects/new"
   :new? true
   :form (admin-entry/empty-form :projects)})

(defn- scripts
  "The sources of the scripts in `html`, in order."
  [html]
  (map second (re-seq #"<script[^>]*\bsrc=\"([^\"]*)\"" html)))

(defn- tag
  "The opening tag in `html` that has `attribute`."
  [html attribute]
  (re-find (re-pattern (str "<[^>]*\\b" attribute "(?![-\\w])[^>]*>")) html))

(deftest the-preview-waits-hidden-for-the-script
  (let [html (view/render-editor options)]
    (is (str/includes? (str (tag html "data-preview")) "hidden"))
    (is (some? (tag html "data-preview-body")))
    (is (some? (tag html "data-preview-button")))
    (is (not (str/includes? (str (tag html "data-preview-button")) "hidden")))
    (is (some? (tag html "id=\"body\"")))))

(deftest a-server-preview-is-visible
  (let [html (view/render-editor (assoc options :preview (list [:p "Shown"])))]
    (is (not (str/includes? (str (tag html "data-preview")) "hidden")))
    (is (str/includes? html "<p>Shown</p>"))))

(deftest only-the-editor-loads-scripts
  (is (= ["/static/js/admin/admin.js"]
         (scripts (view/render-editor options))))
  (doseq [html [(view/render-list {:section :projects :entries []})
                (view/render-delete {:section :projects :csrf "t" :action "/x"
                                     :title "T" :file "t.md"})]]
    (is (not (str/includes? html "<script")))))
