(ns eliashauksson.rate-limit
  "In-memory, moving-window rate limiting. Limits are data:
  `[{:max 2 :window-ms 60000} ...]`, and all of them have to hold.")

(def default-max-keys 10000)

(defn- largest-window [limits]
  (apply max (map :window-ms limits)))

(defn- recent
  "The hits that still fall inside a window of `window-ms` ending at `now`."
  [history now window-ms]
  (filterv #(< (- now %) window-ms) history))

(defn attempt
  "One attempt at `now` given the times of earlier allowed ones. Returns
  `{:allowed? bool :history [...]}`; denied attempts don't count."
  [history now limits]
  (let [history (recent history now (largest-window limits))
        allowed? (every? (fn [{:keys [window-ms] limit :max}]
                           (< (count (recent history now window-ms)) limit))
                         limits)]
    {:allowed? allowed?
     :history (cond-> history allowed? (conj now))}))

(defn- prune
  "Drops keys without a hit in any window, so the map stays small."
  [entries now window-ms]
  (into {}
        (filter (fn [[_ {:keys [history]}]]
                  (seq (recent history now window-ms))))
        entries))

(defn- step
  "The limiter's next state. `:decision` is the answer for this call."
  [{:keys [entries full?]} k now limits max-keys]
  (let [entries (prune entries now (largest-window limits))
        entry (get entries k)]
    (if (and (nil? entry) (>= (count entries) max-keys))
      {:entries entries
       :full? true
       :decision {:allowed? false :report (when-not full? :limiter_full)}}
      (let [{:keys [allowed? history]} (attempt (:history entry []) now limits)]
        {:entries (assoc entries k {:history history :denied? (not allowed?)})
         :full? (and full? (some? entry))
         :decision {:allowed? allowed?
                    :report (when-not (or allowed? (:denied? entry))
                              :rate_limit)}}))))

(defn limiter
  "Returns `(fn [k now] decision)`. A decision is `{:allowed? bool :report r}`.
  `:report` is set only on the first denial in a row, so that a flood doesn't
  also flood the log. At most `max-keys` keys are tracked, and further new
  ones are denied."
  ([limits] (limiter limits default-max-keys))
  ([limits max-keys]
   (let [state (atom {:entries {}})]
     (fn [k now]
       (:decision (swap! state step k now limits max-keys))))))
