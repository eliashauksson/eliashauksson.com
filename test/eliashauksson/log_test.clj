(ns eliashauksson.log-test
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is]]
            [eliashauksson.log :as log]))

(defn- printed
  "What `f` writes to stdout, and what it writes to stderr and flushes."
  [f]
  (let [out (java.io.StringWriter.)
        err (java.io.StringWriter.)]
    (binding [*out* out *err* (java.io.BufferedWriter. err)]
      (f))
    {:out (str out) :err (str err)}))

(deftest a-line-goes-to-stderr-only
  (is (= {:out "" :err "a 1\n"}
         (printed #(log/line "a" 1)))))

(deftest a-failure-names-the-error-and-its-cause
  (let [error (ex-info "the error" {} (IllegalStateException. "the cause"))
        {:keys [out err]} (printed #(log/failure error "Request failed:" "/x"))]
    (is (= "" out))
    (is (str/starts-with? err "Request failed: /x\n"))
    (is (str/includes? err "the error"))
    ;; A stack frame.
    (is (str/includes? err "eliashauksson.log_test"))
    (is (str/includes? err "the cause"))))
