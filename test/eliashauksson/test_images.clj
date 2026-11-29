(ns eliashauksson.test-images
  "Tiny complete images of each type, with no metadata."
  (:import (java.awt.image BufferedImage)
           (java.io ByteArrayOutputStream)
           (javax.imageio ImageIO)))

(defn content
  "Bytes from numbers, strings and byte arrays."
  [& parts]
  (byte-array (map unchecked-byte
                   (mapcat #(cond (string? %) (map int %)
                                  (number? %) [%]
                                  :else (seq %))
                           parts))))

(defn- drawn [format-name]
  (let [picture (BufferedImage. 8 6 BufferedImage/TYPE_INT_RGB)
        out (ByteArrayOutputStream.)]
    (doseq [x (range 8)
            y (range 6)]
      (.setRGB picture x y (+ (* x 30 65536) (* y 40 256))))
    (ImageIO/write picture ^String format-name out)
    (.toByteArray out)))

(def jpeg (drawn "jpg"))
(def png (drawn "png"))
(def gif (drawn "gif"))
;; Java can't write WebP. This one has the right structure and a made-up picture.
(def webp (content "RIFF" [16 0 0 0] "WEBPVP8L" [4 0 0 0] "data"))
(def text (content "<svg onload=alert(1)></svg>"))
