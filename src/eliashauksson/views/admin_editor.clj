(ns eliashauksson.views.admin-editor
  "The admin pages for listing, editing and deleting content. They work without
  JavaScript; with it, the editor's preview updates while typing."
  (:require [clojure.string :as str]
            [eliashauksson.i18n :as i18n]
            [eliashauksson.media-search :as media-search]
            [eliashauksson.slug :as slug]
            [eliashauksson.views.admin :as admin]))

(def ^:private single-names {:projects "project" :logbook "logbook entry"})

(defn- section-path [section]
  (str "/admin/" (name section)))

(defn- file-path [{:keys [section lang stem]}]
  (str (section-path section) "/" (name lang) "/" stem))

(defn- csrf-field [csrf]
  [:input {:type "hidden" :name "csrf_token" :value csrf}])

(defn- public-path [section lang slug]
  (i18n/path lang (str "/" (name section) "/" slug)))

(defn- flash [message]
  (when message
    [:div.admin-flashes
     [:p.admin-flash.admin-flash--success {:role "status"} message]]))

(defn- row-actions [{:keys [section lang slug draft? editable?] :as entry}]
  [:div.admin-row-actions
   (when editable?
     (list [:a {:href (file-path entry)} "Edit"]
           [:a {:href (str (file-path entry) "/delete")} "Delete"]))
   (when-not (or draft? (str/blank? slug))
     [:a {:href (public-path section lang slug)} "Open"])])

(defn- row [{:keys [lang title status date slug draft? file] :as entry}]
  [:tr
   [:td [:strong title]
    (when (seq status)
      (list " " [:span.admin-muted status]))]
   [:td (str/upper-case (name lang))]
   [:td date]
   [:td [:code slug]]
   [:td (if draft? "Yes" "No")]
   [:td [:code file]]
   [:td (row-actions entry)]])

(defn render-list
  "A section's files. `:message` reports what was just done."
  [{:keys [section entries message]}]
  (let [label (admin/section-labels section)]
    (admin/page
     label
     [:section.admin-page
      [:header.admin-header.admin-header--split
       [:div
        [:a.content-back {:href "/admin"} "Admin"]
        [:h1 label]]
       [:div.admin-actions.admin-actions--compact
        [:a.btn {:href (str (section-path section) "/new")}
         "New " (single-names section)]]]
      (flash message)
      (if (seq entries)
        [:div.admin-table-wrap
         [:table.admin-table
          [:thead
           [:tr (for [heading ["Title" "Lang" "Date" "Slug" "Draft" "File" "Actions"]]
                  [:th heading])]]
          [:tbody (map row entries)]]]
        [:p.admin-empty "No Markdown files found."])])))

(defn- field
  "A labelled input for the form field `k`."
  [form k label attributes]
  (let [id (name k)]
    [:div.admin-field
     [:label {:for id} label]
     [:input (merge {:id id :name id :value (get form k)} attributes)]]))

(def ^:private slug-pattern "[a-z0-9]+(-[a-z0-9]+)*")

(def ^:private form-id
  "Ties the buttons in the bar to the form."
  "entry-form")

(defn- language-field [section lang]
  [:div.admin-field
   [:label {:for "lang"} "Language"]
   [:select {:id "lang" :name "lang"}
    (for [option i18n/languages]
      [:option {:value (name option) :selected (= option lang)
                :data-url-prefix (public-path section option "")}
       (str/upper-case (name option))])]])

(defn- save-button [css-class action label]
  [:button {:class css-class :type "submit" :form form-id :name "action" :value action}
   label])

(defn- save-buttons
  "Pressing Enter in a field uses the first button, so that one never changes
  whether the entry is public."
  [draft?]
  (if draft?
    (list (save-button "admin-secondary-button" "draft" "Save draft")
          (save-button "btn" "publish" "Publish"))
    (list (save-button "btn" "publish" "Update")
          (save-button "admin-link-button" "draft" "Unpublish"))))

(defn- status [new? draft?]
  (let [[modifier label] (cond
                           new? ["draft" "New"]
                           draft? ["draft" "Draft"]
                           :else ["published" "Published"])]
    [:span {:class (str "admin-status admin-status--" modifier)} label]))

(defn- editor-bar
  "What stays in view while writing: where you are and what you can do.
  `:draft?` is how the entry is stored."
  [{:keys [section lang new? draft? file live-slug]}]
  [:div.admin-editor-bar
   [:div.admin-editor-bar__place
    [:a.content-back {:href (section-path section)} (admin/section-labels section)]
    [:h1 (if new? "New " "Edit ") (single-names section)]
    (status new? draft?)
    ;; The script shows this.
    [:span.admin-muted {:data-save-state true :role "status" :hidden true}
     "Unsaved changes"]
    [:span.admin-muted {:data-text-stats true}]
    (when file
      [:code file])]
   [:div.admin-editor-bar__actions
    (when live-slug
      [:a.admin-link-button {:href (public-path section lang live-slug)} "View live"])
    ;; Needs the script, which shows it in place of the Preview button below.
    [:button.admin-secondary-button
     {:type "button" :data-preview-toggle true :aria-pressed "false" :hidden true}
     "Preview"]
    (save-buttons draft?)
    [:button.admin-secondary-button
     {:type "submit" :form form-id :name "action" :value "preview"
      :formnovalidate true :data-preview-button true}
     "Preview"]]])

(defn- url-hint
  "Where the entry is, or will be, once published."
  [{:keys [section lang form file-slug]}]
  (let [prefix (public-path section lang "")
        shown (or (not-empty (:slug form))
                  file-slug
                  (not-empty (slug/slugify (:title form)))
                  "…")]
    [:p.admin-help.admin-url-hint
     {:data-url-hint true :data-url-prefix prefix :data-fixed-slug file-slug}
     "Address: " [:code {:data-url true} prefix shown]]))

(defn- editor-form
  "The title and text, then everything else about the entry. The stylesheet
  lays the two out as columns; the form itself takes no space."
  [{:keys [section lang new? form csrf action unsaved?] :as options}]
  (let [projects? (= :projects section)]
    [:form.admin-editor {:id form-id :method "post" :action action
                         :data-unsaved unsaved? :data-section (name section)}
     (csrf-field csrf)
     [:div.admin-form.admin-editor-main
      [:div.admin-field.admin-editor-title
       [:label.visually-hidden {:for "title"} "Title"]
       [:input {:id "title" :name "title" :value (:title form) :required true
                :placeholder "Title"}]]
      (url-hint options)
      [:div.admin-field
       [:label.visually-hidden {:for "body"} "Markdown body"]
       ;; Browsers drop a newline right after the tag, so one is added to keep
       ;; the body's own.
       [:textarea {:id "body" :name "body" :rows 22
                   :placeholder "Write in Markdown"
                   :aria-describedby "body-help"}
        "\n" (:body form)]
       [:p#body-help.admin-help
        "Markdown: # to ### headings, **bold**, *italic*, [text](url), lists with -."
        ;; The script shows what only it can do.
        [:span {:data-upload-help true :hidden true}
         " Paste or drop an image to upload it."]]
       [:p.admin-flash.admin-flash--error
        {:data-upload-message true :role "alert" :hidden true}]]]
     [:details.admin-panel.admin-editor-details {:open true :data-details true}
      [:summary "Details"]
      [:div.admin-form
       ;; A new entry without one gets it from its title.
       (field form :slug (if (and projects? (not new?)) "Slug" "Slug (optional)")
              {:pattern slug-pattern})
       (field form :date "Date" {:type "date" :required true})
       (when new?
         (language-field section lang))
       (if projects?
         (field form :status "Status" {})
         (field form :related_project "Related project" {:pattern slug-pattern}))
       (field form :summary "Summary" {})
       (field form :tags "Tags" {:placeholder "electronics, bikepacking"})
       (when projects?
         (list
          (field form :links "Links"
                 {:placeholder "Source code | https://github.com/example/repo"})
          (field form :cover_image "Cover image"
                 {:placeholder "/static/img/projects/slug/image.jpg"})))]]]))

(defn- preview-panel
  "Hidden until there is something to show: the server's preview after the
  Preview button, or the live one once the script runs."
  [preview]
  [:section.admin-panel.admin-preview {:data-preview true :hidden (nil? preview)}
   [:div.admin-panel__header
    [:h2 "Preview"]]
   [:div.markdown-content {:data-preview-body true} preview]])

(defn- picker-item [{:keys [folder path snippet section] file-name :name :as image}]
  [:li.admin-picker-item {:data-snippet snippet
                          :data-search (media-search/search-text image)}
   [:img {:src path :alt "" :loading "lazy"}]
   [:div.admin-picker-item__body
    [:strong file-name]
    [:span (name section) "/" folder]
    [:input {:readonly true :value snippet
             :aria-label (str "Markdown snippet for " file-name)}]
    ;; Buttons need the script, which shows them.
    [:div.admin-actions.admin-actions--compact
     [:button.admin-secondary-button {:type "button" :data-media-insert true :hidden true}
      "Insert"]
     [:button.admin-link-button {:type "button" :data-media-copy true :hidden true}
      "Copy"]]]])

(defn- media-picker
  "The images to put into the text. It sits outside the editor's form, so
  nothing in it submits the entry."
  [images]
  [:details.admin-panel.admin-media-picker {:data-media-picker true}
   [:summary "Images"]
   [:p.admin-help
    ;; In a new tab, so that unsaved text stays here.
    [:a {:href "/admin/media" :target "_blank"} "Upload and manage images"]
    ". Reload to see new ones, after saving your text."]
   (if (seq images)
     (list
      [:input.admin-picker-filter
       {:type "search" :data-media-filter true :hidden true
        :aria-label "Filter images" :placeholder "filename, folder, section, or path"}]
      [:ul.admin-picker-list (map picker-item images)]
      [:p.admin-empty {:data-media-no-match true :hidden true} "No matching images."])
     [:p.admin-empty "No images yet."])])

(def ^:private backup-banner
  "Offers text the browser kept. Only the script fills and shows it."
  [:div.admin-backup {:data-backup true :hidden true :role "alert"}
   [:p "This browser kept unsaved text from " [:span {:data-backup-time true}]
    ". New changes aren't backed up until you choose."]
   [:div.admin-actions.admin-actions--compact
    [:button.admin-secondary-button {:type "button" :data-backup-restore true} "Restore"]
    [:button.admin-link-button {:type "button" :data-backup-discard true} "Discard"]]])

(defn render-editor
  "The form for one entry. `:new?` asks for the language; otherwise `:file` is
  shown. `:preview` is the body as Hiccup, `:images` what the picker offers.
  `:message` reports what was just done; `:live-slug` is that of an entry that
  is public, and `:draft?` how the entry is stored. `:unsaved?` marks a form
  that holds text which isn't saved."
  [{:keys [section new? errors preview images message] :as options}]
  (admin/editor-page
   (str (if new? "New " "Edit ") (single-names section))
   [:section.admin-page.admin-page--editor
    (editor-bar options)
    (flash message)
    (when (seq errors)
      [:div.admin-flashes {:role "alert"}
       (for [error errors]
         [:p.admin-flash.admin-flash--error error])])
    backup-banner
    [:div.admin-editor-layout
     (editor-form options)
     (media-picker images)
     (preview-panel preview)]]))

(defn render-delete
  [{:keys [section csrf action title file]}]
  (let [heading (str "Delete " (single-names section))]
    (admin/page
     heading
     [:section.admin-page.admin-page--narrow
      [:header.admin-header
       [:a.content-back {:href (section-path section)} (admin/section-labels section)]
       [:h1 heading]]
      [:div.admin-panel
       [:p "Move this file to trash?"]
       [:p [:strong title]]
       [:p [:code file]]
       [:form.admin-actions {:method "post" :action action}
        (csrf-field csrf)
        [:button.admin-danger-button {:type "submit"} "Move to trash"]
        [:a.admin-secondary-button {:href (section-path section)} "Cancel"]]]])))
