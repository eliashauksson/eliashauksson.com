(ns eliashauksson.temp-dir
  "Throwaway directories for tests that write files."
  (:require [clojure.java.io :as io])
  (:import (java.io File)
           (java.nio.file Files)
           (java.nio.file.attribute FileAttribute)))

(defn create
  "A new directory, holding a copy of `source` if one is given."
  (^File []
   (.toFile (Files/createTempDirectory "site-test" (into-array FileAttribute []))))
  (^File [source]
   (let [target (create)
         root (.toPath (io/file source))]
     (doseq [^File file (file-seq (io/file source))
             :when (.isFile file)]
       (let [copy (io/file target (str (.relativize root (.toPath file))))]
         (io/make-parents copy)
         (io/copy file copy)))
     target)))

(defn delete! [dir]
  (run! io/delete-file (reverse (file-seq (io/file dir)))))

(defn paths
  "The relative paths of all files under `dir`."
  [dir]
  (let [root (.toPath (io/file dir))]
    (set (for [^File file (file-seq (io/file dir))
               :when (.isFile file)]
           (str (.relativize root (.toPath file)))))))
