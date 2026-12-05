"""The recorded replay and the schema are the contract shared with the overlay and the Android/iOS clients."""
import json
from pathlib import Path

import pytest
from jsonschema import Draft202012Validator

ROOT = Path(__file__).resolve().parent.parent / "protocol"
SCHEMA = json.loads((ROOT / "schema" / "v1.json").read_text())
REPLAY = [json.loads(line) for line in (ROOT / "fixtures" / "v1_replay.jsonl").read_text().splitlines() if line]
KNOWN = {"state", "recording", "partial", "final", "speakers", "title", "levels", "ambient", "gpu", "warn", "error"}


def test_schema_is_valid():
    Draft202012Validator.check_schema(SCHEMA)


@pytest.mark.parametrize("i", range(len(REPLAY)))
def test_every_replayed_message_matches_the_schema(i):
    Draft202012Validator(SCHEMA).validate(REPLAY[i])


def test_replay_covers_every_message_type_and_the_awkward_cases():
    types = {m["type"] for m in REPLAY}
    assert {"state", "recording", "partial", "final", "levels", "ambient", "gpu"} <= types
    assert types - KNOWN, "needs an unknown message type"
    finals = [s for m in REPLAY if m["type"] == "final" for s in m["segments"]]
    assert any("lang" not in s for s in finals), "needs a legacy segment without lang/ruby"
    assert any(s.get("ruby") for s in finals) and any(s.get("lang") == "id" for s in finals)


def test_replay_has_no_personal_data():
    text = (ROOT / "fixtures" / "v1_replay.jsonl").read_text()
    assert "/home/" not in text and "sayyaku" not in text


def test_a_wrong_message_is_rejected():
    v = Draft202012Validator(SCHEMA)
    assert not v.is_valid({"type": "partial", "channel": "speaker", "text": "x"})
    assert not v.is_valid({"type": "final", "segments": [{"id": "1"}]})
