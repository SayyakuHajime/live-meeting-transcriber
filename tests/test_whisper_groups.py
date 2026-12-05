from lmt.whisper_worker import group_by_language, pick_language


def test_neighbouring_units_of_one_language_merge_and_switches_split():
    units = [(0, 10), (12, 20), (22, 30), (32, 40)]
    assert group_by_language(units, ["id", "id", "ja", "id"]) == [(0, 20, "id"), (22, 30, "ja"), (32, 40, "id")]


def test_unit_too_short_to_detect_joins_the_previous_group():
    assert group_by_language([(0, 10), (12, 14), (16, 30)], ["ja", None, "ja"]) == [(0, 30, "ja")]
    assert group_by_language([(0, 5), (6, 20)], [None, "ja"]) == [(0, 20, "ja")]


def test_japanese_wins_when_it_is_a_real_contender():
    assert pick_language([("id", 0.55), ("ja", 0.42), ("en", 0.03)], None) == "ja"
    assert pick_language([("id", 0.97), ("ja", 0.01)], None) == "id"


class _Fake:
    def __init__(self, probs):
        self.probs, self.calls = probs, 0

    def detect_language(self, audio):
        self.calls += 1
        return None, None, list(self.probs.items())


def _lid(small, big=None):
    from lmt.whisper_worker import LanguageId
    return LanguageId(big or _Fake({"id": 1.0}), small)


def test_sure_indonesian_from_the_small_model_skips_turbo():
    small, big = _Fake({"id": 0.95, "ja": 0.01}), _Fake({"ja": 1.0})
    assert _lid(small, big)([0.0] * 48000, None) == "id" and big.calls == 0


def test_english_or_uncertain_or_short_is_turbos_call():
    for probs, n in (({"en": 0.95, "id": 0.02}, 48000), ({"id": 0.6, "ja": 0.35}, 48000), ({"id": 0.95}, 8000)):
        small, big = _Fake(probs), _Fake({"ja": 0.97})
        assert _lid(small, big)([0.0] * n, None) == "ja" and big.calls == 1


async def test_partial_never_waits_for_the_gpu():
    import asyncio
    from lmt.refine import Refiner
    r = Refiner()
    async with r._lock:                      # a final is running
        assert await r.partial(b"\0" * 3200) is None
    r._finals = 1                            # a final is queued
    assert await r.partial(b"\0" * 3200) is None


def test_uniform_utterance_skips_per_unit_language_id():
    from lmt.whisper_worker import LanguageId
    audio = [0.0] * 48000
    lid = LanguageId(_Fake({"id": 1.0}), _Fake({"en": 0.99, "id": 0.005}))
    assert lid.uniform(audio, "en") == "en"
    assert lid.uniform(audio, None) is None                       # no previous language: no shortcut
    assert LanguageId(_Fake({}), _Fake({"id": 0.97, "ja": 0.03})).uniform(audio, "id") is None   # a trace of Japanese
    assert LanguageId(_Fake({}), _Fake({"id": 0.95, "en": 0.05})).uniform(audio, "id") is None

