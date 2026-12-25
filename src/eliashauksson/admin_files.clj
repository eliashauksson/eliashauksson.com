(ns eliashauksson.admin-files
  "The content files the admin editor reads and changes. This is the only code
  that writes to the content directory.

  A file is named by section, language and stem; paths are never built from
  anything that hasn't been checked, see `content-file`."
  (:require [clojure.java.io :as io]
            [eliashauksson.admin-entry :as admin-entry]
            [eliashauksson.entries :as entries]
            [eliashauksson.i18n :as i18n]
            [eliashauksson.log :as log])
  (:import (java.io File IOException)
           (java.nio.charset StandardCharsets)
           (java.nio.file CopyOption FileAlreadyExistsException Files LinkOption
                          OpenOption StandardCopyOption StandardOpenOption)
           (java.nio.file.attribute FileAttribute)
           (java.time Instant ZoneOffset)
           (java.time.format DateTimeFormatter)))

(defn- section-dir ^File [content-dir section lang]
  (io/file content-dir (name section) (name lang)))

(defn content-file
  "The file for these names, or nil if one of them isn't allowed. It need not
  exist. A symlink pointing out of its directory isn't allowed either."
  ^File [content-dir section lang stem]
  (when (and (some #{section} entries/sections)
             (some #{lang} i18n/languages)
             (admin-entry/valid-stem? stem))
    (let [dir (section-dir content-dir section lang)
          file (io/file dir (str stem ".md"))]
      (when (= (.getCanonicalFile dir) (.getParentFile (.getCanonicalFile file)))
        file))))

(defn- existing-file ^File [content-dir section lang stem]
  (when-let [file (content-file content-dir section lang stem)]
    (when (.isFile file)
      file)))

(defn public-slug
  "The slug the public pages give the file `stem` with this `slug` field."
  [slug stem]
  (entries/clean-slug (or (not-empty slug) stem)))

(defn- list-item [section lang ^File file]
  (try
    (let [stem (subs (.getName file) 0 (- (count (.getName file)) 3))
          {:keys [title slug date status draft]}
          (admin-entry/source->form section (slurp file :encoding "UTF-8"))
          url-slug (public-slug slug stem)]
      {:section section
       :lang lang
       :stem stem
       :file (.getName file)
       :title (or (not-empty title) (entries/title-from-slug url-slug))
       :slug url-slug
       :date date
       :status status
       :draft? draft
       :editable? (admin-entry/valid-stem? stem)})
    (catch IOException e
      (log/line "WARN Could not read content file" (str file) (ex-message e))
      nil)))

(defn list-files
  "Every file of a section in all languages, drafts included, newest first."
  [content-dir section]
  (->> (for [lang i18n/languages
             file (entries/markdown-files (section-dir content-dir section lang))]
         (list-item section lang file))
       (remove nil?)
       (sort-by (juxt :date :file) #(compare %2 %1))))

(defn read-form
  "The form for an existing file, or nil if there is none."
  [content-dir section lang stem]
  (when-let [file (existing-file content-dir section lang stem)]
    (admin-entry/source->form section (slurp file :encoding "UTF-8"))))

(defn- write! [^File file ^String source options]
  (Files/writeString (.toPath file) source StandardCharsets/UTF_8
                     (into-array OpenOption options)))

(defn create!
  "Writes a new file. False, without touching anything, if it already exists."
  [content-dir section lang stem source]
  (let [file (or (content-file content-dir section lang stem)
                 (throw (ex-info "Not an allowed content file"
                                 {:section section :lang lang :stem stem})))]
    (Files/createDirectories (.toPath (.getParentFile file))
                             (into-array FileAttribute []))
    (try
      ;; Checks and creates in one step, so nothing is ever overwritten.
      (write! file source [StandardOpenOption/CREATE_NEW StandardOpenOption/WRITE])
      true
      (catch FileAlreadyExistsException _
        false))))

(defn save!
  "Replaces an existing file. False if there is none: saving never creates one.

  The new text goes into a temporary file that then takes the old one's place,
  so a crash can't leave half a file. Its name doesn't end in `.md`, so no
  reader lists it."
  [content-dir section lang stem source]
  (if-let [file (existing-file content-dir section lang stem)]
    (let [target (.toPath file)
          temp (.toPath (io/file (.getParentFile file) (str "." (.getName file) ".tmp")))]
      (try
        (write! (.toFile temp) source [])
        ;; The replacement must stay as readable as the original was.
        (Files/setPosixFilePermissions
         temp (Files/getPosixFilePermissions target (into-array LinkOption [])))
        (Files/move temp target (into-array CopyOption [StandardCopyOption/ATOMIC_MOVE
                                                        StandardCopyOption/REPLACE_EXISTING]))
        true
        (finally
          (Files/deleteIfExists temp))))
    false))

(def ^:private trash-stamp
  (.withZone (DateTimeFormatter/ofPattern "yyyyMMddHHmmssSSS") ZoneOffset/UTC))

(defn trash!
  "Moves a file to `.trash/<section>/<lang>/`, which the site doesn't read.
  False if there is no such file."
  [content-dir section lang stem now-ms]
  (if-let [file (existing-file content-dir section lang stem)]
    (let [trash (io/file content-dir ".trash" (name section) (name lang))
          trashed-name (str (.format ^DateTimeFormatter trash-stamp
                                     (Instant/ofEpochMilli now-ms))
                            "-" (.getName file))]
      (Files/createDirectories (.toPath trash) (into-array FileAttribute []))
      (Files/move (.toPath file) (.toPath (io/file trash trashed-name))
                  (into-array CopyOption []))
      true)
    false))
