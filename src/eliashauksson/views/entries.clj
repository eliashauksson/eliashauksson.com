(ns eliashauksson.views.entries
  "Page parts shared by the projects and logbook sections."
  (:require [eliashauksson.i18n :as i18n]
            [eliashauksson.markdown :as markdown]))

(defn bracketed
  "A meta label such as \"[ in-progress ]\"."
  [& parts]
  (str "[ " (apply str parts) " ]"))

(defn- tags-of [tags]
  (for [tag tags]
    [:span.tag tag]))

(defn- link-buttons
  "The entry's links as buttons; all but the first are outlined."
  [links]
  [:div.content-links
   (map-indexed (fn [i {:keys [label url]}]
                  [:a.btn {:href url
                           :class (when (pos? i) "btn--ghost")
                           :rel (when (re-find #"(?i)^https?:" url) "noopener")}
                   label])
                links)])

(defn- entry-row [{:keys [lang base-path meta-label]} number entry]
  (let [{:keys [slug title summary date tags]} entry
        label (meta-label entry)]
    [:a.entry {:href (i18n/path lang (str base-path "/" slug))}
     [:span.entry__num (format "%02d" number)]
     [:div.entry__body
      [:h2.entry__title title]
      (when summary [:p.entry__summary summary])
      [:div.entry__meta
       (when label [:span.entry__status (bracketed label)])
       (when date [:time {:datetime (str date)} (str date)])
       (when (seq tags) [:span.tag-list (tags-of tags)])]]]))

(defn index
  "A section's list page body.

  Options: `:title`, `:empty-text`, `:base-path` (e.g. \"/projects\"), `:lang`
  and `:meta-label`, a fn from entry to the text to show in brackets, or nil."
  [{:keys [title empty-text] :as opts} entries]
  [:section.content-index
   [:header.content-index__header
    [:h1 title]
    [:span.content-index__count (bracketed (format "%02d" (count entries)))]]
   (if (seq entries)
     [:div.entry-list
      (map-indexed (fn [i entry] (entry-row opts (inc i) entry)) entries)]
     [:p.empty-state empty-text])])

(defn detail
  "A single entry's page body.

  Options: `:back-url`, `:back-label`, `:text`, `:meta` (a node shown next to
  the publication date), `:links` (shown as buttons under the tags) and
  `:figure` (a node shown above the text)."
  [{:keys [back-url back-label text links figure] :as opts}
   {:keys [title date summary tags body]}]
  [:article.content-detail
   [:header.content-detail__header
    [:a.content-back {:href back-url} "← " back-label]
    [:div.content-detail__meta
     (when date [:span (i18n/t text :published_on) " " (str date)])
     (:meta opts)]
    [:h1 title]
    (when summary [:p.content-detail__summary summary])
    (when (seq tags) [:div.tag-list (tags-of tags)])
    (when (seq links) (link-buttons links))]
   figure
   [:div.markdown-content (markdown/render body)]])
