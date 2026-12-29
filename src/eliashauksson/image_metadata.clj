(ns eliashauksson.image-metadata
  "Removes everything from an image that isn't needed to show it: where and
  when a photo was taken, the camera, comments, thumbnails and anything
  appended to the file. Pixels are copied, never decoded.

  Each format keeps only a list of known parts, so that a kind of metadata
  nobody thought of is dropped too. The one thing carried over is which way up
  a photo is, rewritten as the only entry of a new Exif block.

  Also the one place that tells an image's type from its bytes (`image-type`)."
  (:import (java.io ByteArrayOutputStream)
           (java.util Arrays)
           (java.util.zip CRC32)))

(defn- broken! []
  (throw (ex-info "Not a complete image" {::broken true})))

(defn- u8 [^bytes data i]
  (bit-and (aget data i) 0xff))

(defn- be16 [data i]
  (+ (* 256 (u8 data i)) (u8 data (inc i))))

(defn- be32 [data i]
  (+ (* 65536 (be16 data i)) (be16 data (+ i 2))))

(defn- le16 [data i]
  (+ (u8 data i) (* 256 (u8 data (inc i)))))

(defn- le32 [data i]
  (+ (le16 data i) (* 65536 (le16 data (+ i 2)))))

(defn- slice
  "The bytes from `from` to `to`, which both have to be inside `data`."
  ^bytes [^bytes data from to]
  (when-not (<= 0 from to (alength data))
    (broken!))
  (Arrays/copyOfRange data (int from) (int to)))

(defn- latin-1 ^bytes [^String s]
  (.getBytes s "ISO-8859-1"))

(defn- starts-with? [^bytes data offset ^String prefix]
  (let [expected (latin-1 prefix)
        end (+ offset (alength expected))]
    (and (<= end (alength data))
         (Arrays/equals (Arrays/copyOfRange data (int offset) (int end)) expected))))

(defn- text-at [data from to]
  (String. (slice data from to) "ISO-8859-1"))

(defn- octets ^bytes [& values]
  (byte-array (map unchecked-byte values)))

(defn- concat-bytes ^bytes [& parts]
  (let [out (ByteArrayOutputStream.)]
    (doseq [^bytes part parts]
      (.write out part))
    (.toByteArray out)))

(defn- int-octets [value order]
  (let [big (map #(bit-and (bit-shift-right value %) 0xff) [24 16 8 0])]
    (apply octets (if (= :little order) (reverse big) big))))

;; Orientation

(defn orientation
  "The Exif orientation, 2 to 8, in a TIFF block, or nil if there is none or
  it says the picture is already upright."
  [^bytes tiff]
  (try
    (let [[read16 read32] (case (text-at tiff 0 2)
                            "II" [le16 le32]
                            "MM" [be16 be32]
                            [nil nil])]
      (when read16
        (let [ifd (read32 tiff 4)
              entry (first (filter #(= 0x0112 (read16 tiff %))
                                   (map #(+ ifd 2 (* 12 %)) (range (read16 tiff ifd)))))
              value (some->> entry (+ 8) (read16 tiff))]
          (when (and value (<= 2 value 8))
            value))))
    ;; Unreadable Exif is dropped like the rest.
    (catch IndexOutOfBoundsException _ nil)
    ;; An offset too large for an array index.
    (catch ArithmeticException _ nil)
    (catch clojure.lang.ExceptionInfo _ nil)))

(defn- orientation-tiff
  "A TIFF block that says `value` and nothing else."
  ^bytes [value]
  (octets 0x4D 0x4D 0 0x2A 0 0 0 8
          0 1
          0x01 0x12 0 3 0 0 0 1 0 value 0 0
          0 0 0 0))

;; JPEG: segments of `FF marker length data`, with the compressed picture
;; following each start-of-scan segment.

(defn- jpeg-segment [marker ^bytes payload]
  (let [length (+ 2 (alength payload))]
    (concat-bytes (octets 0xFF marker (quot length 256) (mod length 256)) payload)))

(defn- kept-jpeg-segment
  "What to write for a segment, or nil to drop it."
  [marker ^bytes payload]
  (cond
    ;; JFIF, without the thumbnail it may hold.
    (= 0xE0 marker) (when (starts-with? payload 0 "JFIF\u0000")
                      (jpeg-segment marker (concat-bytes (slice payload 0 12) (octets 0 0))))
    (= 0xE1 marker) (when (starts-with? payload 0 "Exif\u0000\u0000")
                      (when-let [value (orientation (slice payload 6 (alength payload)))]
                        (jpeg-segment marker (concat-bytes (latin-1 "Exif\u0000\u0000")
                                                           (orientation-tiff value)))))
    ;; The colour profile. Other APP2 segments list further pictures.
    (= 0xE2 marker) (when (starts-with? payload 0 "ICC_PROFILE\u0000")
                      (jpeg-segment marker payload))
    ;; Without Adobe's, some colours decode wrong.
    (= 0xEE marker) (when (starts-with? payload 0 "Adobe")
                      (jpeg-segment marker (slice payload 0 12)))
    ;; Other application segments and comments.
    (or (<= 0xE0 marker 0xEF) (= 0xFE marker)) nil
    ;; What decoding needs: frames, tables and scans.
    (or (<= 0xC0 marker 0xCF) (<= 0xDA marker 0xDF)) (jpeg-segment marker payload)
    :else (broken!)))

(defn- scan-end
  "Where the compressed data starting at `from` ends: at the next marker."
  [^bytes data from]
  (loop [i (long from)]
    (if (= 0xFF (u8 data i))
      (let [following (u8 data (inc i))]
        ;; FF 00 is a literal FF, D0 to D7 restart markers, FF FF padding.
        (if (or (= 0 following) (= 0xFF following) (<= 0xD0 following 0xD7))
          (recur (inc i))
          i))
      (recur (inc i)))))

(defn- strip-jpeg [^bytes data]
  (let [out (ByteArrayOutputStream.)]
    (.write out (octets 0xFF 0xD8))
    (loop [pos 2, scanned? false]
      (when-not (= 0xFF (u8 data pos))
        (broken!))
      (let [marker (u8 data (inc pos))]
        (cond
          (= 0xFF marker) (recur (inc pos) scanned?)
          ;; The end. Further pictures and videos get appended after it.
          (= 0xD9 marker) (if scanned?
                            (.write out (octets 0xFF 0xD9))
                            (broken!))
          :else
          (let [length (be16 data (+ pos 2))
                following (+ pos 2 length)
                payload (slice data (+ pos 4) following)]
            (some->> ^bytes (kept-jpeg-segment marker payload) (.write out))
            (if (= 0xDA marker)
              (let [end (scan-end data following)]
                (.write out (slice data following end))
                (recur end true))
              (recur following scanned?))))))
    (.toByteArray out)))

;; PNG: chunks of `length type data checksum`.

(def ^:private png-chunks
  #{"IHDR" "PLTE" "IDAT" "IEND"
    ;; Transparency and colour.
    "tRNS" "gAMA" "cHRM" "sRGB" "iCCP" "sBIT" "bKGD" "pHYs" "cICP" "mDCV" "cLLI"
    ;; Animation.
    "acTL" "fcTL" "fdAT"})

(defn- png-chunk [chunk-type ^bytes payload]
  (let [body (concat-bytes (latin-1 chunk-type) payload)
        checksum (doto (CRC32.) (.update body))]
    (concat-bytes (int-octets (alength payload) :big)
                  body
                  (int-octets (.getValue checksum) :big))))

(defn- strip-png [^bytes data]
  (let [out (ByteArrayOutputStream.)]
    (.write out (slice data 0 8))
    (loop [pos 8, first? true]
      (let [length (be32 data pos)
            chunk-type (text-at data (+ pos 4) (+ pos 8))
            end (+ pos 12 length)
            chunk (slice data pos end)]
        (when (not= first? (= "IHDR" chunk-type))
          (broken!))
        (cond
          (png-chunks chunk-type) (.write out chunk)
          (= "eXIf" chunk-type)
          (when-let [value (orientation (slice data (+ pos 8) (- end 4)))]
            (.write out ^bytes (png-chunk "eXIf" (orientation-tiff value))))
          ;; A capital first letter means the picture needs it.
          (Character/isUpperCase (.charAt ^String chunk-type 0)) (broken!))
        (when-not (= "IEND" chunk-type)
          (recur end false))))
    (.toByteArray out)))

;; WebP: a RIFF file of `type length data` chunks, padded to even lengths.

(defn- riff-chunks
  "The `[type data]` chunks from `from` to `to`."
  [data from to]
  (loop [pos from, chunks []]
    (if (>= pos to)
      chunks
      (let [length (le32 data (+ pos 4))
            end (+ pos 8 length)]
        (when (> end to)
          (broken!))
        (recur (+ end (mod length 2))
               (conj chunks [(text-at data pos (+ pos 4)) (slice data (+ pos 8) end)]))))))

(defn- riff-chunk [[chunk-type ^bytes payload]]
  (concat-bytes (latin-1 chunk-type)
                (int-octets (alength payload) :little)
                payload
                (byte-array (mod (alength payload) 2))))

(def ^:private webp-chunks
  #{"VP8 " "VP8L" "VP8X" "ALPH" "ANIM" "ANMF" "ICCP"})

(def ^:private webp-frame-chunks #{"VP8 " "VP8L" "ALPH"})

(defn- clean-frame
  "An animation frame holds a 16 byte header and chunks of its own."
  [^bytes frame]
  (->> (riff-chunks frame 16 (alength frame))
       (filter (comp webp-frame-chunks first))
       (map riff-chunk)
       (apply concat-bytes (slice frame 0 16))))

(def ^:private exif-flag 0x08)
(def ^:private xmp-flag 0x04)

(defn- exif-orientation [^bytes payload]
  (orientation (if (starts-with? payload 0 "Exif\u0000\u0000")
                 (slice payload 6 (alength payload))
                 payload)))

(defn- strip-webp [^bytes data]
  (let [end (+ 8 (le32 data 4))
        _ (when (> end (alength data)) (broken!))
        chunks (riff-chunks data 12 end)
        present (set (map first chunks))
        ;; Only the extended format, which has VP8X, can say it has Exif.
        upright (when (present "VP8X")
                  (some (fn [[chunk-type payload]]
                          (when (= "EXIF" chunk-type)
                            (exif-orientation payload)))
                        chunks))
        _ (when-not (some present ["VP8 " "VP8L" "ANMF"]) (broken!))
        kept (for [[chunk-type ^bytes payload] chunks
                   :when (webp-chunks chunk-type)]
               [chunk-type
                (case chunk-type
                  "VP8X" (let [header (aclone payload)
                               flags (bit-and-not (u8 header 0) exif-flag xmp-flag)]
                           (aset-byte header 0 (unchecked-byte
                                                (cond-> flags upright (bit-or exif-flag))))
                           header)
                  "ANMF" (clean-frame payload)
                  payload)])
        body (apply concat-bytes
                    (latin-1 "WEBP")
                    (map riff-chunk (concat kept
                                            (when upright
                                              [["EXIF" (orientation-tiff upright)]]))))]
    (concat-bytes (latin-1 "RIFF") (int-octets (alength ^bytes body) :little) body)))

;; GIF: images and extensions, each holding length-prefixed sub-blocks.

(defn- colour-table-bytes
  "The size of the colour table that a flags byte announces."
  [flags]
  (if (pos? (bit-and flags 0x80))
    (* 3 (bit-shift-left 2 (bit-and flags 0x07)))
    0))

(defn- sub-blocks
  "The `[from to]` ranges of the sub-blocks at `from`, each with its length
  byte, and where the data after their terminator starts."
  [data from]
  (loop [pos from, ranges []]
    (let [length (u8 data pos)]
      (if (zero? length)
        [ranges (inc pos)]
        (recur (+ pos 1 length) (conj ranges [pos (+ pos 1 length)]))))))

(defn- kept-gif-extension
  "What to write for an extension, or nil to drop it."
  [data label ranges]
  (let [blocks (map (fn [[from to]] (slice data from to)) ranges)
        [^bytes header & others] blocks
        rebuild #(apply concat-bytes (octets 0x21 label) (concat % [(octets 0)]))]
    (case (long label)
      ;; Frame timing and transparency.
      0xF9 (when (and header (= 5 (alength header)))
             (rebuild [header]))
      ;; How often an animation repeats.
      0xFF (when (and header
                      (or (starts-with? header 1 "NETSCAPE2.0")
                          (starts-with? header 1 "ANIMEXTS1.0"))
                      (= 12 (alength header)))
             (rebuild (cons header (filter (fn [^bytes block]
                                             (and (= 4 (alength block))
                                                  (= 1 (u8 block 1))))
                                           others))))
      nil)))

(defn- strip-gif [^bytes data]
  (let [out (ByteArrayOutputStream.)
        start (+ 13 (colour-table-bytes (u8 data 10)))]
    (.write out (slice data 0 start))
    (loop [pos start, pictured? false]
      (case (long (u8 data pos))
        ;; The end; anything after it is dropped.
        0x3B (if pictured?
               (.write out (octets 0x3B))
               (broken!))
        0x2C (let [table (colour-table-bytes (u8 data (+ pos 9)))
                   ;; Descriptor, colour table, one byte of LZW code size.
                   [_ end] (sub-blocks data (+ pos 10 table 1))]
               (.write out (slice data pos end))
               (recur end true))
        0x21 (let [[ranges end] (sub-blocks data (+ pos 2))]
               (some->> ^bytes (kept-gif-extension data (u8 data (inc pos)) ranges)
                        (.write out))
               (recur end pictured?))
        (broken!)))
    (.toByteArray out)))

(defn image-type
  "What the first bytes say the content is: :jpeg, :png, :gif, :webp or nil."
  [^bytes data]
  (cond
    (starts-with? data 0 "ÿØÿ") :jpeg
    (starts-with? data 0 "\u0089PNG\r\n\u001a\n") :png
    (or (starts-with? data 0 "GIF87a") (starts-with? data 0 "GIF89a")) :gif
    (and (starts-with? data 0 "RIFF") (starts-with? data 8 "WEBP")) :webp))

(defn strip
  "The image without its metadata, or nil if `data` isn't a complete JPEG, PNG,
  GIF or WebP."
  ^bytes [^bytes data]
  (try
    (case (image-type data)
      :jpeg (strip-jpeg data)
      :png (strip-png data)
      :gif (strip-gif data)
      :webp (strip-webp data)
      nil)
    (catch IndexOutOfBoundsException _ nil)
    (catch clojure.lang.ExceptionInfo e
      (when-not (::broken (ex-data e))
        (throw e)))))
