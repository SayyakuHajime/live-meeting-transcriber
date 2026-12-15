"""Static checks for web UI furigana (<ruby>) and language colour rendering."""
from __future__ import annotations

from pathlib import Path

UI_DIR = Path(__file__).resolve().parent.parent / "src" / "lmt" / "ui"


def test_web_ui_css_defines_language_colors_and_ruby_rules():
    css = (UI_DIR / "app.css").read_text(encoding="utf-8")
    assert "#F3F1EC" in css
    assert "#E58A94" in css
    assert "#90C4F0" in css
    assert '.seg[data-lang="id"]' in css
    assert '.seg[data-lang="ja"]' in css
    assert '.seg[data-lang="en"]' in css
    assert ".text ruby" in css
    assert ".text rt" in css


def test_web_ui_js_renders_ruby_tags_and_data_lang_for_finalized_segments():
    js = (UI_DIR / "app.js").read_text(encoding="utf-8")
    assert "renderRunsHtml" in js
    assert "<ruby>${esc(surf)}<rt>${esc(rd)}</rt></ruby>" in js
    assert 'data-lang="${esc(r.lang)}"' in js
