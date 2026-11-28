(ns eliashauksson.client.unsaved
  "Keeps the editor's text from getting lost: shows when there are unsaved
  changes, warns before leaving with them, saves with Ctrl/Cmd+S and keeps a
  copy in the browser, to restore after a save that failed (an expired login,
  say). What the form holds is a map of field names to text.")

(def ^:private key-prefix "admin-backup:")

(def ^:private pending-key
  "Names the backup of the save on its way, to remove it once that worked."
  "admin-backup-pending")

(def ^:private debounce-ms 500)

(defn dirty?
  "True if the form holds something that isn't saved. `unsaved-page?` is set
  when the server sent back text it didn't save."
  [unsaved-page? server-values values]
  (or unsaved-page? (not= server-values values)))

(defn offer-backup?
  "True if a backup holds something the page doesn't show."
  [backup page-values]
  (and (some? backup)
       (not= (select-keys (get backup "values") (keys page-values)) page-values)))

(defn saved-backup?
  "True if `backup` holds just what the successful save `pending` sent."
  [backup pending]
  (and (some? backup)
       (= (get backup "values") (get pending "values"))))

(defn save-shortcut? [{:keys [key ctrl? meta? alt? shift?]}]
  (boolean (and (or ctrl? meta?) (not alt?) (not shift?)
                (contains? #{"s" "S"} key))))

;; Storage can be missing, full or throw, for example in a private window.
(defn- read-json [k]
  (try
    (some-> (.getItem js/localStorage k) js/JSON.parse js->clj)
    (catch :default _ nil)))

(defn- write-json! [k value]
  (try
    (.setItem js/localStorage k (js/JSON.stringify (clj->js value)))
    (catch :default _ nil)))

(defn- remove-item! [k]
  (try
    (.removeItem js/localStorage k)
    (catch :default _ nil)))

(defn- fields
  "The inputs whose text belongs to the entry."
  [form]
  (->> (array-seq (.-elements form))
       (filter (fn [element]
                 (and (seq (.-name element))
                      (not= "csrf_token" (.-name element))
                      (not= "BUTTON" (.-tagName element)))))))

(defn- default-value
  "What the server put into the field, whatever has been typed since."
  [element]
  (if (= "SELECT" (.-tagName element))
    (let [options (array-seq (.-options element))]
      (.-value (or (first (filter #(.-defaultSelected %) options))
                   (first options))))
    (.-defaultValue element)))

(defn- values-of [value-of form]
  (into {} (map (fn [element] [(.-name element) (value-of element)])) (fields form)))

(defn- current-values [form]
  (values-of #(.-value %) form))

(defn- forget-saved!
  "After a save that worked, removes its backup. The address loses the marker,
  so that coming back to it later can't remove a newer one."
  []
  (let [url (js/URL. js/location.href)]
    (when (= "saved" (.get (.-searchParams url) "done"))
      (when-let [pending (read-json pending-key)]
        (let [k (get pending "key")]
          (when (saved-backup? (read-json k) pending)
            (remove-item! k)))
        (remove-item! pending-key))
      (.delete (.-searchParams url) "done")
      (js/history.replaceState nil "" (str (.-pathname url) (.-search url))))))

(defn- restore! [form values]
  (doseq [element (fields form)
          :let [value (get values (.-name element))]
          :when (and value (not= value (.-value element)))]
    (set! (.-value element) value)
    ;; The preview and the address hint wait for this.
    (.dispatchEvent element (js/Event. "input" #js {:bubbles true}))))

(defn- offer!
  "Shows the banner for `backup`. `decided!` is called once one of its buttons
  was used."
  [banner form backup decided!]
  (let [button #(.querySelector banner %)
        close! (fn []
                 (set! (.-hidden banner) true)
                 (decided!))]
    (set! (.-textContent (button "[data-backup-time]"))
          (.toLocaleString (js/Date. (get backup "at"))))
    (.addEventListener (button "[data-backup-restore]") "click"
                       (fn []
                         (restore! form (get backup "values"))
                         (close!)))
    (.addEventListener (button "[data-backup-discard]") "click" close!)
    (set! (.-hidden banner) false)))

(defn init!
  "Wires up the protection. Does nothing on pages without the editor."
  []
  (when-let [form (js/document.getElementById "entry-form")]
    (forget-saved!)
    (let [backup-key (str key-prefix js/location.pathname)
          unsaved-page? (.hasAttribute form "data-unsaved")
          server-values (values-of default-value form)
          state (js/document.querySelector "[data-save-state]")
          banner (js/document.querySelector "[data-backup]")
          backup (read-json backup-key)
          ;; While a backup is on offer, nothing may overwrite it.
          offering? (atom false)
          submitting? (atom false)
          timer (atom nil)
          unsaved? #(dirty? unsaved-page? server-values (current-values form))
          back-up! (fn []
                     (js/clearTimeout @timer)
                     (when-not @offering?
                       (if (unsaved?)
                         (write-json! backup-key {"values" (current-values form)
                                                  "at" (js/Date.now)})
                         (remove-item! backup-key))))
          show-state! #(when state
                         (set! (.-hidden state) (not (unsaved?))))
          changed! (fn []
                     (show-state!)
                     (js/clearTimeout @timer)
                     (reset! timer (js/setTimeout back-up! debounce-ms)))]
      (when (and banner (offer-backup? backup (current-values form)))
        (reset! offering? true)
        (offer! banner form backup (fn []
                                     (reset! offering? false)
                                     (back-up!))))
      (show-state!)
      (.addEventListener form "input" changed!)
      (.addEventListener form "change" changed!)
      (.addEventListener form "submit"
                         (fn [event]
                           ;; Another listener, registered earlier, can hold it back.
                           (when-not (.-defaultPrevented event)
                             (reset! submitting? true)
                             ;; At once: this is the save that may fail.
                             (back-up!)
                             (when (and (not @offering?)
                                        (contains? #{"draft" "publish"}
                                                   (some-> (.-submitter event) .-value)))
                               (write-json! pending-key {"key" backup-key
                                                         "values" (current-values form)})))))
      (.addEventListener js/window "beforeunload"
                         (fn [event]
                           (when (and (not @submitting?) (unsaved?))
                             (back-up!)
                             (.preventDefault event)
                             (set! (.-returnValue event) ""))))
      (.addEventListener js/window "pageshow"
                         (fn []
                           (reset! submitting? false)
                           (show-state!)))
      (.addEventListener js/window "keydown"
                         (fn [event]
                           (when (save-shortcut? {:key (.-key event)
                                                  :ctrl? (.-ctrlKey event)
                                                  :meta? (.-metaKey event)
                                                  :alt? (.-altKey event)
                                                  :shift? (.-shiftKey event)})
                             (.preventDefault event)
                             ;; The button that keeps the entry's state.
                             (.requestSubmit form (js/document.querySelector
                                                   "button[form=entry-form]"))))))))
