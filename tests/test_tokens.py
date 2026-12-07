import importlib.util
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent


def load_gen():
    spec = importlib.util.spec_from_file_location("gen_tokens", ROOT / "tools" / "gen_tokens.py")
    mod = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(mod)
    return mod


def test_generated_rust_tokens_are_up_to_date(monkeypatch):
    monkeypatch.setattr(sys, "argv", ["gen_tokens.py", "--check"])
    assert load_gen().main() == 0, "design/tokens.json changed: run `python tools/gen_tokens.py`"


def test_every_colour_is_a_valid_hex():
    import json
    t = json.loads((ROOT / "design" / "tokens.json").read_text())
    gen = load_gen()
    for name, spec in t["color"].items():
        assert len(spec["value"]) == 7 and gen.rgb(spec["value"]), name
    assert all(len(c) == 7 for c in t["speaker_palette"])


def test_generated_icons_are_up_to_date(monkeypatch):
    spec = importlib.util.spec_from_file_location("gen_icons", ROOT / "tools" / "gen_icons.py")
    mod = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(mod)
    monkeypatch.setattr(sys, "argv", ["gen_icons.py", "--check"])
    assert mod.main() == 0, "icon geometry or tokens changed: run `python tools/gen_icons.py`"
