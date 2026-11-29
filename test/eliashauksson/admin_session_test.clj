(ns eliashauksson.admin-session-test
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is]]
            [eliashauksson.admin-session :as session]
            [eliashauksson.form-token :as form-token]))

(def ^:private k (session/signing-key "secret" "password" nil))

(deftest a-new-session-is-valid-until-it-expires
  (let [token (session/issue k 1000)]
    (is (true? (session/valid? k token 1000)))
    (is (true? (session/valid? k token (+ 999 session/max-age-ms))))
    (is (false? (session/valid? k token (+ 1000 session/max-age-ms))))))

(deftest rejects-tampered-and-malformed-sessions
  (let [token (session/issue k 1000)
        [_ nonce mac] (str/split token #"\.")]
    (doseq [bad [nil 1 [token] "" "abc" (str token "0") (subs token 1)
                 (str "99999999999999." nonce "." mac)]]
      (is (false? (session/valid? k bad 1000)) (pr-str bad)))))

(deftest changing-the-password-or-the-secret-ends-sessions
  (let [token (session/issue k 1000)]
    (is (false? (session/valid? (session/signing-key "secret" "other" nil) token 1000)))
    (is (false? (session/valid? (session/signing-key "secret" "password" "TOTP") token 1000)))
    (is (false? (session/valid? (session/signing-key "other" "password" nil) token 1000)))))

(deftest a-contact-form-token-is-not-a-session
  ;; The issue time is far ahead, so only the signature can reject it.
  (is (false? (session/valid? k (form-token/issue "secret" 99999999999999) 1000))))

(deftest csrf-tokens-belong-to-one-session
  (let [one (session/issue k 1000)
        other (session/issue k 1000)]
    (is (true? (session/csrf-valid? k one (session/csrf-token k one))))
    (is (false? (session/csrf-valid? k one (session/csrf-token k other))))
    (doseq [bad [nil "" "x" [(session/csrf-token k one)]]]
      (is (false? (session/csrf-valid? k one bad)) (pr-str bad)))))

(deftest matches-only-the-password
  (is (true? (session/password-matches? "päss word" "päss word")))
  (doseq [bad [nil "" "päss wor" "päss word " ["päss word"]]]
    (is (false? (session/password-matches? "päss word" bad)) (pr-str bad))))

(deftest only-plain-admin-paths-are-followed
  (doseq [path ["/admin" "/admin/" "/admin/projects" "/admin/projects/new"
                "/admin/projects/en/my_file" "/admin/projects/en/x/delete"]]
    (is (= path (session/safe-next path))))
  (doseq [path [nil "" "/" "/home" "//x" "//evil.com/admin" "/admin//x" "/adminx"
                "/admin@x" "/admin/\\x" "/admin/../home" "/admin?x" "https://x"
                "https://x/admin" "/admin\r\nSet-Cookie: a=b" "/admin\n" ["/admin/x"]]]
    (is (= "/admin" (session/safe-next path)) (pr-str path))))

(deftest a-very-long-path-is-refused-without-crashing
  (doseq [segments [200 8000]]
    (is (= "/admin" (session/safe-next (str "/admin" (apply str (repeat segments "/a"))))))))
