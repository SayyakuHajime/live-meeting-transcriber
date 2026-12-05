import json

from lmt.ambient import MAX_TEXT, Ambient


def final(i, text="hello there", speaker="sys:1"):
    return {"id": i, "speaker": speaker, "name": "Speaker 1", "text": text, "lang": "en"}


def run(a, events):
    """events: (now, recording, lag, last_final) -> list of (now, message) that were sent."""
    sent = []
    for now, rec, lag, last in events:
        m = a.update(now=now, recording=rec, started_at=1000.0, lag=lag, last_final=last)
        if m:
            sent.append((now, m))
    return sent


def test_start_and_stop_are_sent_immediately():
    a = Ambient()
    out = run(a, [(0.0, True, 0.0, None), (0.1, True, 0.0, None), (0.5, False, 0.0, None)])
    assert [m["recording"] for _, m in out] == [True, False]


def test_sentences_are_never_sent_more_often_than_the_interval_and_the_newest_wins():
    a = Ambient(min_interval=2.0)
    # a new sentence every 0.1 s for 6 s; `last_final` always carries the newest id and text
    ev = [(0.0, True, 0.0, None)] + [(t / 10, True, 0.0, final(t, text=f"sentence {t}")) for t in range(1, 61)]
    out = run(a, ev)
    assert [round(t, 1) for t, _ in out] == [0.0, 2.0, 4.0, 6.0]
    assert [m["last"]["text"] for _, m in out[1:]] == ["sentence 20", "sentence 40", "sentence 60"]


def test_latency_jitter_alone_sends_nothing_but_a_real_change_waits_for_the_heartbeat():
    a = Ambient(heartbeat=3.0)
    out = run(a, [(0.0, True, 1.00, final(1)), (0.5, True, 1.10, final(1)), (1.0, True, 1.20, final(1)),
                  (1.5, True, 2.60, final(1)), (3.1, True, 2.60, final(1))])
    assert len(out) == 2 and out[1][0] == 3.1 and out[1][1]["lag"] == 2.6


def test_payload_is_small_and_long_text_keeps_its_end():
    a = Ambient()
    long = "word " * 400
    out = run(a, [(0.0, True, 1.234, final(1, text=long + "THE END"))])
    msg = out[0][1]
    assert len(json.dumps(msg, ensure_ascii=False).encode()) < 1024
    assert msg["last"]["text"].endswith("THE END") and len(msg["last"]["text"]) <= MAX_TEXT
    assert msg["started_at"] == 1000.0 and msg["protocol"] == 1 and msg["lag"] == 1.2


def test_japanese_text_stays_under_the_cap_in_bytes():
    out = run(Ambient(), [(0.0, True, 0.0, final(1, text="電子処方箋トラブルで使えない" * 40))])
    assert len(json.dumps(out[0][1], ensure_ascii=False).encode()) < 1024
