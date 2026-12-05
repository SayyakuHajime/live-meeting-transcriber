"""The throttled "ambient" stream for system surfaces (status-bar chips, lock-screen cards, widgets).

Phones and watches refresh these surfaces on a budget (iOS Live Activity payloads are capped at 4 KB and
updates are rationed; Android promoted notifications are rate-limited). They must not be fed from the
per-token stream. This class decides *when* an `ambient` message is worth sending and builds it:

* immediately when recording starts or stops;
* when a new sentence has been finalized, but never more often than `min_interval` seconds;
* otherwise only as a heartbeat every `heartbeat` seconds, and only if the latency changed noticeably.

The elapsed time is not sent as a counter. The client runs its own timer from `started_at`
(Android `setUsesChronometer`, iOS `Text(timerInterval:)`), so nothing has to be sent to keep it ticking.
"""
from __future__ import annotations

PROTOCOL = 1
MAX_TEXT = 240          # characters of the latest sentence (keeps the payload far below 1 KB)


class Ambient:
    def __init__(self, min_interval: float = 2.0, heartbeat: float = 3.0):
        self.min_interval, self.heartbeat = min_interval, heartbeat
        self._seq = 0
        self._sent_at = -1e9
        self._sent: tuple | None = None       # what the last message said: (recording, final id, lag bucket)

    def update(self, *, now: float, recording: bool, started_at: float | None, lag: float,
               last_final: dict | None) -> dict | None:
        """Return the message to broadcast, or None. `now` is monotonic seconds, `started_at` unix seconds."""
        final_id = last_final["id"] if last_final else None
        lag_bucket = round(lag * 2) / 2          # 0.5 s steps: jitter must not cause updates
        state = (recording, final_id, lag_bucket)
        if state == self._sent:
            return None
        recording_changed = self._sent is None or state[0] != self._sent[0]
        final_changed = self._sent is None or state[1] != self._sent[1]
        waited = now - self._sent_at
        if not recording_changed:
            if final_changed and waited < self.min_interval:
                return None                       # a newer sentence will be sent when the interval is up
            if not final_changed and waited < self.heartbeat:
                return None                       # latency only: heartbeat pace
        self._sent, self._sent_at = state, now
        self._seq += 1
        return self.message(recording, started_at, lag, last_final)

    def message(self, recording: bool, started_at: float | None, lag: float, last_final: dict | None) -> dict:
        msg: dict = {"type": "ambient", "protocol": PROTOCOL, "seq": self._seq, "recording": recording,
                     "started_at": round(started_at, 3) if started_at is not None else None, "lag": round(lag, 1)}
        if last_final:
            text = last_final["text"].strip()
            if len(text) > MAX_TEXT:
                text = "…" + text[-(MAX_TEXT - 1):]       # the end of a long sentence is the live part
            msg["last"] = {"speaker": last_final["speaker"], "name": last_final["name"], "text": text,
                           "lang": last_final.get("lang", "")}
        return msg
