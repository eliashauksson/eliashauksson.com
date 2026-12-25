(ns eliashauksson.client.text-edit
  "Writing helpers for the Markdown textarea. An edit is a pure function of the
  text and the selection from `start` to `end`, and returns the new `:value`
  and selection."
  (:require [clojure.string :as str]))

(defn- result [value start end]
  {:value value :start start :end end})

(defn- marked?
  "True if the selection already has `marker` on both sides."
  [value start end marker]
  (let [before (subs value 0 start)
        after (subs value end)]
    (and (str/ends-with? before marker)
         (str/starts-with? after marker)
         ;; One star of a bold pair isn't an italic one.
         (not (and (= "*" marker)
                   (str/ends-with? before "**")
                   (not (str/ends-with? before "***")))))))

(defn toggle-wrap
  "Puts `marker` around the selection, or takes it away if it is there."
  [value start end marker]
  (let [n (count marker)
        selected (subs value start end)]
    (if (marked? value start end marker)
      (result (str (subs value 0 (- start n)) selected (subs value (+ end n)))
              (- start n) (- end n))
      (result (str (subs value 0 start) marker selected marker (subs value end))
              (+ start n) (+ end n)))))

(defn insert-link
  "Makes the selection a link's text and selects the URL to type over."
  [value start end]
  (let [url-start (+ start (- end start) 3)]
    (result (str (subs value 0 start) "[" (subs value start end) "](url)" (subs value end))
            url-start (+ url-start 3))))

(defn- web-url? [s]
  (boolean (re-matches #"(?i)(https?://|mailto:)\S+" s)))

(defn paste-link
  "What pasting `pasted` over a selection does if it is a URL: the selection
  links to it. Nil if the paste should happen as usual."
  [value start end pasted]
  (let [url (str/trim pasted)
        selected (subs value start end)]
    (when (and (web-url? url)
               (not (str/blank? selected))
               (not (str/includes? selected "\n"))
               (not (web-url? (str/trim selected))))
      (let [;; A parenthesis would end the link early.
            safe (-> url (str/replace "(" "%28") (str/replace ")" "%29"))
            link (str "[" selected "](" safe ")")
            cursor (+ start (count link))]
        (result (str (subs value 0 start) link (subs value end)) cursor cursor)))))

(defn- in-code-block? [text-before]
  (odd? (count (filter #(str/starts-with? (str/trim %) "```")
                       (str/split-lines text-before)))))

(defn continue-list
  "What Enter does in a list item: starts the next one, or ends the list if
  this one is empty. Nil if Enter should work as usual."
  [value start end]
  (let [line-start (inc (or (str/last-index-of (subs value 0 start) "\n") -1))
        line (subs value line-start start)
        [_ marker content] (re-matches #"(\s*[-*] )(.*)" line)
        rest-of-line (first (str/split (subs value end) #"\n" 2))]
    (when (and marker
               (= start end)
               (not (in-code-block? (subs value 0 line-start))))
      (if (and (str/blank? content) (str/blank? rest-of-line))
        (result (str (subs value 0 line-start) (subs value end)) line-start line-start)
        (let [inserted (str "\n" marker)
              cursor (+ start (count inserted))]
          (result (str (subs value 0 start) inserted (subs value end)) cursor cursor))))))

(def ^:private words-per-minute 200)

(defn text-stats
  "The words in the Markdown `source`, without link targets and marks, and the
  minutes reading them takes."
  [source]
  (let [words (->> (str/split (str/replace source #"\]\([^)]*\)" "]") #"\s+")
                   ;; Something other than marks and punctuation.
                   (filter #(re-find #"[^\s#*_`>!\[\]().,:;\"'|\-]" %))
                   count)]
    {:words words
     :minutes (js/Math.ceil (/ words words-per-minute))}))

(defn stats-label [{:keys [words minutes]}]
  (str words (if (= 1 words) " word" " words")
       (when (pos? words)
         (str " · " minutes " min read"))))

(defn- half-pair?
  "True if cutting `s` at `i` would split a character made of two."
  [s i]
  (and (< 0 i (count s))
       (<= 0xD800 (.charCodeAt s (dec i)) 0xDBFF)))

(defn replacement
  "The smallest single replacement that turns `old` into `new`: `:text` goes
  in place of `old` from `:from` to `:to`."
  [old new]
  (let [shortest (min (count old) (count new))
        prefix (loop [i 0]
                 (if (and (< i shortest) (= (nth old i) (nth new i)))
                   (recur (inc i))
                   i))
        prefix (if (half-pair? old prefix) (dec prefix) prefix)
        suffix (loop [i 0]
                 (if (and (< i (- shortest prefix))
                          (= (nth old (- (count old) i 1)) (nth new (- (count new) i 1))))
                   (recur (inc i))
                   i))
        suffix (if (half-pair? old (- (count old) suffix)) (dec suffix) suffix)]
    {:from prefix
     :to (- (count old) suffix)
     :text (subs new prefix (- (count new) suffix))}))

(defn apply!
  "Puts an edit's result into the textarea."
  [textarea {:keys [value start end]}]
  (let [{:keys [from to text]} (replacement (.-value textarea) value)]
    (.focus textarea)
    (.setSelectionRange textarea from to)
    ;; Deprecated, but the only way that keeps the browser's undo working.
    (when-not (and (js/document.execCommand (if (= "" text) "delete" "insertText")
                                            false text)
                   (= value (.-value textarea)))
      (set! (.-value textarea) value)
      ;; The preview and the unsaved check wait for this.
      (.dispatchEvent textarea (js/Event. "input" #js {:bubbles true})))
    (.setSelectionRange textarea start end)))

(defn- shortcut
  "The edit for a key press with Ctrl or Command, or nil."
  [key]
  (case key
    ("b" "B") #(toggle-wrap %1 %2 %3 "**")
    ("i" "I") #(toggle-wrap %1 %2 %3 "*")
    ("k" "K") insert-link
    nil))

(defn on-selection
  "What `(edit value start end)` returns for the textarea's text and selection."
  [textarea edit]
  (edit (.-value textarea) (.-selectionStart textarea) (.-selectionEnd textarea)))

(defn- key-down! [textarea event]
  (let [command? (or (.-ctrlKey event) (.-metaKey event))
        plain? (not (or command? (.-altKey event) (.-shiftKey event)
                        ;; Enter also confirms input method suggestions.
                        (.-isComposing event)))
        edit (cond
               (and command? (not (.-altKey event)) (not (.-shiftKey event)))
               (shortcut (.-key event))

               (and plain? (= "Enter" (.-key event)))
               continue-list)]
    (when-let [changed (and edit (on-selection textarea edit))]
      (.preventDefault event)
      (apply! textarea changed))))

(defn- paste! [textarea event]
  (let [pasted (.getData (.-clipboardData event) "text/plain")]
    (when-let [changed (on-selection textarea #(paste-link %1 %2 %3 pasted))]
      (.preventDefault event)
      (apply! textarea changed))))

(defn- grow!
  "Makes the textarea as tall as its text. It never shrinks, which would make
  the page jump."
  [textarea]
  (when (> (.-scrollHeight textarea) (.-clientHeight textarea))
    (set! (.. textarea -style -height) (str (+ 2 (.-scrollHeight textarea)) "px"))))

(defn init!
  "Wires up the helpers. Does nothing on pages without the editor."
  []
  (when-let [textarea (js/document.getElementById "body")]
    (let [stats (js/document.querySelector "[data-text-stats]")
          ;; A paste event doesn't say whether Shift was held.
          shift? (atom false)
          ;; The stylesheet does the growing where the browser can.
          grow? (not (and (exists? js/CSS) (.supports js/CSS "field-sizing" "content")))
          update! (fn []
                    (when stats
                      (set! (.-textContent stats)
                            (stats-label (text-stats (.-value textarea)))))
                    (when grow?
                      (grow! textarea)))]
      (.addEventListener textarea "keydown" (fn [event]
                                              (reset! shift? (.-shiftKey event))
                                              (key-down! textarea event)))
      (.addEventListener textarea "keyup" #(reset! shift? (.-shiftKey %)))
      (.addEventListener textarea "paste" #(when-not @shift?
                                             (paste! textarea %)))
      (.addEventListener textarea "input" update!)
      (update!))))
