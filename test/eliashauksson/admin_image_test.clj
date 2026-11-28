(ns eliashauksson.admin-image-test
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is]]
            [eliashauksson.admin-image :as image]
            [eliashauksson.markdown :as markdown]
            [eliashauksson.test-images :as images]))

(deftest upload-names-are-cleaned
  (doseq [[sent cleaned] {"Photo 1.JPG" "photo-1.jpg"
                          "../../etc/passwd.png" "passwd.png"
                          "C:\\Users\\x\\Foo Bar.PNG" "foo-bar.png"
                          "Über café.webp" "uber-cafe.webp"
                          ".hidden.png" "hidden.png"
                          "a\u0000b<c>.gif" "a-b-c-.gif"
                          "../" ""
                          "" ""}]
    (is (= cleaned (image/clean-upload-name sent)) (pr-str sent))))

(deftest long-upload-names-are-shortened-and-stay-numberable
  (let [cleaned (image/clean-upload-name (str (str/join (repeat 500 "a")) ".jpeg"))]
    (is (str/ends-with? cleaned ".jpeg"))
    (is (image/valid-name? cleaned))
    (is (image/valid-name? (image/numbered-name cleaned 100)))))

(deftest only-safe-image-names-are-valid
  (doseq [ok ["a.png" "a_b-c.2.jpg" "1.jpeg" "x.webp" "x.gif" "x.php.png"]]
    (is (image/valid-name? ok) ok))
  (doseq [bad [nil ["a.png"] "" "png" ".png" "-a.png" "A.png" "a.PNG" "x.svg"
               "x.html" "a b.png" "a/b.png" "..\\a.png" "a.png\n" "a.png.exe"]]
    (is (not (image/valid-name? bad)) (pr-str bad))))

(deftest folders-are-lower-case-slugs
  (is (image/valid-folder? "dynamo-buffer-2"))
  (doseq [bad [nil ["a"] "" ".." "." "a/b" "A" "a_b" "-a" "a-" "a--b"
               (str/join (repeat 81 "a"))]]
    (is (not (image/valid-folder? bad)) (pr-str bad))))

(deftest a-taken-name-gets-a-number
  (is (= "a-2.png" (image/numbered-name "a.png" 2)))
  (is (= "a.b-3.jpg" (image/numbered-name "a.b.jpg" 3))))

(deftest the-content-decides-the-type
  (is (= [:jpeg :png :gif :webp nil]
         (map image/image-type
              [images/jpeg images/png images/gif images/webp images/text])))
  (is (nil? (image/image-type (byte-array 0))))
  (is (nil? (image/image-type (byte-array [(byte 82) (byte 73)])))))

(deftest content-must-match-the-extension
  (is (image/type-matches-name? images/jpeg "a.jpg"))
  (is (image/type-matches-name? images/jpeg "a.jpeg"))
  (is (image/type-matches-name? images/webp "a.webp"))
  (is (not (image/type-matches-name? images/png "a.jpg")))
  (is (not (image/type-matches-name? images/text "a.png")))
  (is (not (image/type-matches-name? images/text "a.svg"))))

(deftest public-paths-are-read-back-only-if-valid
  (is (= {:section :projects :folder "x" :name "a_b.png"}
         (image/parse-public-path (image/public-path :projects "x" "a_b.png"))))
  (doseq [bad [nil ["/static/img/projects/x/a.png"] "" "/static/img/other/x/a.png"
               "/static/img/projects/../a.png" "/static/img/projects/x/a.svg"
               "/static/img/projects/x/y/a.png" "https://example.com/a.png"
               "javascript:alert(1)"]]
    (is (nil? (image/parse-public-path bad)) (pr-str bad))))

(deftest a-snippet-renders-as-that-image
  ;; Underscores must not be read as emphasis.
  (let [path "/static/img/projects/x/a_b_c.png"
        html (pr-str (markdown/render (image/snippet path)))]
    (is (str/includes? html (str ":src \"" path "\"")))))

(defn- file [file-name content]
  {:filename file-name :bytes content})

(deftest uploads-are-checked-in-order
  (let [error (fn [& args] (apply image/upload-error args))
        m image/messages]
    (is (nil? (error "projects" "x" (file "A.PNG" images/png))))
    (is (= (:section m) (error "pages" "../" nil)))
    (is (= (:folder m) (error "projects" "../x" nil)))
    (doseq [missing [nil "a.png" [(file "a.png" images/png) (file "b.png" images/png)]
                     (file "" (byte-array 0))]]
      (is (= (:no-file m) (error "projects" "x" missing)) (pr-str missing)))
    (is (= (:name m) (error "projects" "x" (file "a.svg" images/text))))
    (is (= (:empty m) (error "projects" "x" (file "a.png" (byte-array 0)))))
    (is (= (:size m) (error "projects" "x" (file "a.png" (byte-array (inc image/max-upload-bytes))))))
    (is (= (:content m) (error "projects" "x" (file "a.png" images/text))))))

(deftest a-new-name-keeps-the-extension
  (is (nil? (image/rename-error "a.png" "b.png")))
  (is (= (:name image/messages) (image/rename-error "a.png" "../b.png")))
  (is (= (:extension image/messages) (image/rename-error "a.png" "a.gif")))
  (is (= (:extension image/messages) (image/rename-error "a.jpg" "a.jpeg")))
  (is (= (:same-name image/messages) (image/rename-error "a.png" "a.png"))))
