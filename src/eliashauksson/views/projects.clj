(ns eliashauksson.views.projects
  (:require [eliashauksson.i18n :as i18n]
            [eliashauksson.markdown :as markdown]
            [eliashauksson.views.entries :as shared]
            [eliashauksson.views.layout :as layout]))

(defn render-list
  "The projects index. Needs `:entries` in the context."
  [{:keys [lang text entries] :as context}]
  (let [title (i18n/t text :projects_title)]
    (layout/page (assoc context
                        :title title
                        :description (i18n/t text :projects_description)
                        :current-page :projects
                        :path "/projects")
                 (shared/index {:title title
                                :empty-text (i18n/t text :project_empty)
                                :base-path "/projects"
                                :lang lang
                                :meta-label :status}
                               entries))))

(defn render-detail
  "One project's page. Needs `:entry` in the context."
  [{:keys [lang text entry] :as context}]
  (let [{:keys [slug title status cover-image]} entry
        image (when (and cover-image
                         (markdown/safe-url? cover-image markdown/image-schemes))
                cover-image)]
    (layout/page
     (assoc context
            :title title
            :description (:summary entry)
            :og-type "article"
            :image image
            :current-page :projects
            :path (str "/projects/" slug))
     (shared/detail {:back-url (i18n/path lang "/projects")
                     :back-label (i18n/t text :projects_title)
                     :text text
                     :meta (when status
                             [:span.content-detail__status
                              (shared/bracketed (i18n/t text :project_status) " · " status)])
                     :links (:links entry)
                     :figure (when image
                               [:div.content-detail__figure [:img {:src image :alt ""}]])}
                    entry))))
