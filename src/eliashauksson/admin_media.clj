(ns eliashauksson.admin-media
  "The media manager's requests: listing, uploading, renaming and trashing
  images. The rules are in `eliashauksson.admin-image`, the files in
  `eliashauksson.admin-media-files`."
  (:require [clojure.data.json :as json]
            [clojure.string :as str]
            [eliashauksson.admin-handler :as admin]
            [eliashauksson.admin-image :as image]
            [eliashauksson.admin-media-files :as files]
            [eliashauksson.log :as log]
            [eliashauksson.media-search :as media-search]
            [eliashauksson.responses :as responses]
            [eliashauksson.views.admin-media :as view]
            [ring.util.codec :as codec]
            [ring.util.response :as response])
  (:import (java.time Instant LocalDate ZoneOffset)))

(def max-upload-body-bytes
  "The largest image plus room for the form's other parts."
  (+ image/max-upload-bytes (* 64 1024)))

(def ^:private done-messages
  {"uploaded" "Image uploaded."
   "renamed" "Image renamed."
   "deleted" "Image moved to trash."})

(defn- single
  "A parameter's value if it was sent exactly once as text, else nil."
  [params k]
  (let [value (get params k)]
    (when (string? value) value)))

(defn- log-change [action section folder file-name]
  (log/line "admin media" action (str (name section) "/" folder "/" file-name)))

(defn- media-page
  "The media page, listing what `:query` matches. `page` adds to
  `view/render`'s options."
  [{:keys [static-dir]} csrf {:keys [query] :as page}]
  (let [query (media-search/clean-query query)]
    (responses/html 200 (view/render
                         (assoc page
                                :csrf csrf
                                :query query
                                :images (filter #(media-search/matches?
                                                  (media-search/search-text %) query)
                                                (files/list-images static-dir)))))))

(defn- done
  "Back to the media page, showing the folder and, if there is one, the image."
  [outcome section folder file-name]
  (response/redirect
   (str "/admin/media?"
        (codec/form-encode
         (cond-> {"done" outcome
                  "q" (str (name section) "/" folder)}
           file-name (assoc "path" (image/public-path section folder file-name)))))))

(defn- shown-image
  "The image at `path` if it is one that exists."
  [static-dir path]
  (when-let [{:keys [section folder] file-name :name} (image/parse-public-path path)]
    (when (files/existing-image static-dir section folder file-name)
      (files/describe section folder file-name))))

(defn- show [{:keys [static-dir] :as admin} {:keys [query-params]} csrf]
  (media-page admin csrf
              {:query (single query-params "q")
               :message (done-messages (single query-params "done"))
               :image (shown-image static-dir (single query-params "path"))}))

(defn- upload
  [{:keys [static-dir] :as admin}
   {params :form-params {file "file"} :multipart-params} csrf]
  (let [section (single params "section")
        folder (single params "folder")
        failed #(media-page admin csrf {:error % :upload {:section section
                                                          :folder folder}})]
    (if-let [error (image/upload-error section folder file)]
      (failed error)
      (let [section (image/parse-section section)]
        (if-let [saved (files/upload! static-dir section folder
                                      (image/clean-upload-name (:filename file))
                                      (:bytes file))]
          (do (log-change "uploaded" section folder saved)
              (done "uploaded" section folder saved))
          (failed (image/messages :taken)))))))

(defn- json-response [status body]
  (-> (response/response (json/write-str body :escape-slash false))
      (response/content-type "application/json; charset=utf-8")
      (response/status status)))

(defn- paste
  "An upload from the editor's text, answered with JSON. The same rules as
  `upload` apply; only the folder and name are chosen here."
  [{:keys [static-dir clock]}
   {params :form-params {file "file"} :multipart-params} _csrf]
  (let [section (single params "section")
        folder (image/paste-folder (single params "slug") (single params "title"))
        refused #(json-response 400 {:error %})]
    (if-let [error (image/upload-error section folder file)]
      (refused error)
      (let [section (image/parse-section section)
            date (LocalDate/ofInstant (Instant/ofEpochMilli (clock)) ZoneOffset/UTC)
            file-name (image/paste-name (image/clean-upload-name (:filename file)) date)]
        (if-let [saved (files/upload! static-dir section folder file-name (:bytes file))]
          (let [path (image/public-path section folder saved)]
            (log-change "uploaded" section folder saved)
            (json-response 200 {:path path :snippet (image/snippet path)}))
          (refused (image/messages :taken)))))))

(defn- for-image
  "Calls `(f admin params failed image)` with the existing image the form names,
  or shows the page with an error. `(failed error)` lists the image's folder."
  [f]
  (fn [{:keys [static-dir] :as admin} {params :form-params} csrf]
    (let [section (image/parse-section (single params "section"))
          folder (single params "folder")
          file-name (single params "name")
          failed (fn [error]
                   (media-page admin csrf
                               {:error error
                                :query (when (and section (image/valid-folder? folder))
                                         (str (name section) "/" folder))}))]
      (if (files/existing-image static-dir section folder file-name)
        (f admin params failed {:section section :folder folder :name file-name})
        (failed (image/messages :missing))))))

(defn- rename
  [{:keys [static-dir]} params failed {:keys [section folder] old-name :name}]
  (let [new-name (str/trim (or (single params "new_name") ""))]
    (if-let [error (image/rename-error old-name new-name)]
      (failed error)
      (case (files/rename! static-dir section folder old-name new-name)
        :renamed (do (log-change "renamed" section folder (str old-name " -> " new-name))
                     (done "renamed" section folder new-name))
        :exists (failed (image/messages :taken))
        :missing (failed (image/messages :missing))))))

(defn- delete
  [{:keys [static-dir content-dir clock]} _params failed
   {:keys [section folder] file-name :name}]
  (if (files/trash! static-dir content-dir section folder file-name (clock))
    (do (log-change "deleted" section folder file-name)
        (done "deleted" section folder nil))
    (failed (image/messages :missing))))

(defn routes [admin]
  (let [handler #(admin/protected-endpoint admin % admin/max-body-bytes)
        uploading #(admin/upload-endpoint admin %
                                          {:max-body-bytes max-upload-body-bytes
                                           :max-file-bytes image/max-upload-bytes})]
    [["/admin/media" {:get (handler show)}]
     ["/admin/media/upload" {:post (uploading upload)}]
     ["/admin/media/paste" {:post (uploading paste)}]
     ["/admin/media/rename" {:post (handler (for-image rename))}]
     ["/admin/media/delete" {:post (handler (for-image delete))}]]))
