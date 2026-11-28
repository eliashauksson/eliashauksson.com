(ns eliashauksson.client.preview-test
  (:require [cljs.test :refer [deftest is]]
            [eliashauksson.client.preview :as preview]))

;; Just enough of the DOM to see what gets built. Nodes are JS objects.

(defn- parent-node [properties]
  (let [node (clj->js properties)
        children (array)]
    (set! (.-childNodes node) children)
    (set! (.-appendChild node) (fn [child] (.push children child)))
    (set! (.-replaceChildren node) (fn [] (set! (.-length children) 0)))
    node))

(defn- element [tag]
  (let [node (parent-node {:tag tag})
        attributes (atom {})]
    (set! (.-attributes node) attributes)
    (set! (.-setAttribute node) (fn [k v] (swap! attributes assoc k v)))
    node))

(def ^:private document
  #js {:createElement element
       :createTextNode (fn [text] #js {:text text})})

(defn- tree
  "A fake node as data: text as a string, an element as
  `[tag attributes & children]`."
  [node]
  (if-let [tag (.-tag node)]
    (into [tag @(.-attributes node)] (map tree) (.-childNodes node))
    (.-text node)))

(defn- rendered
  ([source] (rendered (element "div") source))
  ([target source]
   (preview/render! document target source)
   (mapv tree (.-childNodes target))))

(deftest html-in-the-source-stays-text
  (is (= [["p" {} "<script>x</script> & <b>"]]
         (rendered "<script>x</script> & <b>"))))

(deftest builds-the-rendered-markdown
  (is (= [["h2" {} "A " ["strong" {} "bold"] " head"]
          ["ul" {} ["li" {} "one"] ["li" {} ["em" {} "two"]]]
          ["pre" {} ["code" {"class" "language-clj"} "(+ 1 2)"]]
          ["figure" {}
           ["img" {"src" "/static/x.jpg" "alt" "X" "loading" "lazy"}]
           ["figcaption" {} "Caption"]]
          ["p" {} "A " ["a" {"href" "https://example.com"} "link"] ["br" {}] " " "next"]]
         (rendered (str "## A **bold** head\n\n- one\n- *two*\n\n"
                        "```clj\n(+ 1 2)\n```\n\n"
                        "![X](/static/x.jpg \"Caption\")\n\n"
                        "A [link](https://example.com)  \nnext")))))

(deftest unsafe-urls-get-no-attribute
  (is (= [["p" {} "bad" " " "worse"]]
         (rendered "[bad](javascript:void) ![worse](data:text/html,x)"))))

(deftest rendering-again-replaces-the-old-preview
  (let [target (element "div")]
    (is (= [["p" {} "old"]] (rendered target "old")))
    (is (= [["p" {} "new"]] (rendered target "new")))
    (is (= [] (rendered target "")))))

(deftest only-links-that-lead-away-are-opened
  (is (= :open (preview/link-action "https://example.com")))
  (is (= :open (preview/link-action "/projects/x")))
  (doseq [href [nil "" "  " "#top"]]
    (is (= :ignore (preview/link-action href)) (pr-str href))))
