(ns eliashauksson.admin-entry-test
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [eliashauksson.admin-entry :as admin-entry]
            [eliashauksson.entries :as entries]))

(defn- form [section & {:as values}]
  (merge (admin-entry/empty-form section)
         {:title "Title" :slug "title" :date "2026-02-03"}
         values))

(defn- round-trip [section form]
  (admin-entry/source->form section (admin-entry/form->source section form)))

(deftest a-saved-form-reads-back-unchanged
  (doseq [[section values]
          [[:projects {:status "active" :summary "A: summary" :tags "a, b"
                       :links "Code | https://example.com" :cover_image "/static/img/x.jpg"
                       :draft true :body "# Hi\n\n---\n\nText"}]
           [:logbook {:slug "" :related_project "title" :body "Text"
                      :extra {"mood" "good"}}]]]
    (let [saved (apply form section (mapcat identity values))]
      (is (= saved (round-trip section saved)) (name section)))))

(deftest quoted-values-keep-their-quotes
  (doseq [value ["\"Hello\"" "'x'" "\"\"" "\"" "say \"hi\"" "- - -" "---"]]
    (is (= value (:summary (round-trip :projects (form :projects :summary value))))
        value)))

(deftest empty-fields-are-left-out
  (is (= "---\ntitle: Title\nslug: title\ndate: 2026-02-03\n---\n\nText\n"
         (admin-entry/form->source :projects (form :projects :body "\nText\n\n")))))

(deftest fields-without-an-input-are-kept
  (let [source "---\ntitle: T\nmood: good\ncover_image: /x.jpg\n---\nBody"
        loaded (admin-entry/source->form :logbook source)]
    (is (= {"mood" "good" "cover_image" "/x.jpg"} (:extra loaded)))
    (is (str/includes? (admin-entry/form->source :logbook loaded)
                       "cover_image: /x.jpg\nmood: good\n---"))))

(deftest every-spelling-of-draft-stays-a-draft
  (doseq [value ["true" "Yes" " ON " "1"]]
    (let [loaded (admin-entry/source->form :projects
                                           (str "---\ndraft: " value "\n---\nx"))]
      (is (true? (:draft loaded)) value)
      (is (nil? (entries/->entry :projects :en "a"
                                 (admin-entry/form->source :projects loaded)))
          value)))
  (is (false? (:draft (admin-entry/source->form :projects "---\ndraft: false\n---\n")))))

(deftest submitted-values-are-cleaned
  (let [cleaned (admin-entry/params->form
                 :projects
                 {"title" "  Two\r\nlines \u0000here " "slug" ["a" "b"]
                  "action" "publish" "body" "one\r\ntwo\r\u0007\tthree"
                  "extra" "injected"})]
    (is (= "Two lines here" (:title cleaned)))
    (is (= "" (:slug cleaned)))
    (is (not (contains? cleaned :draft)))
    (is (= "one\ntwo\n\tthree" (:body cleaned)))
    (is (= {} (:extra cleaned)))))

(deftest only-the-publish-button-publishes
  (doseq [stored [true false]]
    (is (true? (admin-entry/draft-after "draft" stored)))
    (is (false? (admin-entry/draft-after "publish" stored)))
    (doseq [action [nil "" "save" "preview" "Publish" ["publish"]]]
      (is (= stored (admin-entry/draft-after action stored)) (pr-str action)))))

(deftest a-value-cannot-add-frontmatter-lines
  (let [cleaned (admin-entry/params->form :projects {"title" "x\n---\ndraft: false"})]
    (is (= "x --- draft: false" (:title cleaned)))))

(deftest cleaning-keeps-the-characters-emoji-and-hyphenation-need
  (let [text "👨‍💻 Fahr­rad"
        cleaned (admin-entry/params->form :projects {"title" text "body" text})]
    (is (= text (:title cleaned)))
    (is (= text (:body cleaned)))))

(deftest a-complete-form-is-valid
  (is (= [] (admin-entry/validate :projects (form :projects))))
  (is (= [] (admin-entry/validate :logbook (form :logbook :slug "")))))

(deftest reports-what-is-wrong
  (doseq [[section values message]
          [[:projects {:title ""} "Title"]
           [:projects {:date ""} "Date"]
           [:projects {:date "2026-02-30"} "Date"]
           [:projects {:date "+12026-01-01"} "Date"]
           [:projects {:slug ""} "Project slug"]
           [:projects {:slug "../x"} "Slug"]
           [:logbook {:slug "Upper"} "Slug"]
           [:logbook {:related_project "a_b"} "Related project"]
           [:projects {:cover_image "javascript:alert(1)"} "Cover image"]
           [:projects {:links "no url"} "Links"]
           [:projects {:links "A | https://x.y, B | javascript:alert(1)"} "Links"]
           [:projects {:body (apply str (repeat 200001 "a"))} "too large"]]]
    (testing (pr-str section (dissoc values :body))
      (let [errors (admin-entry/validate section (apply form section (mapcat identity values)))]
        (is (= 1 (count errors)))
        (is (str/includes? (str (first errors)) message))))))

(deftest only-plain-file-names-can-be-opened
  (doseq [stem ["a" "2026-01-01-x" "my_file"]]
    (is (admin-entry/valid-stem? stem) stem))
  (doseq [stem [nil "" "." ".." "../x" "a/b" "a\\b" ".hidden" "-a" "A" "a.md" "a\n"]]
    (is (not (admin-entry/valid-stem? stem)) (pr-str stem))))

(deftest new-files-are-named-after-date-and-slug
  (is (= "2026-02-03-title" (admin-entry/new-file-stem (form :projects))))
  (is (= "2026-02-03-untitled" (admin-entry/new-file-stem (form :logbook :slug ""))))
  (let [stem (admin-entry/new-file-stem
              (form :logbook :slug (apply str (repeat 400 "a"))))]
    (is (= 91 (count stem)))
    (is (admin-entry/valid-stem? stem))))

(deftest a-new-entry-gets-a-slug-from-its-title
  (let [slug-for (fn [taken & values]
                   (:slug (admin-entry/with-default-slug
                            (apply form :logbook values) taken)))]
    (is (= "my-ride-2" (slug-for #{} :slug "" :title "My Ride #2!")))
    (is (= "ride-2" (slug-for #{"ride"} :slug "" :title "Ride")))
    (is (= "mine" (slug-for #{"mine"} :slug "mine" :title "Ride")))
    (is (= "" (slug-for #{} :slug "" :title "???")))))

(deftest a-huge-slug-is-an-error-not-a-crash
  (is (some #{"Slug must use lowercase letters, numbers, and hyphens only."}
            (admin-entry/validate :logbook
                                  (form :logbook :slug (apply str "a" (repeat 20000 "-a")))))))
