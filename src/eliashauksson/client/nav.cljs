(ns eliashauksson.client.nav
  "Mobile navbar toggle (hamburger menu).")

(defn toggled-expanded
  "Given the current aria-expanded attribute value, returns the new open state."
  [aria-expanded]
  (not= "true" aria-expanded))

(defn- set-expanded! [navbar toggle expanded?]
  (.toggle (.-classList navbar) "is-open" expanded?)
  (.setAttribute toggle "aria-expanded" (str expanded?)))

(defn init!
  "Wires up the toggle. Does nothing on pages without a navbar."
  []
  (let [navbar (js/document.querySelector ".navbar")
        toggle (js/document.querySelector ".nav-toggle")
        links (js/document.getElementById "site-nav-links")]
    (when (and navbar toggle links)
      (.addEventListener toggle "click"
                         #(set-expanded! navbar toggle
                                         (toggled-expanded (.getAttribute toggle "aria-expanded"))))
      ;; Close the menu after following a link, so it isn't open on the next page view.
      (.addEventListener links "click"
                         (fn [event]
                           (when (.closest (.-target event) "a")
                             (set-expanded! navbar toggle false)))))))
