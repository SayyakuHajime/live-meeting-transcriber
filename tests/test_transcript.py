from lmt.transcript import Transcript, split_by_speaker


def W(word, speaker, start, end):
    return {"word": word, "speaker": speaker, "start": start, "end": end}


def test_split_keeps_punctuation_when_token_counts_match():
    words = [W("it's", 3, 0.0, 0.2), W("a", 3, 0.2, 0.3), W("very", 4, 0.5, 0.7), W("important", 4, 0.7, 1.2)]
    runs = split_by_speaker("It's a very important", words)
    assert [(r[0], r[1]) for r in runs] == [(3, "It's a"), (4, "very important")]
    assert runs[1][2:] == (0.5, 1.2)


def test_split_falls_back_to_words_when_tokens_mismatch():
    words = [W("a", 1, 0, 1), W("b", 2, 1, 2)]
    runs = split_by_speaker("something else entirely", words)
    assert [r[1] for r in runs] == ["a", "b"]


def test_speaker_ordinals_follow_first_appearance_not_raw_ids():
    t = Transcript("s")
    t.add_final("sys", "hello", [W("hello", 7, 0, 1)])
    t.add_final("sys", "world", [W("world", 2, 2, 3)])
    t.add_final("sys", "again", [W("again", 7, 4, 5)])
    assert [s.speaker for s in t.segments] == ["sys:1", "sys:2", "sys:1"]
    assert t.display_name("sys:2") == "Speaker 2"


def test_mic_is_always_you_and_rename_works():
    t = Transcript("s")
    t.add_final("mic", "good morning everyone", [W("good", 0, 0, 1), W("morning", 0, 1, 2), W("everyone", 0, 2, 3)])
    assert t.segments[0].speaker == "you"
    t.rename("you", "Hazim")
    assert t.display_name("you") == "Hazim"
    t.rename("you", " ")
    assert t.display_name("you") == "You"


def test_segments_sorted_by_start_across_channels():
    t = Transcript("s")
    t.add_final("sys", "late one", [W("late", 1, 10, 11), W("one", 1, 11, 12)])
    t.add_final("mic", "early one here", [W("early", 0, 1, 2), W("one", 0, 2, 3), W("here", 0, 3, 4)])
    assert [s.text for s in t.segments] == ["early one here", "late one"]


def test_echo_of_system_audio_on_mic_is_dropped():
    t = Transcript("s")
    t.add_final("sys", "the budget was approved yesterday", [W(w, 1, i, i + 1) for i, w in enumerate("the budget was approved yesterday".split())])
    added = t.add_final("mic", "the budget was approved yesterday", [W(w, 0, 0.3 + i, 1.3 + i) for i, w in enumerate("the budget was approved yesterday".split())])
    assert added == [] and len(t.segments) == 1


def test_real_mic_speech_not_dropped_as_echo():
    t = Transcript("s")
    t.add_final("sys", "the budget was approved yesterday", [W(w, 1, i, i + 1) for i, w in enumerate("the budget was approved yesterday".split())])
    added = t.add_final("mic", "great can you send the numbers", [W(w, 0, 5 + i, 6 + i) for i, w in enumerate("great can you send the numbers".split())])
    assert len(added) == 1


def test_exports_and_persistence(tmp_path):
    t = Transcript("s", title="Weekly sync", persist_path=tmp_path / "s" / "transcript.jsonl")
    t.add_final("sys", "hello team", [W("hello", 1, 0, 1), W("team", 1, 1, 2)])
    t.add_final("sys", "next item", [W("next", 1, 3, 4), W("item", 1, 4, 5)])
    md, _ = t.export("md")
    assert md.startswith("# Weekly sync") and "hello team next item" in md  # merged turn
    srt, _ = t.export("srt")
    assert "00:00:00,000 --> 00:00:05,000" in srt and "Speaker 1: hello team next item" in srt
    lines = (tmp_path / "s" / "transcript.jsonl").read_text().splitlines()
    assert len(lines) == 2
    snap = t.snapshot()
    assert snap["speakers"][0]["share"] == 1.0


def test_title_and_rename_persist_before_first_segment(tmp_path):
    t = Transcript("s", persist_path=tmp_path / "new" / "transcript.jsonl")
    t.set_title("Standup")           # used to crash: session dir did not exist yet
    t.rename("you", "Hazim")
    meta = (tmp_path / "new" / "meta.json").read_text()
    assert "Standup" in meta and "Hazim" in meta


def _words(text, speaker, t0):
    return [W(w, speaker, t0 + i * 0.4, t0 + i * 0.4 + 0.3) for i, w in enumerate(text.split())]


def test_echo_detected_when_channels_split_the_sentence_differently():
    t = Transcript("s")
    t.add_final("sys", "I am part of the relocation act on Blackfeet from Browning Montana", _words("I am part of the relocation act on Blackfeet from Browning Montana", 1, 10))
    added = t.add_final("mic", "Uh I am part of the relocation act on Blackfeet from Browning", _words("Uh I am part of the relocation act on Blackfeet from Browning", 0, 10.4))
    assert added == []


def test_short_or_unrelated_mic_speech_survives_the_echo_filter():
    t = Transcript("s")
    t.add_final("sys", "the budget was approved yesterday by the committee", _words("the budget was approved yesterday by the committee", 1, 0))
    assert t.add_final("mic", "yes", _words("yes", 0, 1)) != []
    assert t.add_final("mic", "can you send me the numbers", _words("can you send me the numbers", 0, 2)) != []


def test_long_pause_from_same_speaker_starts_a_new_line_in_exports():
    t = Transcript("s")
    t.add_final("sys", "first thought", [W("first", 1, 0, 1), W("thought", 1, 1, 2)])
    t.add_final("sys", "still going", [W("still", 1, 3, 4), W("going", 1, 4, 5)])       # 1 s gap: same paragraph
    t.add_final("sys", "after a long silence", [W("after", 1, 12, 13), W("a", 1, 13, 13.5), W("long", 1, 13.5, 14), W("silence", 1, 14, 15)])  # 7 s gap
    md, _ = t.export("md")
    assert "first thought still going" in md
    assert "after a long silence" in md and "going after" not in md
    assert md.count("**Speaker 1**") == 2


def test_japanese_segments_get_hepburn_romaji_and_english_does_not():
    t = Transcript("s")
    t.add_final("sys", "おれは笑顔で死ぬからよ", [W("おれは笑顔で死ぬからよ", 1, 0, 3)])
    t.add_final("sys", "hello there team", [W("hello", 1, 10, 11), W("there", 1, 11, 12), W("team", 1, 12, 13)])
    ja, en = t.segments
    assert ja.romaji == "ore wa egao de shinukara yo"          # は -> wa
    assert en.romaji == ""
    md, _ = t.export("md")
    assert "*ore wa egao" in md and "hello there team" in md
    assert t.snapshot()["segments"][0]["romaji"] == ja.romaji


def test_wo_particle_is_written_o():
    from lmt.romaji import to_romaji
    assert " o " in to_romaji("薬を出す") + " " and "wo" not in to_romaji("薬を出す")


def test_japanese_phrases_join_without_spaces_but_english_keeps_them():
    from lmt.transcript import join_text
    assert join_text("これから", "最近") == "これから最近"
    assert join_text("ニュースを", "読みます") == "ニュースを読みます"
    assert join_text("hello", "world") == "hello world"
    assert join_text("会議は", "ok") == "会議はok"
    t = Transcript("s")
    t.add_final("sys", "これから", [W("これから", 1, 0, 1)])
    t.add_final("sys", "最近", [W("最近", 1, 1.5, 2.5)])
    assert "これから最近" in t.export("md")[0]


def test_ruby_puts_furigana_on_kanji_only_and_keeps_okurigana_outside():
    from lmt.romaji import ruby
    r = dict((s, k) for s, k in ruby("もういちど聞きましょう。場所は"))
    assert r["聞"] == "き" and r["き"] == "" and r["場所"] == "ばしょ" and r["もう"] == ""
    assert ruby("terima kasih") == []


def test_ruby_keeps_spaces_in_mixed_text():
    from lmt.romaji import ruby
    assert "".join(s for s, _ in ruby("2024年 12月 menuju timur")) == "2024年 12月 menuju timur"


def test_japanese_speaker_bleed_into_the_mic_is_filtered_as_echo():
    from lmt.transcript import MIC, SYS
    t = Transcript("s")
    words = lambda txt, t0: [{"word": txt, "speaker": 0, "start": t0, "end": t0 + 3}]
    t.add_final(SYS, "電子処方箋トラブルで使えない", words("電子処方箋トラブルで使えない", 10))
    assert t.add_final(MIC, "電子処方箋トラブルで使えない", words("電子処方箋トラブルで使えない", 10.2)) == []
    assert len(t.add_final(MIC, "今日は天気がいいですね", words("今日は天気がいいですね", 11))) == 1
