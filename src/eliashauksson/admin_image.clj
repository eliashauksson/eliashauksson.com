(ns eliashauksson.admin-image
  "The media manager's rules for image names, folders and contents. Everything
  here is pure."
  (:require [clojure.string :as str]
            [eliashauksson.entries :as entries]
            [eliashauksson.image-metadata :as metadata]
            [eliashauksson.slug :as slug])
  (:import (java.text Normalizer Normalizer$Form)
           (java.util Arrays Locale)))

(def max-upload-bytes (* 5 1024 1024))

(def extensions
  "No SVG: opened in a browser, it can run scripts."
  ["jpg" "jpeg" "png" "webp" "gif"])

(def folder-pattern
  "A folder name, as a regular expression that HTML's `pattern` also takes."
  "[a-z0-9]+(-[a-z0-9]+)*")

(def ^:private folder-regex (re-pattern folder-pattern))

(def ^:private name-regex
  (re-pattern (str "[a-z0-9][a-z0-9_.-]*\\.(" (str/join "|" extensions) ")")))

(def ^:private max-folder-chars 80)

(def ^:private max-name-chars
  "Leaves file systems room for the time stamp a trashed file gets."
  200)

(def ^:private max-upload-name-chars
  "Leaves room for the number a taken name gets."
  190)

(defn parse-section [s]
  (some #(when (= s (name %)) %) entries/sections))

(defn valid-folder? [folder]
  (boolean (and (string? folder)
                (<= (count folder) max-folder-chars)
                (re-matches folder-regex folder))))

(defn valid-name?
  "The one rule for images that are listed, uploaded or renamed to."
  [file-name]
  (boolean (and (string? file-name)
                (<= (count file-name) max-name-chars)
                (re-matches name-regex file-name))))

(defn- split-extension
  "`a.b.png` → [\"a.b\" \".png\"]. Without a dot the extension is empty."
  [file-name]
  (let [dot (or (str/last-index-of file-name ".") (count file-name))]
    [(subs file-name 0 dot) (subs file-name dot)]))

(defn extension [file-name]
  (second (split-extension file-name)))

(defn clean-upload-name
  "A safe file name made from the one the browser sent, which may hold a path or
  anything else. The result still has to pass `valid-name?`."
  [client-name]
  (let [base (or (last (str/split client-name #"[/\\]+")) "")
        ;; Splits `ü` into `u` and an accent, which is then dropped.
        plain (-> (Normalizer/normalize base Normalizer$Form/NFKD)
                  (str/replace #"\p{M}" ""))
        cleaned (-> (.toLowerCase ^String plain Locale/ROOT)
                    (str/replace #"[^a-z0-9_.-]+" "-")
                    (str/replace #"^[_.-]+" ""))
        [stem ext] (split-extension cleaned)
        room (max 0 (- max-upload-name-chars (count ext)))]
    (str (subs stem 0 (min room (count stem))) ext)))

(defn paste-folder
  "The folder for an image put into an entry's text: named after its slug, else
  its title."
  [slug title]
  (or (not-empty (slug/slugify (or slug "")))
      (not-empty (slug/slugify (or title "")))
      "uploads"))

(defn numbered-name
  "`a.png`, 2 → `a-2.png`."
  [file-name n]
  (let [[stem ext] (split-extension file-name)]
    (str stem "-" n ext)))

(defn- bytes-at?
  "True if `content` holds the byte values `expected` from `offset` on."
  [^bytes content offset expected]
  (let [end (+ offset (count expected))]
    (and (<= end (alength content))
         (Arrays/equals (Arrays/copyOfRange content (int offset) (int end))
                        (byte-array (map unchecked-byte expected))))))

(defn- ascii [s]
  (map int s))

(defn image-type
  "What the first bytes say the content is: :jpeg, :png, :gif, :webp or nil."
  [content]
  (cond
    (bytes-at? content 0 [0xFF 0xD8 0xFF]) :jpeg
    (bytes-at? content 0 [0x89 0x50 0x4E 0x47 0x0D 0x0A 0x1A 0x0A]) :png
    (or (bytes-at? content 0 (ascii "GIF87a"))
        (bytes-at? content 0 (ascii "GIF89a"))) :gif
    (and (bytes-at? content 0 (ascii "RIFF"))
         (bytes-at? content 8 (ascii "WEBP"))) :webp))

(def ^:private extension-types
  {".jpg" :jpeg ".jpeg" :jpeg ".png" :png ".webp" :webp ".gif" :gif})

(defn type-matches-name? [content file-name]
  (let [expected (extension-types (extension file-name))]
    (and (some? expected) (= expected (image-type content)))))

(defn public-path [section folder file-name]
  (str "/static/img/" (name section) "/" folder "/" file-name))

(defn snippet
  "The Markdown that shows the image at `path`."
  [path]
  (str "![alt text](" path ")"))

(defn parse-public-path
  "The `{:section :folder :name}` of an image's public path, or nil if it isn't
  one."
  [path]
  (when-let [[_ section folder file-name]
             (and (string? path)
                  (re-matches #"/static/img/([^/]+)/([^/]+)/([^/]+)" path))]
    (when-let [section (parse-section section)]
      (when (and (valid-folder? folder) (valid-name? file-name))
        {:section section :folder folder :name file-name}))))

(defn paste-name
  "The name for a pasted or dropped image. Browsers call every pasted picture
  `image.<ext>`, which says nothing, so `date` goes there instead."
  [file-name date]
  (let [[stem ext] (split-extension file-name)]
    (if (= "image" stem)
      (str date "-pasted" ext)
      file-name)))

(def messages
  {:section "Choose a valid media section."
   :folder "Use a lowercase folder name with letters, numbers, and hyphens only."
   :no-file "Choose an image to upload."
   :name "Use a safe image filename with an allowed extension."
   :empty "The file is empty."
   :size "The image is too large."
   :content "The file's content doesn't match its extension."
   :broken "The image is damaged or incomplete."
   :missing "Image not found."
   :extension "Keep the file extension."
   :same-name "Choose a different filename."
   :taken "An image with that filename already exists."})

(defn upload-error
  "Why an upload is refused, or nil. `section` and `folder` are what was posted.
  `file` is the posted `file` field: only a single uploaded file counts."
  [section folder file]
  (let [{client-name :filename content :bytes} (when (map? file) file)
        file-name (some-> client-name clean-upload-name)]
    (some-> (cond
              (not (parse-section section)) :section
              (not (valid-folder? folder)) :folder
              (or (str/blank? client-name) (nil? content)) :no-file
              (not (valid-name? file-name)) :name
              (zero? (alength ^bytes content)) :empty
              (> (alength ^bytes content) max-upload-bytes) :size
              (not (type-matches-name? content file-name)) :content
              (not (metadata/strip content)) :broken)
            messages)))

(defn rename-error
  "Why an image can't be given `new-name`, or nil."
  [old-name new-name]
  (some-> (cond
            (not (valid-name? new-name)) :name
            (not= (extension old-name) (extension new-name)) :extension
            (= old-name new-name) :same-name)
          messages))
