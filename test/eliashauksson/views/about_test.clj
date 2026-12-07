(ns eliashauksson.views.about-test
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is]]
            [eliashauksson.views.about :as about]))

(def ^:private text
  {:nav_home "Home" :nav_about "About" :nav_contact "Contact" :about_title "About me"
   :nav_toggle "Toggle navigation" :nav_language "Language"
   :about_intro "First line\nSecond <line>" :about_label "Profile"
   :about_description "About description"})

(defn- render [about-md]
  (about/render {:lang :en :text text :about-md about-md}))

(deftest renders-intro-label-and-body
  (let [html (render "One **bold**.\n\nTwo.")]
    (is (str/includes? html "<title>Elías Hauksson - About me</title>"))
    (is (str/includes? html "First line<br />Second &lt;line&gt;"))
    (is (str/includes? html "<div class=\"about-page__label\">Profile</div>"))
    (is (str/includes? html "<p>One <strong>bold</strong>.</p><p>Two.</p>"))))

(deftest markdown-cannot-inject-markup
  (let [html (render "<script>x</script> [a](javascript:x) [b](/\"onclick=\"x)")]
    (is (str/includes? html "&lt;script&gt;x&lt;/script&gt;"))
    (is (not (str/includes? html "javascript:")))
    (is (str/includes? html "href=\"/&quot;onclick=&quot;x\""))))
