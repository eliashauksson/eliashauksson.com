(ns eliashauksson.test-images
  "The first bytes of each image type, enough to be recognised.")

(defn- content [& parts]
  (byte-array (map unchecked-byte (mapcat #(if (string? %) (map int %) %) parts))))

(def jpeg (content [0xFF 0xD8 0xFF 0xE0] "rest"))
(def png (content [0x89] "PNG" [0x0D 0x0A 0x1A 0x0A] "rest"))
(def gif (content "GIF89a" "rest"))
(def webp (content "RIFF" [0 0 0 0] "WEBPrest"))
(def text (content "<svg onload=alert(1)></svg>"))
