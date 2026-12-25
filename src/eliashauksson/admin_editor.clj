(ns eliashauksson.admin-editor
  "The admin editor's requests: listing, writing and deleting projects and
  logbook entries. The rules are in `eliashauksson.admin-entry`, the files in
  `eliashauksson.admin-files`."
  (:require [eliashauksson.admin-entry :as admin-entry]
            [eliashauksson.admin-files :as files]
            [eliashauksson.admin-handler :as admin]
            [eliashauksson.admin-media-files :as media-files]
            [eliashauksson.entries :as entries]
            [eliashauksson.i18n :as i18n]
            [eliashauksson.log :as log]
            [eliashauksson.markdown :as markdown]
            [eliashauksson.responses :as responses]
            [eliashauksson.views.admin-editor :as view]
            [ring.util.response :as response])
  (:import (java.time Instant LocalDate ZoneOffset)))

(def max-body-bytes
  "Room for the longest allowed Markdown body, URL-encoded, even if every
  character takes four bytes. A too long one then gets a message, not a 413."
  (* 2560 1024))

(def ^:private done-messages
  {"saved" "Content saved."
   "deleted" "Content moved to trash."})

(def ^:private exists-message "A file with that name already exists.")

(defn- log-change [action section lang stem]
  (log/line "admin" action (str (name section) "/" (name lang) "/" stem ".md")))

(defn- parse-lang [s]
  (some #(when (= s (name %)) %) i18n/languages))

(defn- file-uri [section lang stem]
  (str "/admin/" (name section) "/" (name lang) "/" stem))

(defn- done [uri outcome]
  (response/redirect (str uri "?done=" outcome)))

(defn- list-entries [section]
  (fn [{:keys [content-dir]} {:keys [query-params]} _csrf]
    (responses/html 200 (view/render-list
                         {:section section
                          :entries (files/list-files content-dir section)
                          :message (done-messages (get query-params "done"))}))))

(defn- editor
  "The editor page. `page` adds to `view/render-editor`'s options."
  [{:keys [static-dir]} {:keys [uri]} csrf page]
  (responses/html 200 (view/render-editor
                       (assoc page
                              :csrf csrf
                              :action uri
                              :images (media-files/list-images static-dir)))))

(defn- preview? [{params :form-params}]
  (= "preview" (get params "action")))

(defn- submitted-form
  "The posted form for an entry that is stored as a draft or not."
  [section params stored-draft?]
  (assoc (admin-entry/params->form section params)
         :draft (admin-entry/draft-after (get params "action") stored-draft?)))

(defn- show-preview [admin request csrf {:keys [form] :as page}]
  (editor admin request csrf (assoc page :preview (markdown/render (:body form)))))

(defn- new-entry [section]
  (fn [{:keys [clock] :as admin} request csrf]
    (let [today (LocalDate/ofInstant (Instant/ofEpochMilli (clock)) ZoneOffset/UTC)]
      (editor admin request csrf
              {:section section
               :lang i18n/default-lang
               :new? true
               :draft? true
               :form (assoc (admin-entry/empty-form section) :date (str today))}))))

(defn- taken-slugs
  "The slugs of a section's files in `lang`, drafts included."
  [content-dir section lang]
  (into #{}
        (comp (filter #(= lang (:lang %)))
              (map :slug))
        (files/list-files content-dir section)))

(defn- create-entry [section]
  (fn [{:keys [content-dir] :as admin} {params :form-params :as request} csrf]
    (let [lang (parse-lang (get params "lang"))
          ;; An entry that doesn't exist yet counts as a draft.
          form (submitted-form section params true)
          page {:section section
                :lang (or lang i18n/default-lang)
                :new? true
                :draft? true
                :unsaved? true
                :form form}]
      (if (preview? request)
        (show-preview admin request csrf page)
        ;; Errors show the form as it was typed, without the made-up slug.
        (let [complete (admin-entry/with-default-slug
                         form (taken-slugs content-dir section lang))
              errors (cond-> (admin-entry/validate section complete)
                       (not lang) (conj "Choose a language."))]
          (if (seq errors)
            (editor admin request csrf (assoc page :errors errors))
            (let [stem (admin-entry/new-file-stem complete)]
              (if (files/create! content-dir section lang stem
                                 (admin-entry/form->source section complete))
                (do (log-change "created" section lang stem)
                    (done (file-uri section lang stem) "saved"))
                (editor admin request csrf (assoc page :errors [exists-message]))))))))))

(defn- for-file
  "Calls `(f admin request csrf file)` with the file the path names and its
  current form, or answers with `not-found`."
  [section not-found f]
  (fn [{:keys [content-dir] :as admin} {:keys [path-params] :as request} csrf]
    (let [lang (parse-lang (:lang path-params))
          stem (:stem path-params)
          current (when lang
                    (files/read-form content-dir section lang stem))]
      (if current
        (f admin request csrf {:lang lang :stem stem :current current})
        (not-found request)))))

(defn- file-page
  "The editor's options for an existing file. `current` is what is stored."
  [section lang stem current]
  {:section section
   :lang lang
   :file (str stem ".md")
   :draft? (:draft current)
   :file-slug (files/public-slug (:slug current) stem)
   :live-slug (when-not (:draft current)
                (not-empty (files/public-slug (:slug current) stem)))})

(defn- edit-entry [section]
  (fn [admin {:keys [query-params] :as request} csrf {:keys [lang stem current]}]
    (editor admin request csrf
            (assoc (file-page section lang stem current)
                   :form current
                   :message (done-messages (get query-params "done"))))))

(defn- update-entry [section not-found]
  (fn [{:keys [content-dir] :as admin} {params :form-params :as request} csrf
       {:keys [lang stem current]}]
    (let [form (assoc (submitted-form section params (:draft current))
                      ;; Fields without an input come from the file itself.
                      :extra (:extra current))
          page (assoc (file-page section lang stem current)
                      :form form
                      :unsaved? true)]
      (if (preview? request)
        (show-preview admin request csrf page)
        (let [errors (admin-entry/validate section form)]
          (cond
            (seq errors)
            (editor admin request csrf (assoc page :errors errors))

            (files/save! content-dir section lang stem
                         (admin-entry/form->source section form))
            (do (log-change "saved" section lang stem)
                (done (file-uri section lang stem) "saved"))

            :else (not-found request)))))))

(defn- confirm-delete [section]
  (fn [_admin {:keys [uri]} csrf {:keys [stem current]}]
    (responses/html 200 (view/render-delete
                         {:section section
                          :csrf csrf
                          :action uri
                          :title (or (not-empty (:title current))
                                     (entries/title-from-slug stem))
                          :file (str stem ".md")}))))

(defn- delete-entry [section not-found]
  (fn [{:keys [content-dir clock]} request _csrf {:keys [lang stem]}]
    (if (files/trash! content-dir section lang stem (clock))
      (do (log-change "deleted" section lang stem)
          (done (str "/admin/" (name section)) "deleted"))
      (not-found request))))

(defn routes
  "The editor's routes for each section. `not-found` answers for a file that
  isn't there."
  [admin not-found]
  (let [handler #(admin/protected-endpoint admin % max-body-bytes)]
    (for [section entries/sections
          :let [base (str "/admin/" (name section))
                on-file #(handler (for-file section not-found %))]
          route [[base {:get (handler (list-entries section))}]
                 [(str base "/new") {:get (handler (new-entry section))
                                     :post (handler (create-entry section))}]
                 [(str base "/:lang/:stem")
                  {:get (on-file (edit-entry section))
                   :post (on-file (update-entry section not-found))}]
                 [(str base "/:lang/:stem/delete")
                  {:get (on-file (confirm-delete section))
                   :post (on-file (delete-entry section not-found))}]]]
      route)))
