(ns eliashauksson.markdown-test
  (:require [clojure.test :refer [deftest is testing]]
            [eliashauksson.markdown :as markdown]))

(deftest empty-source-renders-nothing
  (is (empty? (markdown/render "")))
  (is (empty? (markdown/render "\n\n  \n"))))

(deftest headings
  (is (= [[:h1 "One"] [:h2 "Two"] [:h3 "Three"]]
         (markdown/render "# One\n## Two\n### Three")))
  (testing "deeper levels and a missing space are plain text"
    (is (= [[:p "#### Four"]] (markdown/render "#### Four")))
    (is (= [[:p "#tag"]] (markdown/render "#tag")))))

(deftest paragraphs
  (testing "adjacent lines join; blank lines separate"
    (is (= [[:p "a" " " "b"] [:p "c"]]
           (markdown/render "a\nb\n\nc"))))
  (testing "two trailing spaces force a line break"
    (is (= [[:p "a" [:br] " " "b"]]
           (markdown/render "a  \nb"))))
  (testing "Windows and old Mac line endings"
    (is (= [[:p "a"] [:p "b"]] (markdown/render "a\r\n\r\nb")))
    (is (= [[:p "a"] [:p "b"]] (markdown/render "a\r\rb")))))

(deftest lists
  (is (= [[:ul [:li "a"] [:li "b"] [:li "c"]]]
         (markdown/render "- a\n* b\n  - c")))
  (testing "text directly after a list ends it"
    (is (= [[:ul [:li "a"]] [:p "text"]]
           (markdown/render "- a\ntext"))))
  (testing "a list directly after text ends the paragraph"
    (is (= [[:p "text"] [:ul [:li "a"]]]
           (markdown/render "text\n- a")))))

(deftest code-fences
  (testing "contents are kept verbatim"
    (is (= [[:pre [:code {:class "language-clojure"} "# no\n\n- **x**"]]]
           (markdown/render "```clojure\n# no\n\n- **x**\n```"))))
  (testing "the language is optional and sanitised"
    (is (= [[:pre [:code {} "x"]]] (markdown/render "```\nx\n```")))
    (is (= [[:pre [:code {:class "language-jsonx"} "x"]]]
           (markdown/render "```js\"on<x> ignored\nx\n```"))))
  (testing "an unclosed fence runs to the end"
    (is (= [[:p "a"] [:pre [:code {} "b"]]]
           (markdown/render "a\n```\nb")))))

(deftest inline-formatting
  (is (= [[:p "a " [:strong "b"] " " [:em "c"] " d"]]
         (markdown/render "a **b** *c* d")))
  (is (= [[:h2 [:em "x"]]] (markdown/render "## *x*")))
  (is (= [[:ul [:li [:strong "x"]]]] (markdown/render "- **x**")))
  (testing "formatting does not span lines"
    (is (= [[:p "**a" " " "b**"]] (markdown/render "**a\nb**")))))

(deftest links-and-images
  (is (= [[:p "see " [:a {:href "https://example.com"} "here"] "."]]
         (markdown/render "see [here](https://example.com).")))
  (is (= [[:p [:img {:src "/static/a.png" :alt "A" :loading "lazy"}]]]
         (markdown/render "![A](/static/a.png)")))
  (testing "formatting nests both ways"
    (is (= [[:p [:a {:href "/x"} [:strong "bold"]]]]
           (markdown/render "[**bold**](/x)")))
    (is (= [[:p [:strong "see " [:a {:href "/x"} "x"]]]]
           (markdown/render "**see [x](/x)**"))))
  (testing "asterisks in a URL are left alone"
    (is (= [[:p [:a {:href "/a*b*c"} "x"]]]
           (markdown/render "[x](/a*b*c)"))))
  (testing "disallowed URLs leave only the label or alt text"
    (is (= [[:p "click " [:em "me"]]]
           (markdown/render "[click *me*](javascript:void)")))
    (is (= [[:p "alt"]]
           (markdown/render "![alt](data:image/png;base64,AAAA)")))))

(deftest html-stays-text
  (is (= [[:p "<script>alert(1)</script>"]]
         (markdown/render "<script>alert(1)</script>"))))

(deftest url-allowlist
  (let [allowed #{"http" "https" "mailto"}]
    (doseq [url ["/about" "about" "#top" "//example.com" "?q=a:b" "/a:b"
                 "http://example.com" "HTTPS://example.com" "mailto:a@b.ch"]]
      (is (markdown/safe-url? url allowed) url))
    (doseq [url ["javascript:alert(1)" "JavaScript:alert(1)" " javascript:x"
                 "java\tscript:x" "java\nscript:x" "\u0001javascript:x"
                 "data:text/html,x" "vbscript:x" "file:///etc/passwd"]]
      (is (not (markdown/safe-url? url allowed)) (pr-str url)))))

(deftest images-may-not-use-mailto
  (is (= [[:p "x"]] (markdown/render "![x](mailto:a@b.ch)"))))

(deftest captioned-images
  (testing "an image with a title on its own line is a figure"
    (is (= [[:figure
             [:img {:src "/a.png" :alt "Alt" :loading "lazy"}]
             [:figcaption "Fitness (CTL) is " [:strong "up"]]]]
           (markdown/render "![Alt](/a.png \"Fitness (CTL) is **up**\")"))))
  (testing "it ends the paragraph or list before it"
    (is (= [:p :figure :ul :figure :p]
           (map first (markdown/render
                       "text\n![a](/a.png \"A\")\n- item\n  ![b](/b.png \"B\")  \nmore")))))
  (testing "an unsafe URL leaves only the alt text"
    (is (= [[:p "Alt"]]
           (markdown/render "![Alt](javascript:x \"Caption\")")))))

(deftest images-without-a-caption-stay-inline
  (is (= [[:p [:img {:src "/a.png" :alt "A" :loading "lazy"}]]]
         (markdown/render "![A](/a.png)")))
  (is (= [[:p [:img {:src "/a.png" :alt "A" :loading "lazy"}]]]
         (markdown/render "![A](/a.png \"\")")))
  (testing "inside text, a title is dropped rather than read as part of the URL"
    (is (= [[:p "see " [:img {:src "/a.png" :alt "A" :loading "lazy"}] " here"]]
           (markdown/render "see ![A](/a.png \"Title\") here")))))
