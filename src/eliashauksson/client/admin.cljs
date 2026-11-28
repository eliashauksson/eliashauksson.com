(ns eliashauksson.client.admin
  "Entry point of the admin editor's script, which is built apart from the
  public one so that visitors don't download the Markdown renderer."
  (:require [eliashauksson.client.media-picker :as media-picker]
            [eliashauksson.client.preview :as preview]))

(defn init []
  (preview/init!)
  (media-picker/init!))
