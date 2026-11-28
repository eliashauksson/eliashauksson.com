(ns eliashauksson.admin-files-test
  (:require [clojure.java.io :as io]
            [clojure.test :refer [deftest is use-fixtures]]
            [eliashauksson.admin-files :as files]
            [eliashauksson.entries :as entries]
            [eliashauksson.temp-dir :as temp-dir])
  (:import (java.nio.file Files LinkOption)
           (java.nio.file.attribute FileAttribute PosixFilePermissions)))

(def ^:dynamic *dir* nil)

(use-fixtures :each (fn [run]
                      (binding [*dir* (str (temp-dir/create))]
                        (try (run)
                             (finally (temp-dir/delete! *dir*))))))

(defn- source [title & [extra]]
  (str "---\ntitle: " title "\ndate: 2026-01-01\n" extra "---\n\nBody\n"))

(deftest creating-never-overwrites
  (is (true? (files/create! *dir* :projects :de "a" (source "One"))))
  (is (false? (files/create! *dir* :projects :de "a" (source "Two"))))
  (is (= "One" (:title (files/read-form *dir* :projects :de "a"))))
  (is (= #{"projects/de/a.md"} (temp-dir/paths *dir*))))

(deftest lists-drafts-and-every-language
  (files/create! *dir* :projects :en "old" "---\ntitle: Old\ndate: 2025-01-01\n---\n")
  (files/create! *dir* :projects :de "new" (source "New" "draft: yes\n"))
  (spit (io/file *dir* "projects/en/Odd Name.md") "no frontmatter")
  (let [listed (files/list-files *dir* :projects)]
    (is (= ["new.md" "old.md" "Odd Name.md"] (map :file listed)))
    (is (= [true false false] (map :draft? listed)))
    (is (= [true true false] (map :editable? listed)))
    (is (= "odd-name" (:slug (last listed)))))
  (is (= [] (files/list-files *dir* :logbook))))

(deftest saving-replaces-the-file-and-keeps-its-permissions
  (files/create! *dir* :projects :en "a" (source "One"))
  (let [path (.toPath (io/file *dir* "projects/en/a.md"))
        permissions (PosixFilePermissions/fromString "rw-rw----")]
    (Files/setPosixFilePermissions path permissions)
    (is (true? (files/save! *dir* :projects :en "a" (source "Two"))))
    (is (= "Two" (:title (files/read-form *dir* :projects :en "a"))))
    (is (= permissions (Files/getPosixFilePermissions path (into-array LinkOption []))))
    (is (= #{"projects/en/a.md"} (temp-dir/paths *dir*)))))

(deftest saving-never-creates-a-file
  (is (false? (files/save! *dir* :projects :en "gone" (source "One"))))
  (is (= #{} (temp-dir/paths *dir*))))

(deftest trashed-files-disappear-from-the-site
  (files/create! *dir* :projects :en "a" (source "One"))
  (is (true? (files/trash! *dir* :projects :en "a" 0)))
  (is (= #{".trash/projects/en/19700101000000000-a.md"} (temp-dir/paths *dir*)))
  (is (empty? (entries/list-entries *dir* :projects :en)))
  (is (false? (files/trash! *dir* :projects :en "a" 1))))

(deftest other-names-reach-no-file
  (spit (io/file *dir* "secret.md") (source "Secret"))
  (doseq [[section lang stem] [[:projects :en "../../secret"]
                               [:projects :en ".."]
                               [:projects :en ".hidden"]
                               [:projects :en "a/b"]
                               [:projects :fr "a"]
                               [:other :en "a"]]]
    (is (nil? (files/content-file *dir* section lang stem)) (pr-str section lang stem))
    (is (nil? (files/read-form *dir* section lang stem)))
    (is (false? (files/save! *dir* section lang stem "x")))
    (is (false? (files/trash! *dir* section lang stem 0)))))

(deftest a-link-out-of-the-directory-is-not-opened
  (let [outside (io/file *dir* "secret.md")
        link (io/file *dir* "projects/en/link.md")]
    (spit outside (source "Secret"))
    (io/make-parents link)
    (Files/createSymbolicLink (.toPath link) (.toPath (.getAbsoluteFile outside))
                              (into-array FileAttribute []))
    (is (nil? (files/read-form *dir* :projects :en "link")))
    (is (false? (files/save! *dir* :projects :en "link" "x")))))
