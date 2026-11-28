(ns eliashauksson.admin-media-files-test
  (:require [clojure.java.io :as io]
            [clojure.test :refer [deftest is use-fixtures]]
            [eliashauksson.admin-media-files :as files]
            [eliashauksson.temp-dir :as temp-dir]
            [eliashauksson.test-images :as images])
  (:import (java.nio.file Files)
           (java.nio.file.attribute FileAttribute)))

(def ^:dynamic *static* nil)
(def ^:dynamic *content* nil)
(def ^:dynamic *outside* nil)

(use-fixtures :each
  (fn [run]
    (let [dirs (repeatedly 3 temp-dir/create)
          [static content outside] (doall dirs)]
      (try
        (binding [*static* (str static)
                  *content* (str content)
                  *outside* (str outside)]
          (run))
        ;; The static directory first: deleting must not follow its symlinks.
        (finally
          (doseq [dir [static content outside]]
            (doseq [file (.listFiles (io/file dir "img" "projects"))
                    :when (Files/isSymbolicLink (.toPath file))]
              (io/delete-file file))
            (temp-dir/delete! dir)))))))

(defn- put! [root path]
  (let [file (io/file root path)]
    (io/make-parents file)
    (io/copy images/png file)
    file))

(defn- link! [path target]
  (io/make-parents path)
  (Files/createSymbolicLink (.toPath (io/file path)) (.toPath (io/file target))
                            (into-array FileAttribute [])))

(defn- listed []
  (map :path (files/list-images *static*)))

(deftest a-missing-image-directory-has-no-images
  (is (empty? (listed))))

(deftest lists-valid-images-in-order
  (run! #(put! *static* %)
        ["img/logbook/trip/b.jpg" "img/projects/z/a.png" "img/projects/a/b.png"
         "img/projects/a/a.png" "img/projects/a/x.svg" "img/projects/a/Upper.png"
         "img/projects/a/sub.png/c.png" "img/projects/Bad_Folder/a.png"
         "img/other/a/a.png" "img/projects/loose.png"])
  (is (= ["/static/img/projects/a/a.png" "/static/img/projects/a/b.png"
          "/static/img/projects/z/a.png" "/static/img/logbook/trip/b.jpg"]
         (listed)))
  (is (= "![alt text](/static/img/projects/a/a.png)"
         (:snippet (first (files/list-images *static*))))))

(deftest symlinks-leading-out-are-refused
  (put! *outside* "secret.png")
  (put! *static* "img/projects/real/a.png")
  (link! (str *static* "/img/projects/linked") *outside*)
  (link! (str *static* "/img/projects/real/linked.png")
         (str *outside* "/secret.png"))
  (is (= ["/static/img/projects/real/a.png"] (listed)))
  (is (nil? (files/image-file *static* :projects "linked" "secret.png")))
  (is (nil? (files/image-file *static* :projects "real" "linked.png")))
  (is (thrown? clojure.lang.ExceptionInfo
               (files/upload! *static* :projects "linked" "new.png" images/png)))
  (is (= :missing (files/rename! *static* :projects "linked" "secret.png" "x.png")))
  (is (= :exists (files/rename! *static* :projects "real" "a.png" "linked.png")))
  (is (false? (files/trash! *static* *content* :projects "linked" "secret.png" 0)))
  (is (= #{"secret.png"} (temp-dir/paths *outside*))))

(deftest unchecked-names-give-no-file
  (doseq [[section folder file-name] [[:other "a" "a.png"] [:projects ".." "a.png"]
                                      [:projects "a" "../a.png"] [:projects "a" "a.svg"]]]
    (is (nil? (files/image-file *static* section folder file-name)))))

(deftest uploading-never-overwrites
  (is (= "a.png" (files/upload! *static* :projects "x" "a.png" images/png)))
  (is (= "a-2.png" (files/upload! *static* :projects "x" "a.png" images/gif)))
  (is (= "a-3.png" (files/upload! *static* :projects "x" "a.png" images/gif)))
  (is (= (seq images/png)
         (seq (Files/readAllBytes (.toPath (io/file *static* "img/projects/x/a.png")))))))

(deftest renaming
  (put! *static* "img/projects/x/a.png")
  (put! *static* "img/projects/x/taken.png")
  (is (= :exists (files/rename! *static* :projects "x" "a.png" "taken.png")))
  (is (= :missing (files/rename! *static* :projects "x" "none.png" "b.png")))
  (is (= :renamed (files/rename! *static* :projects "x" "a.png" "b.png")))
  (is (= #{"img/projects/x/b.png" "img/projects/x/taken.png"}
         (temp-dir/paths *static*))))

(deftest trashed-images-leave-the-static-directory
  (put! *static* "img/logbook/trip/a.png")
  (is (true? (files/trash! *static* *content* :logbook "trip" "a.png" 1772600767008)))
  (is (empty? (temp-dir/paths *static*)))
  (is (= #{".trash/media/logbook/trip/20260304050607008-a.png"}
         (temp-dir/paths *content*)))
  (is (false? (files/trash! *static* *content* :logbook "trip" "a.png" 0))))
