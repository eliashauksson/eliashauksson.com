(ns eliashauksson.client.text-edit-test
  (:require [cljs.test :refer [deftest is]]
            [clojure.string :as str]
            [eliashauksson.client.text-edit :as text-edit]))

(defn- marked
  "A result as text with the selection between pipes, to read at a glance."
  [{:keys [value start end]}]
  (when value
    (str (subs value 0 start) "|" (subs value start end)
         (when (not= start end) "|") (subs value end))))

(defn- edited
  "Applies `edit` to text whose selection is marked with one or two pipes."
  [edit text & args]
  (let [start (str/index-of text "|")
        without (str (subs text 0 start) (subs text (inc start)))
        second-pipe (str/index-of without "|")
        value (str/replace without "|" "")]
    (marked (apply edit value start (or second-pipe start) args))))

(deftest wrapping-and-unwrapping
  (is (= "a **|b|** c" (edited text-edit/toggle-wrap "a |b| c" "**")))
  (is (= "a |b| c" (edited text-edit/toggle-wrap "a **|b|** c" "**")))
  (is (= "**|**" (edited text-edit/toggle-wrap "|" "**")))
  (is (= "*|b|*" (edited text-edit/toggle-wrap "|b|" "*"))))

(deftest italic-inside-bold-adds-a-star
  (is (= "***|b|***" (edited text-edit/toggle-wrap "**|b|**" "*")))
  (is (= "**|b|**" (edited text-edit/toggle-wrap "***|b|***" "*"))))

(deftest a-link-selects-the-url
  (is (= "see [here](|url|)" (edited text-edit/insert-link "see |here|"))))

(deftest a-pasted-url-links-the-selection
  (is (= "[here](https://x.y/a)|" (edited text-edit/paste-link "|here|" " https://x.y/a ")))
  (is (= "[w](https://x.y/a_%28b%29)|"
         (edited text-edit/paste-link "|w|" "https://x.y/a_(b)"))))

(deftest other-pastes-stay-as-they-are
  (doseq [[text pasted] [["|here|" "word"]
                         ["|here|" "javascript:alert(1)"]
                         ["|here|" "https://x.y and more"]
                         ["here|" "https://x.y"]
                         ["|https://a.b|" "https://x.y"]
                         ["|a\nb|" "https://x.y"]]]
    (is (nil? (edited text-edit/paste-link text pasted)) (pr-str text pasted))))

(deftest enter-continues-a-list
  (is (= "- one\n- |" (edited text-edit/continue-list "- one|")))
  (is (= "  * one\n  * |two" (edited text-edit/continue-list "  * one|two"))))

(deftest enter-on-an-empty-item-ends-the-list
  (is (= "- one\n|" (edited text-edit/continue-list "- one\n- |"))))

(deftest enter-elsewhere-works-as-usual
  (doseq [text ["plain|" "-|no space" "|- one" "```\n- code|" "- |one|"]]
    (is (nil? (edited text-edit/continue-list text)) (pr-str text))))

(deftest counts-words-not-marks-or-addresses
  (is (= {:words 0 :minutes 0} (text-edit/text-stats "")))
  (is (= {:words 5 :minutes 1}
         (text-edit/text-stats "## Þetta er\n\n- **one** [two](https://a.b/c d) three")))
  (is (= 2 (:minutes (text-edit/text-stats (str/join " " (repeat 201 "a")))))))

(deftest labels-the-count
  (is (= "0 words" (text-edit/stats-label {:words 0 :minutes 0})))
  (is (= "1 word · 1 min read" (text-edit/stats-label {:words 1 :minutes 1}))))

(deftest a-replacement-covers-only-what-changed
  (is (= {:from 2 :to 3 :text "**b**"} (text-edit/replacement "a b c" "a **b** c")))
  (is (= {:from 1 :to 3 :text ""} (text-edit/replacement "abbc" "ac")))
  (is (= {:from 3 :to 3 :text "a"} (text-edit/replacement "aaa" "aaaa"))))

(deftest a-replacement-never-splits-an-emoji
  ;; Both emoji start with the same half.
  (is (= {:from 0 :to 2 :text "🚴"} (text-edit/replacement "🚲" "🚴"))))
