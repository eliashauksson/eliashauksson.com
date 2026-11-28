(ns eliashauksson.text
  "Cleaning of untrusted single strings. Whitespace means what Unicode says,
  including no-break spaces."
  (:require [clojure.string :as str]))

(defn- whitespace? [c]
  (or (Character/isWhitespace (char c)) (Character/isSpaceChar (char c))))

(defn trim
  "Trims Unicode whitespace. A loop on purpose: the regex for trailing
  whitespace takes quadratic time on a long run of it inside the string."
  [^String s]
  (let [end (loop [i (count s)]
              (if (and (pos? i) (whitespace? (.charAt s (dec i)))) (recur (dec i)) i))
        start (loop [i 0]
                (if (and (< i end) (whitespace? (.charAt s i))) (recur (inc i)) i))]
    (subs s start end)))

(defn collapse-whitespace
  "Turns every run of whitespace, line breaks included, into one space."
  [s]
  (trim (str/replace s #"(?U)\s+" " ")))

(defn strip-invisible
  "Removes control and format characters (bidi overrides, zero-width
  characters, carriage returns...), keeping newlines and tabs."
  [s]
  (str/replace s #"[\p{Cc}\p{Cf}&&[^\n\t]]" ""))
