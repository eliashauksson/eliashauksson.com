(ns eliashauksson.frontmatter-test
  (:require [clojure.test :refer [deftest is]]
            [eliashauksson.frontmatter :as frontmatter]))

(deftest splits-meta-and-body
  (is (= {:meta {"title" "Hi" "tags" "a, b"} :body "\nText\n"}
         (frontmatter/parse "---\ntitle: Hi\ntags: a, b\n---\n\nText\n"))))

(deftest handles-windows-line-endings
  (is (= {:meta {"title" "Hi"} :body "Text"}
         (frontmatter/parse "---\r\ntitle: Hi\r\n---\r\nText"))))

(deftest without-a-complete-block-everything-is-body
  (doseq [source ["Just text" "---\ntitle: never closed" "intro\n---\na: b\n---" ""]]
    (is (= {:meta {} :body source} (frontmatter/parse source)) source)))

(deftest skips-lines-that-are-not-fields
  (is (= {"a" "1"}
         (:meta (frontmatter/parse "---\n\n# comment: no\nplain text\na: 1\n---")))))

(deftest values-keep-colons-and-lose-matching-quotes
  (is (= {"url" "https://x.ch" "q" "quoted" "s" "single" "odd" "\"half'" "one" "\"" "empty" ""}
         (:meta (frontmatter/parse
                 "---\nurl: https://x.ch\nq: \"quoted\"\ns: 'single'\nodd: \"half'\none: \"\nempty:\n---")))))
