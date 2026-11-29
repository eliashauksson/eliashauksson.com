(ns eliashauksson.admin-media-files
  "The images the media manager lists and changes, under `<static-dir>/img/`.
  This is the only code that writes there.

  An image is named by section, folder and file name; paths are never built from
  anything that hasn't been checked, see `image-file`."
  (:require [clojure.java.io :as io]
            [eliashauksson.admin-image :as image]
            [eliashauksson.entries :as entries]
            [eliashauksson.image-metadata :as metadata])
  (:import (java.io File IOException)
           (java.nio.file CopyOption FileAlreadyExistsException Files OpenOption
                          StandardOpenOption)
           (java.nio.file.attribute FileAttribute)
           (java.time Instant ZoneOffset)
           (java.time.format DateTimeFormatter)))

(def ^:private max-name-attempts 100)

(defn- image-root ^File [static-dir]
  (io/file static-dir "img"))

(defn- image-dir
  "The directory for these names, or nil if one of them isn't allowed or a
  symlink leads out of the image directory. It need not exist."
  ^File [static-dir section folder]
  (when (and (some #{section} entries/sections)
             (image/valid-folder? folder))
    (let [dir (io/file (image-root static-dir) (name section) folder)]
      (when (.startsWith (.toPath (.getCanonicalFile dir))
                         (.toPath (.getCanonicalFile (image-root static-dir))))
        dir))))

(defn image-file
  "The file for these names, or nil if one of them isn't allowed. It need not
  exist. A symlink pointing out of its directory isn't allowed either."
  ^File [static-dir section folder file-name]
  (when (image/valid-name? file-name)
    (when-let [dir (image-dir static-dir section folder)]
      (let [file (io/file dir file-name)]
        (when (= (.getCanonicalFile dir) (.getParentFile (.getCanonicalFile file)))
          file)))))

(defn existing-image
  "Like `image-file`, but nil unless the file is there."
  ^File [static-dir section folder file-name]
  (when-let [file (image-file static-dir section folder file-name)]
    (when (.isFile file)
      file)))

(defn describe
  "What the pages need to know about an image."
  [section folder file-name]
  (let [path (image/public-path section folder file-name)]
    {:section section
     :folder folder
     :name file-name
     :path path
     :snippet (image/snippet path)}))

(defn- child-names [^File dir]
  (sort (map (fn [^File file] (.getName file)) (.listFiles dir))))

(defn list-images
  "All images, by section, folder and name. A missing directory has none."
  [static-dir]
  (for [section entries/sections
        folder (child-names (io/file (image-root static-dir) (name section)))
        file-name (child-names (io/file (image-root static-dir) (name section) folder))
        :when (existing-image static-dir section folder file-name)]
    (describe section folder file-name)))

(defn- create-new!
  "Writes `content` to a file that must not exist yet. False, without touching
  anything, if it does."
  [^File file ^bytes content]
  (let [path (.toPath file)]
    (try
      ;; Checks and creates in one step, so nothing is ever overwritten.
      (let [out (Files/newOutputStream
                 path (into-array OpenOption [StandardOpenOption/CREATE_NEW
                                              StandardOpenOption/WRITE]))]
        (try
          (with-open [out out]
            (.write out content))
          true
          (catch IOException e
            ;; Half an image must not stay published.
            (Files/deleteIfExists path)
            (throw e))))
      (catch FileAlreadyExistsException _
        false))))

(defn upload!
  "Saves a new image under `file-name`, or `name-2` and so on if that is taken,
  without its metadata: everything saved here is public. Returns the name used,
  or nil if there is no free one."
  [static-dir section folder file-name content]
  (let [dir (when (image-file static-dir section folder file-name)
              (image-dir static-dir section folder))
        clean (metadata/strip content)]
    (when-not (and dir clean)
      (throw (ex-info "Not an allowed image file"
                      {:section section :folder folder :name file-name})))
    (Files/createDirectories (.toPath dir) (into-array FileAttribute []))
    (some (fn [candidate]
            (when (create-new! (io/file dir candidate) clean)
              candidate))
          (cons file-name
                (map #(image/numbered-name file-name %)
                     (range 2 (inc max-name-attempts)))))))

(defn- move! [^File source ^File target]
  ;; Without REPLACE_EXISTING, so an existing target is an error.
  (Files/move (.toPath source) (.toPath target) (into-array CopyOption [])))

(defn rename!
  "Renames an image within its folder: :renamed, :missing if there is no such
  image, or :exists if the new name is taken."
  [static-dir section folder file-name new-name]
  (if-let [source (existing-image static-dir section folder file-name)]
    (if-let [target (image-file static-dir section folder new-name)]
      (try
        (move! source target)
        :renamed
        (catch FileAlreadyExistsException _
          :exists))
      ;; A valid name that isn't allowed is a symlink leading out.
      :exists)
    :missing))

(def ^:private trash-stamp
  (.withZone (DateTimeFormatter/ofPattern "yyyyMMddHHmmssSSS") ZoneOffset/UTC))

(defn trash!
  "Moves an image to `<content-dir>/.trash/media/`. That is outside the static
  directory, where everything is public. False if there is no such image."
  [static-dir content-dir section folder file-name now-ms]
  (if-let [file (existing-image static-dir section folder file-name)]
    (let [trash (io/file content-dir ".trash" "media" (name section) folder)
          trashed-name (str (.format ^DateTimeFormatter trash-stamp
                                     (Instant/ofEpochMilli now-ms))
                            "-" file-name)]
      (Files/createDirectories (.toPath trash) (into-array FileAttribute []))
      (move! file (io/file trash trashed-name))
      true)
    false))
