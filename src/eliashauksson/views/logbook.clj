(ns eliashauksson.views.logbook
  (:require [eliashauksson.i18n :as i18n]
            [eliashauksson.views.entries :as shared]
            [eliashauksson.views.layout :as layout]))

(defn render-list
  "The logbook index. Needs `:entries` in the context."
  [{:keys [lang text entries] :as context}]
  (let [title (i18n/t text :logbook_title)]
    (layout/page (assoc context
                        :title title
                        :description (i18n/t text :logbook_description)
                        :current-page :logbook
                        :path "/logbook")
                 (shared/index {:title title
                                :empty-text (i18n/t text :logbook_empty)
                                :base-path "/logbook"
                                :lang lang
                                :meta-label :related-project}
                               entries))))

(defn- project-label
  "Links to the related project, or just names it if there is no such project."
  [lang {:keys [related-project]} project]
  (cond
    project [:a.content-detail__status
             {:href (i18n/path lang (str "/projects/" (:slug project)))}
             (shared/bracketed (:title project))]
    related-project [:span.content-detail__status
                     (shared/bracketed related-project)]))

(defn render-detail
  "One logbook entry's page. Needs `:entry` in the context, and
  `:related-project` if the entry's related project exists."
  [{:keys [lang text entry related-project] :as context}]
  (let [{:keys [slug title]} entry]
    (layout/page
     (assoc context
            :title title
            :description (:summary entry)
            :og-type "article"
            :current-page :logbook
            :path (str "/logbook/" slug))
     (shared/detail {:back-url (i18n/path lang "/logbook")
                     :back-label (i18n/t text :logbook_title)
                     :text text
                     :meta (project-label lang entry related-project)}
                    entry))))
