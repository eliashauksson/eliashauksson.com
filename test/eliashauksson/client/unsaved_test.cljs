(ns eliashauksson.client.unsaved-test
  (:require [cljs.test :refer [deftest is]]
            [eliashauksson.client.unsaved :as unsaved]))

(def ^:private server {"title" "A" "body" "text"})

(deftest changes-are-unsaved
  (is (not (unsaved/dirty? false server server)))
  (is (unsaved/dirty? false server (assoc server "body" "more"))))

(deftest text-the-server-sent-back-unsaved-stays-unsaved
  (is (unsaved/dirty? true server server)))

(deftest only-a-backup-that-differs-is-offered
  (is (not (unsaved/offer-backup? nil server)))
  (is (not (unsaved/offer-backup? {"values" server} server)))
  ;; A field the page no longer has doesn't count.
  (is (not (unsaved/offer-backup? {"values" (assoc server "lang" "en")} server)))
  (is (unsaved/offer-backup? {"values" (assoc server "body" "lost")} server)))

(deftest only-what-was-saved-is-forgotten
  (is (unsaved/saved-backup? {"values" server} {"values" server}))
  (is (not (unsaved/saved-backup? {"values" (assoc server "body" "newer")}
                                  {"values" server})))
  (is (not (unsaved/saved-backup? nil {"values" server}))))

(deftest ctrl-or-command-s-saves
  (is (unsaved/save-shortcut? {:key "s" :ctrl? true}))
  (is (unsaved/save-shortcut? {:key "s" :meta? true}))
  (is (not (unsaved/save-shortcut? {:key "s"})))
  (is (not (unsaved/save-shortcut? {:key "S" :ctrl? true :shift? true})))
  (is (not (unsaved/save-shortcut? {:key "s" :ctrl? true :alt? true}))))
