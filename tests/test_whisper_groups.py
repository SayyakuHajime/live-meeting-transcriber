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
