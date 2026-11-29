(ns eliashauksson.admin-media-test
  "Media requests through the whole app, on throwaway directories."
  (:require [clojure.data.json :as json]
            [clojure.java.io :as io]
            [clojure.string :as str]
            [clojure.test :refer [deftest is use-fixtures]]
            [eliashauksson.admin-image :as image]
            [eliashauksson.handler :as handler]
            [eliashauksson.temp-dir :as temp-dir]
            [eliashauksson.test-images :as images]
            [ring.mock.request :as mock])
  (:import (java.io ByteArrayOutputStream)))

(def ^:private password "correct horse battery staple")

(def ^:dynamic *static* nil)
(def ^:dynamic *content* nil)
(def ^:dynamic *app* nil)
(def ^:dynamic *session* nil)
(def ^:dynamic *csrf* nil)
(def ^:dynamic *log* nil)

(defn- send-request [request]
  (binding [*err* (or *log* (java.io.StringWriter.))]
    (*app* request)))

(defn- with-session [request]
  (cond-> request
    *session* (mock/header "cookie" *session*)))

(defn- get-page [path]
  (send-request (with-session (mock/request :get path))))

(defn- post [path params]
  (send-request (with-session (mock/request :post path (merge {"csrf_token" *csrf*} params)))))

(def ^:private boundary "test-boundary")

(defn- multipart
  "The body of a multipart form. A part is `[name text]`, or for a file
  `[name file-name bytes]`."
  [parts]
  (let [out (ByteArrayOutputStream.)
        text! (fn [& s] (.write out (.getBytes (str/join s) "UTF-8")))]
    (doseq [[field a b] parts]
      (text! "--" boundary "\r\nContent-Disposition: form-data; name=\"" field "\"")
      (if b
        (do (text! "; filename=\"" a "\"\r\nContent-Type: application/octet-stream\r\n\r\n")
            (.write out ^bytes b))
        (text! "\r\n\r\n" a))
      (text! "\r\n"))
    (text! "--" boundary "--\r\n")
    (.toByteArray out)))

(defn- upload-request [parts]
  (-> (mock/request :post "/admin/media/upload")
      (mock/body (multipart parts))
      (mock/content-type (str "multipart/form-data; boundary=" boundary))
      with-session))

(defn- fields
  ([] (fields {}))
  ([overrides]
   (vec (merge {"csrf_token" *csrf* "section" "projects" "folder" "x"} overrides))))

(defn- upload
  ([file-name content] (upload (fields) file-name content))
  ([text-parts file-name content]
   (send-request (upload-request (conj text-parts ["file" file-name content])))))

(defn- log-in []
  (let [response (send-request (mock/request :post "/admin/login" {"password" password}))]
    (first (str/split (first (get-in response [:headers "Set-Cookie"])) #";"))))

(use-fixtures :each
  (fn [run]
    (let [static (temp-dir/create)
          content (temp-dir/create "test/fixtures/content")]
      (try
        (binding [*static* (str static)
                  *content* (str content)
                  *app* (handler/app {:content-dir (str content)
                                      :static-dir (str static)
                                      :secret-key "test-secret"
                                      :admin-password password
                                      ;; 2026-03-04T05:06:07.008Z
                                      :clock (constantly 1772600767008)})]
          (binding [*session* (log-in)]
            (binding [*csrf* (second (re-find #"name=\"csrf_token\" type=\"hidden\" value=\"([^\"]+)\""
                                              (:body (get-page "/admin"))))]
              (run))))
        (finally
          (temp-dir/delete! static)
          (temp-dir/delete! content))))))

(defn- images-on-disk []
  (temp-dir/paths *static*))

(defn- put! [path]
  (let [file (io/file *static* path)]
    (io/make-parents file)
    (io/copy images/png file)))

(defn- location [response]
  (get-in response [:headers "Location"]))

(defn- shows? [response message]
  (and (= 200 (:status response))
       (str/includes? (:body response) (str/replace message "'" "&apos;"))))

(def ^:private post-paths
  ["/admin/media/rename" "/admin/media/delete"])

(def ^:private image-params
  {"section" "projects" "folder" "x" "name" "a.png" "new_name" "b.png"})

(deftest the-media-page-needs-a-session
  (binding [*session* nil]
    (let [response (get-page "/admin/media")]
      (is (= 302 (:status response)))
      (is (= "/admin/login?next=%2Fadmin%2Fmedia" (location response))))))

(deftest changes-need-session-token-and-same-site
  (put! "img/projects/x/a.png")
  (let [before (images-on-disk)
        file ["file" "new.png" images/png]]
    (binding [*session* nil]
      (is (= 403 (:status (send-request (upload-request (conj (fields) file))))))
      (doseq [path post-paths]
        (is (= 403 (:status (post path image-params))) path)))
    (doseq [token [nil "wrong"]]
      (let [parts (cond-> [["section" "projects"] ["folder" "x"] file]
                    token (conj ["csrf_token" token]))]
        (is (= 403 (:status (send-request (upload-request parts)))) token))
      (doseq [path post-paths]
        (is (= 403 (:status (post path (assoc image-params "csrf_token" token)))) path)))
    (is (= 403 (:status (send-request
                         (mock/header (upload-request (conj (fields) file))
                                      "sec-fetch-site" "cross-site")))))
    (doseq [path post-paths]
      (is (= 403 (:status (send-request
                           (-> (mock/request :post path (assoc image-params "csrf_token" *csrf*))
                               with-session
                               (mock/header "origin" "https://evil.example")))))
          path))
    (is (= before (images-on-disk)))))

(deftest strangers-are-refused-before-their-body-is-read
  (let [huge (byte-array (* 6 1024 1024))]
    (binding [*session* nil]
      (is (= 403 (:status (upload "a.png" huge)))))
    (is (= 403 (:status (send-request
                         (mock/header (upload-request [["file" "a.png" huge]])
                                      "sec-fetch-site" "cross-site")))))
    (is (= 413 (:status (upload "a.png" huge))))))

(deftest without-a-password-there-is-no-media-manager
  (binding [*app* (handler/app {:content-dir *content* :static-dir *static*
                                :secret-key "test-secret"})]
    (is (= 404 (:status (get-page "/admin/media"))))
    (doseq [path (conj post-paths "/admin/media/upload")]
      (is (= 404 (:status (post path {}))) path))))

(deftest responses-are-private
  (doseq [response [(get-page "/admin/media")
                    (upload "a.png" images/png)
                    (binding [*session* nil] (upload "a.png" images/png))]]
    (is (= "no-store" (get-in response [:headers "Cache-Control"])))
    (is (= "noindex, nofollow" (get-in response [:headers "X-Robots-Tag"])))))

(deftest uploading-saves-the-image-and-shows-it
  (let [log (java.io.StringWriter.)
        response (binding [*log* log] (upload "My Photo.PNG" images/png))]
    (is (= 302 (:status response)))
    (is (= #{"img/projects/x/my-photo.png"} (images-on-disk)))
    (is (= "admin media uploaded projects/x/my-photo.png\n" (str log)))
    (let [page (get-page (location response))]
      (is (shows? page "Image uploaded."))
      (is (str/includes? (:body page) "id=\"shown-snippet\""))
      (is (str/includes? (:body page) "![alt text](/static/img/projects/x/my-photo.png)")))
    (is (= 200 (:status (get-page "/static/img/projects/x/my-photo.png"))))))

(deftest each-type-is-served-with-its-content-type
  (doseq [[file-name content mime] [["a.png" images/png "image/png"]
                                    ["a.jpg" images/jpeg "image/jpeg"]
                                    ["a.gif" images/gif "image/gif"]
                                    ["a.webp" images/webp "image/webp"]]]
    (is (= 302 (:status (upload file-name content))) file-name)
    (is (= mime (get-in (get-page (str "/static/img/projects/x/" file-name))
                        [:headers "Content-Type"])))))

(deftest a-taken-name-gets-a-number
  (upload "a.png" images/png)
  (is (str/includes? (location (upload "a.png" images/png)) "a-2.png"))
  (is (= #{"img/projects/x/a.png" "img/projects/x/a-2.png"} (images-on-disk))))

(deftest bad-uploads-say-why-and-save-nothing
  (let [m image/messages]
    (is (shows? (upload "a.jpg" images/png) (:content m)))
    (is (shows? (upload "a.png" images/text) (:content m)))
    (is (shows? (upload "a.svg" images/text) (:name m)))
    (is (shows? (upload (fields {"folder" "../.."}) "a.png" images/png) (:folder m)))
    (is (shows? (upload (fields {"section" "pages"}) "a.png" images/png) (:section m)))
    (is (shows? (upload "" (byte-array 0)) (:no-file m)))
    (is (shows? (send-request (upload-request (fields))) (:no-file m)))
    (is (shows? (send-request (upload-request (conj (fields) ["file" "a.png"])))
                (:no-file m))))
  (is (empty? (images-on-disk))))

(deftest the-upload-form-keeps-what-was-chosen
  (let [body (:body (upload (fields {"section" "logbook" "folder" "trip"})
                            "a.svg" images/text))]
    (is (re-find #"<option selected=\"selected\" value=\"logbook\">" body))
    (is (re-find #"id=\"folder\"[^>]*value=\"trip\"" body))))

(deftest too-much-is-refused
  (let [too-big (byte-array (inc image/max-upload-bytes))]
    (is (= 413 (:status (upload "a.png" too-big)))))
  (is (= 413 (:status (send-request
                       (upload-request (into (fields) (repeat 8 ["extra" "x"])))))))
  (is (empty? (images-on-disk))))

(deftest two-files-are-not-an-upload
  (let [response (send-request
                  (upload-request (conj (fields) ["file" "a.png" images/png]
                                        ["file" "b.png" images/png])))]
    (is (shows? response (:no-file image/messages)))
    (is (empty? (images-on-disk)))))

(deftest renaming
  (put! "img/projects/x/a.png")
  (put! "img/projects/x/taken.png")
  (let [rename #(post "/admin/media/rename" (merge image-params %))
        m image/messages]
    (is (shows? (rename {"new_name" "taken.png"}) (:taken m)))
    (is (shows? (rename {"new_name" "a.gif"}) (:extension m)))
    (is (shows? (rename {"new_name" "../b.png"}) (:name m)))
    (is (shows? (rename {"new_name" "a.png"}) (:same-name m)))
    (is (shows? (rename {"name" "none.png"}) (:missing m)))
    (is (shows? (rename {"folder" ".."}) (:missing m)))
    (is (shows? (rename {"section" "pages"}) (:missing m)))
    (is (= #{"img/projects/x/a.png" "img/projects/x/taken.png"} (images-on-disk)))
    (let [response (rename {"new_name" " b.png "})]
      (is (= 302 (:status response)))
      (is (shows? (get-page (location response)) "Image renamed.")))
    (is (= #{"img/projects/x/b.png" "img/projects/x/taken.png"} (images-on-disk)))))

(deftest deleting-moves-to-the-trash
  (put! "img/projects/x/a.png")
  (let [response (post "/admin/media/delete" image-params)]
    (is (= "/admin/media?done=deleted&q=projects%2Fx" (location response)))
    (is (shows? (get-page (location response)) "Image moved to trash.")))
  (is (empty? (images-on-disk)))
  (is (.isFile (io/file *content* ".trash/media/projects/x/20260304050607008-a.png")))
  (is (shows? (post "/admin/media/delete" image-params) (:missing image/messages))))

(deftest searching
  (put! "img/projects/x/board.png")
  (put! "img/logbook/trip/pass.png")
  (let [body (:body (get-page "/admin/media?q=BOARD"))]
    (is (str/includes? body "board.png"))
    (is (not (str/includes? body "pass.png"))))
  (is (shows? (get-page "/admin/media?q=nothing") "No images found."))
  ;; A repeated parameter is ignored.
  (is (shows? (get-page "/admin/media?q=a&q=b&path=a&path=b&done=a&done=b")
              "pass.png")))

(deftest only-an-existing-image-is-shown-on-top
  (put! "img/projects/x/a.png")
  (is (str/includes? (:body (get-page "/admin/media?path=/static/img/projects/x/a.png"))
                     "id=\"shown-path\""))
  (doseq [path ["/static/img/projects/x/none.png" "https://example.com/a.png"
                "/static/img/projects/x/%22onerror=alert(1).png"]]
    (let [body (:body (get-page (str "/admin/media?path=" path)))]
      (is (not (str/includes? body "shown-path")) path))))

(deftest the-editor-offers-the-images
  (put! "img/projects/x/a.png")
  (is (str/includes? (:body (get-page "/admin/projects/new"))
                     "![alt text](/static/img/projects/x/a.png)"))
  (is (str/includes? (:body (get-page "/admin")) "href=\"/admin/media\"")))

(defn- paste
  ([file-name content] (paste {} file-name content))
  ([overrides file-name content]
   (send-request (-> (upload-request (conj (vec (merge {"csrf_token" *csrf*
                                                        "section" "logbook"
                                                        "slug" ""
                                                        "title" "Über Berge"}
                                                       overrides))
                                           ["file" file-name content]))
                     (assoc :uri "/admin/media/paste")))))

(defn- answer [response]
  (json/read-str (:body response)))

(deftest a-pasted-image-lands-in-the-entrys-folder
  (let [response (paste "image.png" images/png)
        path "/static/img/logbook/uber-berge/2026-03-04-pasted.png"]
    (is (= 200 (:status response)))
    (is (= "application/json; charset=utf-8" (get-in response [:headers "Content-Type"])))
    (is (= {"path" path "snippet" (str "![alt text](" path ")")} (answer response)))
    (is (= #{"img/logbook/uber-berge/2026-03-04-pasted.png"} (images-on-disk))))
  (is (str/ends-with? (get (answer (paste "image.png" images/png)) "path")
                      "2026-03-04-pasted-2.png"))
  (paste {"slug" "my-trip"} "Summit View.png" images/png)
  (is (contains? (images-on-disk) "img/logbook/my-trip/summit-view.png"))
  (paste {"title" ""} "a.png" images/png)
  (is (contains? (images-on-disk) "img/logbook/uploads/a.png")))

(deftest a-pasted-folder-cannot-leave-the-image-directory
  (paste {"slug" "../../../etc"} "a.png" images/png)
  (is (= #{"img/logbook/etc/a.png"} (images-on-disk))))

(deftest a-bad-paste-is-refused-with-a-reason
  (doseq [[overrides file-name content reason]
          [[{} "a.svg" images/text "Use a safe image filename"]
           [{} "a.png" images/text "doesn't match"]
           [{"section" "other"} "a.png" images/png "valid media section"]]]
    (let [response (paste overrides file-name content)]
      (is (= 400 (:status response)) reason)
      (is (str/includes? (get (answer response) "error") reason))))
  (is (= #{} (images-on-disk))))

(deftest pasting-needs-session-and-token
  (doseq [token [nil "wrong"]]
    (is (= 403 (:status (paste {"csrf_token" (str token)} "a.png" images/png)))))
  (binding [*session* nil]
    (is (= 403 (:status (paste "a.png" images/png)))))
  (is (= #{} (images-on-disk))))

(defn- with-comment
  "The JPEG with a comment segment that names a place."
  []
  (let [[start more] (split-at 2 images/jpeg)]
    (images/content (byte-array start) [0xFF 0xFE 0 7] "HOME!" (byte-array more))))

(deftest uploads-are-saved-without-metadata
  (upload "a.jpg" (with-comment))
  (paste {"slug" "x"} "b.jpg" (with-comment))
  (let [saved (images-on-disk)]
    (is (= 2 (count saved)))
    (doseq [path saved]
      (is (= (seq images/jpeg)
             (seq (java.nio.file.Files/readAllBytes (.toPath (io/file *static* path)))))
          path))))

(deftest a-damaged-image-is-refused
  (let [half (byte-array (take 40 images/jpeg))]
    (is (shows? (upload "a.jpg" half) (:broken image/messages)))
    (is (= 400 (:status (paste "a.jpg" half))))
    (is (= #{} (images-on-disk)))))
