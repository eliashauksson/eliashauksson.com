(ns eliashauksson.client.editor-mode
  "The editor's two modes: writing, with the details beside the text, and
  split, with the live preview there. The choice is remembered.")

(def ^:private storage-key "admin-editor-mode")

(defn parse-mode
  "The mode a stored value stands for. Writing is the default."
  [stored]
  (if (= "split" stored) "split" "write"))

(defn next-mode [mode]
  (if (= "split" mode) "write" "split"))

;; Storage can be missing or throw, for example in a private window.
(defn- load-mode []
  (parse-mode (try
                (.getItem js/localStorage storage-key)
                (catch :default _ nil))))

(defn- store-mode! [mode]
  (try
    (.setItem js/localStorage storage-key mode)
    (catch :default _ nil)))

(defn- apply-mode! [page toggle details mode]
  (let [split? (= "split" mode)
        classes (.-classList page)]
    (.toggle classes "editor-mode--split" split?)
    (.toggle classes "editor-mode--write" (not split?))
    (.setAttribute toggle "aria-pressed" (str split?))
    ;; Folded away to leave room for the text and its preview.
    (set! (.-open details) (not split?))))

(defn init!
  "Wires up the toggle. Does nothing on pages without one."
  []
  (let [page (js/document.querySelector ".admin-page--editor")
        toggle (js/document.querySelector "[data-preview-toggle]")
        details (js/document.querySelector "[data-details]")]
    (when (and page toggle details)
      (let [mode (atom (load-mode))]
        (apply-mode! page toggle details @mode)
        (set! (.-hidden toggle) false)
        (.addEventListener toggle "click"
                           (fn []
                             (apply-mode! page toggle details (swap! mode next-mode))
                             (store-mode! @mode)))
        ;; A browser can't point at an invalid field inside closed details and
        ;; would just not submit. `invalid` doesn't bubble, hence capture.
        (.addEventListener details "invalid" #(set! (.-open details) true) true)))))
