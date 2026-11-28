(ns eliashauksson.client.admin
  "Entry point of the admin editor's script, which is built apart from the
  public one so that visitors don't download the Markdown renderer."
  (:require [eliashauksson.client.editor-mode :as editor-mode]
            [eliashauksson.client.image-drop :as image-drop]
            [eliashauksson.client.media-picker :as media-picker]
            [eliashauksson.client.preview :as preview]
            [eliashauksson.client.slug-hint :as slug-hint]
            [eliashauksson.client.text-edit :as text-edit]
            [eliashauksson.client.unsaved :as unsaved]))

(defn init []
  ;; The toggle only makes sense once there is a preview to show.
  (when (preview/init!)
    (editor-mode/init!))
  (media-picker/init!)
  (slug-hint/init!)
  (text-edit/init!)
  (image-drop/init!)
  ;; Last, so that restored text reaches the others' listeners.
  (unsaved/init!))
