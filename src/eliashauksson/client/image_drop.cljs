(ns eliashauksson.client.image-drop
  "Pasting or dropping an image into the text: it is uploaded to the media
  folder and its Markdown takes the place of a note put in meanwhile."
  (:require [clojure.string :as str]
            [eliashauksson.client.media-picker :as media-picker]
            [eliashauksson.client.text-edit :as text-edit]
            [goog.object :as gobj]))

(def ^:private max-bytes
  "The server's limit, checked first to save a pointless upload."
  (* 5 1024 1024))

(defn placeholder
  "The note that stands in for upload number `n`. It has no URL, so saving it
  by accident shows no broken image."
  [file-name n]
  (str "![Uploading " (str/replace file-name #"[\[\]()]" "") " (" n ")…]()"))

(defn replace-placeholder
  "Puts `replacement` where `note` is, keeping the selection on the same text.
  Nil if the note is no longer there."
  [value start end note replacement]
  (when-let [at (str/index-of value note)]
    (let [note-end (+ at (count note))
          shift (fn [i]
                  (cond
                    (<= i at) i
                    (>= i note-end) (+ i (- (count replacement) (count note)))
                    :else (+ at (count replacement))))]
      {:value (str (subs value 0 at) replacement (subs value note-end))
       :start (shift start)
       :end (shift end)})))

(defn failure-message
  "What to say about an upload the server didn't take. `error` is its own
  message, if it sent one."
  [status error]
  (cond
    error error
    (= 403 status) (str "Your login has expired. Your text is kept in this browser: "
                        "reload the page and sign in again.")
    (= 413 status) "The image is too large."
    :else "The upload failed."))

(defn- upload!
  "Sends `file` and calls `(done snippet error-message)`."
  [form file done]
  (let [data (js/FormData.)
        value #(some-> (.querySelector form %) .-value)
        typed (value "#slug")]
    (.append data "csrf_token" (value "[name=csrf_token]"))
    (.append data "section" (.getAttribute form "data-section"))
    (.append data "slug" (if (str/blank? typed)
                           (or (some-> (js/document.querySelector "[data-url-hint]")
                                       (.getAttribute "data-fixed-slug"))
                               "")
                           typed))
    (.append data "title" (value "#title"))
    (.append data "file" file)
    (-> (js/fetch "/admin/media/paste" #js {:method "POST" :body data})
        (.then (fn [response]
                 (-> (.json response)
                     ;; Refusals before the handler aren't JSON.
                     (.catch (fn [_] #js {}))
                     (.then (fn [body]
                              ;; By name: the release build renames properties
                              ;; it can't tell apart from its own.
                              (let [snippet (gobj/get body "snippet")]
                                (if (and (.-ok response) snippet)
                                  (done snippet nil)
                                  (done nil (failure-message
                                             (.-status response)
                                             (gobj/get body "error"))))))))))
        (.catch (fn [_] (done nil (failure-message nil nil)))))))

(defn- show-message! [element text]
  (when element
    (set! (.-textContent element) (or text ""))
    (set! (.-hidden element) (nil? text))))

(defn- change-text!
  "Swaps `note` for `replacement` without moving the writer elsewhere."
  [textarea note replacement]
  (let [focused js/document.activeElement]
    (when-let [changed (replace-placeholder (.-value textarea)
                                            (.-selectionStart textarea)
                                            (.-selectionEnd textarea)
                                            note replacement)]
      (text-edit/apply! textarea changed)
      (when (and focused (not= focused textarea))
        (.focus focused)))))

(defn- add-image! [{:keys [form textarea message pending counter]} file]
  (if (> (.-size file) max-bytes)
    (show-message! message (failure-message 413 nil))
    (let [note (placeholder (.-name file) (swap! counter inc))
          {:keys [value cursor]} (media-picker/insert-snippet
                                  (.-value textarea)
                                  (.-selectionStart textarea)
                                  (.-selectionEnd textarea)
                                  note)]
      (text-edit/apply! textarea {:value value :start cursor :end cursor})
      (swap! pending inc)
      (upload! form file (fn [snippet error]
                           (swap! pending dec)
                           (change-text! textarea note (or snippet ""))
                           (when error
                             (show-message! message error)))))))

(defn- image-files [transfer]
  (filter #(str/starts-with? (.-type %) "image/") (array-seq (.-files transfer))))

(defn- carries-files? [event]
  (some #{"Files"} (array-seq (.. event -dataTransfer -types))))

(defn init!
  "Wires up pasting and dropping. Does nothing on pages without the editor."
  []
  (let [form (js/document.getElementById "entry-form")
        textarea (js/document.getElementById "body")]
    (when (and form textarea)
      (let [message (js/document.querySelector "[data-upload-message]")
            editor {:form form :textarea textarea :message message
                    :pending (atom 0) :counter (atom 0)}
            add-all! (fn [files]
                       (show-message! message nil)
                       (run! #(add-image! editor %) files))
            highlight! #(.toggle (.-classList textarea) "is-drop-target" %)]
        (when-let [help (js/document.querySelector "[data-upload-help]")]
          (set! (.-hidden help) false))
        (.addEventListener textarea "paste"
                           (fn [event]
                             (let [data (.-clipboardData event)
                                   files (image-files data)]
                               ;; Text copied along with a picture pastes as text.
                               (when (and (seq files)
                                          (= "" (.getData data "text/plain")))
                                 (.preventDefault event)
                                 (add-all! files)))))
        (.addEventListener textarea "dragover" (fn [event]
                                                 (when (carries-files? event)
                                                   (.preventDefault event)
                                                   (highlight! true))))
        (.addEventListener textarea "dragleave" #(highlight! false))
        (.addEventListener textarea "drop"
                           (fn [event]
                             (highlight! false)
                             (when (carries-files? event)
                               ;; Else the browser leaves to show the file.
                               (.preventDefault event)
                               (if-let [files (seq (image-files (.-dataTransfer event)))]
                                 (add-all! files)
                                 (show-message! message "Only images can be uploaded.")))))
        (.addEventListener form "submit"
                           (fn [event]
                             (when (and (pos? @(:pending editor))
                                        (not= "preview" (some-> (.-submitter event) .-value)))
                               (.preventDefault event)
                               (show-message!
                                message "Wait for the upload to finish, then save."))))))))
