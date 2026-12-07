(ns eliashauksson.views.contact
  "The contact page: the form and links to profiles elsewhere."
  (:require [eliashauksson.i18n :as i18n]
            [eliashauksson.views.layout :as layout]))

(def socials
  [["LinkedIn" "https://www.linkedin.com/in/el%C3%ADas-hauksson-1939b31b8/"]
   ["GitHub" "https://github.com/eliashauksson"]
   ["Strava" "https://www.strava.com/athletes/39041574"]])

(def ^:private traps
  "Fields only bots fill in; see `eliashauksson.spam/trap-fields`."
  (list [:input {:type "hidden" :name "company" :value ""}]
        [:input {:type "hidden" :name "website" :value ""}]
        [:input {:type "checkbox" :name "contact_confirm" :value "1"
                 :tabindex "-1" :autocomplete "off" :hidden true}]))

(defn- row [label field-id control]
  [:div.form-row
   [:label {:for field-id} label]
   control])

(defn- contact-form [{:keys [lang text]} {:keys [form token]}]
  (let [input (fn [field type label-key]
                (let [field-name (name field)]
                  (row (i18n/t text label-key) field-name
                       [:input {:type type :id field-name :name field-name
                                :required true :value (get form field)}])))]
    [:form.contact__form {:method "post"
                          :action (i18n/path lang "/contact")
                          :novalidate true}
     traps
     [:input {:type "hidden" :name "form_token" :value token}]
     (input :name "text" :contact_name)
     (input :email "email" :contact_email)
     (row (i18n/t text :contact_message) "message"
          [:textarea {:id "message" :name "message" :rows "6" :required true}
           (:message form)])
     [:div.form-actions
      [:button.btn {:type "submit"} (i18n/t text :contact_button)]]]))

(defn- social-links [text]
  [:aside.contact__socials {:aria-label (i18n/t text :contact_social_links)}
   [:div.contact__elsewhere (i18n/t text :contact_elsewhere)]
   [:ul
    (for [[label url] socials]
      [:li [:a {:href url :target "_blank" :rel "noopener"}
            [:span.social__label label]
            [:span.social__arrow "↗"]]])]])

(defn render
  "`:status` or `:error` is the string key of a message to show above the form,
  `:form` holds the values to fill in and `:token` goes in the hidden field."
  [{:keys [text] :as context} {:keys [status error] :as outcome}]
  (layout/page (assoc context
                      :title (i18n/t text :contact_title)
                      :description (i18n/t text :contact_description)
                      :current-page :contact
                      :path "/contact")
               [:section.contact
                [:header.contact__header
                 [:h1.contact__title (i18n/t text :contact_heading)]
                 [:p.contact__subtitle (i18n/t text :contact_subtitle)]]
                (cond
                  status [:div.alert.alert--success {:role "status"} (i18n/t text status)]
                  error [:div.alert.alert--error {:role "alert"} (i18n/t text error)])
                [:div.contact__grid
                 (contact-form context outcome)
                 (social-links text)]]))
