(ns eliashauksson.contact-test
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is]]
            [eliashauksson.contact :as contact]))

(def ^:private params
  {"name" "Ada" "email" "ada@example.com" "message" "Hello there, nice site!"})

(defn- check
  "Checks `params` with `changes`, `age` ms after the form was issued."
  ([changes] (check changes 10000))
  ([changes age]
   (contact/check (merge params changes) (when age 1000) (+ 1000 (or age 0)))))

(deftest a-good-submission-is-sent
  (is (= {:send {:name "Ada" :email "ada@example.com" :message "Hello there, nice site!"}}
         (check {}))))

(deftest the-first-failing-check-decides
  (is (= :honeypot (:spam-reason (check {"website" "x" "name" ""} nil))))
  (is (= {:error :contact_required} (check {"name" "  " "email" "bad"} nil)))
  (is (= {:error :contact_invalid_email} (check {"email" "bad"} nil)))
  (is (= {:error :contact_send_error :spam-reason :bad_token} (check {"message" "x"} nil)))
  (is (= {:error :contact_send_error :spam-reason :too_fast} (check {"message" "x"} 100)))
  (is (= {:error :contact_send_error :spam-reason :invalid_message_length}
         (check {"message" "x"}))))

(deftest token-age-limits
  (is (= :too_fast (:spam-reason (check {} 2999))))
  (is (= :too_fast (:spam-reason (check {} -5000))))
  (is (:send (check {} 3000)))
  (is (:send (check {} contact/max-token-age-ms)))
  (is (= :bad_token (:spam-reason (check {} (inc contact/max-token-age-ms))))))

(deftest fields-are-cleaned
  (is (= {:name "Ada Email: x@y.z" :email "ada@example.com" :message "one\ntwo"}
         (contact/form-params {"name" " Ada\r\nEmail:‮ x@y.z​"
                               "email" " ada@example.com\u0000 "
                               "message" "one\r\ntwo\r\n"}))))

(deftest missing-and-repeated-fields-are-empty
  (is (= contact/empty-form
         (contact/form-params {"name" ["a" "b"]}))))

(deftest email-addresses
  (doseq [email ["ada@example.com" "a.b+c@sub.example.co.uk"]]
    (is (contact/valid-email? email) email))
  (doseq [email ["ada" "ada@example" "@example.com" "ada@" "a@b.c, d@e.f"
                 "a@b.c\r\nBcc: x@y.z" "a@b.cBcc: x@y.z" "Ada <ada@example.com>"
                 "team: a@b.c;" "a b@example.com" "a@@example.com"]]
    (is (not (contact/valid-email? email)) email)))

(deftest the-log-line-cannot-be-forged
  (is (= "spam\tip=1.2.3.4\treason=honeypot\temail=a@b.c spam ip=fake"
         (contact/spam-log-line "1.2.3.4" "honeypot" "a@b.c\nspam\tip=\u001bfake")))
  (is (str/ends-with? (contact/spam-log-line nil "x" (apply str (repeat 999 "a")))
                      (str "email=" (apply str (repeat 254 "a"))))))

(deftest hostile-input-is-judged-quickly
  ;; Anyone can post these, so no check may take time that grows much faster
  ;; than the input. The bound is generous, to hold on a slow machine too.
  (let [repeated (fn [s] (apply str (repeat (quot 64000 (count s)) s)))]
    (doseq [value [(str (repeated " ") "x") (str "a@" (repeated ".")) (str "a@" (repeated "b."))
                   (repeated "a@") (repeated "\"") (repeated "(") (repeated "a@b.c,")
                   (str "\"" (repeated "\\")) (repeated "a")]
            field ["name" "email" "message"]]
      (let [params (assoc {"name" "Test Person" "email" "a@example.org"
                           "message" "Long enough to send."}
                          field value)
            start (System/nanoTime)]
        (contact/check params 0 10000)
        (contact/spam-log-line "203.0.113.1" :x value)
        (is (< (/ (- (System/nanoTime) start) 1e6) 1000)
            (str field " " (subs value 0 10)))))))
