(ns eliashauksson.views.admin-media
  "The admin's media page. It works without JavaScript."
  (:require [clojure.string :as str]
            [eliashauksson.admin-image :as image]
            [eliashauksson.entries :as entries]
            [eliashauksson.media-search :as media-search]
            [eliashauksson.views.admin :as admin]))

(def ^:private max-upload-mb (quot image/max-upload-bytes (* 1024 1024)))

(defn- csrf-field [csrf]
  [:input {:type "hidden" :name "csrf_token" :value csrf}])

(defn- snippet-field [id snippet]
  [:div.admin-field
   [:label {:for id} "Markdown"]
   [:input {:id id :readonly true :value snippet}]])

(defn- shown-image [{:keys [path snippet]}]
  [:div.admin-panel.admin-uploaded-media
   [:img {:src path :alt ""}]
   [:div
    [:div.admin-field
     [:label {:for "shown-path"} "Image path"]
     [:input {:id "shown-path" :readonly true :value path}]]
    (snippet-field "shown-snippet" snippet)]])

(defn- upload-form [csrf {:keys [section folder]}]
  [:form.admin-form {:method "post" :action "/admin/media/upload"
                     :enctype "multipart/form-data"}
   (csrf-field csrf)
   [:div.admin-grid
    [:div.admin-field
     [:label {:for "section"} "Section"]
     [:select {:id "section" :name "section"}
      (for [option entries/sections]
        [:option {:value (name option) :selected (= (name option) section)}
         (admin/section-labels option)])]]
    [:div.admin-field
     [:label {:for "folder"} "Folder"]
     [:input {:id "folder" :name "folder" :required true :value folder
              :pattern image/folder-pattern :placeholder "dynamo-buffer"}]]]
   [:div.admin-field
    [:label {:for "file"} "Image"]
    [:input {:id "file" :type "file" :name "file" :required true
             :accept (str/join "," (map #(str "." %) image/extensions))}]
    [:p.admin-help "Allowed: " (str/join ", " image/extensions)
     ". Max " max-upload-mb " MB."]]
   [:button.btn {:type "submit"} "Upload"]])

(defn- image-fields
  "The CSRF token and the hidden fields that name an image."
  [csrf {:keys [section folder] file-name :name}]
  (list (csrf-field csrf)
        [:input {:type "hidden" :name "section" :value (name section)}]
        [:input {:type "hidden" :name "folder" :value folder}]
        [:input {:type "hidden" :name "name" :value file-name}]))

(defn- card [csrf id {:keys [path snippet] file-name :name :as image}]
  [:article.admin-media-card
   [:a.admin-media-thumb {:href path}
    [:img {:src path :alt "" :loading "lazy"}]]
   [:div.admin-media-meta
    [:strong file-name]
    [:a {:href path} path]]
   (snippet-field (str "snippet-" id) snippet)
   [:form.admin-media-action {:method "post" :action "/admin/media/rename"}
    (image-fields csrf image)
    [:label {:for (str "rename-" id)} "Rename"]
    [:div.admin-media-action__row
     [:input {:id (str "rename-" id) :name "new_name" :value file-name
              :required true}]
     [:button.admin-secondary-button {:type "submit"} "Rename"]]]
   [:form {:method "post" :action "/admin/media/delete"}
    (image-fields csrf image)
    [:button.admin-danger-button {:type "submit"} "Move to trash"]]])

(defn- groups
  "The cards, under one heading per folder. `images` come sorted by folder."
  [csrf images]
  [:div.admin-media-groups
   (for [group (partition-by (juxt :section :folder)
                             (map-indexed #(assoc %2 :id %1) images))
         :let [{:keys [section folder]} (first group)]]
     [:section.admin-media-group
      [:h3 (name section) "/" folder]
      [:div.admin-media-grid
       (for [{:keys [id] :as image} group]
         (card csrf id image))]])])

(defn- search-form [query]
  [:form.admin-search {:method "get" :action "/admin/media"}
   [:label {:for "media-search"} "Search"]
   [:input {:id "media-search" :name "q" :value query
            :maxlength media-search/max-query-chars
            :placeholder "filename, folder, section, or path"}]
   [:button.admin-secondary-button {:type "submit"} "Search"]
   (when (seq query)
     [:a.admin-link-button {:href "/admin/media"} "Clear"])])

(defn render
  "`:images` are those matching `:query`. `:message` reports what was just done
  and `:error` what went wrong; `:image` is one to show on top, and `:upload`
  refills the upload form."
  [{:keys [csrf images query message error image upload]}]
  (admin/page
   "Media"
   [:section.admin-page
    [:header.admin-header
     [:a.content-back {:href "/admin"} "Admin"]
     [:h1 "Media"]
     [:p "Upload, find, rename, and remove project and logbook images."]]
    (when (or message error)
      [:div.admin-flashes
       (when message
         [:p.admin-flash.admin-flash--success {:role "status"} message])
       (when error
         [:p.admin-flash.admin-flash--error {:role "alert"} error])])
    (when image
      (shown-image image))
    (upload-form csrf upload)
    [:section.admin-panel
     [:div.admin-panel__header.admin-panel__header--split
      [:h2 "Existing media"]
      (search-form query)]
     (if (seq images)
       (groups csrf images)
       [:p.admin-empty "No images found."])]]))
