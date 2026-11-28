(ns eliashauksson.client.preview
  "The admin editor's live preview, rendered with the same Markdown code as the
  public pages. Without JavaScript the editor's Preview button does this job."
  (:require [clojure.string :as str]
            [eliashauksson.markdown :as markdown]))

(def debounce-ms
  "How long typing has to pause before the preview is rendered again."
  150)

(defn append!
  "Adds the DOM nodes for the Hiccup `node` to `parent`. Only what
  `markdown/render` returns is supported: strings, `[tag attributes? & children]`
  vectors and seqs of these. Strings become text nodes and nothing is parsed as
  HTML. URLs have already been checked by the renderer."
  [document parent node]
  (cond
    (string? node) (.appendChild parent (.createTextNode document node))
    (vector? node) (let [[tag & more] node
                         attributes (when (map? (first more))
                                      (first more))
                         element (.createElement document (name tag))]
                     (doseq [[k v] attributes]
                       (.setAttribute element (name k) v))
                     (run! #(append! document element %)
                           (if attributes (rest more) more))
                     (.appendChild parent element))
    (seq? node) (run! #(append! document parent %) node)
    (nil? node) nil
    :else (throw (ex-info "Unsupported Hiccup node" {:node node}))))

(defn render!
  "Replaces what is in `target` with the rendered Markdown `source`."
  [document target source]
  (.replaceChildren target)
  (append! document target (markdown/render source)))

(defn link-action
  "What a click on a preview link does. Following it here would lose the unsaved
  text, so it opens in a new tab. A link within the page leads nowhere."
  [href]
  (if (or (str/blank? href) (str/starts-with? href "#"))
    :ignore
    :open))

(defn- follow-link! [event]
  (when-let [link (.closest (.-target event) "a")]
    (.preventDefault event)
    (let [href (.getAttribute link "href")]
      (when (= :open (link-action href))
        (js/window.open href "_blank" "noopener")))))

(defn- debounced [f]
  (let [timer (atom nil)]
    (fn []
      (js/clearTimeout @timer)
      (reset! timer (js/setTimeout f debounce-ms)))))

(defn- go-live!
  "Shows the preview and hides the button it replaces."
  [panel]
  (set! (.-hidden panel) false)
  (.add (.-classList (.closest panel ".admin-page--editor")) "has-live-preview")
  (when-let [button (js/document.querySelector "[data-preview-button]")]
    (set! (.-hidden button) true)))

(defn init!
  "Wires up the preview. Does nothing on pages without the editor."
  []
  (let [textarea (js/document.getElementById "body")
        panel (js/document.querySelector "[data-preview]")
        target (js/document.querySelector "[data-preview-body]")]
    (when (and textarea panel target)
      (let [update! #(render! js/document target (.-value textarea))]
        ;; First, so that if rendering fails the Preview button stays usable.
        (update!)
        (go-live! panel)
        (.addEventListener textarea "input" (debounced update!))
        ;; Going back can restore typed text without an input event.
        (.addEventListener js/window "pageshow" update!)
        (.addEventListener target "click" follow-link!)))))
