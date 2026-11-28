(ns eliashauksson.spam-test
  (:require [clojure.test :refer [deftest is]]
            [eliashauksson.spam :as spam]))

(defn- text
  "`n` characters without long repeats or low entropy."
  [n]
  (apply str (take n (cycle "abcdefghij klmnop"))))

(def ^:private form
  {:name "Ada" :email "ada@example.com" :message "Hello there, nice site!"})

(defn- reason [changes]
  (spam/structural-reason (merge form changes)))

(deftest ordinary-form-passes
  (is (nil? (reason {}))))

(deftest length-limits
  (is (= :invalid_name_length (reason {:name "A"})))
  (is (nil? (reason {:name "Al"})))
  (is (nil? (reason {:name (text 100)})))
  (is (= :invalid_name_length (reason {:name (text 101)})))
  (is (nil? (reason {:email (str (text 242) "@example.com")})))
  (is (= :invalid_email_length (reason {:email (str (text 243) "@example.com")})))
  (is (= :invalid_message_length (reason {:message (text 9)})))
  (is (nil? (reason {:message (text 10)})))
  (is (nil? (reason {:message (text 5000)})))
  (is (= :invalid_message_length (reason {:message (text 5001)}))))

(deftest lengths-count-code-points
  (is (nil? (reason {:name (apply str (repeat 50 "😀a"))}))))

(deftest repeated-characters
  (is (false? (spam/repeated-characters? "aaaaa")))
  (is (true? (spam/repeated-characters? "aaaaaa")))
  (is (false? (spam/repeated-characters? "a          b")))
  (is (false? (spam/repeated-characters? "a      b")))
  (is (= :repeated_characters (reason {:message "Hello!!!!!!!!!"}))))

(deftest low-entropy
  (is (false? (spam/low-entropy? (apply str (take 79 (cycle "ab"))))))
  (is (true? (spam/low-entropy? (apply str (take 80 (cycle "ab"))))))
  (is (true? (spam/low-entropy? (apply str (take 200 (cycle "aB Ab "))))))
  (is (false? (spam/low-entropy? (text 200))))
  (is (= :low_entropy (reason {:message (apply str (take 80 (cycle "ab")))}))))

(deftest disposable-domains
  (doseq [email ["a@mailinator.com" "a@x.mailinator.com" "a@MAILINATOR.COM."]]
    (is (spam/disposable-email? email) email))
  (doseq [email ["a@notmailinator.com" "a@example.com" "mailinator.com" "a@"]]
    (is (not (spam/disposable-email? email)) email))
  (is (= :disposable_email (reason {:email "a@yopmail.com"}))))

(deftest traps
  (is (not (spam/trap-triggered? {})))
  (is (not (spam/trap-triggered? {"company" "" "website" "  "})))
  (doseq [field spam/trap-fields]
    (is (spam/trap-triggered? {field "1"}) field)
    (is (spam/trap-triggered? {field ["" ""]}) field)))
