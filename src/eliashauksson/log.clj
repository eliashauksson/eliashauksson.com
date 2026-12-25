(ns eliashauksson.log
  "Writes to stderr, which the server keeps in its journal."
  (:require [clojure.stacktrace :as stacktrace]))

(defn line
  "Logs one line: `parts` with spaces between them."
  [& parts]
  (binding [*out* *err*]
    (apply println parts)))

(defn failure
  "Logs a line of `parts`, then `error` with its stack trace and causes."
  [error & parts]
  (apply line parts)
  (binding [*out* *err*]
    (stacktrace/print-cause-trace error)
    (flush)))
