(ns eliashauksson.request-test
  (:require [clojure.test :refer [deftest is]]
            [eliashauksson.request :as request]))

(deftest client-ip-trusts-only-the-last-forwarded-entry
  (is (= "2.2.2.2" (request/client-ip {:headers {"x-forwarded-for" "9.9.9.9, 2.2.2.2"}
                                       :remote-addr "127.0.0.1"})))
  (is (= "127.0.0.1" (request/client-ip {:headers {} :remote-addr "127.0.0.1"})))
  (is (= "127.0.0.1" (request/client-ip {:headers {"x-forwarded-for" ""}
                                         :remote-addr "127.0.0.1"}))))

(deftest ipv4-is-counted-per-address
  (is (= "203.0.113.7" (request/rate-key "203.0.113.7")))
  (is (= "203.0.113.7" (request/rate-key "::ffff:203.0.113.7"))))

(deftest ipv6-is-counted-per-64-block
  (is (= (request/rate-key "2001:db8:1:2::1")
         (request/rate-key "2001:0db8:0001:0002:ffff:ffff:ffff:ffff")))
  (is (not= (request/rate-key "2001:db8:1:2::1")
            (request/rate-key "2001:db8:1:3::1"))))

(deftest anything-else-shares-one-key
  (doseq [ip [nil "" "localhost" "example.com" "999.1.1.1" "1.2.3" ":::::" "fe80::1%eth0"]]
    (is (= "unknown" (request/rate-key ip)) (str ip))))

(deftest cross-site-requests
  (let [cross-site? (fn [headers]
                      (request/cross-site? {:headers (assoc headers "host" "example.com")}))]
    (is (not (cross-site? {})))
    (is (not (cross-site? {"origin" "https://example.com" "sec-fetch-site" "same-origin"})))
    (is (cross-site? {"sec-fetch-site" "cross-site"}))
    (is (cross-site? {"origin" "https://evil.test"}))
    (is (cross-site? {"origin" "https://example.com.evil.test"}))
    (is (cross-site? {"origin" "null"}))
    (is (cross-site? {"origin" "not a url"}))))
