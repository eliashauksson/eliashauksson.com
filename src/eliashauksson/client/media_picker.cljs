(ns eliashauksson.client.media-picker
  "The admin editor's image picker: filtering, and putting an image's Markdown
  into the text. Without JavaScript the snippets can be copied by hand."
  (:require [clojure.string :as str]
            [eliashauksson.media-search :as media-search]))

(defn insert-snippet
  "Puts `snippet` on its own line in place of the selection from `start` to
  `end`. Returns the new `:value` and the `:cursor` position after it."
  [value start end snippet]
  (let [before (subs value 0 start)
        after (subs value end)
        inserted (str (when-not (or (= "" before) (str/ends-with? before "\n")) "\n")
                      snippet
                      (when-not (or (= "" after) (str/starts-with? after "\n")) "\n"))]
    {:value (str before inserted after)
     :cursor (+ start (count inserted))}))

(defn visible?
  "True if an image with this search text passes the filter."
  [search-text query]
  (media-search/matches? search-text (media-search/clean-query query)))

(defn- elements [parent selector]
  (array-seq (.querySelectorAll parent selector)))

(defn- show! [element]
  (set! (.-hidden element) false))

(defn- insert! [textarea snippet]
  (let [{:keys [value cursor]} (insert-snippet (.-value textarea)
                                               (.-selectionStart textarea)
                                               (.-selectionEnd textarea)
                                               snippet)]
    (set! (.-value textarea) value)
    (.focus textarea)
    (.setSelectionRange textarea cursor cursor)
    ;; Setting the value doesn't fire this, and the live preview waits for it.
    (.dispatchEvent textarea (js/Event. "input" #js {:bubbles true}))))

(defn- filter! [picker query]
  (let [items (elements picker "[data-search]")]
    (doseq [item items]
      (set! (.-hidden item)
            (not (visible? (.getAttribute item "data-search") query))))
    (when-let [no-match (.querySelector picker "[data-media-no-match]")]
      (set! (.-hidden no-match) (not-every? #(.-hidden %) items)))))

(defn- snippet-of [button]
  (.getAttribute (.closest button "[data-snippet]") "data-snippet"))

(defn- handle-click! [textarea event]
  (let [target (.-target event)]
    (when-let [button (.closest target "[data-media-insert]")]
      (insert! textarea (snippet-of button)))
    (when-let [button (.closest target "[data-media-copy]")]
      (.writeText js/navigator.clipboard (snippet-of button)))))

(defn init!
  "Wires up the picker and shows its controls. Does nothing on pages without
  one."
  []
  (let [textarea (js/document.getElementById "body")
        picker (js/document.querySelector "[data-media-picker]")]
    (when (and textarea picker)
      (.addEventListener picker "click" #(handle-click! textarea %))
      (run! show! (elements picker "[data-media-insert]"))
      ;; Only offered on secure pages.
      (when js/navigator.clipboard
        (run! show! (elements picker "[data-media-copy]")))
      (when-let [input (.querySelector picker "[data-media-filter]")]
        (.addEventListener input "input" #(filter! picker (.-value input)))
        ;; Going back can restore the typed filter.
        (filter! picker (.-value input))
        (show! input)))))
