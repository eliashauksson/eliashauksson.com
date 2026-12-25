(ns eliashauksson.slug
  "The rule for new slugs and image folders (`pattern`), and making a slug from
  an entry's title, on the server and in the editor. Stricter than
  `entries/clean-slug`, which reads the names existing files and URLs already
  have."
  (:require [clojure.string :as str])
  #?(:clj (:import (java.text Normalizer Normalizer$Form))))

(def max-chars
  "Keeps file names made from a slug within what file systems accept."
  80)

(def pattern
  "A slug or image folder, as a regular expression that HTML's `pattern` also
  takes. Check the length first: a very long match would overflow Java's
  stack."
  "[a-z0-9]+(-[a-z0-9]+)*")

(def ^:private spelled-out
  "Letters that don't split into a plain one and an accent."
  {"ß" "ss" "æ" "ae" "œ" "oe" "ø" "o" "ð" "d" "þ" "th" "đ" "d" "ł" "l"})

(defn- without-accents [s]
  ;; Splits `ü` into `u` and an accent, which is then dropped.
  (-> #?(:clj (Normalizer/normalize s Normalizer$Form/NFKD)
         :cljs (.normalize s "NFKD"))
      (str/replace #"[̀-ͯ]" "")))

(defn- trim-hyphens [s]
  (str/replace s #"^-+|-+$" ""))

(defn slugify
  "`Über uns!` → `uber-uns`. May return \"\"."
  [s]
  (let [slug (-> (str/lower-case s)
                 (str/replace #"[ßæœøðþđł]" spelled-out)
                 without-accents
                 (str/replace #"[^a-z0-9]+" "-")
                 trim-hyphens)]
    (trim-hyphens (subs slug 0 (min max-chars (count slug))))))

(defn unused
  "`slug`, or `slug-2` and so on if it is in `taken`."
  [slug taken]
  (->> (cons slug (map #(str slug "-" %) (iterate inc 2)))
       (remove taken)
       first))
