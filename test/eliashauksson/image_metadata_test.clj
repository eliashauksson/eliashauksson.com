(ns eliashauksson.image-metadata-test
  "Metadata is built by hand: a real photo here would publish what it holds."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is]]
            [eliashauksson.image-metadata :as metadata]
            [eliashauksson.test-images :as images :refer [content]])
  (:import (java.io ByteArrayInputStream)
           (javax.imageio ImageIO)))

(def secret "SECRET-PLACE")

(defn- tiff
  "Big-endian Exif with an orientation, a GPS pointer and a secret."
  [orientation]
  (content "MM" [0 42 0 0 0 8, 0 2
                 1 0x12 0 3 0 0 0 1 0 orientation 0 0
                 0x88 0x25 0 4 0 0 0 1 0 0 0 38
                 0 0 0 0]
           secret))

(defn- be16 [n] [(quot n 256) (mod n 256)])
(defn- be32 [n] (concat (be16 (quot n 65536)) (be16 (mod n 65536))))
(defn- le32 [n] (reverse (be32 n)))

(defn- segment [marker & parts]
  (let [payload (apply content parts)]
    (content 0xFF marker (be16 (+ 2 (count payload))) payload)))

(defn- text-of [^bytes data]
  (String. data "ISO-8859-1"))

(defn- pixels [^bytes data]
  (let [picture (ImageIO/read (ByteArrayInputStream. data))]
    (vec (for [x (range (.getWidth picture))
               y (range (.getHeight picture))]
           (.getRGB picture x y)))))

(defn- insert [^bytes data at ^bytes addition]
  (content (take at data) addition (drop at data)))

(defn- stripped= [expected data]
  (is (= (seq expected) (seq (metadata/strip data)))))

(deftest the-content-decides-the-type
  (is (= [:jpeg :png :gif :webp nil]
         (map metadata/image-type
              [images/jpeg images/png images/gif images/webp images/text])))
  (is (nil? (metadata/image-type (byte-array 0))))
  (is (nil? (metadata/image-type (byte-array [(byte 82) (byte 73)]))))
  ;; Both versions of the format.
  (is (= [:gif :gif nil nil]
         (map (comp metadata/image-type content) ["GIF87a" "GIF89a" "GIF88a" "GIF"])))
  ;; A sound file, in the same container as WebP.
  (is (nil? (metadata/image-type (content "RIFF" [4 0 0 0] "WAVE")))))

(deftest clean-images-stay-as-they-are
  (doseq [data [images/jpeg images/png images/gif images/webp]]
    (stripped= data data)))

(deftest jpeg-loses-everything-but-the-picture
  (let [dirty (content
               (insert images/jpeg 2
                       (content (segment 0xE1 "Exif" [0 0] (tiff 1))
                                (segment 0xE1 "http://ns.adobe.com/xap/1.0/" [0] secret)
                                (segment 0xE2 "MPF" [0] secret)
                                (segment 0xEB secret)
                                (segment 0xED "Photoshop 3.0" [0] secret)
                                (segment 0xFE secret)
                                (segment 0xE0 "JFXX" [0] secret)))
               ;; A second picture or a video after the end.
               [0xFF 0xD8 0xFF 0xE1] secret)
        clean (metadata/strip dirty)]
    (is (not (str/includes? (text-of clean) "SECRET")))
    (stripped= images/jpeg dirty)
    (is (= (pixels dirty) (pixels clean)))))

(deftest jpeg-keeps-only-which-way-up-it-is
  (let [dirty (insert images/jpeg 2 (segment 0xE1 "Exif" [0 0] (tiff 6)))
        clean (metadata/strip dirty)
        text (text-of clean)
        exif (subs text (+ 6 (str/index-of text "Exif")))]
    (is (not (str/includes? text "SECRET")))
    (is (= 6 (metadata/orientation (.getBytes exif "ISO-8859-1"))))
    (is (= (pixels images/jpeg) (pixels clean)))
    (stripped= clean clean)))

(deftest reads-little-endian-orientation
  (is (= 8 (metadata/orientation
            (content "II" [42 0 8 0 0 0, 1 0, 0x12 1 3 0 1 0 0 0 8 0 0 0, 0 0 0 0]))))
  (is (nil? (metadata/orientation (content "II" [42 0 99 0 0 0]))))
  (is (nil? (metadata/orientation (content "nonsense")))))

(deftest jpeg-keeps-its-colour-profile
  (let [profile (segment 0xE2 "ICC_PROFILE" [0 1 1] "colours")
        dirty (insert images/jpeg 2 profile)]
    (stripped= dirty dirty)))

(defn- png-chunk [chunk-type & parts]
  (let [payload (apply content parts)
        body (content chunk-type payload)
        crc (doto (java.util.zip.CRC32.) (.update ^bytes body))]
    (content (be32 (count payload)) body (be32 (.getValue crc)))))

;; The signature and IHDR take 33 bytes.
(def ^:private after-header 33)

(deftest png-loses-text-time-and-private-chunks
  (let [dirty (content (insert images/png after-header
                               (content (png-chunk "tEXt" "Comment" [0] secret)
                                        (png-chunk "iTXt" "XML:com.adobe.xmp" [0] secret)
                                        (png-chunk "zTXt" secret)
                                        (png-chunk "tIME" secret)
                                        (png-chunk "prVt" secret)
                                        (png-chunk "eXIf" (tiff 1))))
                       secret)]
    (stripped= images/png dirty)))

(deftest png-keeps-orientation
  (let [clean (metadata/strip (insert images/png after-header (png-chunk "eXIf" (tiff 3))))]
    (is (str/includes? (text-of clean) "eXIf"))
    (is (not (str/includes? (text-of clean) "SECRET")))
    (is (= (pixels images/png) (pixels clean)))
    (stripped= clean clean)))

(deftest gif-loses-comments-and-keeps-looping
  (let [header-bytes (+ 13 (let [flags (aget ^bytes images/gif 10)]
                             (if (neg? flags) (* 3 (bit-shift-left 2 (bit-and flags 7))) 0)))
        looping (content 0x21 0xFF 11 "NETSCAPE2.0" 3 1 0 0 0)
        dirty (content (insert images/gif header-bytes
                               (content looping
                                        0x21 0xFE (count secret) secret 0
                                        0x21 0xFF 11 "XMP DataXMP" (count secret) secret 0))
                       secret)
        clean (metadata/strip dirty)]
    (stripped= (insert images/gif header-bytes looping) dirty)
    (is (= (pixels images/gif) (pixels clean)))))

(defn- riff-chunk [chunk-type payload]
  (content chunk-type (le32 (count payload)) payload (repeat (mod (count payload) 2) 0)))

(defn- webp [& chunks]
  (let [body (apply content "WEBP" chunks)]
    (content "RIFF" (le32 (count body)) body)))

(defn- extended [flags]
  (riff-chunk "VP8X" (content flags 0 0 0, 7 0 0, 5 0 0)))

(deftest webp-loses-exif-and-xmp
  (let [picture (riff-chunk "VP8L" (content "odd"))
        dirty (content (webp (extended 0x0C) picture
                             (riff-chunk "EXIF" (tiff 1))
                             (riff-chunk "XMP " (content secret))
                             (riff-chunk "JUNK" (content secret)))
                       secret)]
    (stripped= (webp (extended 0) picture) dirty)))

(deftest webp-keeps-orientation-and-cleans-frames
  (let [frame-header (repeat 16 0)
        picture (riff-chunk "VP8L" (content "data"))
        frame (riff-chunk "ANMF" (content frame-header picture
                                          (riff-chunk "META" (content secret))))
        clean (metadata/strip (webp (extended 0x0A) frame (riff-chunk "EXIF" (tiff 6))))
        text (text-of clean)]
    (is (not (str/includes? text "SECRET")))
    (is (str/includes? text "EXIF"))
    ;; The Exif and animation flags.
    (is (= 0x0A (aget ^bytes clean 20)))
    (is (= (- (count clean) 8) (aget ^bytes clean 4)))
    (stripped= clean clean)))

(deftest an-impossible-exif-offset-is-no-orientation
  (is (nil? (metadata/orientation (content "II" [42 0] [0xFF 0xFF 0xFF 0xFF]))))
  (is (nil? (metadata/orientation (content "MM" [0 42] [0xFF 0xFF 0xFF 0xFF])))))

(deftest incomplete-images-are-refused
  (doseq [data [images/jpeg images/png images/gif images/webp]
          length [3 12 (quot (count data) 2) (dec (count data))]]
    (is (nil? (metadata/strip (byte-array (take length data))))
        (str (vec (take 4 data)) " cut to " length)))
  (is (nil? (metadata/strip images/text)))
  (is (nil? (metadata/strip (byte-array 0))))
  (is (nil? (metadata/strip (insert images/png after-header (png-chunk "XXXX"))))))

(deftest random-damage-never-throws
  (let [random (java.util.Random. 1)]
    (doseq [data [images/jpeg images/png images/gif images/webp]
            _ (range 500)]
      (let [damaged (aclone ^bytes data)]
        (dotimes [_ 3]
          (aset-byte damaged (.nextInt random (count damaged))
                     (unchecked-byte (.nextInt random 256))))
        (is (some? (try [(metadata/strip damaged)] (catch Exception e (println e) nil))))))))
