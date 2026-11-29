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
  ;; Removing from the map, rarely, is much cheaper than rebuilding it.
  (reduce-kv (fn [kept k {:keys [history]}]
               (if (< (- now (peek history)) window-ms)
                 kept
                 (dissoc kept k)))
             entries
             entries))

(defn- forget-quietest
  "Drops the key whose last hit is the longest ago."
  [entries]
  (let [[quietest _] (reduce (fn [[_ oldest :as found] entry]
                               (let [hit (peek (:history (val entry)))]
                                 (if (or (nil? oldest) (< hit oldest))
                                   [(key entry) hit]
                                   found)))
                             [nil nil]
                             entries)]
    (dissoc entries quietest)))

(defn- step
  "The limiter's next state. `:decision` is the answer for this call."
  [{:keys [entries]} k now limits max-keys]
  (let [entries (prune entries now (largest-window limits))
        entry (get entries k)
        ;; Refusing new keys instead would let anyone with enough addresses
        ;; shut everyone else out.
        entries (cond-> entries
                  (and (nil? entry) (>= (count entries) max-keys)) forget-quietest)
        {:keys [allowed? history]} (attempt (:history entry []) now limits)]
    {:entries (assoc entries k {:history history :denied? (not allowed?)})
     :decision {:allowed? allowed?
                :report (when-not (or allowed? (:denied? entry))
                          :rate_limit)}}))

(defn limiter
  "Returns `(fn [k now] decision)`. A decision is `{:allowed? bool :report r}`.
  `:report` is set only on the first denial in a row, so that a flood doesn't
  also flood the log. At most `max-keys` keys are tracked; to make room for a
  new one the longest-quiet one is forgotten."
  ([limits] (limiter limits default-max-keys))
  ([limits max-keys]
   (let [state (atom {:entries {}})]
     (fn [k now]
       (:decision (swap! state step k now limits max-keys))))))
