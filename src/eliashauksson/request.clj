(ns eliashauksson.request
  "What a request says about who sent it."
  (:require [clojure.string :as str])
  (:import (java.net InetAddress URI)))

(defn client-ip
  "The visitor's address. Jetty only listens on localhost, so in production the
  peer is always Nginx, which appends the real address to X-Forwarded-For.
  Only that last entry can be trusted; the client may have sent the others."
  [{:keys [headers remote-addr]}]
  (or (some-> (get headers "x-forwarded-for")
              (str/split #",")
              last
              str/trim
              not-empty)
      remote-addr))

(defn- ip-literal?
  "Guards InetAddress, which would do a DNS lookup for anything else."
  [s]
  (boolean
   (and s
        (<= (count s) 45)
        (or (re-matches #"((25[0-5]|2[0-4]\d|1?\d?\d)\.){3}(25[0-5]|2[0-4]\d|1?\d?\d)" s)
            (and (str/includes? s ":")
                 (re-matches #"[0-9a-fA-F:][0-9a-fA-F:.]*" s))))))

(defn rate-key
  "What to count a client under: an IPv4 address, or the /64 of an IPv6 one,
  since a single host usually controls that whole range."
  [ip]
  (or (when (ip-literal? ip)
        (try
          (let [address (.getAddress (InetAddress/getByName ip))]
            (if (= 4 (alength address))
              (str/join "." (map #(bit-and % 0xff) address))
              (str (str/join ":" (map #(format "%02x" (bit-and % 0xff))
                                      (take 8 address)))
                   "/64")))
          (catch java.net.UnknownHostException _ nil)))
      "unknown"))

(defn cross-site?
  "True if a browser says another site made it send this request. Clients that
  send neither header pass."
  [{:keys [headers]}]
  (let [origin (get headers "origin")]
    (or (= "cross-site" (get headers "sec-fetch-site"))
        (and (some? origin)
             (let [authority (try (.getRawAuthority (URI. origin))
                                  (catch java.net.URISyntaxException _ nil))]
               (not (and authority
                         (.equalsIgnoreCase ^String authority
                                            (str (get headers "host"))))))))))
