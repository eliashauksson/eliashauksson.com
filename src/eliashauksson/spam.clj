(ns eliashauksson.spam
  "Content checks that mark a contact form submission as spam."
  (:require [clojure.string :as str]))

(def min-name-length 2)
(def max-name-length 100)
(def max-email-length 254)
(def min-message-length 10)
(def max-message-length 5000)
(def low-entropy-min-length 80)
(def low-entropy-threshold 1.6)

(def trap-fields
  "Hidden form fields that people leave empty and bots tend to fill in."
  ["company" "website" "contact_confirm"])

(def disposable-domains
  #{"10minutemail.com" "10minutemail.net" "dispostable.com" "fakeinbox.com"
    "getnada.com" "grr.la" "guerrillamail.biz" "guerrillamail.com"
    "guerrillamail.de" "guerrillamail.net" "guerrillamail.org"
    "guerrillamailblock.com" "maildrop.cc" "mailinator.com" "sharklasers.com"
    "temp-mail.org" "tempmail.com" "tempmail.io" "tempmail.net"
    "throwawaymail.com" "trashmail.com" "yopmail.com"})

(defn trap-triggered?
  "True if any trap field has a value. A repeated field arrives as a vector,
  which the real form never sends, so that counts too."
  [params]
  (boolean (some (fn [field]
                   (let [value (get params field)]
                     (and (some? value)
                          (not (and (string? value) (str/blank? value))))))
                 trap-fields)))

(defn- length
  "Length in code points, so an emoji counts once."
  [^String s]
  (.codePointCount s 0 (.length s)))

(defn repeated-characters?
  "True if one non-space character appears six or more times in a row."
  [message]
  (boolean (re-find #"(?U)([^\s])\1{5,}" message)))

(defn- entropy
  "Shannon entropy in bits per item."
  [items]
  (let [total (count items)]
    (- (reduce (fn [sum n]
                 (let [p (/ (double n) total)]
                   (+ sum (* p (/ (Math/log p) (Math/log 2))))))
               0.0
               (vals (frequencies items))))))

(defn low-entropy?
  "True for a long message made of very few distinct characters. Short ones
  are never judged."
  [message]
  (let [compact (-> message (str/replace #"(?U)\s+" "") str/lower-case)
        code-points (vec (.toArray (.codePoints ^String compact)))]
    (and (>= (count code-points) low-entropy-min-length)
         (< (entropy code-points) low-entropy-threshold))))

(defn disposable-email?
  "True for an address at a throwaway mail provider or one of its subdomains."
  [email]
  (if-let [at (str/last-index-of email "@")]
    (let [labels (-> (subs email (inc at)) str/trim str/lower-case (str/split #"\."))]
      ;; Every suffix of the domain: a.b.c, b.c, c
      (boolean (some #(disposable-domains (str/join "." %))
                     (take-while seq (iterate rest labels)))))
    false))

(defn structural-reason
  "Why this form looks like spam, as a keyword, or nil if it doesn't."
  [{:keys [name email message]}]
  (cond
    (not (<= min-name-length (length name) max-name-length)) :invalid_name_length
    (> (length email) max-email-length) :invalid_email_length
    (not (<= min-message-length (length message) max-message-length)) :invalid_message_length
    (repeated-characters? message) :repeated_characters
    (low-entropy? message) :low_entropy
    (disposable-email? email) :disposable_email))
